package com.filestech.agenda_tech.domain.holiday

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month

/*
 * The holidays a region adds to its country's national ones ([HolidayRegion]), checked holiday by holiday
 * against an independent reference — python-holidays 0.106, from the country's first year to 2060 — save
 * where the law reads otherwise, as RegionalHolidaysTest lists. Called once the national holidays of the
 * year, their substitute days included, are in place.
 */

internal fun Holidays.Year.regional(region: HolidayRegion) {
    when (region.country) {
        HolidayCountry.DE -> germanLand(region)
        HolidayCountry.CH -> swissCanton(region)
        HolidayCountry.FR -> frenchRegion(region)
        HolidayCountry.GB -> britishNation(region)
        else -> Unit
    }
}

private fun Holidays.Year.germanLand(land: HolidayRegion) {
    when (land) {
        HolidayRegion.DE_BW, HolidayRegion.DE_BY -> {
            on(1, 6, HolidayName.EPIPHANY)
            fromEaster(60, HolidayName.CORPUS_CHRISTI)
            on(11, 1, HolidayName.ALL_SAINTS)
        }
        HolidayRegion.DE_BE -> {
            // Law of 2019.
            if (year >= 2019) on(3, 8, HolidayName.WOMENS_DAY)
            // Once each: the 75th and the 80th anniversary of the end of the war, the 75th of the 1953 uprising.
            if (year == 2020 || year == 2025) on(5, 8, HolidayName.LIBERATION_DAY)
            if (year == 2028) on(6, 17, HolidayName.EAST_GERMAN_UPRISING)
        }
        HolidayRegion.DE_BB -> {
            // Sundays, but holidays by Brandenburg's law all the same.
            fromEaster(0, HolidayName.EASTER_SUNDAY)
            fromEaster(49, HolidayName.WHIT_SUNDAY)
            reformationDay()
        }
        // Since 2018 in the four northern Länder that had none of their own.
        HolidayRegion.DE_HB, HolidayRegion.DE_HH, HolidayRegion.DE_NI, HolidayRegion.DE_SH ->
            if (year >= 2018) on(10, 31, HolidayName.REFORMATION_DAY)
        HolidayRegion.DE_HE -> fromEaster(60, HolidayName.CORPUS_CHRISTI)
        HolidayRegion.DE_MV -> {
            if (year >= 2023) on(3, 8, HolidayName.WOMENS_DAY)
            reformationDay()
        }
        HolidayRegion.DE_NW, HolidayRegion.DE_RP -> {
            fromEaster(60, HolidayName.CORPUS_CHRISTI)
            on(11, 1, HolidayName.ALL_SAINTS)
        }
        HolidayRegion.DE_SL -> {
            fromEaster(60, HolidayName.CORPUS_CHRISTI)
            on(8, 15, HolidayName.ASSUMPTION)
            on(11, 1, HolidayName.ALL_SAINTS)
        }
        HolidayRegion.DE_SN -> {
            reformationDay()
            // Nationwide until 1994 (Holidays.germany).
            if (year >= 1995) repentanceDay()
        }
        HolidayRegion.DE_ST -> {
            on(1, 6, HolidayName.EPIPHANY)
            reformationDay()
        }
        HolidayRegion.DE_TH -> {
            // Law of 2019.
            if (year >= 2019) on(9, 20, HolidayName.WORLD_CHILDRENS_DAY)
            reformationDay()
        }
        else -> Unit
    }
}

/** In the eastern Länder every year — but in 2017 it was nationwide, so already there. */
private fun Holidays.Year.reformationDay() {
    if (year != 2017) on(10, 31, HolidayName.REFORMATION_DAY)
}

/**
 * A canton's holidays: the days of the federal list (OFJ, "Jours fériés légaux ou considérés comme tels en
 * Suisse") that are legal holidays across the whole canton, or treated as such there — Easter Monday in
 * Fribourg, say, is the second kind, and a day off all the same.
 */
