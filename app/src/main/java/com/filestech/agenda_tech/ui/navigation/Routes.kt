package com.filestech.agenda_tech.ui.navigation

/**
 * Navigation destinations. String-based (no kotlinx-serialization dependency); each screen has a
 * `const` here and a matching `composable(...)` in [com.filestech.agenda_tech.ui.AppRoot].
 */
object Routes {
    const val MONTH = "month"
    const val WEEK = "week"
    const val DAY = "day"
    const val AGENDA = "agenda"

    const val EDITOR = "editor"
    const val ARG_EVENT_ID = "eventId"
    const val ARG_DATE = "date"
    const val ARG_OCCURRENCE_START = "occurrenceStart"

    /** Which request of another app the screen shows — see `IncomingRequests`. */
    const val ARG_REQUEST = "request"

    const val SETTINGS = "settings"
    const val ABOUT = "about"
    const val CALENDARS = "calendars"
    const val DEVICE_IMPORT = "device_import"
    const val BACKUP = "backup"
    const val SEARCH = "search"
    const val BRIDGES = "bridges"
    private const val INCOMING_FILE = "incoming_file"
    const val INCOMING_FILE_PATTERN = "$INCOMING_FILE/{$ARG_REQUEST}"

    /** The day view; on today unless a date is given. */
    const val DAY_PATTERN = "$DAY?$ARG_DATE={$ARG_DATE}"

    fun day(dateEpochDay: Long): String = "$DAY?$ARG_DATE=$dateEpochDay"

    /** Full pattern (optional args) registered by the NavHost. */
    const val EDITOR_PATTERN =
        "$EDITOR?$ARG_EVENT_ID={$ARG_EVENT_ID}&$ARG_DATE={$ARG_DATE}&$ARG_OCCURRENCE_START={$ARG_OCCURRENCE_START}" +
            "&$ARG_REQUEST={$ARG_REQUEST}"

    /** Open the editor to create a new event, pre-filling the given day. */
    fun editorForNew(dateEpochDay: Long): String = "$EDITOR?$ARG_DATE=$dateEpochDay"

    /** Open the editor to edit an existing event's tapped occurrence. */
    fun editorForEdit(eventId: Long, occurrenceStartUtcMillis: Long): String =
        "$EDITOR?$ARG_EVENT_ID=$eventId&$ARG_OCCURRENCE_START=$occurrenceStartUtcMillis"

    /** Open the editor on the event another app asks to add. */
    fun editorForRequest(requestId: Long): String = "$EDITOR?$ARG_REQUEST=$requestId"

    /** Open the calendar file another app asks to open. */
    fun incomingFile(requestId: Long): String = "$INCOMING_FILE/$requestId"
}
