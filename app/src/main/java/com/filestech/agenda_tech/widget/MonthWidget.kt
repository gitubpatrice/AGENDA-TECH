package com.filestech.agenda_tech.widget

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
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
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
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
private class Measures(val title: Int, val weekday: Int, val number: Int, val disc: Int, val dots: Int)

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
            contentAlignment = Alignment.Center,
        ) {
            CardText(data.title, measures.title, bold = true)
        }
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight()
                .background(ImageProvider(R.drawable.widget_month_days))
                .padding(horizontal = SIDE_PADDING_DP.dp, vertical = 4.dp),
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                val textSize = cardTextSize(context, measures.weekday)
                val labels = weekdayLabels(
                    days = data.weekdays,
                    locale = data.locale,
                    columnWidth = (size.width.value - 2 * SIDE_PADDING_DP) / data.weekdays.size,
                    widthOf = { widthInDp(it, textSize) },
                )
                data.weekdays.zip(labels).forEach { (day, label) ->
                    CardText(
                        text = label,
                        sizeDp = measures.weekday,
                        spoken = day.getDisplayName(JavaTextStyle.FULL, data.locale),
                        modifier = GlanceModifier.defaultWeight(),
                    )
                }
            }
            // At most six weeks of seven days: under the ten children a Glance container keeps.
            data.weeks.forEach { week ->
                Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                    week.forEach { date ->
                        if (date == null) {
                            Spacer(modifier = GlanceModifier.defaultWeight())
                        } else {
                            DayCell(
                                date = date,
                                isToday = date == data.today,
                                events = data.eventsByDay[date] ?: 0,
                                locale = data.locale,
                                measures = measures,
                                modifier = GlanceModifier.defaultWeight(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    isToday: Boolean,
    events: Int,
    locale: Locale,
    measures: Measures,
    modifier: GlanceModifier,
) {
    val context = LocalContext.current
    val day = dayLabel(date, locale)
    val spoken = if (events == 0) {
        day
    } else {
        day + ", " + context.resources.getQuantityString(R.plurals.month_day_events, events, events)
    }
    Column(
        modifier = modifier
            .fillMaxHeight()
            .semantics { contentDescription = spoken }
            .clickable(actionStartActivity(IncomingIntents.openDay(context, date))),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier.size(measures.disc.dp).let {
                if (isToday) it.background(ImageProvider(R.drawable.widget_month_today)) else it
            },
            contentAlignment = Alignment.Center,
        ) {
            // The card's blue on the white disc: 6.01:1, as the white is on the card.
            val color = if (isToday) context.getColor(R.color.widget_background) else Color.WHITE
            CardText(date.dayOfMonth.toString(), measures.number, color = color, bold = isToday)
        }
        val dots = DOTS[events.coerceAtMost(DOTS.lastIndex)]
        if (dots == null) {
            Spacer(modifier = GlanceModifier.height(measures.dots.dp))
        } else {
            // Its meaning is in the cell's description.
            Image(
                provider = ImageProvider(dots),
                contentDescription = null,
                modifier = GlanceModifier.height(measures.dots.dp),
            )
        }
    }
}

/**
 * A line of text whose size the launcher does not touch. Glance writes its sizes in sp, and the launcher scales
 * those by itself the moment the phone's text size changes, without a word to the app: at twice the size the
 * numbers lost their lower half, until the next redraw half an hour later (seen on Android 14).
 *
 * In dp then, and grown with the user's text at each redraw up to [MAX_FONT_SCALE]: seven columns do not grow,
 * and "28" cut in half is not easier to read.
 */
@Composable
private fun CardText(
    text: String,
    sizeDp: Int,
    color: Int = Color.WHITE,
    bold: Boolean = false,
    spoken: String? = null,
    modifier: GlanceModifier = GlanceModifier.fillMaxWidth(),
) {
    val context = LocalContext.current
    val views = RemoteViews(context.packageName, if (bold) R.layout.widget_month_text_bold else R.layout.widget_month_text).apply {
        setTextViewText(R.id.widget_month_text, text)
        setTextViewTextSize(R.id.widget_month_text, TypedValue.COMPLEX_UNIT_DIP, cardTextSize(context, sizeDp))
        setTextColor(R.id.widget_month_text, color)
        if (spoken != null) setContentDescription(R.id.widget_month_text, spoken)
    }
    AndroidRemoteViews(views, modifier)
}

private fun cardTextSize(context: Context, sizeDp: Int): Float =
    sizeDp * context.resources.configuration.fontScale.coerceIn(1f, MAX_FONT_SCALE)

/** Width of [text] written in the widget's font at [sizeDp]: a ratio, the same whatever the screen's density. */
private fun widthInDp(text: String, sizeDp: Float): Float = Paint().apply { textSize = sizeDp }.measureText(text)

private const val CORNER_RADIUS_DP = 13
private const val SIDE_PADDING_DP = 6

/** From here six weeks and seven columns have room for the larger drawing; the other one fits the smallest widget. */
private val LARGE = DpSize(240.dp, 310.dp)
private val COMPACT_MEASURES = Measures(title = 15, weekday = 11, number = 13, disc = 22, dots = 4)
private val LARGE_MEASURES = Measures(title = 18, weekday = 13, number = 17, disc = 30, dots = 5)
private const val MAX_FONT_SCALE = 1.2f

/** By number of events, up to three. Drawn, not written: a "•" stands at a height only its font knows. */
private val DOTS = listOf(null, R.drawable.widget_dots_1, R.drawable.widget_dots_2, R.drawable.widget_dots_3)
