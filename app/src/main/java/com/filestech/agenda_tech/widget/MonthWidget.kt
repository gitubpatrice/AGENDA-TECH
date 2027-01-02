package com.filestech.agenda_tech.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.SpannableString
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import com.filestech.agenda_tech.MainActivity
import com.filestech.agenda_tech.R
import com.filestech.agenda_tech.core.locale.systemLocale
import com.filestech.agenda_tech.domain.recurrence.shownEndUtcMillis
import com.filestech.agenda_tech.domain.recurrence.shownStartUtcMillis
import com.filestech.agenda_tech.domain.settings.toDayOfWeek
import com.filestech.agenda_tech.system.incoming.IncomingIntents
import com.filestech.agenda_tech.ui.screens.month.MonthGrid
import com.filestech.agenda_tech.ui.screens.month.dayLabel
import com.filestech.agenda_tech.ui.screens.month.monthLabel
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import timber.log.Timber
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale
import java.time.format.TextStyle as JavaTextStyle

/**
 * The month on the home screen: its days, today marked, and up to three dots under a day that holds events.
 * A tap on a day opens that day in the app; elsewhere, the app.
 *
 * It never shows a title, so it has nothing for the app lock or "hide titles" to hide: that a day is taken is
 * less than the agenda's own widget says under the lock, which is at what time.
 *
 * Read as a flow inside the composition, closed on failure, redrawn at midnight: for the reasons told in
 * [AgendaWidget], whose two colours it also takes — swapped, so that the two are not mistaken for each other.
 */
class MonthWidget : GlanceAppWidget() {

    /** The real size: whether "Wed" fits above its column depends on it, to the dp. */
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        MidnightRefresh.schedule(context)
        val data = monthData(context)
        val firstFrame = data.first()
        provideContent {
            val current by data.collectAsState(initial = firstFrame)
            MonthContent(current)
        }
    }

    private fun monthData(context: Context): Flow<MonthWidgetData> = flow {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val month = YearMonth.from(today)
        emitAll(
            combine(
                entryPoint.observeOccurrences().invoke(
                    month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(),
                    month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(),
                    zone,
                ),
                entryPoint.settingsRepository().settings,
            ) { occurrences, settings ->
                val spans = occurrences.map { it.shownStartUtcMillis(zone) to it.shownEndUtcMillis(zone) }
                monthWidgetData(today, settings.weekStart.toDayOfWeek(systemLocale(context)), monthWidgetCounts(month, zone, spans))
            },
        )
    }.catch { error ->
        // The days of the month are still true; what the agenda holds is not known, so nothing is said of it.
        Timber.w(error, "MonthWidget: cannot read the agenda — rendering the month alone")
        val today = LocalDate.now(ZoneId.systemDefault())
        emit(monthWidgetData(today, WeekFields.of(systemLocale(context)).firstDayOfWeek, emptyMap()))
    }
}

internal fun monthWidgetData(
    today: LocalDate,
    firstDayOfWeek: DayOfWeek,
    eventsByDay: Map<LocalDate, Int>,
    locale: Locale = Locale.getDefault(),
): MonthWidgetData {
    val month = YearMonth.from(today)
    return MonthWidgetData(
        title = monthLabel(month, locale),
        weekdays = MonthGrid.weekdayHeaders(firstDayOfWeek),
        weeks = monthWidgetWeeks(month, firstDayOfWeek),
        today = today,
        eventsByDay = eventsByDay,
        locale = locale,
    )
}

internal data class MonthWidgetData(
    val title: String,
    val weekdays: List<DayOfWeek>,
    val weeks: List<List<LocalDate?>>,
    val today: LocalDate,
    val eventsByDay: Map<LocalDate, Int>,
    val locale: Locale,
)

/** What grows with the widget, in dp. */
private class Measures(
    val title: Int,
    val weekday: Int,
    val number: Int,
    @param:DrawableRes val day: Int,
    @param:DrawableRes val today: Int,
)

@Composable
internal fun MonthContent(data: MonthWidgetData) {
    val context = LocalContext.current
    val size = LocalSize.current
    val measures = if (size.height >= LARGE.height && size.width >= LARGE.width) LARGE_MEASURES else COMPACT_MEASURES
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(CORNER_RADIUS_DP.dp)
            .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
    ) {
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(ImageProvider(R.drawable.widget_month_title))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            val title = RemoteViews(context.packageName, R.layout.widget_month_name)
            title.setCardText(context, R.id.widget_month_name, data.title, measures.title)
            AndroidRemoteViews(title, GlanceModifier.fillMaxWidth())
        }
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight()
                .background(ImageProvider(R.drawable.widget_month_days))
                .padding(horizontal = SIDE_PADDING_DP.dp, vertical = 4.dp),
        ) {
            val textSize = cardTextSize(context, measures.weekday)
            val labels = weekdayLabels(
                days = data.weekdays,
                locale = data.locale,
                columnWidth = (size.width.value - 2 * SIDE_PADDING_DP) / data.weekdays.size,
                widthOf = { widthInDp(it, textSize) },
            )
            // In a box of its own, as the title: straight in the column, the line took the height of the weeks.
            Box(modifier = GlanceModifier.fillMaxWidth()) {
                val line = RemoteViews(context.packageName, R.layout.widget_month_weekdays)
                data.weekdays.forEachIndexed { column, day ->
                    line.setCardText(context, COLUMNS[column], labels[column], measures.weekday)
                    line.setContentDescription(COLUMNS[column], day.getDisplayName(JavaTextStyle.FULL, data.locale))
                }
                AndroidRemoteViews(line, GlanceModifier.fillMaxWidth())
            }
            // At most six weeks of seven days: under the ten children a Glance container keeps.
            data.weeks.forEach { week ->
                Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                    AndroidRemoteViews(weekViews(context, week, data, measures), GlanceModifier.fillMaxSize())
                }
            }
        }
    }
}

