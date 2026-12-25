// SPDX-FileCopyrightText: 2026 amurcanov
// SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0

use anyhow::{Context, Result, anyhow, bail};
use std::{net::IpAddr, str::FromStr, sync::Arc};

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum TurnTransportMode {
    Udp,
    TcpTls,
}

impl TurnTransportMode {
    pub fn parse(value: &str) -> Result<Self> {
        match value.trim().to_ascii_lowercase().as_str() {
            "udp" => Ok(Self::Udp),
            "tcp" | "tcp_tls" | "tcp-tls" | "tcp/tls" => Ok(Self::TcpTls),
            value => bail!("unsupported TURN transport mode {value:?}"),
        }
    }

    pub fn as_str(self) -> &'static str {
        match self {
            Self::Udp => "UDP",
            Self::TcpTls => "TCP",
        }
    }
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum TurnWireTransport {
    Udp,
    Tcp,
    Tls,
}

impl TurnWireTransport {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Udp => "UDP",
            Self::Tcp => "TCP",
            Self::Tls => "TLS",
        }
    }
}

#[derive(Clone, Debug, Eq, PartialEq)]
pub struct TurnEndpoint {
    pub host: Arc<str>,
    pub port: u16,
    pub transport: TurnWireTransport,
}

impl TurnEndpoint {
    pub fn socket_authority(&self) -> String {
        if self.host.contains(':') {
            format!("[{}]:{}", self.host, self.port)
        } else {
            format!("{}:{}", self.host, self.port)
        }
    }

