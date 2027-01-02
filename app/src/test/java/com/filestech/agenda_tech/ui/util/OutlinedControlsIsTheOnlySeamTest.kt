package com.filestech.agenda_tech.ui.util

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.io.File

/**
 * **`ValueButton` and `ChoiceChip` are the only way** a screen draws an outlined button or a choice chip.
 *
 * Material outlines both with the grey of the separators, hardly visible in the dark theme. One written
 * straight from Material would compile and look right in the light theme, so, like
 * `SwitchLineIsTheOnlySeamTest`, this checks the shape of the source.
 */
class OutlinedControlsIsTheOnlySeamTest {

    @Test
    fun `no screen draws Material's own outlined button or chip`() {
        val offenders = uiSources()
            .filter { it.name != SEAM }
            .flatMap { source ->
                source.readLines().mapIndexedNotNull { index, line ->
                    "${source.name}:${index + 1}".takeIf { MATERIAL_CALL.containsMatchIn(line) }
                }
            }

        assertThat(offenders).isEmpty()
    }

    /** Negative control: the pattern must catch the forms the screens had before the seam. */
    @Test
    fun `the pattern recognises the calls it replaced`() {
        listOf(
            "OutlinedButton(onClick = onDateClick) { Text(dateText) }",
            "                FilterChip(",
            "androidx.compose.material3.FilterChip(",
        ).forEach { assertThat(MATERIAL_CALL.containsMatchIn(it)).isTrue() }

        listOf(
            "ValueButton(text = dateText, onClick = onDateClick)",
            "ChoiceChip(",
            "import androidx.compose.material3.FilterChip",
        ).forEach { assertThat(MATERIAL_CALL.containsMatchIn(it)).isFalse() }
    }

    /** Negative control: a scan that read nothing would also find no offender. */
    @Test
    fun `the scan actually reads the screens`() {
        val sources = uiSources()
        assertThat(sources.map { it.name }).containsAtLeast(SEAM, "EventEditorScreen.kt", "BackupScreen.kt")
        assertThat(sources.single { it.name == SEAM }.readLines().count { MATERIAL_CALL.containsMatchIn(it) })
            .isEqualTo(2)
    }

    private fun uiSources(): List<File> {
        val root = File(UI_ROOT)
        check(root.isDirectory) { "No source root from ${File(".").absolutePath}: the test would measure nothing." }
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    private companion object {
        const val UI_ROOT = "src/main/java/com/filestech/agenda_tech/ui"
        const val SEAM = "OutlinedControls.kt"
        val MATERIAL_CALL = Regex("""\b(OutlinedButton|FilterChip)\(""")
    }
}
