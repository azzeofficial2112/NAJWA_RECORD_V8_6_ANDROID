package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.PendingNotaEntity
import com.example.data.local.RecoveryOutboxEntity
import com.example.data.repository.SyncRepository
import com.example.ui.NajwaUiState
import com.example.ui.NajwaViewModel
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.StudioCard
import com.example.ui.theme.LocalNajwaColors

private sealed interface CancelQueueTarget {
    data class Outbox(val item: RecoveryOutboxEntity) : CancelQueueTarget
    data class Nota(val item: PendingNotaEntity) : CancelQueueTarget
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QueueManagementScreen(
    state: NajwaUiState,
    viewModel: NajwaViewModel
) {
    val ext = LocalNajwaColors.current
    val session = state.session ?: return
    val currentActorKey = remember(session) {
        val idPart = session.username.ifBlank { session.userId }.trim().lowercase()
        "${session.role.name}:$idPart"
    }
    var cancelTarget by remember { mutableStateOf<CancelQueueTarget?>(null) }

    val totalCount = state.outboxItems.size + state.pendingNotaItems.size
    val problemCount = state.outboxItems.count { it.status != "CLIENT_PENDING" } +
        state.pendingNotaItems.count { it.status != "CLIENT_PENDING" }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Antrean Perubahan ($totalCount)",
                subtitle = "Payload sinkronisasi & lampiran nota yang ditahan atau gagal kirim di perangkat",
                trailing = {
                    OutlinedButton(
                        onClick = { viewModel.loadAllData(silent = false) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("queue_refresh_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Muat Ulang")
                    }
                }
            )
        }

        item {
            StudioCard {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill("Total Antrean: $totalCount", ext.sky)
                    StatusPill("Bermasalah: $problemCount", if (problemCount > 0) ext.rose else ext.emerald)
                    StatusPill("Sesi Aktif: $currentActorKey", ext.mutedText)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Item hanya dapat dikirim ulang oleh sesi pengguna (actorKey) yang sama. Item berstatus FAILED setelah 5x percobaan atau galat permanen (400/422) tidak menyumbat item lainnya.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.mutedText
                )
            }
        }

        if (totalCount == 0) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.CloudQueue,
                    title = "Antrean Perubahan Kosong",
                    description = "Seluruh perubahan data dan lampiran nota telah terkirim ke server."
                )
            }
        } else {
            if (state.outboxItems.isNotEmpty()) {
                item {
                    Text(
                        "Antrean Sinkronisasi Data (${state.outboxItems.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                items(state.outboxItems, key = { it.id }) { item ->
                    val statusColor = when (item.status) {
                        "CLIENT_PENDING" -> ext.amber
                        "CONFLICT" -> ext.amber
                        "FAILED", "BLOCKED", "UNREADABLE" -> ext.rose
                        else -> ext.mutedText
                    }
                    val sameActor = item.actorKey == currentActorKey
                    val canRetry = sameActor && item.status != "UNREADABLE" && !state.isSandbox

                    StudioCard(modifier = Modifier.testTag("queue_outbox_card_${item.id}")) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.operation, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Waktu: ${item.createdAt} · ID: ${item.id.take(16)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.mutedText
                                )
                            }
                            StatusPill(item.status, statusColor)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                "Percobaan: ${item.retryCount}/${SyncRepository.MAX_QUEUE_RETRIES}",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                "Aktor: ${item.actorKey.ifBlank { "-" }}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (sameActor) ext.emerald else ext.rose
                            )
                        }
                        if (item.lastError.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = statusColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    item.lastError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = statusColor
                                )
                            }
                        }
                        if (!sameActor) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Item milik sesi lain — tombol Ulangi dinonaktifkan demi integritas audit.",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.rose
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { viewModel.retryOutboxItem(item.id) },
                                enabled = canRetry && !state.isSyncing,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("retry_outbox_${item.id}")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Ulangi")
                            }
                            OutlinedButton(
                                onClick = { cancelTarget = CancelQueueTarget.Outbox(item) },
                                enabled = sameActor && !state.isSyncing,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.rose),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("cancel_outbox_${item.id}")
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Batalkan")
                            }
                        }
                    }
                }
            }

            if (state.pendingNotaItems.isNotEmpty()) {
                item {
                    Text(
                        "Antrean Unggah Lampiran Nota (${state.pendingNotaItems.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                items(state.pendingNotaItems, key = { it.uploadId }) { nota ->
                    val statusColor = when (nota.status) {
                        "CLIENT_PENDING" -> ext.amber
                        "CONFLICT" -> ext.amber
                        "FAILED", "BLOCKED", "UNREADABLE" -> ext.rose
                        else -> ext.mutedText
                    }
                    val sameActor = nota.actorKey == currentActorKey
                    val canRetry = sameActor && nota.status != "UNREADABLE" && !state.isSandbox

                    StudioCard(modifier = Modifier.testTag("queue_nota_card_${nota.uploadId}")) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Receipt, contentDescription = null, tint = ext.sky)
                                Column {
                                    Text("Nota ${nota.jenisNota} · ${nota.orderId}", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${nota.createdAt} · ${nota.fileName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.mutedText
                                    )
                                }
                            }
                            StatusPill(nota.status, statusColor)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                "Percobaan: ${nota.retryCount}/${SyncRepository.MAX_QUEUE_RETRIES}",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                "Aktor: ${nota.actorKey.ifBlank { "-" }}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (sameActor) ext.emerald else ext.rose
                            )
                        }
                        if (nota.lastError.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(nota.lastError, style = MaterialTheme.typography.bodySmall, color = statusColor)
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { viewModel.retryPendingNota(nota.uploadId) },
                                enabled = canRetry && !state.isSyncing,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("retry_nota_${nota.uploadId}")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Ulangi")
                            }
                            OutlinedButton(
                                onClick = { cancelTarget = CancelQueueTarget.Nota(nota) },
                                enabled = sameActor && !state.isSyncing,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.rose),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("cancel_nota_${nota.uploadId}")
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Batalkan")
                            }
                        }
                    }
                }
            }
        }
    }

    cancelTarget?.let { target ->
        val label = when (target) {
            is CancelQueueTarget.Outbox -> "${target.item.operation} (${target.item.createdAt})"
            is CancelQueueTarget.Nota -> "Nota ${target.item.jenisNota} · ${target.item.orderId}"
        }
        AlertDialog(
            onDismissRequest = { cancelTarget = null },
            icon = { Icon(Icons.Default.SyncProblem, contentDescription = null, tint = ext.rose) },
            title = { Text("Batalkan Item Antrean?") },
            text = {
                Text(
                    "Item \"$label\" akan dihapus permanen dari antrean lokal dan TIDAK akan dikirim ke server. Lanjutkan?",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (target) {
                            is CancelQueueTarget.Outbox -> viewModel.cancelOutboxItem(target.item.id)
                            is CancelQueueTarget.Nota -> viewModel.cancelPendingNota(target.item.uploadId)
                        }
                        cancelTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.rose),
                    modifier = Modifier.testTag("confirm_cancel_queue_item")
                ) {
                    Text("Ya, Hapus dari Antrean")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { cancelTarget = null },
                    modifier = Modifier.testTag("dismiss_cancel_queue_item")
                ) {
                    Text("Kembali")
                }
            }
        )
    }
}
