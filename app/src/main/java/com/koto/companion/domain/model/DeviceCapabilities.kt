package com.koto.companion.domain.model

/**
 * Real device capability / permission state displayed honestly in Onboarding and Device Capabilities.
 * Zero fake toggles — every entry maps to a real Android runtime permission, SAF grant, or OS role.
 */
enum class CapabilityStatus(val label: String) {
    GRANTED("Разрешено"),
    DENIED("Не разрешено"),
    SETUP_REQUIRED("Требуется настройка"),
    UNSUPPORTED("Не поддерживается прошивкой")
}

enum class DeviceCapabilityId {
    SAF_FILES,
    DOCUMENT_EDIT,
    DELETE_WITH_CONFIRM,
    OVERLAY,
    MICROPHONE,
    NOTIFICATIONS,
    PHOTOS,
    CAMERA,
    DEFAULT_ASSISTANT
}

data class DeviceCapabilityEntry(
    val id: DeviceCapabilityId,
    val title: String,
    val reason: String,
    val status: CapabilityStatus,
    val optional: Boolean = true,
    val actionLabel: String = "Настроить"
)

object OnboardingLogic {
    fun shouldShowOnboarding(storedVersion: Int, currentVersion: Int): Boolean =
        storedVersion < currentVersion

    fun countGranted(entries: List<DeviceCapabilityEntry>): Int =
        entries.count { it.status == CapabilityStatus.GRANTED }
}
