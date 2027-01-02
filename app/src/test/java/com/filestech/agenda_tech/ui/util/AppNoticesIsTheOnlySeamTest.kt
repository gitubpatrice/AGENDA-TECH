package com.filestech.agenda_tech.ui.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test
import java.io.File

/**
 * **`AppNotices` is the only place that makes a toast.**
 *
 * A toast written by hand works, and looks right in English: it is the longer sentence, or the same one in
 * German, that Android 12 cuts after two lines. "Your data was reset", "the app lock has been switched
 * off" had their end missing for months, and no test could see it — so this one reads the sources.
 */
class AppNoticesIsTheOnlySeamTest {

    @Test
    fun `nothing outside the seam makes a toast by hand`() {
        val offenders = kotlinSources()
            .filter { it.name != SEAM && "Toast.makeText(" in it.readText() }
            .map { it.name }
            .sorted()

        assertThat(offenders).isEmpty()
    }

    @Test
    fun `every text shown as a short toast fits one in every language`() {
        val names = kotlinSources()
            .flatMap { SHORT_TOAST.findAll(it.readText()).map { call -> call.groupValues[1] } }
            .distinct()
        assertThat(names).isNotEmpty()

        stringFiles().forEach { file ->
            val texts = file.readText()
            names.forEach { name ->
                val text = Regex("""<string name="$name">(.*?)</string>""").find(texts)?.groupValues?.get(1)
                assertWithMessage("$name in ${file.parentFile.name}").that(text).isNotNull()
                assertWithMessage("$name in ${file.parentFile.name}: $text")
                    .that(fitsToast(text!!, fontScale = 1f)).isTrue()
            }
        }
    }

    @Test
    fun `a text on several lines, too long, or enlarged by the user does not fit`() {
        assertThat(fitsToast("12 events imported", fontScale = 1f)).isTrue()
        assertThat(fitsToast("12 events imported\n1 cancelled event is left out.", fontScale = 1f)).isFalse()
        assertThat(fitsToast("x".repeat(TOAST_CHARS), fontScale = 1f)).isTrue()
        assertThat(fitsToast("x".repeat(TOAST_CHARS + 1), fontScale = 1f)).isFalse()
        assertThat(fitsToast("x".repeat(TOAST_CHARS), fontScale = 1.3f)).isFalse()
    }

    /** The negative control: a scan that read nothing would also find no offender. */
    @Test
    fun `the scan actually reads the sources`() {
        assertThat(kotlinSources().single { it.name == SEAM }.readText()).contains("Toast.makeText(")
        assertThat(stringFiles().size).isAtLeast(LANGUAGES)
    }

    private fun kotlinSources(): List<File> = existing("src/main/java/com/filestech/agenda_tech")
        .walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun stringFiles(): List<File> = existing("src/main/res").listFiles().orEmpty()
        .filter { it.name.startsWith("values") }
        .map { File(it, "strings.xml") }
        .filter { it.isFile }

    private fun existing(path: String) = File(path).also {
        check(it.isDirectory) { "No $path from ${File(".").absolutePath}: the test would measure nothing." }
    }

    private companion object {
        const val SEAM = "AppNotices.kt"
        const val LANGUAGES = 8
        val SHORT_TOAST = Regex("""showShortToast\([^)]*R\.string\.(\w+)""")
    }
}
