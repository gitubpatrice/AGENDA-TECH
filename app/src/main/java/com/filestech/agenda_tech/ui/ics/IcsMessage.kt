package com.filestech.agenda_tech.ui.ics

import android.content.res.Resources
import com.filestech.agenda_tech.R
import com.filestech.agenda_tech.domain.ImportLimits
import com.filestech.agenda_tech.ui.util.withImportNotes

/**
 * What the user is told of an `.ics` import or export, whichever screen ran it: the month's menu, or the
 * file opened from another app.
 */
fun Resources.icsMessage(result: IcsResult): String = when (result) {
    // <plurals> depuis l'audit : « 1 events » s'affichait dans le cas le plus courant.
    is IcsResult.Exported -> getQuantityString(R.plurals.ics_export_ok, result.count, result.count)
    is IcsResult.Imported -> withImportNotes(
        getQuantityString(R.plurals.ics_import_ok, result.count, result.count),
        firstDateOnly = result.firstDateOnly,
        cancelled = result.cancelled,
    )
    IcsResult.TooManyEvents -> getString(R.string.ics_import_too_many, ImportLimits.MAX_EVENTS)
    IcsResult.Failed -> getString(R.string.ics_error)
    IcsResult.AgendaChanged -> getString(R.string.incoming_file_agenda_changed)
    IcsResult.ExportFailed -> getString(R.string.ics_export_failed)
}
