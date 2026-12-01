@file:OptIn(ExperimentalLayoutApi::class)

package com.packatrack.feature.common.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.packatrack.core.model.Carrier
import com.packatrack.feature.common.R

/**
 * A yes/no question before an action that cannot be undone. [destructive] colours the confirm
 * button with the error colour so it does not read as the safe default.
 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = if (destructive) {
                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.textButtonColors()
                },
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/**
 * The courier part of an "enter a tracking number" dialog: the auto-detected courier with a
 * "Change" link, or a chip per courier when nothing was detected (or the user asked to choose).
 *
 * Shared by the add-parcel and add-courier dialogs so both behave and look the same.
 *
 * @param detected couriers the number was recognised as, best match first.
 * @param selected the chip shown as selected.
 * @param hasInput whether a number has been typed; with no input and no detection only
 *   [idleHint] (if any) is shown.
 * @param showManual whether the user asked to pick the courier themselves.
 */
@Composable
fun CourierPicker(
    detected: List<Carrier>,
    selected: Carrier?,
    hasInput: Boolean,
    showManual: Boolean,
    onShowManual: () -> Unit,
    onToggle: (Carrier) -> Unit,
    modifier: Modifier = Modifier,
    idleHint: String? = null,
) {
    when {
        detected.isNotEmpty() && !showManual -> Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.CloudSync,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.auto_detected, detected.joinToString(" + ") { it.displayName }),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                // Takes the leftover width and wraps, so a long courier list never pushes the
                // button off a narrow dialog.
                modifier = Modifier.weight(1f),
            )
            // Default TextButton size keeps the 48dp touch target.
            TextButton(onClick = onShowManual) {
                Text(stringResource(R.string.change_courier), style = MaterialTheme.typography.labelLarge)
            }
        }

        hasInput || showManual -> Column(modifier) {
            Text(
                stringResource(
                    if (detected.isEmpty() && !showManual) R.string.courier_not_recognized else R.string.select_courier,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Carrier.entries.forEach { carrier ->
                    FilterChip(
                        selected = selected == carrier,
                        onClick = { onToggle(carrier) },
                        label = { Text(carrier.displayName) },
                    )
                }
            }
        }

        idleHint != null -> Text(
            idleHint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier,
        )
    }
}

/**
 * Puts [text] on the clipboard and confirms with a toast. Android 13+ shows its own clipboard
 * confirmation, so the toast is skipped there to avoid announcing the copy twice.
 */
fun copyToClipboard(context: Context, label: String, text: String, confirmation: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    if (android.os.Build.VERSION.SDK_INT < 33) {
        Toast.makeText(context, confirmation, Toast.LENGTH_SHORT).show()
    }
}
