package com.filestech.agenda_tech.ui.screens.month

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.time.YearMonth
import java.util.Locale

class MonthLabelTest {

    private val december = YearMonth.of(2026, 12)

    @Test
    fun `the title names the month, it does not decline it`() {
        // "Grudnia 2026" reads "of December 2026": the form Polish uses after the number of the day.
        assertThat(monthLabel(december, Locale.forLanguageTag("pl"))).isEqualTo("Grudzień 2026")
    }

    @Test
    fun `the languages with a single form keep it`() {
        val titles = listOf("en", "fr", "de", "it", "es", "pt-BR", "nl")
            .associateWith { monthLabel(december, Locale.forLanguageTag(it)) }

        assertThat(titles).containsExactly(
            "en", "December 2026",
            "fr", "Décembre 2026",
            "de", "Dezember 2026",
            "it", "Dicembre 2026",
            "es", "Diciembre 2026",
            "pt-BR", "Dezembro 2026",
            "nl", "December 2026",
        )
    }
}
