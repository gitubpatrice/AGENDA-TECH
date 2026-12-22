package com.filestech.agenda_tech.widget

import com.google.common.truth.Truth.assertThat
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.jupiter.api.Test
import org.w3c.dom.Element

/**
 * The widgets' redraw at midnight: booked for the right instant, and deliverable at all — a receiver
 * missing from the manifest would leave the alarm firing into nothing, with no error anywhere.
 */
class MidnightRefreshTest {

    private fun dateAt(utcMillis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(utcMillis).atZone(zone).toLocalDate()

    /** The instant returned is the very first of the next day: the one before it is still today. */
    private fun assertIsNextMidnight(now: LocalDateTime, zone: ZoneId) {
        val nowMillis = now.atZone(zone).toInstant().toEpochMilli()
        val midnight = nextMidnightUtcMillis(nowMillis, zone)

        assertThat(midnight).isGreaterThan(nowMillis)
        assertThat(dateAt(midnight, zone)).isEqualTo(dateAt(nowMillis, zone).plusDays(1))
        assertThat(dateAt(midnight - 1, zone)).isEqualTo(dateAt(nowMillis, zone))
    }

    @Test
    fun `an ordinary evening books the coming midnight`() {
        assertIsNextMidnight(LocalDateTime.of(2026, 12, 22, 23, 59, 59), ZoneId.of("Europe/Paris"))
        assertIsNextMidnight(LocalDateTime.of(2026, 12, 22, 0, 0), ZoneId.of("Europe/Paris"))
    }

    @Test
    fun `a night that changes the clocks still books the start of the next day`() {
        // Paris moves its clocks at 02:00, Chile at midnight itself: on 6 September 2026 its day starts at 01:00.
        assertIsNextMidnight(LocalDateTime.of(2026, 3, 28, 22, 0), ZoneId.of("Europe/Paris"))
        assertIsNextMidnight(LocalDateTime.of(2026, 10, 24, 22, 0), ZoneId.of("Europe/Paris"))
        assertIsNextMidnight(LocalDateTime.of(2026, 9, 5, 23, 30), ZoneId.of("America/Santiago"))
    }

    @Test
    fun `the receiver is declared, and only reachable by its own alarm`() {
        val manifest = File(MANIFEST)
        check(manifest.isFile) { "Manifeste introuvable depuis ${File(".").absolutePath} — le test ne lirait rien." }
        val receivers = DocumentBuilderFactory.newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(manifest)
            .getElementsByTagName("receiver")
        val receiver = (0 until receivers.length)
            .map { receivers.item(it) as Element }
            .single { it.getAttributeNS(ANDROID_NS, "name") == ".widget.DayChangeReceiver" }

        assertThat(receiver.getAttributeNS(ANDROID_NS, "exported")).isEqualTo("false")
        assertThat(receiver.getElementsByTagName("intent-filter").length).isEqualTo(0)
    }

    private companion object {
        /** Relative to the module directory, which is the working directory of Gradle's unit tests. */
        const val MANIFEST = "src/main/AndroidManifest.xml"
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
