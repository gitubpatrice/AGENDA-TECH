package com.filestech.agenda_tech.ui.util

import android.content.res.Resources
import com.filestech.agenda_tech.R

/**
 * [outcome] — what an import says it did — followed, each in a paragraph of its own, by what it did not take
 * as it was: the repeating events taken as their first date only (a rule the app cannot reproduce is
 * imported that way rather than on dates nobody chose), and the cancelled ones it left out.
 *
 * One function for the two imports (`.ics` and device calendar), so a sentence cannot be said by one
 * and forgotten by the other. Paragraphs of their own rather than words woven into [outcome]: they qualify
 * every outcome the same way, a partial or truncated import included.
 */
fun Resources.withImportNotes(outcome: String, firstDateOnly: Int, cancelled: Int): String = listOfNotNull(
    outcome,
    noteOf(R.plurals.import_first_date_only, firstDateOnly),
    noteOf(R.plurals.import_cancelled, cancelled),
).joinToString("\n\n")

private fun Resources.noteOf(plural: Int, count: Int): String? =
    if (count > 0) getQuantityString(plural, count, count) else null