    pub fn tls_server_name(&self) -> Result<&str> {
        if self.transport != TurnWireTransport::Tls {
            bail!("TURN endpoint is not TLS")
        }
        if IpAddr::from_str(&self.host).is_ok() {
            bail!("TURN TLS endpoint requires a DNS hostname")
        }
        Ok(&self.host)
    }
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
enum TurnScheme {
    Turn,
    Turns,
    Bare,
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
enum UriTransport {
    Udp,
    Tcp,
}

pub fn resolve_turn_endpoints(
    value: &str,
    override_host: Option<&str>,
    override_port: Option<&str>,
    mode: TurnTransportMode,
) -> Result<Vec<TurnEndpoint>> {
    if let Some(raw_override) = override_host.map(str::trim).filter(|s| !s.is_empty())
        && IpAddr::from_str(raw_override).is_err()
        && (raw_override.contains(',')
            || raw_override.to_ascii_lowercase().starts_with("turn:")
            || raw_override.to_ascii_lowercase().starts_with("turns:")
            || raw_override.contains(':'))
    {
        let mut endpoints = Vec::new();
        let mut last_incompatible: Option<&'static str> = None;
        for item in raw_override
            .split(',')
            .map(str::trim)
            .filter(|s| !s.is_empty())
        {
            match resolve_single_turn_endpoint(item, None, override_port, mode, true) {
                Ok(items) => endpoints.extend(items),
                Err(EndpointResolveError::Incompatible(reason)) => {
                    last_incompatible = Some(reason);
                }
                Err(EndpointResolveError::Invalid(err)) => return Err(err),
            }
        }
        if endpoints.is_empty() {
            if let Some(reason) = last_incompatible {
                bail!("no compatible TURN endpoints in override list: {reason}");
            }
            bail!("TURN override list is empty");
        }
        return Ok(endpoints);
    }
    resolve_single_turn_endpoint(value, override_host, override_port, mode, false).map_err(|err| {
        match err {
            EndpointResolveError::Incompatible(reason) => anyhow!(reason),
            EndpointResolveError::Invalid(err) => err,
        }
    })
}

enum EndpointResolveError {
    Incompatible(&'static str),
    Invalid(anyhow::Error),
}

fn resolve_single_turn_endpoint(
    value: &str,
    override_host: Option<&str>,
    override_port: Option<&str>,
    mode: TurnTransportMode,
    prefer_item_port: bool,
) -> std::result::Result<Vec<TurnEndpoint>, EndpointResolveError> {
    let (scheme, authority, uri_transport) =
        parse_turn_uri(value).map_err(EndpointResolveError::Invalid)?;
    let (original_host, explicit_port) =
        parse_authority(authority, scheme).map_err(EndpointResolveError::Invalid)?;
    let host = override_host
        .filter(|value| !value.trim().is_empty())
        .map(str::trim)
        .unwrap_or(original_host);
    let parsed_override_port: Option<u16> = override_port
        .filter(|value| !value.trim().is_empty())
        .map(str::trim)
        .map(str::parse)
        .transpose()
        .context("TURN port is invalid")
        .map_err(EndpointResolveError::Invalid)?;
    let port = if prefer_item_port {
        explicit_port
            .or(parsed_override_port)
            .unwrap_or_else(|| default_turn_port(scheme))
    } else {
        parsed_override_port
            .or(explicit_port)
            .unwrap_or_else(|| default_turn_port(scheme))
    };
    if host.is_empty() {
        return Err(EndpointResolveError::Invalid(anyhow!("TURN host is empty")));
    }
    let host: Arc<str> = Arc::from(host);

    let transports: &[TurnWireTransport] = match mode {
        TurnTransportMode::Udp => match (scheme, uri_transport) {
            (TurnScheme::Turns, _) => {
                return Err(EndpointResolveError::Incompatible(
                    "TURN TLS endpoint cannot be used in UDP mode",
                ));
            }
            (_, Some(UriTransport::Tcp)) => {
                return Err(EndpointResolveError::Incompatible(
                    "TURN TCP endpoint cannot be used in UDP mode",
                ));
            }
            _ => &[TurnWireTransport::Udp],
        },
        TurnTransportMode::TcpTls => match (scheme, uri_transport) {
            (_, Some(UriTransport::Udp)) => {
                return Err(EndpointResolveError::Incompatible(
                    "TURN UDP endpoint cannot be used in TCP mode",
                ));
            }
            (TurnScheme::Turns, _) => &[TurnWireTransport::Tls],
            (_, Some(UriTransport::Tcp)) => &[TurnWireTransport::Tcp],
            (_, None) => &[TurnWireTransport::Tcp],
        },
    };

    Ok(transports
        .iter()
        .copied()
        .map(|transport| TurnEndpoint {
            host: host.clone(),
            port,
            transport,
        })
        .collect())
}

pub fn is_supported_turn_uri(value: &str) -> bool {
    parse_turn_uri(value).is_ok()
}

fn parse_turn_uri(value: &str) -> Result<(TurnScheme, &str, Option<UriTransport>)> {
    let value = value.trim();
    if value.is_empty() {
        bail!("TURN endpoint is empty")
    }
    let lower = value.to_ascii_lowercase();
    let (scheme, value) = if lower.starts_with("turns:") {
        (TurnScheme::Turns, &value["turns:".len()..])
    } else if lower.starts_with("turn:") {
        (TurnScheme::Turn, &value["turn:".len()..])
    } else {
        (TurnScheme::Bare, value)
    };
    let (authority, query) = value.split_once('?').unwrap_or((value, ""));
    if authority.is_empty() {
        bail!("TURN authority is empty")
    }
    let mut uri_transport = None;
    for parameter in query.split('&').filter(|parameter| !parameter.is_empty()) {
        let (key, value) = parameter.split_once('=').unwrap_or((parameter, ""));
        if key.eq_ignore_ascii_case("transport") {
            let parsed = match value.to_ascii_lowercase().as_str() {
                "udp" => UriTransport::Udp,
                "tcp" => UriTransport::Tcp,
                _ => bail!("TURN URI contains an unsupported transport"),
            };
            if uri_transport.replace(parsed).is_some() {
                bail!("TURN URI contains duplicate transport parameters")
            }
        }
    }
    if scheme == TurnScheme::Turns && uri_transport == Some(UriTransport::Udp) {
        bail!("turns URI cannot use UDP")
    }
    Ok((scheme, authority, uri_transport))
}

fn default_turn_port(scheme: TurnScheme) -> u16 {
    match scheme {
        TurnScheme::Turns => 5349,
        TurnScheme::Turn | TurnScheme::Bare => 3478,
    }
}

fn parse_authority(value: &str, scheme: TurnScheme) -> Result<(&str, Option<u16>)> {
    let _ = scheme;
    if let Some(rest) = value.strip_prefix('[') {
        let Some((host, port)) = rest.split_once("]:") else {
            let host = rest
                .strip_suffix(']')
                .ok_or_else(|| anyhow!("TURN IPv6 address is malformed"))?;
            if host.is_empty() {
                bail!("TURN host is empty")
            }
            return Ok((host, None));
        };
        if host.is_empty() {
            bail!("TURN host is empty")
        }
        return Ok((host, Some(port.parse().context("TURN port is invalid")?)));
    }
    if value.matches(':').count() > 1 {
        bail!("TURN IPv6 address must use brackets")
    }
    if let Some((host, port)) = value.rsplit_once(':') {
        if host.is_empty() {
            bail!("TURN host is empty")
        }
        return Ok((host, Some(port.parse().context("TURN port is invalid")?)));
    }
    Ok((value, None))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn tcp_mode_accepts_current_and_legacy_cli_values() {
        assert_eq!(
            TurnTransportMode::parse("tcp").unwrap(),
            TurnTransportMode::TcpTls
        );
        assert_eq!(
            TurnTransportMode::parse("tcp_tls").unwrap(),
            TurnTransportMode::TcpTls
        );
        assert_eq!(TurnTransportMode::TcpTls.as_str(), "TCP");
    }

    #[test]
    fn udp_mode_accepts_bare_and_explicit_udp_uris() {
        let bare = resolve_turn_endpoints(
            "turn:relay.example:3478",
            None,
            None,
            TurnTransportMode::Udp,
        )
        .unwrap();
        assert_eq!(bare[0].transport, TurnWireTransport::Udp);
        let explicit = resolve_turn_endpoints(
            "turn:relay.example:3478?transport=udp",
            None,
            None,
            TurnTransportMode::Udp,
        )
        .unwrap();
        assert_eq!(explicit[0].socket_authority(), "relay.example:3478");
    }

    #[test]
    fn tcp_mode_uses_raw_tcp_for_turn_uris() {
        let candidates = resolve_turn_endpoints(
            "turn:relay.example:3478",
            None,
            None,
            TurnTransportMode::TcpTls,
        )
        .unwrap();
        assert_eq!(candidates.len(), 1);
        assert_eq!(candidates[0].transport, TurnWireTransport::Tcp);
        assert!(
            resolve_turn_endpoints(
                "turn:relay.example:3478?transport=udp",
                None,
                None,
                TurnTransportMode::TcpTls,
            )
            .is_err()
        );
    }

    #[test]
    fn turns_uri_requires_tls_with_hostname() {
        let candidates = resolve_turn_endpoints(
            "turns:relay.example:5349?transport=tcp",
            None,
            None,
            TurnTransportMode::TcpTls,
        )
        .unwrap();
        assert_eq!(candidates[0].transport, TurnWireTransport::Tls);
        assert_eq!(candidates[0].tls_server_name().unwrap(), "relay.example");
        assert!(
            resolve_turn_endpoints(
                "turns:192.0.2.1:5349",
                None,
                None,
                TurnTransportMode::TcpTls,
            )
            .unwrap()[0]
                .tls_server_name()
                .is_err()
        );
    }

    #[test]
    fn tcp_uri_is_preserved_for_tcp_mode() {
        let candidates = resolve_turn_endpoints(
            "turn:relay.example:3478?transport=tcp",
            Some("override.example"),
            Some("19302"),
            TurnTransportMode::TcpTls,
        )
        .unwrap();
        assert_eq!(candidates[0].transport, TurnWireTransport::Tcp);
        assert_eq!(candidates[0].socket_authority(), "override.example:19302");
    }

    #[test]
    fn custom_turn_override_supports_uri_list_and_preserves_bare_ipv6() {
        let multi = resolve_turn_endpoints(
            "turn:vk.example:3478",
            Some("turn:a.example:3478, turns:b.example:5349"),
            None,
            TurnTransportMode::TcpTls,
        )
        .unwrap();
        assert_eq!(multi.len(), 2);
        assert_eq!(multi[0].socket_authority(), "a.example:3478");
        assert_eq!(multi[0].transport, TurnWireTransport::Tcp);
        assert_eq!(multi[1].socket_authority(), "b.example:5349");
        assert_eq!(multi[1].transport, TurnWireTransport::Tls);

        let ipv6 = resolve_turn_endpoints(
            "turn:vk.example:3478",
            Some("2001:db8::1"),
            Some("4000"),
            TurnTransportMode::Udp,
        )
        .unwrap();
        assert_eq!(ipv6.len(), 1);
        assert_eq!(ipv6[0].socket_authority(), "[2001:db8::1]:4000");
        assert_eq!(ipv6[0].transport, TurnWireTransport::Udp);
    }

    #[test]
    fn override_list_preserves_explicit_ports_and_applies_override_port_when_absent() {
        let endpoints = resolve_turn_endpoints(
            "turn:vk.example:3478",
            Some("turn:a.example:4000, turns:b.example, [2001:db8::1]:5000, [2001:db8::2]"),
            Some("19302"),
            TurnTransportMode::TcpTls,
        )
        .unwrap();
        assert_eq!(endpoints.len(), 4);
        assert_eq!(endpoints[0].socket_authority(), "a.example:4000");
        assert_eq!(endpoints[0].transport, TurnWireTransport::Tcp);
        assert_eq!(endpoints[1].socket_authority(), "b.example:19302");
        assert_eq!(endpoints[1].transport, TurnWireTransport::Tls);
        assert_eq!(endpoints[2].socket_authority(), "[2001:db8::1]:5000");
        assert_eq!(endpoints[3].socket_authority(), "[2001:db8::2]:19302");
    }

    #[test]
    fn override_list_filters_incompatible_transports_and_keeps_syntax_errors() {
        let udp = resolve_turn_endpoints(
            "turn:vk.example:3478",
            Some("turns:tls.example:5349, turn:tcp.example:3478?transport=tcp, turn:udp.example:3479?transport=udp"),
            None,
            TurnTransportMode::Udp,
        )
        .unwrap();
        assert_eq!(udp.len(), 1);
        assert_eq!(udp[0].socket_authority(), "udp.example:3479");
        assert_eq!(udp[0].transport, TurnWireTransport::Udp);

        let tcp = resolve_turn_endpoints(
            "turn:vk.example:3478",
            Some("turn:udp.example:3478?transport=udp, turns:tls.example:5349, turn:tcp.example:3479?transport=tcp"),
            None,
            TurnTransportMode::TcpTls,
        )
        .unwrap();
        assert_eq!(tcp.len(), 2);
        assert_eq!(tcp[0].socket_authority(), "tls.example:5349");
        assert_eq!(tcp[0].transport, TurnWireTransport::Tls);
        assert_eq!(tcp[1].socket_authority(), "tcp.example:3479");
        assert_eq!(tcp[1].transport, TurnWireTransport::Tcp);

        assert!(
            resolve_turn_endpoints(
                "turn:vk.example:3478",
                Some("turn:a.example:notaport, turn:b.example:3478"),
                None,
                TurnTransportMode::Udp,
            )
            .is_err()
        );
    }

    #[test]
    fn override_list_fails_when_zero_compatible_endpoints_remain() {
        let err = resolve_turn_endpoints(
            "turn:vk.example:3478",
            Some("turns:tls.example:5349, turn:tcp.example:3478?transport=tcp"),
            None,
            TurnTransportMode::Udp,
        )
        .unwrap_err();
        assert!(
            err.to_string().contains("no compatible TURN endpoints"),
            "unexpected error: {err}"
        );
    }
}
