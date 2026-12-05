package com.example.automations.domain.model

enum class AutomationStatus {
    ACTIVE,
    DISABLED,
    PERMISSION_REQUIRED,
    ERROR;

    val displayName: String
        get() = when (this) {
            ACTIVE -> "Active"
            DISABLED -> "Disabled"
            PERMISSION_REQUIRED -> "Needs Permission"
            ERROR -> "Error"
        }
}

data class Automation(
    val id: String,
    val name: String,
    val trigger: Trigger,
    val conditions: List<Condition> = emptyList(),
    val actions: List<Action>,
    val isEnabled: Boolean = true,
    val cooldownMinutes: Int = 10,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastTriggeredAt: Long? = null,
    val status: AutomationStatus = AutomationStatus.ACTIVE,
    val lastErrorMessage: String? = null
) {
    /**
     * Checks whether this automation was triggered recently and is still within
     * the configured cooldown window.
     */
    fun isInCooldown(currentTime: Long = System.currentTimeMillis()): Boolean {
        val last = lastTriggeredAt ?: return false
        val cooldownMillis = cooldownMinutes * 60 * 1000L
        return (currentTime - last) < cooldownMillis
    }

    /**
     * Remaining cooldown time in seconds, or 0 if cooldown expired.
     */
    fun remainingCooldownSeconds(currentTime: Long = System.currentTimeMillis()): Long {
        val last = lastTriggeredAt ?: return 0L
        val elapsed = currentTime - last
        val totalCooldown = cooldownMinutes * 60 * 1000L
        return if (elapsed < totalCooldown) (totalCooldown - elapsed) / 1000L else 0L
    }
}
