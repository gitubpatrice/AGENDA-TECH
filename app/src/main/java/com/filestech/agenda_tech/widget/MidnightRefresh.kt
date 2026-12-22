package com.filestech.agenda_tech.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.filestech.agenda_tech.core.di.ApplicationScope
import com.filestech.agenda_tech.system.AgendaChangeNotifier
import com.filestech.agenda_tech.system.alarm.finishAsync
import dagger.hilt.android.AndroidEntryPoint
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CoroutineScope
import timber.log.Timber

/**
 * Redraws both widgets when the phone's day changes.
 *
 * A widget is redrawn when the agenda changes and every 30 minutes (`updatePeriodMillis`, the floor
 * Android allows). The day was left to the second: up to half an hour after midnight, the date widget
 * and the big one still showed yesterday — and since the 1.6.0 the big one says "Today" and "Tomorrow",
 * which then named the wrong days (pre-release audit of the 1.6.0).
 *
 * Every render of either widget sets ONE alarm at the next midnight, replacing the one before (same
 * request code), within the quarter of an hour after it. It is not exact and does not wake the phone: a
 * phone asleep at midnight redraws when it wakes, which is when someone can look. No permission is
 * needed for it. With no widget on the home
 * screen nothing renders, so the alarm is set no more — the last one fires once, for nothing.
 */
internal object MidnightRefresh {

    /** Called at each render. A failure here costs the redraw at midnight, never the render itself. */
    fun schedule(context: Context) {
        try {
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            val pending = PendingIntent.getBroadcast(
                context,
                REQUEST_CODE,
                Intent(context, DayChangeReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            // A window, not `set`: an inexact alarm may be put off by three quarters of its delay — set at
            // noon, the S9 gave it until 20:09 the next day (dumpsys alarm, maxWhenElapsed).
            alarmManager.setWindow(
                AlarmManager.RTC,
                nextMidnightUtcMillis(System.currentTimeMillis(), ZoneId.systemDefault()),
                WINDOW_MILLIS,
                pending,
            )
        } catch (e: RuntimeException) {
            // AlarmManager refuses past a per-app ceiling (Android 12+); the 30-minute refresh remains.
            Timber.w(e, "MidnightRefresh: cannot set the redraw at midnight")
        }
    }

    private const val REQUEST_CODE = 0x4D49_4E55 // "MINU"

    /** 15 minutes: Android 12+ stretches any shorter window to 10 for an app without exact alarms. */
    private const val WINDOW_MILLIS = 15L * 60 * 1000
}

/**
 * The first instant of the day after [nowUtcMillis]'s, on [zone]'s calendar. Where that day starts with
 * a daylight-saving jump — midnight skipped, as in Chile in September — it is the first instant that
 * exists, which `atStartOfDay` gives.
 */
internal fun nextMidnightUtcMillis(nowUtcMillis: Long, zone: ZoneId): Long =
    Instant.ofEpochMilli(nowUtcMillis).atZone(zone).toLocalDate()
        .plusDays(1)
        .atStartOfDay(zone)
        .toInstant()
        .toEpochMilli()

/**
 * Receives the alarm of [MidnightRefresh]. Not exported: only that explicit `PendingIntent` reaches it.
 * The notifier arrives through a [Provider], resolved inside the coroutine, for the reason told in
 * `BootReceiver`.
 */
@AndroidEntryPoint
class DayChangeReceiver : BroadcastReceiver() {

    @Inject lateinit var agendaChanged: Provider<AgendaChangeNotifier>

    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        finishAsync(scope, reason = "day changed") { agendaChanged.get().onDayChanged() }
    }
}
