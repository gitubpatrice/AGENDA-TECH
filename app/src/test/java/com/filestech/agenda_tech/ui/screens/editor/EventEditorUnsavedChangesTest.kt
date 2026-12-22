package com.filestech.agenda_tech.ui.screens.editor

import com.filestech.agenda_tech.domain.model.Reminder
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * When leaving the editor asks "Discard changes?" (Patrice, 2026-12-19): only when something typed would
 * be lost. A form that asks for nothing would be a nuisance on every visit, and one that never asks loses
 * what was typed — the two failures are tested side by side.
 */
internal class EventEditorUnsavedChangesTest : EventEditorTestBase() {

    @Test
    fun `an event opened and left untouched leaves without a question`() = runTest(dispatcher) {
        seedEvent()
        reminderRepo.rows[1] = Reminder(id = 1, eventId = 10, minutesBefore = 15)
        val vm = viewModel(eventId = 10)
        testScheduler.advanceUntilIdle()

        assertThat(vm.state.value.isLoaded).isTrue()
        assertThat(vm.state.value.hasUnsavedChanges).isFalse()
    }

    @Test
    fun `a new event given only its defaults leaves without a question`() = runTest(dispatcher) {
        settingsRepo.update { it.copy(defaultReminderMinutes = 30) }
        val vm = viewModel()
        testScheduler.advanceUntilIdle()

        assertThat(vm.state.value.reminderMinutes).containsExactly(30)
        assertThat(vm.state.value.hasUnsavedChanges).isFalse()
    }

    @Test
    fun `a typed title, a moved hour or a removed reminder asks first`() = runTest(dispatcher) {
        seedEvent()
        reminderRepo.rows[1] = Reminder(id = 1, eventId = 10, minutesBefore = 15)

        val titled = viewModel(eventId = 10)
        testScheduler.advanceUntilIdle()
        titled.onTitleChange("Dentiste — Dr Martin")
        assertThat(titled.state.value.hasUnsavedChanges).isTrue()

        val moved = viewModel(eventId = 10)
        testScheduler.advanceUntilIdle()
        moved.onStartTimeChange(11, 0)
        assertThat(moved.state.value.hasUnsavedChanges).isTrue()

        val unreminded = viewModel(eventId = 10)
        testScheduler.advanceUntilIdle()
        unreminded.onRemoveReminder(15)
        assertThat(unreminded.state.value.hasUnsavedChanges).isTrue()
    }

    @Test
    fun `a field changed and changed back is no change`() = runTest(dispatcher) {
        seedEvent()
        val vm = viewModel(eventId = 10)
        testScheduler.advanceUntilIdle()

        vm.onTitleChange("Dentist")
        vm.onTitleChange("Dentiste")

        assertThat(vm.state.value.hasUnsavedChanges).isFalse()
    }

    @Test
    fun `what moves on its own is no change - an error shown is not typing`() = runTest(dispatcher) {
        val vm = viewModel()
        testScheduler.advanceUntilIdle()

        vm.onSave() // blank title: refused, and the error appears
        assertThat(vm.state.value.error).isEqualTo(EditorError.BLANK_TITLE)

        assertThat(vm.state.value.hasUnsavedChanges).isFalse()
    }

    @Test
    fun `a copy made by Duplicate is unsaved work`() = runTest(dispatcher) {
        seedEvent()
        val vm = viewModel(eventId = 10)
        testScheduler.advanceUntilIdle()

        vm.onDuplicate("Dentiste")

        assertThat(vm.state.value.isEditing).isFalse()
        assertThat(vm.state.value.hasUnsavedChanges).isTrue()
    }

    @Test
    fun `before the event is read there is nothing to lose`() = runTest(dispatcher) {
        seedEvent()
        val vm = viewModel(eventId = 10)
        // No advanceUntilIdle: the row is not read yet.

        assertThat(vm.state.value.isLoaded).isFalse()
        assertThat(vm.state.value.hasUnsavedChanges).isFalse()
    }
}
