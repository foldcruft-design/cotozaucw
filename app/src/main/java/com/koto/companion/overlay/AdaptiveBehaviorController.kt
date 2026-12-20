package com.koto.companion.overlay

import com.koto.companion.domain.model.OverlaySettings
import com.koto.companion.domain.model.WalkFrequency

/**
 * Pure-JVM decision engine evaluating whether Koto should be visible, muted, sleeping,
 * or running in battery-saving mode. Keeps animation loop completely stopped when hidden.
 */
data class AdaptiveDecision(
    val shouldShowMascot: Boolean,
    val shouldRunAnimations: Boolean,
    val forceSleep: Boolean,
    val soundAllowed: Boolean,
    val batterySaverEffective: Boolean,
    val hideReason: String? = null
)

object AdaptiveBehaviorEvaluator {

    fun evaluate(
        settings: OverlaySettings,
        isHiddenByUser: Boolean,
        isScreenOn: Boolean,
        isInGame: Boolean,
        isInExcludedApp: Boolean,
        isOnHomeScreen: Boolean,
        currentHour: Int,
        batteryPercent: Int,
        isDndActive: Boolean
    ): AdaptiveDecision {
        if (!settings.enabled || isHiddenByUser) {
            return AdaptiveDecision(
                shouldShowMascot = false,
                shouldRunAnimations = false,
                forceSleep = false,
                soundAllowed = false,
                batterySaverEffective = true,
                hideReason = "Скрыт пользователем"
            )
        }
        if (settings.sleepOnScreenOff && !isScreenOn) {
            return AdaptiveDecision(
                shouldShowMascot = false,
                shouldRunAnimations = false,
                forceSleep = true,
                soundAllowed = false,
                batterySaverEffective = true,
                hideReason = "Экран выключен"
            )
        }
        if (settings.smartGameMode && isInGame) {
            return AdaptiveDecision(
                shouldShowMascot = false,
                shouldRunAnimations = false,
                forceSleep = false,
                soundAllowed = false,
                batterySaverEffective = true,
                hideReason = "Игровой режим"
            )
        }
        if (isInExcludedApp) {
            return AdaptiveDecision(
                shouldShowMascot = false,
                shouldRunAnimations = false,
                forceSleep = false,
                soundAllowed = false,
                batterySaverEffective = true,
                hideReason = "Приложение в списке исключений"
            )
        }
        if (settings.homeScreenOnly && !isOnHomeScreen) {
            return AdaptiveDecision(
                shouldShowMascot = false,
                shouldRunAnimations = false,
                forceSleep = false,
                soundAllowed = false,
                batterySaverEffective = true,
                hideReason = "Только на рабочем столе"
            )
        }

        val nightActive = settings.nightModeEnabled &&
            isHourInWindow(currentHour, settings.nightStartHour, settings.nightEndHour)
        val lowBattery = settings.autoBatterySaver &&
            batteryPercent in 0..settings.lowBatteryThreshold
        val batterySaverEffective = settings.batterySaver || lowBattery || nightActive
        val soundAllowed = !(settings.respectDnd && isDndActive) && !nightActive

        return AdaptiveDecision(
            shouldShowMascot = true,
            shouldRunAnimations = true,
            forceSleep = nightActive,
            soundAllowed = soundAllowed,
            batterySaverEffective = batterySaverEffective,
            hideReason = null
        )
    }

    fun isHourInWindow(hour: Int, startHour: Int, endHour: Int): Boolean {
        val h = hour.coerceIn(0, 23)
        val s = startHour.coerceIn(0, 23)
        val e = endHour.coerceIn(0, 23)
        if (s == e) return false
        return if (s < e) {
            h in s until e
        } else {
            h >= s || h < e
        }
    }

    fun shouldAutonomousWalk(settings: OverlaySettings, decision: AdaptiveDecision): Boolean {
        return settings.autonomousWalk &&
            settings.walkFrequency != WalkFrequency.OFF &&
            decision.shouldShowMascot &&
            !decision.forceSleep
    }
}
