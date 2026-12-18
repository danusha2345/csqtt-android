// SPDX-FileCopyrightText: 2026 amurcanov
// SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0

package com.csqtt.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyModePolicyTest {
    @Test
    fun socksModeDoesNotRequestAndroidVpnPermission() {
        assertFalse(requiresVpnPermission(CsqttConstants.Proxy.MODE_SOCKS5))
        assertTrue(requiresVpnPermission(CsqttConstants.Proxy.MODE_VPN))
    }

    @Test
    fun nativeRuntimeUsesExactlyOneLocalIoMode() {
        assertEquals(
            listOf("-socks5", "127.0.0.1:1080", "--socks5-auth"),
            proxyRuntimeArgs(CsqttConstants.Proxy.MODE_SOCKS5, 1080),
        )
        assertEquals(
            listOf("-socks5", "0.0.0.0:1080", "--socks5-auth"),
            proxyRuntimeArgs(
                CsqttConstants.Proxy.MODE_SOCKS5,
                1080,
                CsqttConstants.Proxy.BIND_ALL_INTERFACES,
            ),
        )
        assertEquals(
            listOf("-socks5", "127.0.0.1:1080", "--socks5-auth"),
            proxyRuntimeArgs(CsqttConstants.Proxy.MODE_SOCKS5, 1080, "192.168.1.5"),
        )
        assertEquals(
            listOf("-tun-uds", "csqtt_tun_uds"),
            proxyRuntimeArgs(CsqttConstants.Proxy.MODE_VPN, 1080),
        )
    }

    @Test
    fun proxyHostNormalizesToLocalhostUnlessExplicitAllInterfaces() {
        assertEquals("127.0.0.1", normalizeProxyHost(null))
        assertEquals("127.0.0.1", normalizeProxyHost(""))
        assertEquals("127.0.0.1", normalizeProxyHost("127.0.0.1"))
        assertEquals("127.0.0.1", normalizeProxyHost("10.0.0.1"))
        assertEquals("0.0.0.0", normalizeProxyHost("0.0.0.0"))
    }
}
