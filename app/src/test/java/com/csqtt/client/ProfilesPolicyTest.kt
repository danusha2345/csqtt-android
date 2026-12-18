// SPDX-FileCopyrightText: 2026 amurcanov
// SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0

package com.csqtt.client

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfilesPolicyTest {
    @Test
    fun supportsTenConfigurationProfiles() {
        val range = CsqttConstants.Profiles.MIN_INDEX..CsqttConstants.Profiles.MAX_INDEX
        assertEquals(0, range.first)
        assertEquals(9, range.last)
        assertEquals(10, range.count())
    }
}
