package com.filestech.agenda_tech.ui.screens.incoming

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.filestech.agenda_tech.R
import com.filestech.agenda_tech.domain.model.Calendar
import com.filestech.agenda_tech.domain.model.CalendarColor
import com.filestech.agenda_tech.domain.share.EventShare
import com.filestech.agenda_tech.domain.share.ShareSource
import com.filestech.agenda_tech.domain.usecase.ImportEventsUseCase
import com.filestech.agenda_tech.ui.ics.IcsResult
import com.filestech.agenda_tech.ui.ics.icsMessage
import com.filestech.agenda_tech.ui.util.EventRow
import com.filestech.agenda_tech.ui.util.EventRowDetail
import com.filestech.agenda_tech.ui.util.LocalAppNotices
import com.filestech.agenda_tech.ui.util.LocalDeviceZone
import com.filestech.agenda_tech.ui.util.displayName
import com.filestech.agenda_tech.ui.util.lightLineColor
import com.filestech.agenda_tech.ui.util.rememberAppLocale

/**
 * What a calendar file opened from another app holds, and the button that adds it. Nothing is written
 * before that button; leaving the screen leaves the agenda as it was.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncomingFileScreen(
    onBack: () -> Unit,
    viewModel: IncomingFileViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val importing by viewModel.importing.collectAsStateWithLifecycle()
    val result by viewModel.result.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val notices = LocalAppNotices.current

    LaunchedEffect(result, resources) {
        result?.let {
            notices.show(context, resources.icsMessage(it))
            viewModel.consumeResult()
            // A failed write leaves the file on screen, to try again.
            if (it is IcsResult.Imported) onBack()
        }
    }
    LaunchedEffect(state) {
        if (state == IncomingFileViewModel.UiState.Gone) onBack()
    }
    BackHandler(enabled = importing) { /* swallow: an import is in flight */ }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.incoming_file_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !importing) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.editor_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center,
        ) {
            when (val s = state) {
                IncomingFileViewModel.UiState.Loading -> CircularProgressIndicator()
                IncomingFileViewModel.UiState.Gone -> Unit
                is IncomingFileViewModel.UiState.Refused -> CenteredText(resources.icsMessage(s.reason))
                is IncomingFileViewModel.UiState.Ready ->
                    IncomingFileContent(s.preview, importing = importing, onImport = viewModel::import)
            }
        }
    }
}

/** Stateless, so it is tested without the file, the database or the lock. */
@Composable
internal fun IncomingFileContent(
    preview: ImportEventsUseCase.Preview,
    importing: Boolean,
    onImport: () -> Unit,
) {
    val notes = notesOf(preview)
    val adds = preview.added > 0
    if (preview.items.isEmpty()) {
        CenteredText((listOf(stringResource(R.string.incoming_file_empty)) + notes).joinToString("\n\n"))
        return
    }
    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(modifier = Modifier.weight(1f)) {
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    // Where the new ones go; the ones already in the agenda stay in their own calendar.
                    preview.calendar?.takeIf { adds }?.let {
                        HeaderText(stringResource(R.string.incoming_file_target, it.displayName()))
                    }
                    notes.forEach { HeaderText(it) }
                }
            }
            items(preview.items) { item ->
                IncomingEventRow(item, preview.calendar)
                HorizontalDivider(color = lightLineColor())
            }
        }
        // Everything is there already, as it is: each row says so, and there is nothing to agree to.
        if (!adds && preview.updated == 0) return@Column
        Button(
            onClick = onImport,
            enabled = !importing,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            val label = when {
                importing -> R.string.device_import_running
                adds && preview.updated > 0 -> R.string.incoming_file_add_and_update
                adds -> R.string.incoming_file_add
                else -> R.string.incoming_file_update
            }
            Text(stringResource(label))
        }
    }
}

@Composable
private fun notesOf(preview: ImportEventsUseCase.Preview): List<String> = buildList {
    // First: in a long list, the one event that takes another's place would go unseen.
    if (preview.updated > 0) {
        add(pluralStringResource(R.plurals.incoming_file_updates, preview.updated, preview.updated))
    }
    if (preview.firstDateOnly > 0) {
        add(pluralStringResource(R.plurals.incoming_file_first_date_only, preview.firstDateOnly, preview.firstDateOnly))
    }
    if (preview.cancelled > 0) {
        add(pluralStringResource(R.plurals.import_cancelled, preview.cancelled, preview.cancelled))
    }
}

@Composable
private fun IncomingEventRow(item: ImportEventsUseCase.Item, calendar: Calendar?) {
    val event = item.event
    EventRow(
        title = event.title,
        colorArgb = (event.colorOverride ?: calendar?.color ?: CalendarColor.DEFAULT).argb,
        onClick = null,
    ) {
        EventRowDetail(whenLine(ShareSource(event, event.startUtcMillis, event.endUtcMillis)), maxLines = 2)
        event.location?.takeIf { it.isNotBlank() }?.let { EventRowDetail(it, maxLines = 2) }
        if (event.isRecurring) EventRowDetail(stringResource(R.string.incoming_file_repeats))
        event.description?.takeIf { it.isNotBlank() }?.let { EventRowDetail(it.trim(), small = true, maxLines = 4) }
        item.before?.let { before ->
            Text(
                text = if (item.isUnchanged) {
                    stringResource(R.string.incoming_file_same)
                } else {
                    stringResource(R.string.incoming_file_replaces, beforeLine(item, before))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * What the agenda shows today in the place of [item]: its title, its day and hours, its place when the file
 * changes it — and that it repeats, when the file makes one event of a whole series or changes its dates.
 */
@Composable
private fun beforeLine(item: ImportEventsUseCase.Item, before: ShareSource): String = buildList {
    add(before.event.title)
    add(whenLine(before))
    before.event.location?.takeIf { it.isNotBlank() && it != item.event.location }?.let(::add)
    if (before.event.isRecurring && before.event.id == item.event.id && !item.event.isRecurring) {
        add(stringResource(R.string.incoming_file_repeats))
    }
    if (item.repeatsDifferently) add(stringResource(R.string.incoming_file_other_dates))
}.joinToString(" · ")

@Composable
private fun whenLine(source: ShareSource): String = EventShare.whenLine(
    source = source,
    deviceZone = LocalDeviceZone.current,
    locale = rememberAppLocale(),
    allDayLabel = stringResource(R.string.month_all_day),
)

@Composable
private fun HeaderText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

@Composable
private fun CenteredText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(32.dp),
    )
}
