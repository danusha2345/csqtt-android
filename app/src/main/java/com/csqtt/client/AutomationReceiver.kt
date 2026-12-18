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

internal fun parseAutomationProfile(rawProfile: Int): Int? =
    rawProfile.takeIf { it in CsqttConstants.Profiles.MIN_INDEX..CsqttConstants.Profiles.MAX_INDEX }

/**
 * Broadcast API для систем автоматизации (Tasker, MacroDroid и т.п.).
 * Принимает только явные действия START / STOP / TOGGLE и опциональный индекс
 * профиля (0..9); параметры сервера и секреты из внешнего Intent не читаются.
 */
class AutomationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val command = resolveAutomationCommand(intent.action, TunnelManager.running.value) ?: return
        val requestedProfile = if (intent.hasExtra(CsqttConstants.Automation.EXTRA_PROFILE)) {
            parseAutomationProfile(intent.getIntExtra(CsqttConstants.Automation.EXTRA_PROFILE, -1))
        } else {
            null
        }
        val appContext = context.applicationContext
        val pending = goAsync()
        scope.launch {
            try {
                when (command) {
                    AutomationCommand.STOP -> {
                        val stopIntent = Intent(appContext, TunnelService::class.java).apply { action = "STOP" }
                        appContext.startService(stopIntent)
                        VpnWidgetProvider.updateAllWidgets(appContext)
                    }
                    AutomationCommand.START -> {
                        val store = SettingsStore(appContext)
                        if (requestedProfile != null) {
                            store.saveActiveProfile(requestedProfile)
                        }
                        val proxyMode = store.proxyMode.first()
                        if (requiresVpnPermission(proxyMode) && VpnService.prepare(appContext) != null) {
                            Log.w(TAG, "Cannot start tunnel via broadcast: VPN permission not granted")
                            return@launch
                        }
                        val startIntent = VpnWidgetProvider.buildStartIntent(appContext)
                        if (startIntent == null) {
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
