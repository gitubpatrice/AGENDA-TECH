package com.filestech.agenda_tech.domain.holiday

import java.time.LocalDate

/**
 * The references the holiday tests check the rules against, written by tools/make-holiday-references.py
 * from python-holidays 0.106: one holiday a line, `FR 2026-07-14 - National Day` — whose it is (a country,
 * a region), its date, O for a day standing in for a holiday, the name the reference gives it in English.
 */
internal object HolidayReference {

    data class Line(val owner: String, val date: LocalDate, val observed: Boolean, val label: String)

    fun read(resource: String): List<Line> =
        checkNotNull(HolidayReference::class.java.getResource(resource)) { "$resource is missing" }
            .readText(Charsets.UTF_8)
            .lines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { line ->
                val (owner, date, observed, label) = line.split(" ", limit = 4)
                Line(owner, LocalDate.parse(date), observed == "O", label.removeSuffix(" (observed)"))
            }

    /** The app's name for each name of the reference; two the reference gives one name are told apart by the tests. */
    val NAMES: Map<String, HolidayName> = mapOf(
        "New Year's Day" to HolidayName.NEW_YEAR,
        "Epiphany" to HolidayName.EPIPHANY,
        "Good Friday" to HolidayName.GOOD_FRIDAY,
        "Easter Sunday" to HolidayName.EASTER_SUNDAY,
        "Easter Monday" to HolidayName.EASTER_MONDAY,
        "Labor Day" to HolidayName.LABOUR_DAY,
        "Ascension Day" to HolidayName.ASCENSION,
        "Pentecost" to HolidayName.WHIT_SUNDAY,
        "Pentecost Monday" to HolidayName.WHIT_MONDAY,
        "Corpus Christi" to HolidayName.CORPUS_CHRISTI,
        "Assumption Day" to HolidayName.ASSUMPTION,
        "Assumption Of Mary Day" to HolidayName.ASSUMPTION,
        "All Saints' Day" to HolidayName.ALL_SAINTS,
        "Immaculate Conception" to HolidayName.IMMACULATE_CONCEPTION,
        "Christmas Day" to HolidayName.CHRISTMAS,
        "Saint Stephen's Day" to HolidayName.ST_STEPHEN,
        "Second Day of Christmas" to HolidayName.SECOND_CHRISTMAS_DAY,
        "Boxing Day" to HolidayName.BOXING_DAY,
        "National Day" to HolidayName.NATIONAL_DAY,
        "Victory Day" to HolidayName.VICTORY_1945,
        "Armistice Day" to HolidayName.ARMISTICE_1918,
        "Europe Day" to HolidayName.EUROPE_DAY,
        "German Unity Day" to HolidayName.GERMAN_UNITY_DAY,
        "Reformation Day" to HolidayName.REFORMATION_DAY,
        "Repentance and Prayer Day" to HolidayName.REPENTANCE_DAY,
        "Liberation Day" to HolidayName.LIBERATION_DAY,
        "Republic Day" to HolidayName.REPUBLIC_DAY,
        "Saint Francis of Assisi, Patron Saint of Italy" to HolidayName.ST_FRANCIS,
        "National Unity Day" to HolidayName.NATIONAL_UNITY_DAY,
        "Anniversary of the Unification of Italy" to HolidayName.ITALIAN_UNIFICATION,
        "Constitution Day" to HolidayName.CONSTITUTION_DAY,
        "May Day" to HolidayName.EARLY_MAY_BANK_HOLIDAY,
        "Spring Bank Holiday" to HolidayName.SPRING_BANK_HOLIDAY,
        "Millennium Celebrations" to HolidayName.SPECIAL_BANK_HOLIDAY,
        "Golden Jubilee of Elizabeth II" to HolidayName.SPECIAL_BANK_HOLIDAY,
        "Wedding of William and Catherine" to HolidayName.SPECIAL_BANK_HOLIDAY,
        "Diamond Jubilee of Elizabeth II" to HolidayName.SPECIAL_BANK_HOLIDAY,
        "Platinum Jubilee of Elizabeth II" to HolidayName.SPECIAL_BANK_HOLIDAY,
        "State Funeral of Queen Elizabeth II" to HolidayName.SPECIAL_BANK_HOLIDAY,
        "Coronation of Charles III" to HolidayName.SPECIAL_BANK_HOLIDAY,
        "Martin Luther King Jr. Day" to HolidayName.MARTIN_LUTHER_KING_DAY,
        "Washington's Birthday" to HolidayName.WASHINGTONS_BIRTHDAY,
        "Memorial Day" to HolidayName.MEMORIAL_DAY,
        "Juneteenth National Independence Day" to HolidayName.JUNETEENTH,
        "Independence Day" to HolidayName.INDEPENDENCE_DAY,
        "Columbus Day" to HolidayName.COLUMBUS_DAY,
        "Veterans Day" to HolidayName.VETERANS_DAY,
        "Thanksgiving Day" to HolidayName.THANKSGIVING,
        "Universal Fraternization Day" to HolidayName.NEW_YEAR,
        "Tiradentes' Day" to HolidayName.TIRADENTES,
        "Worker's Day" to HolidayName.LABOUR_DAY,
        "Our Lady of Aparecida" to HolidayName.OUR_LADY_OF_APARECIDA,
        "All Souls' Day" to HolidayName.ALL_SOULS,
        "Republic Proclamation Day" to HolidayName.REPUBLIC_PROCLAMATION,
        "National Day of Zumbi and Black Awareness" to HolidayName.BLACK_CONSCIOUSNESS_DAY,
        "National Day of the Third of May" to HolidayName.CONSTITUTION_DAY,
        "National Independence Day" to HolidayName.INDEPENDENCE_DAY,
        "National Independence Day - 100th anniversary" to HolidayName.POLISH_INDEPENDENCE_CENTENARY,
        "Christmas Eve" to HolidayName.CHRISTMAS_EVE,
        // The regions'.
        "Women's Day" to HolidayName.WOMENS_DAY,
        "75th anniversary of the liberation from Nazism and the end of the Second World War in Europe" to
            HolidayName.LIBERATION_DAY,
        "80th anniversary of the liberation from Nazism and the end of the Second World War in Europe" to
            HolidayName.LIBERATION_DAY,
        "75th anniversary of the East German uprising of 1953" to HolidayName.EAST_GERMAN_UPRISING,
        "World Children's Day" to HolidayName.WORLD_CHILDRENS_DAY,
        "Saint Berchtold's Day" to HolidayName.ST_BERCHTOLD,
        "Saint Joseph's Day" to HolidayName.ST_JOSEPH,
        "Battle of Naefels Victory Day" to HolidayName.NAFELS_PILGRIMAGE,
        "Genevan Fast" to HolidayName.GENEVA_FAST,
        "Restoration Day" to HolidayName.RESTORATION_OF_THE_REPUBLIC,
        "Saint Nicholas of Flüe" to HolidayName.ST_NICHOLAS_OF_FLUE,
        "Prayer Monday" to HolidayName.FEDERAL_FAST_MONDAY,
        "Saints Peter and Paul" to HolidayName.STS_PETER_AND_PAUL,
        "Abolition of Slavery" to HolidayName.ABOLITION_OF_SLAVERY,
        "Late Summer Bank Holiday" to HolidayName.SUMMER_BANK_HOLIDAY,
        "Summer Bank Holiday" to HolidayName.SUMMER_BANK_HOLIDAY,
        "New Year Holiday" to HolidayName.JANUARY_SECOND,
        "Saint Andrew's Day" to HolidayName.ST_ANDREW,
        "Saint Patrick's Day" to HolidayName.ST_PATRICK,
        "Battle of the Boyne" to HolidayName.BATTLE_OF_THE_BOYNE,
        "Scotland's participation in the FIFA World Cup final" to HolidayName.SPECIAL_BANK_HOLIDAY,
    )

    fun name(label: String, line: Line): HolidayName = checkNotNull(NAMES[label]) { "No name for '$label' in: $line" }
}
