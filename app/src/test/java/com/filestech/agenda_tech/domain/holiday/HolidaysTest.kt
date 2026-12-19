package com.filestech.agenda_tech.domain.holiday

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.time.LocalDate

/**
 * The holidays computed here against an independent reference: python-holidays 0.106, every national
 * holiday of the twelve countries from 1990 to 2060, generated into `holidays/reference-1990-2060.txt`
 * (Brazil and Poland added later, from the same version: two holidays on one day are two lines, by name;
 * tools/make-holiday-references.py checks it still comes out the same). A region's: RegionalHolidaysTest.
 * Every date, every name, every substitute day must match — a holiday missing, one too many, one on the
 * wrong day or under the wrong name fails.
 */
class HolidaysTest {

    @ParameterizedTest
    @EnumSource(HolidayCountry::class)
    fun `every holiday of the reference, and nothing else`(country: HolidayCountry) {
        val expected = REFERENCE.filter { it.first == country }.map { it.second }
        assertWithMessage("the reference must cover $country, or this test compares nothing").that(expected).isNotEmpty()

        val computed = Holidays.between(country, LocalDate.of(country.firstYear, 1, 1), LocalDate.of(2061, 1, 1))

        assertThat(computed).containsExactlyElementsIn(expected)
    }

    @Test
    fun `easter sunday on known years`() {
        assertThat(Holidays.easterSunday(2024)).isEqualTo(LocalDate.of(2024, 3, 31))
        assertThat(Holidays.easterSunday(2025)).isEqualTo(LocalDate.of(2025, 4, 20))
        assertThat(Holidays.easterSunday(2026)).isEqualTo(LocalDate.of(2026, 4, 5))
        assertThat(Holidays.easterSunday(2038)).isEqualTo(LocalDate.of(2038, 4, 25))
        assertThat(Holidays.easterSunday(2285)).isEqualTo(LocalDate.of(2285, 3, 22))
    }

    @Test
    fun `nothing is shown before the first year the rules are checked for`() {
        assertThat(Holidays.between(HolidayCountry.ES, LocalDate.of(2007, 1, 1), LocalDate.of(2008, 1, 1))).isEmpty()
        assertThat(Holidays.between(HolidayCountry.DE, LocalDate.of(1990, 1, 1), LocalDate.of(1991, 1, 1))).isEmpty()
    }

    @Test
    fun `a day off standing in for a holiday is found across the turn of the year`() {
        // New Year's Day 2022 fell on a Saturday: the Americans took the Friday before, in 2021.
        val lastWeek = Holidays.between(HolidayCountry.US, LocalDate.of(2021, 12, 27), LocalDate.of(2022, 1, 1))

        assertThat(lastWeek).contains(Holiday(LocalDate.of(2021, 12, 31), HolidayName.NEW_YEAR, observed = true))
    }

    @Test
    fun `an empty or reversed range has no holidays`() {
        val day = LocalDate.of(2026, 12, 25)
        assertThat(Holidays.between(HolidayCountry.FR, day, day)).isEmpty()
        assertThat(Holidays.between(HolidayCountry.FR, day, day.minusDays(1))).isEmpty()
    }

    internal companion object {
        /** `FR 2026-07-14 - National Day`: the country, then the holiday it names. */
        val REFERENCE: List<Pair<HolidayCountry, Holiday>> =
            HolidayReference.read("/holidays/reference-1990-2060.txt").map { line ->
                val country = HolidayCountry.valueOf(line.owner)
                val name = when {
                    // The reference calls the American one "Labor Day" too; ours is its own holiday.
                    country == HolidayCountry.US && line.label == "Labor Day" -> HolidayName.LABOR_DAY_US
                    // The Polish law's name for the 1st of May is "National Day"; everyone calls it Labour Day.
                    country == HolidayCountry.PL && line.label == "National Day" -> HolidayName.LABOUR_DAY
                    else -> HolidayReference.name(line.label, line)
                }
                country to Holiday(line.date, name, line.observed)
            }
    }
}
