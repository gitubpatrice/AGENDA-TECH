package com.filestech.agenda_tech.widget

import android.content.Context
import android.content.res.Configuration
import android.os.Parcel
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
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

    private fun remoteViews(context: Context, language: String, size: DpSize): RemoteViews = runBlocking {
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

    private fun textsOf(view: View): List<TextView> = when {
        view.visibility != View.VISIBLE -> emptyList()
        view is TextView -> listOf(view)
        view is ViewGroup -> (0 until view.childCount).flatMap { textsOf(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun assertWhole(text: TextView, where: String) {
        val said = "\"${text.text}\" in $where"
        val layout = text.layout
        assertWithMessage("$said: on one line, to its end").that(layout.getLineEnd(0)).isEqualTo(text.text.length)
        assertWithMessage("$said: width").that(layout.getLineWidth(0)).isAtMost(text.width + 1f)
        assertWithMessage("$said: height").that(layout.getLineBottom(0)).isAtMost(text.height + 1)
        var child: View = text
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
                    val texts = textsOf(draw(context, remoteViews(context, language, size), size))
                    val where = "$language, $size, text x$scale"

                    // The title, seven weekdays, and every day of the month.
                    assertWithMessage(where).that(texts).hasSize(1 + 7 + 31)
                    assertWithMessage(where).that(texts.takeLast(31).map { it.text.toString() })
                        .isEqualTo((1..31).map(Int::toString))
                    texts.forEach { assertWhole(it, where) }
                }
            }
        }
    }

    /** Every binder call of the process shares one megabyte; a widget over it is a grey rectangle. */
    @Test
    fun theDrawingIsFarFromTheSizeAWidgetMayWeigh() {
        val parcel = Parcel.obtain()
        try {
            remoteViews(app, "en", SIZES.first()).writeToParcel(parcel, 0)
            // On Android 8 to 11 two of them travel together, upright and on its side.
            assertThat(parcel.dataSize() * 2).isLessThan(300_000)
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
