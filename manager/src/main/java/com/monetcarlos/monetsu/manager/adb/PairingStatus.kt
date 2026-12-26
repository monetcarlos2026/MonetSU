package com.monetcarlos.monetsu.manager.adb

import com.monetcarlos.monetsu.manager.MonetSUSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal object PairingStatus {
    enum class Phase { READY, SEARCHING, CODE_FOUND, CONNECTING, PAIRED, FAILED }

    const val START_AFTER_PAIR = "start_after_wireless_pair"
    private const val PAIRED_KEY = "wireless_pairing_confirmed"
    private val current = MutableStateFlow(
        if (isPaired()) Phase.PAIRED
        else Phase.READY
    )
    val phase = current.asStateFlow()
    private val successfulPairs = MutableStateFlow(0L)
    val generation = successfulPairs.asStateFlow()

    fun isPaired(): Boolean = MonetSUSettings.getPreferences().getBoolean(PAIRED_KEY, false)

    fun update(next: Phase) {
        current.value = next
    }

    fun confirm() {
        MonetSUSettings.getPreferences().edit().putBoolean(PAIRED_KEY, true).apply()
        successfulPairs.value += 1L
        update(Phase.PAIRED)
    }

    fun requirePairing() {
        MonetSUSettings.getPreferences().edit().remove(PAIRED_KEY).apply()
        if (current.value == Phase.PAIRED) update(Phase.READY)
    }

    fun finishSearch() {
        if (current.value in setOf(Phase.SEARCHING, Phase.CODE_FOUND, Phase.CONNECTING)) {
            update(
                if (isPaired()) Phase.PAIRED
                else Phase.READY
            )
        }
    }
}