private fun Holidays.Year.swissCanton(canton: HolidayRegion) {
    CantonDay.KEPT[canton].orEmpty().forEach { it.add(this) }
    when (canton) {
        // Not when Christmas falls on a Monday or a Friday, which already makes a long weekend of it.
        HolidayRegion.CH_AI, HolidayRegion.CH_AR, HolidayRegion.CH_UR -> {
            val christmas = LocalDate.of(year, 12, 25).dayOfWeek
            if (christmas != DayOfWeek.MONDAY && christmas != DayOfWeek.FRIDAY) on(12, 26, HolidayName.ST_STEPHEN)
        }
        HolidayRegion.CH_GE -> {
            // The Thursday after the first Sunday of September.
            add(firstOf(Month.SEPTEMBER, DayOfWeek.SUNDAY).plusDays(4), HolidayName.GENEVA_FAST)
            on(12, 31, HolidayName.RESTORATION_OF_THE_REPUBLIC)
        }
        HolidayRegion.CH_GL -> {
            // The first Thursday of April, a week later when it is the Thursday before Easter.
            val thursday = firstOf(Month.APRIL, DayOfWeek.THURSDAY)
            add(if (thursday == easter.minusDays(3)) thursday.plusWeeks(1) else thursday, HolidayName.NAFELS_PILGRIMAGE)
        }
        // The plebiscite of the 23rd of June 1974.
        HolidayRegion.CH_JU -> on(6, 23, HolidayName.INDEPENDENCE_DAY)
        HolidayRegion.CH_NE -> {
            on(3, 1, HolidayName.REPUBLIC_PROCLAMATION)
            // The 2nd of January and the 26th of December only when the day before is a Sunday.
            if (LocalDate.of(year, 1, 1).dayOfWeek == DayOfWeek.SUNDAY) on(1, 2, HolidayName.ST_BERCHTOLD)
            if (LocalDate.of(year, 12, 25).dayOfWeek == DayOfWeek.SUNDAY) on(12, 26, HolidayName.ST_STEPHEN)
        }
        HolidayRegion.CH_OW -> on(9, 25, HolidayName.ST_NICHOLAS_OF_FLUE)
        HolidayRegion.CH_TI -> on(6, 29, HolidayName.STS_PETER_AND_PAUL)
        // The Monday after the Federal Fast, the third Sunday of September.
        HolidayRegion.CH_VD -> add(nthOf(Month.SEPTEMBER, DayOfWeek.SUNDAY, 3).plusDays(1), HolidayName.FEDERAL_FAST_MONDAY)
        else -> Unit
    }
}

/** The days several cantons keep, each on its own date; [KEPT] says which canton keeps which. */
private enum class CantonDay(val add: Holidays.Year.() -> Unit) {
    BERCHTOLD({ on(1, 2, HolidayName.ST_BERCHTOLD) }),
    EPIPHANY({ on(1, 6, HolidayName.EPIPHANY) }),
    ST_JOSEPH({ on(3, 19, HolidayName.ST_JOSEPH) }),
    GOOD_FRIDAY({ fromEaster(-2, HolidayName.GOOD_FRIDAY) }),
    EASTER_MONDAY({ fromEaster(1, HolidayName.EASTER_MONDAY) }),
    LABOUR_DAY({ on(5, 1, HolidayName.LABOUR_DAY) }),
    WHIT_MONDAY({ fromEaster(50, HolidayName.WHIT_MONDAY) }),
    CORPUS_CHRISTI({ fromEaster(60, HolidayName.CORPUS_CHRISTI) }),
    ASSUMPTION({ on(8, 15, HolidayName.ASSUMPTION) }),
    ALL_SAINTS({ on(11, 1, HolidayName.ALL_SAINTS) }),
    IMMACULATE_CONCEPTION({ on(12, 8, HolidayName.IMMACULATE_CONCEPTION) }),
    ST_STEPHEN({ on(12, 26, HolidayName.ST_STEPHEN) }),
    ;

