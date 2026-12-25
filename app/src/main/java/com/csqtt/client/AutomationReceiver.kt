// SPDX-FileCopyrightText: 2026 amurcanov
// SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0

package com.csqtt.client

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal enum class AutomationCommand {
    START,
    STOP,
}

internal fun resolveAutomationCommand(action: String?, isRunning: Boolean): AutomationCommand? =
    when (action) {
        CsqttConstants.Automation.ACTION_START -> if (isRunning) null else AutomationCommand.START
        CsqttConstants.Automation.ACTION_STOP -> if (isRunning) AutomationCommand.STOP else null
        CsqttConstants.Automation.ACTION_TOGGLE -> if (isRunning) AutomationCommand.STOP else AutomationCommand.START
        else -> null
    }

internal sealed interface AutomationProfileResult {
    data object Absent : AutomationProfileResult
    data class Valid(val index: Int) : AutomationProfileResult
    data object Invalid : AutomationProfileResult
}

internal fun parseAutomationProfile(rawProfile: Int): Int? =
    rawProfile.takeIf { it in CsqttConstants.Profiles.MIN_INDEX..CsqttConstants.Profiles.MAX_INDEX }

internal fun parseAutomationProfileValue(rawValue: Any?): AutomationProfileResult = when (rawValue) {
    null -> AutomationProfileResult.Invalid
    is Int -> parseAutomationProfile(rawValue)?.let(AutomationProfileResult::Valid)
        ?: AutomationProfileResult.Invalid
    is String -> rawValue.trim().toIntOrNull()?.let(::parseAutomationProfile)
        ?.let(AutomationProfileResult::Valid)
        ?: AutomationProfileResult.Invalid
    else -> AutomationProfileResult.Invalid
}

/**
 * Broadcast API для систем автоматизации (Tasker, MacroDroid и т.п.).
 * Принимает только явные действия START / STOP / TOGGLE и опциональный индекс
 * профиля (0..9); параметры сервера и секреты из внешнего Intent не читаются.
 */
class AutomationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val isActive = isTunnelActiveOrStarting(
            running = TunnelManager.running.value,
            starting = TunnelManager.starting.value,
            autoPausedForWifi = TunnelManager.autoPausedForWifi.value,
        )
        val command = resolveAutomationCommand(intent.action, isActive) ?: return
        @Suppress("DEPRECATION")
        val profileResult = if (intent.hasExtra(CsqttConstants.Automation.EXTRA_PROFILE)) {
            parseAutomationProfileValue(intent.extras?.get(CsqttConstants.Automation.EXTRA_PROFILE))
        } else {
            AutomationProfileResult.Absent
        }
        if (profileResult is AutomationProfileResult.Invalid) {
            Log.w(TAG, "Ignoring automation broadcast ${intent.action}: invalid profile extra")
            return
        }
        val requestedProfile = (profileResult as? AutomationProfileResult.Valid)?.index
        val appContext = context.applicationContext
        val pending = goAsync()
        scope.launch {
            try {
                val store = SettingsStore(appContext)
                if (!store.automationEnabled.first()) {
                    Log.i(TAG, "Ignoring automation broadcast ${intent.action}: external control disabled")
                    return@launch
                }
                when (command) {
                    AutomationCommand.STOP -> {
                        val stopIntent = Intent(appContext, TunnelService::class.java).apply { action = "STOP" }
                        appContext.startService(stopIntent)
                        VpnWidgetProvider.updateAllWidgets(appContext)
                    }
                    AutomationCommand.START -> {
                        val previousProfile = store.activeProfile.first()
                        val proxyMode = if (requestedProfile != null) {
                            store.proxyModeForProfile(requestedProfile)
                        } else {
                            store.proxyMode.first()
                        }
                        if (requiresVpnPermission(proxyMode) && VpnService.prepare(appContext) != null) {
                            Log.w(TAG, "Cannot start tunnel via broadcast: VPN permission not granted")
                            return@launch
                        }
                        if (requestedProfile != null && requestedProfile != previousProfile) {
                            store.saveActiveProfile(requestedProfile)
                        }
                        val startIntent = VpnWidgetProvider.buildStartIntent(appContext)
                        if (startIntent == null) {
                            if (requestedProfile != null && requestedProfile != previousProfile) {
                                store.saveActiveProfile(previousProfile)
                            }
                            Log.w(TAG, "Cannot start tunnel via broadcast: connection settings incomplete")
                            return@launch
                        }
                        appContext.startForegroundService(startIntent)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to handle automation broadcast ${intent.action}", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "AutomationReceiver"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
