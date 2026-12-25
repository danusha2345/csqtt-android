// SPDX-FileCopyrightText: 2026 amurcanov
// SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0

package com.csqtt.client

internal enum class TunnelDisplayState {
    DISCONNECTED,
    COOLDOWN,
    CONNECTING,
    RECONNECTING,
    CONNECTED,
    WAITING_FOR_NETWORK,
    AUTO_PAUSED_WIFI,
    STOPPING,
}

internal fun isTunnelActiveOrStarting(
    running: Boolean,
    starting: Boolean,
    autoPausedForWifi: Boolean,
): Boolean = running || starting || autoPausedForWifi

internal fun isTunnelConnected(
    running: Boolean,
    vpnReady: Boolean,
    activeWorkers: Int,
): Boolean = running && vpnReady && activeWorkers > 0

internal fun resolveTunnelDisplayState(
    running: Boolean,
    starting: Boolean,
    stopping: Boolean,
    vpnReady: Boolean,
    activeWorkers: Int,
    hasConnectedInSession: Boolean,
    autoPausedForWifi: Boolean,
    cooldownActive: Boolean,
    pausedForNoNetwork: Boolean = false,
): TunnelDisplayState = when {
    autoPausedForWifi -> TunnelDisplayState.AUTO_PAUSED_WIFI
    stopping -> TunnelDisplayState.STOPPING
    running && pausedForNoNetwork -> TunnelDisplayState.WAITING_FOR_NETWORK
    isTunnelConnected(running, vpnReady, activeWorkers) -> TunnelDisplayState.CONNECTED
    running && hasConnectedInSession -> TunnelDisplayState.RECONNECTING
    running || starting -> TunnelDisplayState.CONNECTING
    cooldownActive -> TunnelDisplayState.COOLDOWN
    else -> TunnelDisplayState.DISCONNECTED
}

internal fun tunnelPrimaryStatusText(state: TunnelDisplayState): String = when (state) {
    TunnelDisplayState.AUTO_PAUSED_WIFI -> "Ожидание. Автопауза при Wi-Fi"
    TunnelDisplayState.WAITING_FOR_NETWORK -> "Ожидание сети"
    TunnelDisplayState.STOPPING -> "Ожидание"
    TunnelDisplayState.CONNECTED -> "Подключено"
    TunnelDisplayState.RECONNECTING -> "Переподключение"
    TunnelDisplayState.CONNECTING -> "Подключение"
    TunnelDisplayState.COOLDOWN -> "Ожидание"
    TunnelDisplayState.DISCONNECTED -> "Отключено"
}

internal fun tunnelTileSubtitleText(state: TunnelDisplayState): String = when (state) {
    TunnelDisplayState.CONNECTED -> "Подключено"
    TunnelDisplayState.RECONNECTING -> "Переподключение..."
    TunnelDisplayState.CONNECTING -> "Подключение..."
    TunnelDisplayState.WAITING_FOR_NETWORK -> "Нет сети"
    TunnelDisplayState.AUTO_PAUSED_WIFI -> "Автопауза Wi-Fi"
    TunnelDisplayState.STOPPING -> "Отключение..."
    TunnelDisplayState.COOLDOWN, TunnelDisplayState.DISCONNECTED -> "Отключено"
}

internal fun tunnelWidgetStatusText(state: TunnelDisplayState): String = when (state) {
    TunnelDisplayState.CONNECTED -> "Подключено"
    TunnelDisplayState.RECONNECTING -> "Переподключение"
    TunnelDisplayState.CONNECTING -> "Подключение"
    TunnelDisplayState.WAITING_FOR_NETWORK -> "Нет сети"
    TunnelDisplayState.AUTO_PAUSED_WIFI -> "Автопауза"
    TunnelDisplayState.STOPPING -> "Отключение"
    TunnelDisplayState.COOLDOWN, TunnelDisplayState.DISCONNECTED -> "Отключено"
}

internal fun buildTunnelNotificationStatusText(
    state: TunnelDisplayState,
    statsText: String,
): String = when (state) {
    TunnelDisplayState.CONNECTED ->
        statsText.trim().takeIf { it.isNotEmpty() && it != "Ожидание данных..." } ?: "Туннель активен"
    TunnelDisplayState.RECONNECTING -> "Переподключение к серверу..."
    TunnelDisplayState.CONNECTING -> "Подключение к серверу..."
    TunnelDisplayState.WAITING_FOR_NETWORK -> "Ожидание сети..."
    TunnelDisplayState.AUTO_PAUSED_WIFI -> "Ожидание · Автопауза при Wi-Fi"
    TunnelDisplayState.STOPPING -> "Отключение..."
    TunnelDisplayState.COOLDOWN, TunnelDisplayState.DISCONNECTED -> "Отключено"
}

internal fun startupTimeoutErrorMessage(
    stage: TunnelStartupStage,
    timeoutSeconds: Long,
): String = when (stage) {
    TunnelStartupStage.WAITING_FOR_CREDENTIALS ->
        "Не удалось получить TURN-креды VK за ${timeoutSeconds} с: проверьте сеть, хеши/токен и капчу"
    TunnelStartupStage.WAITING_FOR_TURN ->
        "Не удалось подключиться к TURN за ${timeoutSeconds} с: проверьте сеть или включите TCP/TLS"
    TunnelStartupStage.WAITING_FOR_SERVER_HANDSHAKE, TunnelStartupStage.READY ->
        "Сервер CSQTT недоступен (таймаут рукопожатия ${timeoutSeconds} с): проверьте адрес, порт, пароль и firewall"
}
