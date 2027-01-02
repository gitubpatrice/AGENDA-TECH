package com.filestech.agenda_tech.system.incoming

import android.net.Uri
import com.filestech.agenda_tech.domain.incoming.EventDraft
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/** What the app is asked from outside. Shown to the user first, always: nothing is written on arrival. */
sealed interface IncomingRequest {
    /** A calendar file to open. */
    data class CalendarFile(val uri: Uri) : IncomingRequest

    /** An event to fill the editor with, as it was sent: the editor keeps it, to fill its form again after the process died. */
    data class NewEvent(val sent: EventDraft.Raw) : IncomingRequest

    /** A day to look at: one tapped in the month widget. */
    data class OpenDay(val date: LocalDate) : IncomingRequest
}

/**
 * Carries a request from the activity that receives it to the screen that shows it, across the lock.
 *
 * The activity [offer]s it whatever the lock says; the app's content, which is out of composition while
 * locked, reads [pending] once it is back. So a file opened from a mail app waits behind the PIN, and
 * nothing of it is read before.
 *
 * A screen receives its request by the id in its route ([claim]), once. An id that answers to nothing is a
 * screen brought back after the process died, when the other app's permission to read its file died too.
 */
@Singleton
class IncomingRequests @Inject constructor() {

    data class Pending(val id: Long, val request: IncomingRequest)

    private val _pending = MutableStateFlow<Pending?>(null)
    val pending: StateFlow<Pending?> = _pending.asStateFlow()

    /**
     * Random start: a route survives the process, its request does not. Counted from 1, the first request of
     * the next process would be handed to the screen brought back from the previous one.
     */
    private var lastId = Random.nextLong(Long.MAX_VALUE / 2)
    private var opened: Pending? = null

    /** A later request replaces one still waiting: the user has just asked for it. */
    @Synchronized
    fun offer(request: IncomingRequest) {
        _pending.value = Pending(++lastId, request)
    }

    /** The screen of [pending] is being opened: it is no longer waiting. */
    @Synchronized
    fun onOpened(pending: Pending) {
        opened = pending
        _pending.compareAndSet(pending, null)
    }

    @Synchronized
    fun claim(id: Long): IncomingRequest? =
        opened?.takeIf { it.id == id }?.request?.also { opened = null }
}
