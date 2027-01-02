package com.filestech.agenda_tech.system.incoming

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import org.junit.jupiter.api.Test

/** A request goes from the activity to one screen, once, and the lock only makes it wait. */
class IncomingRequestsTest {

    private val requests = IncomingRequests()
    private val first = IncomingRequest.CalendarFile(mockk<Uri>())
    private val second = IncomingRequest.CalendarFile(mockk<Uri>())

    private fun open(): Long = requests.pending.value!!.also(requests::onOpened).id

    @Test
    fun `waits until it is opened, then is given to its screen once`() {
        requests.offer(first)
        assertThat(requests.pending.value?.request).isSameInstanceAs(first)

        val id = open()

        assertThat(requests.pending.value).isNull()
        assertThat(requests.claim(id)).isSameInstanceAs(first)
        assertThat(requests.claim(id)).isNull()
    }

    @Test
    fun `a later request replaces the one still waiting`() {
        requests.offer(first)
        requests.offer(second)

        assertThat(requests.claim(open())).isSameInstanceAs(second)
        assertThat(requests.pending.value).isNull()
    }

    @Test
    fun `a request that arrives while another is being opened is not lost`() {
        requests.offer(first)
        val opening = requests.pending.value!!
        requests.offer(second)
        requests.onOpened(opening)

        assertThat(requests.pending.value?.request).isSameInstanceAs(second)
        assertThat(requests.claim(opening.id)).isSameInstanceAs(first)
    }

    @Test
    fun `the same file opened twice is two requests`() {
        requests.offer(first)
        val one = open()
        requests.offer(first)
        assertThat(open()).isNotEqualTo(one)
    }

    @Test
    fun `a screen brought back by a new process finds nothing, not the request of another`() {
        requests.offer(first)
        val routeOfTheOldProcess = open()

        val newProcess = IncomingRequests()
        newProcess.offer(second)
        newProcess.onOpened(newProcess.pending.value!!)

        assertThat(newProcess.claim(routeOfTheOldProcess)).isNull()
    }

    @Test
    fun `an id no request has answers nothing`() {
        requests.offer(first)
        open()
        assertThat(requests.claim(-1)).isNull()
    }
}
