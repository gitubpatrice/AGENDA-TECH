package com.filestech.agenda_tech.security

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.io.File

/**
 * **Only a proof unlocks the app**: a PIN accepted, a fingerprint whose crypto ran, or a lock that is not
 * configured at all.
 *
 * [AppLockManager] is a process-wide singleton: an `unlock()` written for any other reason outlives the
 * screen that wrote it. That is the defect fixed on 2026-12-03. The startup-failure branch of
 * `MainActivity` unlocked to lift the splash. When the database refused to open after the user had
 * already left the splash, the process stayed UNLOCKED with nothing on screen, and the next Activity of
 * the process composed the agenda for a few frames before anything locked it. Like
 * `AppResultLauncherIsTheOnlySeamTest`, this checks the shape of the source, because such a call
 * behaves correctly on the screen that makes it.
 *
 * A new legitimate call fails this test on purpose: add it to [ALLOWED] only with the proof it rests on.
 */
class OnlyAProofUnlocksTheAppTest {

    @Test
    fun `the lock is opened only after a proof or when no lock is configured`() {
        assertThat(unlockCalls()).containsExactlyElementsIn(ALLOWED)
    }

    @Test
    fun `a startup failure lifts the splash without the lock`() {
        // Without this, removing the unlock would bring back audit DR-1: a splash that never lifts.
        val activity = kotlinSources().single { it.name == "MainActivity.kt" }.readText()
        val condition = activity.substringAfter("setKeepOnScreenCondition").substringBefore("}")
        assertThat(condition).contains("!startupFailure")
    }

    /** The negative control: a scan that read nothing would also find nothing to object to. */
    @Test
    fun `the scan actually reads the sources`() {
        val sources = kotlinSources()
        assertThat(sources.size).isGreaterThan(MIN_EXPECTED_SOURCES)
        assertThat(sources.map { it.name }).containsAtLeast("MainActivity.kt", "LockViewModel.kt", "AppLockManager.kt")
        assertThat(unlockCalls()).isNotEmpty()
    }

    /** One entry per `appLock.unlock()` call: file, enclosing function, and the line without its comment. */
    private fun unlockCalls(): List<String> = kotlinSources().flatMap { file ->
        val lines = file.readLines()
        lines.indices
            .filter { lines[it].contains(CALL) }
            .map { index ->
                val enclosing = (index downTo 0)
                    .firstNotNullOfOrNull { FUN.find(lines[it])?.groupValues?.get(1) }
                "${file.name} | $enclosing | ${lines[index].substringBefore("//").trim()}"
            }
    }

    private fun kotlinSources(): List<File> {
        val root = File(SOURCE_ROOT)
        check(root.isDirectory) {
            "Source root introuvable depuis ${File(".").absolutePath} — le test ne mesurerait rien."
        }
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    private companion object {
        const val SOURCE_ROOT = "src/main/java/com/filestech/agenda_tech"
        const val MIN_EXPECTED_SOURCES = 50
        const val CALL = "appLock.unlock()"
        val FUN = Regex("""\bfun\s+(\w+)\s*\(""")
        val ALLOWED = listOf(
            // The PIN was verified.
            "LockViewModel.kt | submitPin | is AppLockManager.Attempt.Accepted -> appLock.unlock()",
            // The fingerprint was accepted and its CryptoObject actually ran.
            "MainActivity.kt | onAuthenticationSucceeded | appLock.unlock()",
            // Startup, once the stored setting says no lock is configured.
            "MainActivity.kt | onCreate | if (enabled) appLock.lock() else appLock.unlock()",
        )
    }
}