    companion object {
        /**
         * Each canton's: the federal list, kept whole-canton only — Fribourg's Catholic feasts, which some
         * communes of the Lake district do not keep, Solothurn's, which the Bucheggberg does not, Neuchâtel's
         * Corpus Christi, Le Landeron's alone, are not here. A canton's days of its own are in swissCanton.
         */
        val KEPT: Map<HolidayRegion, Set<CantonDay>> = mapOf(
            HolidayRegion.CH_AG to setOf(
                BERCHTOLD, GOOD_FRIDAY, EASTER_MONDAY, LABOUR_DAY, WHIT_MONDAY, CORPUS_CHRISTI, ASSUMPTION, ALL_SAINTS,
                IMMACULATE_CONCEPTION, ST_STEPHEN,
            ),
            HolidayRegion.CH_AI to setOf(
                GOOD_FRIDAY, EASTER_MONDAY, WHIT_MONDAY, CORPUS_CHRISTI, ASSUMPTION, ALL_SAINTS, IMMACULATE_CONCEPTION,
            ),
            HolidayRegion.CH_AR to setOf(GOOD_FRIDAY, EASTER_MONDAY, WHIT_MONDAY),
            HolidayRegion.CH_BE to setOf(BERCHTOLD, GOOD_FRIDAY, EASTER_MONDAY, WHIT_MONDAY, ST_STEPHEN),
            HolidayRegion.CH_BL to setOf(GOOD_FRIDAY, EASTER_MONDAY, LABOUR_DAY, WHIT_MONDAY, ST_STEPHEN),
            HolidayRegion.CH_BS to setOf(GOOD_FRIDAY, EASTER_MONDAY, LABOUR_DAY, WHIT_MONDAY, ST_STEPHEN),
            HolidayRegion.CH_FR to setOf(BERCHTOLD, GOOD_FRIDAY, EASTER_MONDAY, WHIT_MONDAY, ST_STEPHEN),
            HolidayRegion.CH_GE to setOf(GOOD_FRIDAY, EASTER_MONDAY, WHIT_MONDAY),
            HolidayRegion.CH_GL to setOf(BERCHTOLD, GOOD_FRIDAY, EASTER_MONDAY, WHIT_MONDAY, ALL_SAINTS, ST_STEPHEN),
            HolidayRegion.CH_GR to setOf(GOOD_FRIDAY, EASTER_MONDAY, WHIT_MONDAY, ST_STEPHEN),
            HolidayRegion.CH_JU to setOf(
                BERCHTOLD, GOOD_FRIDAY, EASTER_MONDAY, LABOUR_DAY, WHIT_MONDAY, CORPUS_CHRISTI, ASSUMPTION, ALL_SAINTS,
            ),
            HolidayRegion.CH_LU to setOf(
                BERCHTOLD, GOOD_FRIDAY, EASTER_MONDAY, WHIT_MONDAY, CORPUS_CHRISTI, ASSUMPTION, ALL_SAINTS,
                IMMACULATE_CONCEPTION, ST_STEPHEN,
            ),
            HolidayRegion.CH_NE to setOf(GOOD_FRIDAY, LABOUR_DAY),
            HolidayRegion.CH_NW to setOf(
                BERCHTOLD, ST_JOSEPH, GOOD_FRIDAY, EASTER_MONDAY, WHIT_MONDAY, CORPUS_CHRISTI, ASSUMPTION, ALL_SAINTS,
                IMMACULATE_CONCEPTION, ST_STEPHEN,
            ),
            HolidayRegion.CH_OW to setOf(
                BERCHTOLD, GOOD_FRIDAY, EASTER_MONDAY, WHIT_MONDAY, CORPUS_CHRISTI, ASSUMPTION, ALL_SAINTS,
                IMMACULATE_CONCEPTION, ST_STEPHEN,
            ),
            HolidayRegion.CH_SG to setOf(BERCHTOLD, GOOD_FRIDAY, EASTER_MONDAY, WHIT_MONDAY, ALL_SAINTS, ST_STEPHEN),
            HolidayRegion.CH_SH to setOf(BERCHTOLD, GOOD_FRIDAY, EASTER_MONDAY, LABOUR_DAY, WHIT_MONDAY, ST_STEPHEN),
            HolidayRegion.CH_SO to setOf(BERCHTOLD, GOOD_FRIDAY),
            HolidayRegion.CH_SZ to setOf(
                EPIPHANY, ST_JOSEPH, GOOD_FRIDAY, EASTER_MONDAY, WHIT_MONDAY, CORPUS_CHRISTI, ASSUMPTION, ALL_SAINTS,
                IMMACULATE_CONCEPTION, ST_STEPHEN,
            ),
            HolidayRegion.CH_TG to setOf(BERCHTOLD, GOOD_FRIDAY, EASTER_MONDAY, LABOUR_DAY, WHIT_MONDAY, ST_STEPHEN),
            HolidayRegion.CH_TI to setOf(
                EPIPHANY, ST_JOSEPH, EASTER_MONDAY, LABOUR_DAY, WHIT_MONDAY, CORPUS_CHRISTI, ASSUMPTION, ALL_SAINTS,
                IMMACULATE_CONCEPTION, ST_STEPHEN,
            ),
            HolidayRegion.CH_UR to setOf(
                EPIPHANY, ST_JOSEPH, GOOD_FRIDAY, EASTER_MONDAY, WHIT_MONDAY, CORPUS_CHRISTI, ASSUMPTION, ALL_SAINTS,
                IMMACULATE_CONCEPTION,
            ),
            HolidayRegion.CH_VD to setOf(BERCHTOLD, GOOD_FRIDAY, EASTER_MONDAY, WHIT_MONDAY),
            HolidayRegion.CH_VS to setOf(
                BERCHTOLD, ST_JOSEPH, EASTER_MONDAY, WHIT_MONDAY, CORPUS_CHRISTI, ASSUMPTION, ALL_SAINTS,
                IMMACULATE_CONCEPTION, ST_STEPHEN,
            ),
            HolidayRegion.CH_ZG to setOf(
                BERCHTOLD, GOOD_FRIDAY, EASTER_MONDAY, WHIT_MONDAY, CORPUS_CHRISTI, ASSUMPTION, ALL_SAINTS,
                IMMACULATE_CONCEPTION, ST_STEPHEN,
            ),
            HolidayRegion.CH_ZH to setOf(GOOD_FRIDAY, EASTER_MONDAY, LABOUR_DAY, WHIT_MONDAY, ST_STEPHEN),
        )
    }
}

