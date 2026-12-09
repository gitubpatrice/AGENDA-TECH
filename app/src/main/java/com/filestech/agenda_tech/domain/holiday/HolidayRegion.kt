package com.filestech.agenda_tech.domain.holiday

/**
 * A part of a country whose own public holidays the agenda can add to the national ones: a German Land, a
 * Swiss canton, Alsace-Moselle or a French overseas department, a nation of the United Kingdom. Chosen in
 * the settings under the country; none means the national holidays alone.
 *
 * Only the holidays kept across the whole region are added. One that a single town keeps, or a part of the
 * region only — the Assumption in Bavaria's Catholic communes, Corpus Christi in Le Landeron alone in
 * Neuchâtel — is left out, as the screen says. One exception, Patrice's choice (2026-12-05): Good Friday in
 * Alsace-Moselle, which the law gives to the communes with a Protestant church or a shared one but which is
 * a day off nearly everywhere there.
 *
 * Left out on purpose: Spain's communities (their holidays are set by decree each year, so cannot be worked
 * out ahead), Austria's Länder (no public holiday of their own), Italy's (a patron saint is a town's), the
 * American and the Brazilian states (none asked for), and the towns (Augsburg, the city of Zurich).
 *
 * [officialName] is the region's own name, in its own language and not translated: a user looks for their
 * region under the name it bears there. A Swiss canton adds its code, the way it is known across the
 * country's languages. The entries are stored by their name: never rename one.
 */
enum class HolidayRegion(val country: HolidayCountry, val officialName: String) {
    DE_BW(HolidayCountry.DE, "Baden-Württemberg"),
    DE_BY(HolidayCountry.DE, "Bayern"),
    DE_BE(HolidayCountry.DE, "Berlin"),
    DE_BB(HolidayCountry.DE, "Brandenburg"),
    DE_HB(HolidayCountry.DE, "Bremen"),
    DE_HH(HolidayCountry.DE, "Hamburg"),
    DE_HE(HolidayCountry.DE, "Hessen"),
    DE_MV(HolidayCountry.DE, "Mecklenburg-Vorpommern"),
    DE_NI(HolidayCountry.DE, "Niedersachsen"),
    DE_NW(HolidayCountry.DE, "Nordrhein-Westfalen"),
    DE_RP(HolidayCountry.DE, "Rheinland-Pfalz"),
    DE_SL(HolidayCountry.DE, "Saarland"),
    DE_SN(HolidayCountry.DE, "Sachsen"),
    DE_ST(HolidayCountry.DE, "Sachsen-Anhalt"),
    DE_SH(HolidayCountry.DE, "Schleswig-Holstein"),
    DE_TH(HolidayCountry.DE, "Thüringen"),

    CH_AG(HolidayCountry.CH, "Aargau (AG)"),
    CH_AI(HolidayCountry.CH, "Appenzell Innerrhoden (AI)"),
    CH_AR(HolidayCountry.CH, "Appenzell Ausserrhoden (AR)"),
    CH_BE(HolidayCountry.CH, "Bern / Berne (BE)"),
    CH_BL(HolidayCountry.CH, "Basel-Landschaft (BL)"),
    CH_BS(HolidayCountry.CH, "Basel-Stadt (BS)"),
    CH_FR(HolidayCountry.CH, "Fribourg / Freiburg (FR)"),
    CH_GE(HolidayCountry.CH, "Genève (GE)"),
    CH_GL(HolidayCountry.CH, "Glarus (GL)"),
    CH_GR(HolidayCountry.CH, "Graubünden / Grischun / Grigioni (GR)"),
    CH_JU(HolidayCountry.CH, "Jura (JU)"),
    CH_LU(HolidayCountry.CH, "Luzern (LU)"),
    CH_NE(HolidayCountry.CH, "Neuchâtel (NE)"),
    CH_NW(HolidayCountry.CH, "Nidwalden (NW)"),
    CH_OW(HolidayCountry.CH, "Obwalden (OW)"),
    CH_SG(HolidayCountry.CH, "St. Gallen (SG)"),
    CH_SH(HolidayCountry.CH, "Schaffhausen (SH)"),
    CH_SO(HolidayCountry.CH, "Solothurn (SO)"),
    CH_SZ(HolidayCountry.CH, "Schwyz (SZ)"),
    CH_TG(HolidayCountry.CH, "Thurgau (TG)"),
    CH_TI(HolidayCountry.CH, "Ticino (TI)"),
    CH_UR(HolidayCountry.CH, "Uri (UR)"),
    CH_VD(HolidayCountry.CH, "Vaud (VD)"),
    CH_VS(HolidayCountry.CH, "Valais / Wallis (VS)"),
    CH_ZG(HolidayCountry.CH, "Zug (ZG)"),
    CH_ZH(HolidayCountry.CH, "Zürich (ZH)"),

    /** The Bas-Rhin, the Haut-Rhin and the Moselle: the local law of 1892 gives them the same two days. */
    FR_ALSACE_MOSELLE(HolidayCountry.FR, "Alsace-Moselle"),
    FR_GP(HolidayCountry.FR, "Guadeloupe"),
    FR_MQ(HolidayCountry.FR, "Martinique"),
    FR_GF(HolidayCountry.FR, "Guyane"),
    FR_RE(HolidayCountry.FR, "La Réunion"),
    FR_YT(HolidayCountry.FR, "Mayotte"),
    FR_BL(HolidayCountry.FR, "Saint-Barthélemy"),
    FR_MF(HolidayCountry.FR, "Saint-Martin"),

    /** One region, as GOV.UK lists them: the two nations share their bank holidays. */
    GB_ENG_WLS(HolidayCountry.GB, "England and Wales"),
    GB_SCT(HolidayCountry.GB, "Scotland"),
    GB_NIR(HolidayCountry.GB, "Northern Ireland"),
    ;

    companion object {
        /** The regions of [country], none for a country whose holidays are national only. */
        fun of(country: HolidayCountry): List<HolidayRegion> = entries.filter { it.country == country }
    }
}
