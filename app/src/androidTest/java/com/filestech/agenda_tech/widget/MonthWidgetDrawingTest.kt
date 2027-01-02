package com.filestech.agenda_tech.widget

import android.content.Context
import android.content.res.Configuration
import android.os.Parcel
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale

/**
 * The month widget, drawn by the real Android views in every language, at the sizes a launcher gives it. A
 * widget has no scroll and its launcher reports nothing: what does not fit is cut, and only looking at it told.
 */
@RunWith(AndroidJUnit4::class)
class MonthWidgetDrawingTest {

    private val app: Context = ApplicationProvider.getApplicationContext()

    /** August 2026 from a Monday: six weeks, the most there can be. */
    private val today = LocalDate.of(2026, 8, 31)
    private val events = mapOf(today to 1, today.minusDays(1) to 2, today.minusDays(2) to 9)

    private class Drawn(private val data: MonthWidgetData) : GlanceAppWidget() {
        override val sizeMode = SizeMode.Exact
        override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent { MonthContent(data) }
    }

    private fun contextOf(language: String, fontScale: Float): Context = app.createConfigurationContext(
        Configuration(app.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(language))
            this.fontScale = fontScale
        },
    )

    private fun remoteViews(
        context: Context,
        language: String,
        size: DpSize,
        today: LocalDate = this.today,
        events: Map<LocalDate, Int> = this.events,
    ): RemoteViews = runBlocking {
        Drawn(monthWidgetData(today, DayOfWeek.MONDAY, events, Locale.forLanguageTag(language))).compose(context, size = size)
    }

    private fun draw(context: Context, views: RemoteViews, size: DpSize): View {
        lateinit var drawn: View
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val density = context.resources.displayMetrics.density
            val host = FrameLayout(context)
            host.addView(views.apply(context, host))
            val width = View.MeasureSpec.makeMeasureSpec((size.width.value * density).toInt(), View.MeasureSpec.EXACTLY)
            val height = View.MeasureSpec.makeMeasureSpec((size.height.value * density).toInt(), View.MeasureSpec.EXACTLY)
            host.measure(width, height)
            host.layout(0, 0, host.measuredWidth, host.measuredHeight)
            drawn = host
        }
        return drawn
    }

    private fun shownIn(view: View): List<View> = when {
        view.visibility != View.VISIBLE -> emptyList()
        view is ViewGroup -> listOf(view) + (0 until view.childCount).flatMap { shownIn(view.getChildAt(it)) }
        else -> listOf(view)
    }

    /** Glance has images of its own, for the backgrounds. */
    private fun dotsIn(shown: List<View>): List<ImageView> = shown.filterIsInstance<ImageView>()
        .filter { it.drawable != null && app.resources.getResourceEntryName(it.id).startsWith("widget_month_dots") }

    private fun assertWhole(text: TextView, where: String) {
        val said = "\"${text.text}\" in $where"
        val layout = text.layout
        assertWithMessage("$said: on one line, to its end").that(layout.getLineEnd(0)).isEqualTo(text.text.length)
        assertWithMessage("$said: width").that(layout.getLineWidth(0)).isAtMost(text.width + 1f)
        assertWithMessage("$said: height").that(layout.getLineBottom(0)).isAtMost(text.height + 1)
        assertInside(text, said)
    }

    private fun assertInside(view: View, said: String) {
        var child = view
        while (child.parent is View) {
            val parent = child.parent as View
            assertWithMessage("$said: bottom").that(child.bottom).isAtMost(parent.height + 1)
            assertWithMessage("$said: top").that(child.top).isAtLeast(-1)
            child = parent
        }
    }

    @Test
    fun nothingIsCutInAnyLanguageAtAnySize() {
        LANGUAGES.forEach { language ->
            SIZES.forEach { size ->
                listOf(1f, 2f).forEach { scale ->
                    val context = contextOf(language, scale)
                    val shown = shownIn(draw(context, remoteViews(context, language, size), size))
                    val texts = shown.filterIsInstance<TextView>()
                    val where = "$language, $size, text x$scale"

                    // The title, seven weekdays, and every day of the month.
                    assertWithMessage(where).that(texts).hasSize(1 + 7 + 31)
                    assertWithMessage(where).that(texts.takeLast(31).map { it.text.toString() })
                        .isEqualTo((1..31).map(Int::toString))
                    texts.forEach { assertWhole(it, where) }

                    val dots = dotsIn(shown)
                    assertWithMessage("dots, $where").that(dots).hasSize(events.size)
                    dots.forEach { assertInside(it, "dots, $where") }
                }
            }
        }
    }

    @Test
    fun everyDayIsTappedAndSaysWhatItHolds() {
        val context = contextOf("en", 1f)
        val days = shownIn(draw(context, remoteViews(context, "en", SIZES.first()), SIZES.first()))
            .filter { it.hasOnClickListeners() && it.contentDescription != null }
            .map { it.contentDescription.toString() }

        assertThat(days).hasSize(31)
        assertThat(days.first()).isEqualTo("Saturday, August 1, 2026")
        assertThat(days.takeLast(3).map { it.substringAfterLast(", ") }).isEqualTo(listOf("9 events", "2 events", "1 event"))
    }

    /** From Android 12 the launcher writes the new drawing over the one it holds: two months of five weeks. */
    @Test
    fun aDrawingLeavesNothingOfTheOneBefore() {
        val context = contextOf("en", 1f)
        val size = SIZES.first()
        val first = LocalDate.of(2026, 9, 3)
        val before = remoteViews(context, "en", size, first, mapOf(first to 1, first.plusDays(1) to 2))
        val next = LocalDate.of(2026, 10, 1).let { remoteViews(context, "en", size, it, mapOf(it.plusDays(9) to 3)) }

        fun looks(host: View): List<String> {
            val shown = shownIn(host)
            return shown.filterIsInstance<TextView>().map { "${it.text} ${it.currentTextColor}" } +
                dotsIn(shown).map { "dots of " + (it.parent as View).contentDescription }
        }
        val host = draw(context, before, size) as ViewGroup
        InstrumentationRegistry.getInstrumentation().runOnMainSync { next.reapply(context, host.getChildAt(0)) }

        assertThat(looks(host)).isEqualTo(looks(draw(context, next, size)))
    }

    /** Every binder call of the process shares one megabyte; a widget over it is a grey rectangle. */
    @Test
    fun theDrawingIsFarFromTheSizeAWidgetMayWeigh() {
        val parcel = Parcel.obtain()
        try {
            remoteViews(app, "en", SIZES.first()).writeToParcel(parcel, 0)
            // On Android 8 to 11 two of them travel together, upright and on its side.
            assertThat(parcel.dataSize() * 2).isLessThan(100_000)
        } finally {
            parcel.recycle()
        }
    }

    private companion object {
        val LANGUAGES = listOf("en", "fr", "de", "it", "es", "pt-BR", "nl", "pl")

        /** The smallest it can be made; its size before Android 12; three and four columns; a tablet's. */
        val SIZES = listOf(
            DpSize(180.dp, 220.dp),
            DpSize(250.dp, 230.dp),
            DpSize(240.dp, 310.dp),
            DpSize(272.dp, 463.dp),
            DpSize(322.dp, 463.dp),
            DpSize(600.dp, 400.dp),
        )
    }
}