/**
 * A week in one drawing of our own. Made of Glance's rows and boxes, each day brought its own drawings, and the
 * month weighed 225 KB on Android 10, which repeats the app's whole description in each of them: 35 KB now. A
 * widget travels twice, upright and on its side, in the megabyte every exchange of the process shares.
 *
 * Everything is set for every day, what it does not have included: from Android 12 the launcher may write a week
 * over the one it shows, which would keep the disc of yesterday and the dots of an event deleted since.
 */
private fun weekViews(context: Context, week: List<LocalDate?>, data: MonthWidgetData, measures: Measures): RemoteViews =
    RemoteViews(context.packageName, R.layout.widget_month_week).apply {
        week.zip(DAYS).forEach { (date, ids) ->
            setViewVisibility(ids.day, if (date == null) View.INVISIBLE else View.VISIBLE)
            if (date != null) setDay(context, ids, date, data, measures)
        }
    }

private fun RemoteViews.setDay(context: Context, ids: DayIds, date: LocalDate, data: MonthWidgetData, measures: Measures) {
    val isToday = date == data.today
    val number = SpannableString(date.dayOfMonth.toString())
    if (isToday) number.setSpan(StyleSpan(Typeface.BOLD), 0, number.length, 0)
    setCardText(context, ids.number, number, measures.number)
    // The card's blue on the white disc: 6.01:1, as the white is on the card.
    setTextColor(ids.number, if (isToday) context.getColor(R.color.widget_background) else Color.WHITE)
    setInt(ids.number, "setBackgroundResource", if (isToday) measures.today else measures.day)

    val events = data.eventsByDay[date] ?: 0
    setImageViewResource(ids.dots, DOTS[events.coerceAtMost(DOTS.lastIndex)])
    val day = dayLabel(date, data.locale)
    val spoken = if (events == 0) {
        day
    } else {
        day + ", " + context.resources.getQuantityString(R.plurals.month_day_events, events, events)
    }
    setContentDescription(ids.day, spoken)
    setOnClickPendingIntent(ids.day, openDay(context, date))
}

/** Told apart by the day in its request code: two intents that differ by an extra alone are one to Android. */
private fun openDay(context: Context, date: LocalDate): PendingIntent = PendingIntent.getActivity(
    context,
    date.toEpochDay().toInt(),
    IncomingIntents.openDay(context, date).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

/**
 * A text whose size the launcher does not touch. Glance writes its sizes in sp, and the launcher scales those by
 * itself the moment the phone's text size changes, without a word to the app: at twice the size the numbers lost
 * their lower half, until the next redraw half an hour later (seen on Android 14).
 *
 * In dp then, and grown with the user's text at each redraw up to [MAX_FONT_SCALE]: seven columns do not grow,
 * and "28" cut in half is not easier to read.
 */
private fun RemoteViews.setCardText(context: Context, @IdRes id: Int, text: CharSequence, sizeDp: Int) {
    setTextViewText(id, text)
    setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, cardTextSize(context, sizeDp))
}

private fun cardTextSize(context: Context, sizeDp: Int): Float =
    sizeDp * context.resources.configuration.fontScale.coerceIn(1f, MAX_FONT_SCALE)

/** Width of [text] written in the widget's font at [sizeDp]: a ratio, the same whatever the screen's density. */
private fun widthInDp(text: String, sizeDp: Float): Float = Paint().apply { textSize = sizeDp }.measureText(text)

private val COLUMNS = listOf(
    R.id.widget_month_column_1,
    R.id.widget_month_column_2,
    R.id.widget_month_column_3,
    R.id.widget_month_column_4,
    R.id.widget_month_column_5,
    R.id.widget_month_column_6,
    R.id.widget_month_column_7,
)

private class DayIds(@param:IdRes val day: Int, @param:IdRes val number: Int, @param:IdRes val dots: Int)

private val DAYS = listOf(
    DayIds(R.id.widget_month_day_1, R.id.widget_month_number_1, R.id.widget_month_dots_1),
    DayIds(R.id.widget_month_day_2, R.id.widget_month_number_2, R.id.widget_month_dots_2),
    DayIds(R.id.widget_month_day_3, R.id.widget_month_number_3, R.id.widget_month_dots_3),
    DayIds(R.id.widget_month_day_4, R.id.widget_month_number_4, R.id.widget_month_dots_4),
    DayIds(R.id.widget_month_day_5, R.id.widget_month_number_5, R.id.widget_month_dots_5),
    DayIds(R.id.widget_month_day_6, R.id.widget_month_number_6, R.id.widget_month_dots_6),
    DayIds(R.id.widget_month_day_7, R.id.widget_month_number_7, R.id.widget_month_dots_7),
)

private const val CORNER_RADIUS_DP = 13
private const val SIDE_PADDING_DP = 6

/** From here six weeks and seven columns have room for the larger drawing; the other one fits the smallest widget. */
private val LARGE = DpSize(240.dp, 310.dp)
private val COMPACT_MEASURES =
    Measures(title = 15, weekday = 11, number = 13, R.drawable.widget_month_day_compact, R.drawable.widget_month_today_compact)
private val LARGE_MEASURES =
    Measures(title = 18, weekday = 13, number = 17, R.drawable.widget_month_day_large, R.drawable.widget_month_today_large)
private const val MAX_FONT_SCALE = 1.2f

/** For no event, one, two, three and more. Drawn, not written: a "•" stands at a height only its font knows. */
private val DOTS = listOf(0, R.drawable.widget_dots_1, R.drawable.widget_dots_2, R.drawable.widget_dots_3)
