package com.filestech.agenda_tech.domain.backup

import timber.log.Timber

/**
 * How often the automatic backup runs.
 *
 * Declared in the order the screen offers them. Weekly is the default: it is what every version before
 * the choice did, so an update changes nothing until the user asks for more.
 */
enum class AutoBackupFrequency(val rawValue: Int, val days: Long) {
    DAILY(1, days = 1),
    WEEKLY(0, days = 7),
    ;

    companion object {
        fun fromRaw(rawValue: Int): AutoBackupFrequency = entries.firstOrNull { it.rawValue == rawValue }
            ?: WEEKLY.also { Timber.w("Unknown AutoBackupFrequency %d — defaulting to WEEKLY", rawValue) }
    }
}