/**
 * Alsace-Moselle's two days, from its local law of 1892 (Code du travail, L3134-13); the overseas
 * departments' and collectivities' abolition of slavery, on the date of its proclamation in each (decree
 * 83-1003 of 1983, amended in 2012 for Saint-Barthélemy and Saint-Martin). Good Friday, Mid-Lent or
 * Victor Schœlcher's day are days off by custom in some of them, not holidays by law: not shown.
 */
private fun Holidays.Year.frenchRegion(region: HolidayRegion) {
    when (region) {
        HolidayRegion.FR_ALSACE_MOSELLE -> {
            // By law, in the communes with a Protestant or a shared church; a day off nearly everywhere there.
            fromEaster(-2, HolidayName.GOOD_FRIDAY)
            on(12, 26, HolidayName.ST_STEPHEN)
        }
        HolidayRegion.FR_GP -> on(5, 27, HolidayName.ABOLITION_OF_SLAVERY)
        HolidayRegion.FR_MQ -> on(5, 22, HolidayName.ABOLITION_OF_SLAVERY)
        HolidayRegion.FR_GF -> on(6, 10, HolidayName.ABOLITION_OF_SLAVERY)
        HolidayRegion.FR_RE -> on(12, 20, HolidayName.ABOLITION_OF_SLAVERY)
        HolidayRegion.FR_YT -> on(4, 27, HolidayName.ABOLITION_OF_SLAVERY)
        HolidayRegion.FR_BL -> if (year >= 2012) on(10, 9, HolidayName.ABOLITION_OF_SLAVERY)
        HolidayRegion.FR_MF -> if (year >= 2012) on(5, 27, HolidayName.ABOLITION_OF_SLAVERY)
        else -> Unit
    }
}

/** The bank holidays of a nation of the United Kingdom beyond those the four share (Holidays.unitedKingdom). */
private fun Holidays.Year.britishNation(nation: HolidayRegion) {
    when (nation) {
        HolidayRegion.GB_ENG_WLS -> {
            fromEaster(1, HolidayName.EASTER_MONDAY)
            add(lastOf(Month.AUGUST, DayOfWeek.MONDAY), HolidayName.SUMMER_BANK_HOLIDAY)
        }
        HolidayRegion.GB_SCT -> {
            bankHoliday(LocalDate.of(year, 1, 2), HolidayName.JANUARY_SECOND)
            add(firstOf(Month.AUGUST, DayOfWeek.MONDAY), HolidayName.SUMMER_BANK_HOLIDAY)
            // St Andrew's Day Bank Holiday (Scotland) Act 2007, from 2006's.
            if (year >= 2006) bankHoliday(LocalDate.of(year, 11, 30), HolidayName.ST_ANDREW)
            // Granted once, the day after Scotland's first match of the 2026 World Cup.
            if (year == 2026) on(6, 15, HolidayName.SPECIAL_BANK_HOLIDAY)
        }
        HolidayRegion.GB_NIR -> {
            bankHoliday(LocalDate.of(year, 3, 17), HolidayName.ST_PATRICK)
            fromEaster(1, HolidayName.EASTER_MONDAY)
            bankHoliday(LocalDate.of(year, 7, 12), HolidayName.BATTLE_OF_THE_BOYNE)
            add(lastOf(Month.AUGUST, DayOfWeek.MONDAY), HolidayName.SUMMER_BANK_HOLIDAY)
        }
        else -> Unit
    }
}

/**
 * A bank holiday taken on the next free working day when it falls on a weekend — or on a day another
 * holiday's substitute already takes: Scotland's 2nd of January, on the Monday that stands in for a New
 * Year's Day on a Sunday, is taken on the Tuesday, as GOV.UK lists it.
 */
private fun Holidays.Year.bankHoliday(date: LocalDate, name: HolidayName) {
    val taken = date.isWeekend() || holidays.any { it.date == date }
    add(date, name)
    if (taken) add(nextFreeWorkingDay(date), name, observed = true)
}
