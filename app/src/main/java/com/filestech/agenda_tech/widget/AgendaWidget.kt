package com.filestech.agenda_tech.widget

import android.content.Context
import android.content.Intent
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.ULocale
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.filestech.agenda_tech.MainActivity
import com.filestech.agenda_tech.R
import com.filestech.agenda_tech.domain.birthday.BirthdayAge
import com.filestech.agenda_tech.domain.birthday.birthdayDisplayTitle
import com.filestech.agenda_tech.domain.recurrence.EventOccurrence
import com.filestech.agenda_tech.domain.recurrence.shownEndUtcMillis
import com.filestech.agenda_tech.domain.recurrence.shownStartUtcMillis
import com.filestech.agenda_tech.domain.repository.LockRepository
import com.filestech.agenda_tech.domain.repository.SettingsRepository
import com.filestech.agenda_tech.domain.usecase.ObserveOccurrencesInRangeUseCase
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import timber.log.Timber

/**
 * Home-screen widget: shows today's date and the next few events, and opens the app when tapped.
 * Data is fetched through a Hilt [WidgetEntryPoint] (widgets run outside the Activity graph).
 * Colours are a fixed brand card (see [WidgetPalette]) rather than theme-following: a widget is
 * drawn over the user's wallpaper, which the app neither controls nor can measure, so following the
 * light/dark theme would still leave it unreadable over a busy photo.
 */
class AgendaWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // The widget is a process that starts without the app, on the platform's schedule. Everything
        // [widgetData] touches can refuse: the Keystore is not always reachable straight after boot, and
        // the database open behind it is the same one `DatabaseFactory` has a whole failure taxonomy
        // for. Letting that escape means the Glance worker fails, the host keeps the PREVIOUS render —
        // and that render may carry the very titles the lock was just turned on to hide.
        //
        // So it fails **closed**, into a card with no rows: no agenda content can survive a failure to
        // read the agenda. Empty is also honest here, since the alternative is showing a day that may
        // no longer exist.
        //
        // And it is read INSIDE the composition, as a flow. Read once before `provideContent`, the data
        // was what an update redrew while the session lived (about 45 s after each render): an event
        // saved then, or the lock turned on then, reached the home screen only at the next 30-minute
        // refresh — titles the lock was meant to hide included (measured on the S9, 2026-10-22).
        //
        // Its "today" is read once per render, so the next render is booked for midnight: without it the
        // headings named yesterday's days for up to half an hour (see MidnightRefresh).
        MidnightRefresh.schedule(context)
        val data = widgetData(context)
        val firstFrame = data.first()
        provideContent {
            val current by data.collectAsState(initial = firstFrame)
            WidgetContent(current)
        }
    }

    /** The widget's content, read again whenever the agenda, the settings or the lock change; empty if it cannot be read. */
    private fun widgetData(context: Context): Flow<WidgetData> = flow {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val startMillis = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMillis = today.plusDays(UPCOMING_DAYS).atStartOfDay(zone).toInstant().toEpochMilli()
        emitAll(
            combine(
                entryPoint.observeOccurrences().invoke(startMillis, endMillis, zone),
                entryPoint.settingsRepository().settings,
                entryPoint.lockRepository().lockEnabled,
            ) { occurrences, settings, lockEnabled ->
                toWidgetData(context, today, zone, occurrences, hideTitles = settings.widgetHideTitles || lockEnabled)
            },
        )
    }.catch { error ->
        Timber.w(error, "AgendaWidget: cannot read the agenda — rendering an empty card")
        emit(blankData(context))
    }

    /** What the widget shows when the agenda cannot be read: the date, and nothing about the agenda. */
    private fun blankData(context: Context): WidgetData {
        val locale = Locale.getDefault()
        val today = LocalDate.now(ZoneId.systemDefault())
        return WidgetData(
            dayNumber = today.dayOfMonth.toString(),
            subtitle = today
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))
                .capitalized(locale),
            days = emptyList(),
            emptyLabel = context.getString(R.string.widget_no_events),
        )
    }

    /**
     * LOCK-3 — the widget lives on the home screen, outside the app-lock gate. When a PIN/biometric lock
     * is enabled, [hideTitles] is forced; the user's explicit "hide titles" preference also still applies.
     *
     * The claim "enabling the lock never leaves event titles readable on the home screen" needs the
     * widget redrawn at that moment. `SettingsViewModel.refreshWidget()` asks for it, through
     * `AgendaChangeNotifier.onAgendaChanged(rearmReminders = false)` — `SettingsViewModelWidgetRefreshTest`
     * fails if that call is dropped — and the lock is read as a flow in [widgetData], so a session still
     * open redraws too, instead of keeping the titles it read before.
     */
    private fun toWidgetData(
        context: Context,
        today: LocalDate,
        zone: ZoneId,
        occurrences: List<EventOccurrence>,
        hideTitles: Boolean,
    ): WidgetData {
        val locale = Locale.getDefault()
        val timeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
        val todayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val tomorrowStart = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val rows = occurrences
            .sortedBy { it.shownStartUtcMillis(zone) }
            .take(MAX_ROWS)
            .map { occurrence ->
                val shownStart = occurrence.shownStartUtcMillis(zone)
                val time = when (
                    val lineTime = lineTime(
                        allDay = occurrence.event.allDay,
                        shownStart = shownStart,
                        shownEnd = occurrence.shownEndUtcMillis(zone),
                        todayStart = todayStart,
                        tomorrowStart = tomorrowStart,
                    )
                ) {
                    LineTime.AllDay -> context.getString(R.string.month_all_day)
                    is LineTime.StartsAt -> Instant.ofEpochMilli(lineTime.utcMillis).atZone(zone).format(timeFormatter)
                    is LineTime.EndsAt -> "→ " + Instant.ofEpochMilli(lineTime.utcMillis).atZone(zone).format(timeFormatter)
                }
                // SEC-W1 — respect the "hide titles in widget" privacy setting. The age rides with
                // the title and is hidden with it: it is exactly the kind of thing the setting exists
                // to keep off a home screen other people can see.
                val title = birthdayDisplayTitle(
                    resources = context.resources,
                    title = occurrence.event.title,
                    age = BirthdayAge.of(occurrence.event, occurrence.startUtcMillis, zone),
                )
                WidgetRow(
                    date = Instant.ofEpochMilli(shownStart).atZone(zone).toLocalDate(),
                    time = time,
                    title = if (hideTitles) "" else title,
                )
            }

        val subtitle = today
            .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))
            .capitalized(locale)

        return WidgetData(
            dayNumber = today.dayOfMonth.toString(),
            subtitle = subtitle,
            days = dayHeadings(locale, today).let { heading ->
                groupByDay(rows, today).map { day -> WidgetSection(heading(day.date), day.rows) }
            },
            emptyLabel = context.getString(R.string.widget_no_events),
        )
    }

    /**
     * The heading of each day of the list. Today and tomorrow in words — "Aujourd'hui", "Demain", "Jutro"
     * — from the platform's own CLDR data, so the eight languages need no string of ours. Later days in
     * full, "Mercredi 24 décembre", in the language's own order: an abbreviated "mer. 24 déc." is what
     * TalkBack would read out as words.
     *
     * The headings stay under the lock and the "hide titles" setting: those hide what an event is, and
     * the widget already showed when — the time of each line.
     */
    private fun dayHeadings(locale: Locale, today: LocalDate): (LocalDate) -> String {
        val relative = RelativeDateTimeFormatter.getInstance(ULocale.forLocale(locale))
        val later = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale)
        return { date ->
            when (date) {
                today -> relative.format(RelativeDateTimeFormatter.Direction.THIS, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
                today.plusDays(1) -> relative.format(RelativeDateTimeFormatter.Direction.NEXT, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
                else -> date.format(later)
            }.capitalized(locale)
        }
    }

    private companion object {
        const val UPCOMING_DAYS = 7L

        /**
         * At most 8: a Glance container keeps ten children, and a day of the list holds its separator,
         * its heading and its lines. Beyond, the last lines of a busy day would vanish without a word.
         */
        const val MAX_ROWS = 6
    }
}

private data class WidgetData(
    val dayNumber: String,
    val subtitle: String,
    val days: List<WidgetSection>,
    val emptyLabel: String,
)

/** A day of the list as the widget draws it: its heading, then its lines. */
private data class WidgetSection(val heading: String, val rows: List<WidgetRow>)

private fun String.capitalized(locale: Locale): String =
    replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }

