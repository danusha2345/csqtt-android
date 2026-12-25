// SPDX-FileCopyrightText: 2026 amurcanov
// SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0

package com.csqtt.client

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class NetworkPauseGate {
    private val paused = MutableStateFlow(false)
    val state: StateFlow<Boolean> = paused.asStateFlow()

    fun pause(): Boolean = paused.compareAndSet(expect = false, update = true)

    fun resume(): Boolean = paused.compareAndSet(expect = true, update = false)

    fun isPaused(): Boolean = paused.value

    fun reset() {
        paused.value = false
    }

    fun restore() {
        paused.value = true
    }
}
