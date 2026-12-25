// SPDX-FileCopyrightText: 2026 amurcanov
// SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0

package com.csqtt.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TunnelConnectionStatusPolicyTest {
    @Test
    fun processSpawnWithoutServerHandshakeShowsConnectingNotConnected() {
        assertFalse(isTunnelConnected(running = true, vpnReady = false, activeWorkers = 0))

        val state = resolveTunnelDisplayState(
            running = true,
            starting = false,
            stopping = false,
            vpnReady = false,
            activeWorkers = 0,
            hasConnectedInSession = false,
            autoPausedForWifi = false,
            cooldownActive = false,
        )

        assertEquals(TunnelDisplayState.CONNECTING, state)
        assertEquals("Подключение", tunnelPrimaryStatusText(state))
        assertEquals("Подключение...", tunnelTileSubtitleText(state))
        assertEquals("Подключение", tunnelWidgetStatusText(state))
        assertEquals(
            "Подключение к серверу...",
            buildTunnelNotificationStatusText(state, "Ожидание данных..."),
        )
    }

    @Test
    fun partialReadinessNeverShowsConnected() {
        assertFalse(isTunnelConnected(running = true, vpnReady = true, activeWorkers = 0))
        assertFalse(isTunnelConnected(running = true, vpnReady = false, activeWorkers = 2))

        val vpnOnly = resolveTunnelDisplayState(
            running = true,
            starting = false,
            stopping = false,
            vpnReady = true,
            activeWorkers = 0,
            hasConnectedInSession = false,
            autoPausedForWifi = false,
            cooldownActive = false,
        )
        val workersOnly = resolveTunnelDisplayState(
            running = true,
            starting = false,
            stopping = false,
            vpnReady = false,
            activeWorkers = 3,
            hasConnectedInSession = false,
            autoPausedForWifi = false,
            cooldownActive = false,
        )

        assertEquals(TunnelDisplayState.CONNECTING, vpnOnly)
        assertEquals(TunnelDisplayState.CONNECTING, workersOnly)
    }

    @Test
    fun connectedRequiresRunningVpnReadyAndActiveWorkers() {
        assertTrue(isTunnelConnected(running = true, vpnReady = true, activeWorkers = 1))

        val state = resolveTunnelDisplayState(
            running = true,
            starting = false,
            stopping = false,
            vpnReady = true,
            activeWorkers = 1,
            hasConnectedInSession = true,
            autoPausedForWifi = false,
            cooldownActive = false,
        )

        assertEquals(TunnelDisplayState.CONNECTED, state)
        assertEquals("Подключено", tunnelPrimaryStatusText(state))
        assertEquals("Подключено", tunnelTileSubtitleText(state))
        assertEquals("Подключено", tunnelWidgetStatusText(state))
        assertEquals(
            "Туннель активен",
            buildTunnelNotificationStatusText(state, "Ожидание данных..."),
        )
        assertEquals(
            "Активных: 3 | Трафик: 1.50 МБ",
            buildTunnelNotificationStatusText(state, "Активных: 3 | Трафик: 1.50 МБ"),
        )
    }

    @Test
    fun droppingWorkersAfterConnectionShowsReconnecting() {
        val state = resolveTunnelDisplayState(
            running = true,
            starting = false,
            stopping = false,
            vpnReady = true,
            activeWorkers = 0,
            hasConnectedInSession = true,
            autoPausedForWifi = false,
            cooldownActive = false,
        )

        assertEquals(TunnelDisplayState.RECONNECTING, state)
        assertEquals("Переподключение", tunnelPrimaryStatusText(state))
        assertEquals("Переподключение...", tunnelTileSubtitleText(state))
        assertEquals("Переподключение", tunnelWidgetStatusText(state))
        assertEquals(
            "Переподключение к серверу...",
            buildTunnelNotificationStatusText(state, "Активных: 0 | Трафик: 1.50 МБ"),
        )
    }

    @Test
    fun priorityStatesAndStartupTimeoutMessagesAreExact() {
        assertEquals(
            TunnelDisplayState.AUTO_PAUSED_WIFI,
            resolveTunnelDisplayState(
                running = true,
                starting = true,
                stopping = true,
                vpnReady = true,
                activeWorkers = 1,
                hasConnectedInSession = true,
                autoPausedForWifi = true,
                cooldownActive = true,
            ),
        )
        assertEquals(
            TunnelDisplayState.STOPPING,
            resolveTunnelDisplayState(
                running = true,
                starting = true,
                stopping = true,
                vpnReady = true,
                activeWorkers = 1,
                hasConnectedInSession = true,
                autoPausedForWifi = false,
                cooldownActive = true,
            ),
        )
        assertEquals(
            TunnelDisplayState.COOLDOWN,
            resolveTunnelDisplayState(
                running = false,
                starting = false,
                stopping = false,
                vpnReady = false,
                activeWorkers = 0,
                hasConnectedInSession = false,
                autoPausedForWifi = false,
                cooldownActive = true,
            ),
        )
        assertEquals(
            TunnelDisplayState.DISCONNECTED,
            resolveTunnelDisplayState(
                running = false,
                starting = false,
                stopping = false,
                vpnReady = false,
                activeWorkers = 0,
                hasConnectedInSession = false,
                autoPausedForWifi = false,
                cooldownActive = false,
            ),
        )

        assertEquals(
            "Не удалось получить TURN-креды VK за 45 с: проверьте сеть, хеши/токен и капчу",
            startupTimeoutErrorMessage(TunnelStartupStage.WAITING_FOR_CREDENTIALS, 45),
        )
        assertEquals(
            "Не удалось подключиться к TURN за 45 с: проверьте сеть или включите TCP/TLS",
            startupTimeoutErrorMessage(TunnelStartupStage.WAITING_FOR_TURN, 45),
        )
        assertEquals(
            "Сервер CSQTT недоступен (таймаут рукопожатия 45 с): проверьте адрес, порт, пароль и firewall",
            startupTimeoutErrorMessage(TunnelStartupStage.WAITING_FOR_SERVER_HANDSHAKE, 45),
        )
        assertEquals(
            "Сервер CSQTT недоступен (таймаут рукопожатия 45 с): проверьте адрес, порт, пароль и firewall",
            startupTimeoutErrorMessage(TunnelStartupStage.READY, 45),
        )
    }

    @Test
    fun pausedForNoNetworkShowsWaitingForNetworkOnlyWhileRunning() {
        val paused = resolveTunnelDisplayState(
            running = true,
            starting = false,
            stopping = false,
            vpnReady = true,
            activeWorkers = 2,
            hasConnectedInSession = true,
            autoPausedForWifi = false,
            cooldownActive = false,
            pausedForNoNetwork = true,
        )
        assertEquals(TunnelDisplayState.WAITING_FOR_NETWORK, paused)
        assertEquals("Ожидание сети", tunnelPrimaryStatusText(paused))
        assertEquals("Нет сети", tunnelTileSubtitleText(paused))
        assertEquals("Нет сети", tunnelWidgetStatusText(paused))
        assertEquals("Ожидание сети...", buildTunnelNotificationStatusText(paused, "Активных: 2"))

        assertEquals(
            TunnelDisplayState.DISCONNECTED,
            resolveTunnelDisplayState(
                running = false,
                starting = false,
                stopping = false,
                vpnReady = false,
                activeWorkers = 0,
                hasConnectedInSession = false,
                autoPausedForWifi = false,
                cooldownActive = false,
                pausedForNoNetwork = true,
            ),
        )
        assertEquals(
            TunnelDisplayState.AUTO_PAUSED_WIFI,
            resolveTunnelDisplayState(
                running = true,
                starting = false,
                stopping = false,
                vpnReady = false,
                activeWorkers = 0,
                hasConnectedInSession = false,
                autoPausedForWifi = true,
                cooldownActive = false,
                pausedForNoNetwork = true,
            ),
        )
        assertEquals(
            TunnelDisplayState.STOPPING,
            resolveTunnelDisplayState(
                running = true,
                starting = false,
                stopping = true,
                vpnReady = false,
                activeWorkers = 0,
                hasConnectedInSession = false,
                autoPausedForWifi = false,
                cooldownActive = false,
                pausedForNoNetwork = true,
            ),
        )
    }

    @Test
    fun activeOrStartingIncludesConnectingAndWifiAutoPause() {
        assertFalse(isTunnelActiveOrStarting(running = false, starting = false, autoPausedForWifi = false))
        assertTrue(isTunnelActiveOrStarting(running = true, starting = false, autoPausedForWifi = false))
        assertTrue(isTunnelActiveOrStarting(running = false, starting = true, autoPausedForWifi = false))
        assertTrue(isTunnelActiveOrStarting(running = false, starting = false, autoPausedForWifi = true))
    }
}
