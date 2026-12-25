// SPDX-FileCopyrightText: 2026 amurcanov
// SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0

package com.csqtt.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutomationPolicyTest {
    @Test
    fun resolvesStartStopAndToggleCommands() {
        assertEquals(
            AutomationCommand.START,
            resolveAutomationCommand(CsqttConstants.Automation.ACTION_START, isRunning = false),
        )
        assertNull(
            resolveAutomationCommand(CsqttConstants.Automation.ACTION_START, isRunning = true),
        )
        assertEquals(
            AutomationCommand.STOP,
            resolveAutomationCommand(CsqttConstants.Automation.ACTION_STOP, isRunning = true),
        )
        assertNull(
            resolveAutomationCommand(CsqttConstants.Automation.ACTION_STOP, isRunning = false),
        )
        assertEquals(
            AutomationCommand.START,
            resolveAutomationCommand(CsqttConstants.Automation.ACTION_TOGGLE, isRunning = false),
        )
        assertEquals(
            AutomationCommand.STOP,
            resolveAutomationCommand(CsqttConstants.Automation.ACTION_TOGGLE, isRunning = true),
        )
        assertNull(resolveAutomationCommand("com.example.UNKNOWN", isRunning = false))
        assertNull(resolveAutomationCommand(null, isRunning = true))
    }

    @Test
    fun validatesProfileExtraWithinAllowedBounds() {
        assertEquals(0, parseAutomationProfile(0))
        assertEquals(9, parseAutomationProfile(9))
        assertNull(parseAutomationProfile(-1))
        assertNull(parseAutomationProfile(10))
    }

    @Test
    fun parsesIntAndNumericStringProfileExtrasSafely() {
        assertEquals(AutomationProfileResult.Valid(0), parseAutomationProfileValue(0))
        assertEquals(AutomationProfileResult.Valid(9), parseAutomationProfileValue(9))
        assertEquals(AutomationProfileResult.Valid(2), parseAutomationProfileValue("2"))
        assertEquals(AutomationProfileResult.Valid(5), parseAutomationProfileValue(" 5 "))
        assertEquals(AutomationProfileResult.Invalid, parseAutomationProfileValue(-1))
        assertEquals(AutomationProfileResult.Invalid, parseAutomationProfileValue(10))
        assertEquals(AutomationProfileResult.Invalid, parseAutomationProfileValue("10"))
        assertEquals(AutomationProfileResult.Invalid, parseAutomationProfileValue("abc"))
        assertEquals(AutomationProfileResult.Invalid, parseAutomationProfileValue(""))
        assertEquals(AutomationProfileResult.Invalid, parseAutomationProfileValue(null))
        assertEquals(AutomationProfileResult.Invalid, parseAutomationProfileValue(true))
    }
}
