package com.lumina.gallery

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun SearchStorageCard(
    storage: DeviceStorageState,
    modifier: Modifier = Modifier,
    onCleanup: ((CleanupCategory) -> Unit)? = null,
    onFindDuplicates: (() -> Unit)? = null,
    onOpenSettings: () -> Boolean
) {
    var showDetails by rememberSaveable { mutableStateOf(false) }
    Card(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            val stacked = maxWidth < 280.dp || LocalDensity.current.fontScale > 1.3f
            val manageButton: @Composable () -> Unit = {
                OutlinedButton(onClick = { showDetails = true }) {
                    Text(stringResource(R.string.storage_manage), textAlign = TextAlign.Center)
                }
            }
            if (stacked) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StorageSummary(storage, Modifier.fillMaxWidth())
                    Box(Modifier.align(Alignment.End)) { manageButton() }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StorageSummary(storage, Modifier.weight(1f))
                    manageButton()
                }
            }
        }
    }
    if (showDetails) {
        StorageDetails(
            storage, onDismiss = { showDetails = false }, onOpenSettings = onOpenSettings,
            onCleanup = onCleanup?.let { cleanup -> { category -> showDetails = false; cleanup(category) } },
            onFindDuplicates = onFindDuplicates?.let { find -> { showDetails = false; find() } }
        )
    }
}

@Composable
private fun StorageSummary(storage: DeviceStorageState, modifier: Modifier) {
    val context = LocalContext.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.device_storage),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall
        )
        if (storage is DeviceStorageState.Available) {
            Box(Modifier.clearAndSetSemantics {}) {
                LinearProgressIndicator(
                    progress = { storage.usedFraction },
                    modifier = Modifier.fillMaxWidth().height(5.dp),
                    gapSize = 0.dp,
                    drawStopIndicator = {}
                )
            }
        }
        Text(
            when (storage) {
                is DeviceStorageState.Available -> stringResource(
                    R.string.storage_used_of_total,
                    Formatter.formatShortFileSize(context, storage.usedBytes),
                    Formatter.formatShortFileSize(context, storage.totalBytes)
                )
                else -> storageStatus(storage)
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StorageDetails(
    storage: DeviceStorageState, onDismiss: () -> Unit, onOpenSettings: () -> Boolean,
    onCleanup: ((CleanupCategory) -> Unit)?, onFindDuplicates: (() -> Unit)?
) {
    val context = LocalContext.current
    var settingsUnavailable by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        PreferLuminaDialogRefreshRate()
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                stringResource(R.string.device_storage),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge
            )
            if (storage is DeviceStorageState.Available) {
                listOf(
                    R.string.storage_total to storage.totalBytes,
                    R.string.storage_used to storage.usedBytes,
                    R.string.storage_available to storage.availableBytes
                ).forEach { (label, bytes) ->
                    Row(
                        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            Formatter.formatShortFileSize(context, bytes),
                            Modifier.weight(1f),
                            textAlign = TextAlign.End,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            } else {
                Text(storageStatus(storage), style = MaterialTheme.typography.bodyMedium)
            }
            Button(onClick = { settingsUnavailable = !onOpenSettings() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.storage_open_settings), textAlign = TextAlign.Center)
            }
            if (settingsUnavailable) {
                Text(stringResource(R.string.storage_settings_unavailable), color = MaterialTheme.colorScheme.error)
            }
            if (onCleanup != null || onFindDuplicates != null) {
                HorizontalDivider()
                Text("Storage cleanup", style = MaterialTheme.typography.titleMedium)
                if (onCleanup != null) CleanupCategory.entries.forEach { category ->
                    OutlinedButton(onClick = { onCleanup(category) }, modifier = Modifier.fillMaxWidth()) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(category.label)
                            Text(category.description, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                        }
                    }
                }
                if (onFindDuplicates != null) OutlinedButton(onClick = onFindDuplicates, modifier = Modifier.fillMaxWidth()) {
                    Text("Find exact duplicates")
                }
            }
        }
    }
}

@Composable
private fun storageStatus(storage: DeviceStorageState): String =
    stringResource(if (storage == DeviceStorageState.Loading) R.string.storage_loading else R.string.storage_unavailable)
