package com.filestech.agenda_tech.ui.util

import android.content.res.Resources
import com.filestech.agenda_tech.R
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

/** The paragraphs both imports add for what they did not take as it was. */
class ImportNoticeTest {

    private val resources: Resources = mockk {
        // The quantity stands for the formatted number: the real plural formats that same count.
        every { getQuantityString(R.plurals.import_first_date_only, any(), *anyVararg()) } answers {
            "${secondArg<Int>()} repeating events: first date only."
        }
        every { getQuantityString(R.plurals.import_cancelled, any(), *anyVararg()) } answers {
            "${secondArg<Int>()} cancelled events left out."
        }
    }

    @Test
    fun `an import that took no rule apart says what it said before, and nothing more`() {
        assertThat(resources.withImportNotes("12 events imported", 0, 0)).isEqualTo("12 events imported")
        verify(exactly = 0) { resources.getQuantityString(any(), any(), *anyVararg()) }
    }

    @Test
    fun `the count is said in a paragraph of its own, after the outcome it qualifies`() {
        assertThat(resources.withImportNotes("12 events imported", firstDateOnly = 2, cancelled = 0))
            .isEqualTo("12 events imported\n\n2 repeating events: first date only.")
        assertThat(resources.withImportNotes("12 events imported", firstDateOnly = 0, cancelled = 3))
            .isEqualTo("12 events imported\n\n3 cancelled events left out.")
        assertThat(resources.withImportNotes("12 events imported", firstDateOnly = 2, cancelled = 3))
            .isEqualTo("12 events imported\n\n2 repeating events: first date only.\n\n3 cancelled events left out.")
    }
}
