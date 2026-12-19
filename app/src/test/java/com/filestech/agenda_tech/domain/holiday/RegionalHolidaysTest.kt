package com.filestech.agenda_tech.domain.holiday

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.time.LocalDate

/**
 * Each region's holidays against the independent reference: python-holidays 0.106, what every region adds
 * to its country's national holidays from the country's first year to 2060, in `holidays/reference-regions.txt`
 * (tools/make-holiday-references.py; the Swiss days treated as legal holidays included, as the federal list
 * has them). A region shows its country's reference and these, every date, every name, every substitute day
 * — save where the law reads otherwise than the reference, each case in [lawNotReference] with its source.
 */
class RegionalHolidaysTest {

    @ParameterizedTest
    @EnumSource(HolidayRegion::class)
    fun `the country's holidays and the region's own, as the reference has them, and nothing else`(region: HolidayRegion) {
        val country = region.country
        val national = HolidaysTest.REFERENCE.filter { it.first == country }.map { it.second }
        val own = REFERENCE.filter { it.first == region }.map { it.second }
        assertWithMessage("the reference must cover $region, or this test compares nothing").that(own).isNotEmpty()

        val computed = Holidays.between(country, LocalDate.of(country.firstYear, 1, 1), LocalDate.of(2061, 1, 1), region)

        assertThat(computed).containsExactlyElementsIn(national + own)
    }

    @Test
    fun `no region chosen, or another country's, gives the national holidays alone`() {
        val from = LocalDate.of(2026, 1, 1)
        val until = LocalDate.of(2027, 1, 1)
        val national = Holidays.between(HolidayCountry.DE, from, until)

        assertThat(Holidays.between(HolidayCountry.DE, from, until, region = null)).isEqualTo(national)
        assertThat(Holidays.between(HolidayCountry.DE, from, until, HolidayRegion.CH_GE)).isEqualTo(national)
    }

    @Test
    fun `every region belongs to a country, and each country listed has some`() {
        val countries = HolidayRegion.entries.map { it.country }.toSet()

        assertThat(countries).containsExactly(HolidayCountry.DE, HolidayCountry.CH, HolidayCountry.FR, HolidayCountry.GB)
        assertThat(HolidayRegion.of(HolidayCountry.DE)).hasSize(16)
        assertThat(HolidayRegion.of(HolidayCountry.CH)).hasSize(26)
        assertThat(HolidayRegion.of(HolidayCountry.ES)).isEmpty()
    }

    @Test
    fun `the deviations from the reference are still there to deviate from`() {
        // Were python-holidays to agree with the law one day, these would be dead code: the file would say so.
        val labels = REFERENCE_LINES.map { it.owner to it.label }.toSet()
        assertThat(labels).containsAtLeast(
            "FR_GP" to "Mi-Careme",
            "FR_MQ" to "Victor Schoelcher Day",
            "FR_MF" to "Abolition of Slavery",
            "CH_NE" to "Corpus Christi",
        )
        assertThat(REFERENCE_LINES.filter { it.owner == "FR_MF" && it.label == "Abolition of Slavery" }.map { it.date.dayOfMonth }.toSet())
            .containsExactly(28)
    }

    private companion object {
        val REFERENCE_LINES = HolidayReference.read("/holidays/reference-regions.txt")

        /**
         * The reference's line as the law has it, or null when the law has no such holiday:
         * - overseas, Good Friday, Mid-Lent and Victor Schœlcher's day are days off by custom, not holidays:
         *   neither the labour code's list (L3133-1) nor service-public.fr's (F2405) has them;
         * - Saint-Martin commemorates the abolition on the 27th of May (decree 83-1003, as amended by decree
         *   2012-553; service-public.fr), not on the 28th;
         * - Neuchâtel keeps Corpus Christi in Le Landeron alone (the federal list, OFJ): a single town's.
         */
        fun lawNotReference(region: HolidayRegion, line: HolidayReference.Line): HolidayReference.Line? = when {
            region.country == HolidayCountry.FR && region != HolidayRegion.FR_ALSACE_MOSELLE && line.label in CUSTOM_ONLY -> null
            region == HolidayRegion.FR_MF && line.label == "Abolition of Slavery" -> line.copy(date = line.date.withDayOfMonth(27))
            region == HolidayRegion.CH_NE && line.label == "Corpus Christi" -> null
            else -> line
        }

        val CUSTOM_ONLY = setOf("Good Friday", "Mi-Careme", "Victor Schoelcher Day")

        /** `DE_BY 2026-06-04 - Corpus Christi`: the region, then the holiday it adds, as the law has it. */
        val REFERENCE: List<Pair<HolidayRegion, Holiday>> = REFERENCE_LINES.mapNotNull { reference ->
            val region = HolidayRegion.valueOf(reference.owner)
            lawNotReference(region, reference)?.let { line ->
                // Neuchâtel's 1st of March is the proclamation of its republic, not Italy's Republic Day.
                val name = if (region == HolidayRegion.CH_NE && line.label == "Republic Day") {
                    HolidayName.REPUBLIC_PROCLAMATION
                } else {
                    HolidayReference.name(line.label, line)
                }
                region to Holiday(line.date, name, line.observed)
            }
        }
    }
}
