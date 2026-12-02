// SPDX-FileCopyrightText: 2026 amurcanov
// SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0

package com.csqtt.client

import android.content.Context
import java.security.SecureRandom
import java.util.Base64

internal object LocalSocks5Credentials {
    @Synchronized
    fun password(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences("local_socks5_credentials", Context.MODE_PRIVATE)
        prefs.getString("password", null)?.takeIf { it.length >= 16 }?.let { return it }
        val bytes = ByteArray(24).also(SecureRandom()::nextBytes)
        val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        check(prefs.edit().putString("password", secret).commit()) { "Не удалось сохранить пароль SOCKS5" }
        return secret
    }
}

internal fun requiresVpnPermission(mode: String): Boolean =
    mode != CsqttConstants.Proxy.MODE_SOCKS5

internal fun proxyRuntimeArgs(mode: String, port: Int): List<String> =
    if (mode == CsqttConstants.Proxy.MODE_SOCKS5) {
        require(port in 1..65535)
        listOf("-socks5", "127.0.0.1:$port", "--socks5-auth")
    } else {
        listOf("-tun-uds", "csqtt_tun_uds")
    }