// Fixed brand look (indigo card, light text) so the widget reads well on any launcher wallpaper.
/**
 * Le fond de la carte, en ressource plutot qu'en couleur inline.
 *
 * Un `shape` porte les angles arrondis de 10dp : `GlanceModifier.cornerRadius` n'est applique qu'a
 * partir d'Android 12 et reste **sans effet** en dessous, alors que le minSdk est 26 et que
 * l'appareil de recette tourne en Android 10. Le drawable, lui, arrondit partout. `cornerRadius` est
 * pose en plus pour qu'Android 12+ rogne aussi le CONTENU et non le seul fond.
 *
 * La couleur vit dans `colors.xml` : elle etait ecrite en dur ici ET dans `AgendaIconWidget`, et le
 * drawable en aurait fait une troisieme copie.
 */
private const val WIDGET_CORNER_RADIUS_DP = 13

/**
 * Les deux couleurs du damier du logo, reparties comme lui : **la date sur le bleu, les evenements
 * sur le rouge**.
 *
 * ## Pourquoi la zone rouge prend toute la hauteur restante
 *
 * `defaultWeight()` et non une hauteur fixe : sans lui, un jour a un seul rendez-vous laisserait le
 * bas de la carte transparent, et l'angle arrondi du bas se dessinerait au milieu du widget, sur le
 * fond d'ecran. La zone doit descendre jusqu'en bas quel que soit le nombre de lignes.
 *
 * ## Pourquoi tous les textes sont blancs
 *
 * Mesure, pas gout : le blanc rend 6,01:1 sur le bleu `#0B60C5` et 5,24:1 sur le rouge `#CA331F`,
 * donc au-dessus du seuil de 4,5:1 des deux cotes, y compris pour les libelles de 12 sp. Le bleu
 * clair `#A9C7FF` qui servait d'accent sur l'ancien fond indigo n'y arrivait pas : 3,52:1 sur le
 * bleu, 3,07:1 sur le rouge — lisible en 30 sp gras, **sous le seuil** pour l'heure d'un rendez-vous.
 * La hierarchie passe donc par la taille et la graisse, pas par la teinte.
 */
@Composable
private fun WidgetContent(data: WidgetData) {
    val context = LocalContext.current
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            // Rogne le CONTENU sur Android 12+. En dessous il est sans effet, et ce sont les formes
            // des deux zones qui portent les angles — d'ou leurs coins arrondis separes.
            .cornerRadius(WIDGET_CORNER_RADIUS_DP.dp)
            .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(ImageProvider(R.drawable.widget_zone_blue))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                text = data.dayNumber,
                style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = WidgetPalette.OnCard),
            )
            Text(
                text = data.subtitle,
                style = TextStyle(fontSize = 13.sp, color = WidgetPalette.OnCard),
            )
        }
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight()
                .background(ImageProvider(R.drawable.widget_zone_red))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (data.days.isEmpty()) {
                Text(
                    text = data.emptyLabel,
                    style = TextStyle(fontSize = 13.sp, color = WidgetPalette.OnCard),
                )
            } else {
                // One Column per day, not the day's lines laid flat: a Glance container keeps its first
                // ten children and drops the rest ("Truncated Column container from 13 to 10 elements",
                // seen on the S9 with four days — the fourth was missing). A day holds at most a line,
                // a heading and [MAX_ROWS] events, and there are at most [MAX_ROWS] days.
                data.days.forEachIndexed { index, day ->
                    Column(modifier = GlanceModifier.fillMaxWidth()) {
                        if (index > 0) DaySeparator()
                        Text(
                            text = day.heading,
                            maxLines = 1,
                            style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = WidgetPalette.OnCard),
                            modifier = GlanceModifier.padding(bottom = 1.dp),
                        )
                        day.rows.forEach { row ->
                            Row(modifier = GlanceModifier.padding(vertical = 2.dp)) {
                                Text(
                                    text = row.time,
                                    style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = WidgetPalette.OnCard),
                                    modifier = GlanceModifier.width(58.dp),
                                )
                                Text(
                                    text = row.title,
                                    maxLines = 1,
                                    style = TextStyle(fontSize = 13.sp, color = WidgetPalette.OnCard),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The line between two days of the list. Light, as in the app's lists, and drawn rather than
 * written: it carries no meaning a reader could miss, the heading below it does.
 */
@Composable
private fun DaySeparator() {
    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(top = 5.dp, bottom = 4.dp),
    ) {
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(1.dp)
                .background(WidgetPalette.Separator),
        ) {}
    }
}

/** Hilt access point for the widget, which lives outside the Activity/ViewModel graph. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun observeOccurrences(): ObserveOccurrencesInRangeUseCase
    fun settingsRepository(): SettingsRepository
    fun lockRepository(): LockRepository
}
