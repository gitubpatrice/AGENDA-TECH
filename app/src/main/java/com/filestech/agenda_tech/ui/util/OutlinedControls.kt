package com.filestech.agenda_tech.ui.util

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/*
 * The buttons and chips whose outline is all that shows where to press.
 *
 * Material draws both with `outlineVariant`, the grey of the separators: 1.2:1 against the page in the dark
 * theme and 1.7:1 in the light one, where WCAG 1.4.11 asks 3:1. They take `outline`, like the text fields
 * next to them, and the separators stay light. `OutlinedControlsIsTheOnlySeamTest` keeps a screen from
 * going back to Material's own.
 */

/** A value one presses to change it: a date, a time. */
@Composable
fun ValueButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        border = if (enabled) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        } else {
            ButtonDefaults.outlinedButtonBorder(enabled = false)
        },
    ) { Text(text) }
}

/**
 * One choice among a few. The picked one is ringed in the accent colour: in the dark theme its fill is
 * 1.2:1 from the page, and beside outlined neighbours it would have been the one that shows least.
 */
@Composable
fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        modifier = modifier,
        enabled = enabled,
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outline,
            selectedBorderColor = MaterialTheme.colorScheme.primary,
            selectedBorderWidth = 1.dp,
        ),
    )
}
