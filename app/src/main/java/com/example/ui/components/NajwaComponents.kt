package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.model.DeleteConfirmTarget
import com.example.data.model.MeshTier
import com.example.data.model.ToastMessage
import com.example.data.model.ToastType
import com.example.data.model.TriMeshStatus
import com.example.ui.NegativeBalancePrompt
import com.example.ui.NotaPreviewData
import com.example.ui.theme.LocalNajwaColors
import com.example.ui.theme.MonoMetricStyle
import com.example.util.LedgerCalculator

@Composable
fun StudioCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun KpiMetricCard(
    title: String,
    valueText: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    testTag: String = "kpi_card"
) {
    Surface(
        modifier = modifier.testTag(testTag),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(accentColor.copy(alpha = 0.08f), Color.Transparent)
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = LocalNajwaColors.current.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = valueText,
                style = MonoMetricStyle.copy(fontSize = 20.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = LocalNajwaColors.current.mutedText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = color.copy(alpha = 0.15f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun DualDbStatusPill(
    mesh: TriMeshStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalNajwaColors.current
    val totalPending = mesh.clientPendingCount + mesh.localOutboxPending
    val (dotColor, shortLabel) = when (mesh.activeTier) {
        MeshTier.TIER_1_LOCAL -> {
            if (mesh.gasNode.online && totalPending == 0) ext.emerald to "2-DB Aktif"
            else if (totalPending > 0) ext.sky to "PC1 · $totalPending Antre"
            else ext.sky to "LAN · PC1"
        }
        MeshTier.TIER_2_GAS -> {
            if (totalPending > 0) ext.amber to "GAS · $totalPending Antre"
            else ext.amber to "GAS · Cloud"
        }
        MeshTier.OFFLINE_SANDBOX -> {
            if (totalPending > 0) ext.rose to "Offline ($totalPending)"
            else ext.mutedText to "Offline"
        }
    }
    Surface(
        modifier = modifier
            .heightIn(min = 36.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("dual_db_status_pill"),
        shape = CircleShape,
        color = dotColor.copy(alpha = 0.18f),
        border = BorderStroke(1.2.dp, dotColor.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = shortLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = dotColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalNajwaColors.current.mutedText
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    StudioCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = LocalNajwaColors.current.mutedText)
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = LocalNajwaColors.current.mutedText
            )
        }
    }
}

data class BarChartEntry(
    val label: String,
    val primaryValue: Long,
    val secondaryValue: Long,
    val primaryColor: Color,
    val secondaryColor: Color
)

@Composable
fun ComparisonBarCanvas(
    entries: List<BarChartEntry>,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val maxVal = (entries.maxOfOrNull { maxOf(it.primaryValue, it.secondaryValue) } ?: 1L).coerceAtLeast(1L)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
        ) {
            val h = size.height
            val w = size.width
            // Grid lines
            for (i in 0..3) {
                val y = h * (i / 3f)
                drawLine(gridColor.copy(alpha = 0.55f), Offset(0f, y), Offset(w, y), strokeWidth = 1f)
            }
            if (entries.isEmpty()) return@Canvas
            val groupW = w / entries.size.toFloat()
            val barW = (groupW * 0.28f).coerceAtMost(38f)
            entries.forEachIndexed { idx, item ->
                val centerX = groupW * idx + groupW / 2f
                val h1 = (item.primaryValue.toFloat() / maxVal.toFloat()) * (h - 12f)
                val h2 = (item.secondaryValue.toFloat() / maxVal.toFloat()) * (h - 12f)
                drawRoundRect(
                    color = item.primaryColor,
                    topLeft = Offset(centerX - barW - 3f, h - h1),
                    size = Size(barW, h1),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                drawRoundRect(
                    color = item.secondaryColor,
                    topLeft = Offset(centerX + 3f, h - h2),
                    size = Size(barW, h2),
                    cornerRadius = CornerRadius(6f, 6f)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            entries.forEach { e ->
                Text(
                    text = e.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = LocalNajwaColors.current.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun SearchablePickerField(
    label: String,
    selectedLabel: String,
    items: List<Pair<String, String>>, // id to display
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "searchable_picker"
) {
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    Box(modifier = modifier) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = {
                Icon(Icons.Default.ArrowDropDown, contentDescription = "Pilih $label")
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable {
                    query = ""
                    open = true
                }
        )
    }

    if (open) {
        val filtered = remember(query, items) {
            if (query.isBlank()) items
            else items.filter { it.second.contains(query, true) || it.first.contains(query, true) }
        }
        Dialog(onDismissRequest = { open = false }) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Pilih $label", style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = { open = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Tutup")
                        }
                    }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Cari nama atau kode...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("${testTag}_search")
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(filtered) { (id, display) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        onSelect(id)
                                        open = false
                                    }
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(display, style = MaterialTheme.typography.bodyMedium)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DeleteTombstoneDialog(
    target: DeleteConfirmTarget,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text("Hapus ${target.label}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Data \"${target.detail}\" akan ditandai terhapus (Tombstone Audit) di Server Pusat & Google Spreadsheet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalNajwaColors.current.mutedText
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Alasan penghapusan (wajib)") },
                    singleLine = false,
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tombstone_reason_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(reason.trim()) },
                enabled = reason.trim().length >= 3,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("confirm_tombstone_button")
            ) {
                Text("Hapus & Catat Audit")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("cancel_tombstone_button")) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun NegativeBalanceDialog(
    prompt: NegativeBalancePrompt,
    onDismiss: () -> Unit,
    onProceed: () -> Unit
) {
    val ext = LocalNajwaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                if (prompt.isBlockedByPlafon) Icons.Default.ErrorOutline else Icons.Default.WarningAmber,
                contentDescription = null,
                tint = if (prompt.isBlockedByPlafon) ext.rose else ext.amber
            )
        },
        title = {
            Text(if (prompt.isBlockedByPlafon) "Diblokir Plafon Saldo Negatif" else "Konfirmasi Saldo Kas Negatif")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Akun Kas: ${prompt.accountLabel}", style = MaterialTheme.typography.titleSmall)
                Text("Saldo Saat Ini: ${LedgerCalculator.formatRupiah(prompt.currentBalance)}", style = MaterialTheme.typography.bodySmall)
                Text(
                    "Proyeksi Setelah Transaksi: ${LedgerCalculator.formatRupiah(prompt.projectedBalance)}",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = ext.rose
                )
                Text(
                    "Plafon Maksimal Minus: ${LedgerCalculator.formatRupiah(prompt.plafon)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.mutedText
                )
                if (prompt.isBlockedByPlafon) {
                    Text(
                        "Transaksi melebihi batas plafon negatif perusahaan dan tidak dapat dilanjutkan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.rose
                    )
                } else {
                    Text(
                        "Saldo kas akan menjadi minus. Lanjutkan transaksi dengan persetujuan operator?",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            if (!prompt.isBlockedByPlafon) {
                Button(
                    onClick = onProceed,
                    colors = ButtonDefaults.buttonColors(containerColor = ext.amber),
                    modifier = Modifier.testTag("confirm_negative_balance_button")
                ) {
                    Text("Ya, Lanjutkan")
                }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.testTag("dismiss_negative_balance_button")) {
                Text(if (prompt.isBlockedByPlafon) "Tutup" else "Batalkan")
            }
        }
    )
}

@Composable
fun NotaPreviewDialog(
    data: NotaPreviewData,
    onDismiss: () -> Unit
) {
    val bmp = remember(data.bytes) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data.bytes, 0, data.bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) {
                sample *= 2
            }
            BitmapFactory.decodeByteArray(
                data.bytes,
                0,
                data.bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )?.asImageBitmap()
        }.getOrNull()
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(data.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_nota_preview")) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup Pratinjau")
                    }
                }
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = data.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 200.dp, max = 420.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                } else {
                    Text("Gambar nota tidak dapat didekode (${data.mimeType}).", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun ToastBannerOverlay(
    toast: ToastMessage?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalNajwaColors.current
    AnimatedVisibility(
        visible = toast != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier
    ) {
        if (toast != null) {
            val (bg, icon) = when (toast.type) {
                ToastType.SUCCESS -> ext.emerald to Icons.Default.CheckCircle
                ToastType.WARNING -> ext.amber to Icons.Default.WarningAmber
                ToastType.ERROR -> ext.rose to Icons.Default.ErrorOutline
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clickable(onClick = onDismiss)
                    .testTag("toast_banner"),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, bg.copy(alpha = 0.6f)),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(icon, contentDescription = null, tint = bg, modifier = Modifier.size(22.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(toast.title, style = MaterialTheme.typography.titleSmall, color = bg)
                        Text(toast.desc, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup Notifikasi", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun LogoutPendingDialog(
    prompt: com.example.ui.LogoutPendingPrompt,
    onDismiss: () -> Unit,
    onFlushFirst: () -> Unit,
    onDiscardAndLogout: (String) -> Unit
) {
    val ext = LocalNajwaColors.current
    var showConfirmDiscard by remember { mutableStateOf(false) }
    var confirmInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!prompt.isFlushing) onDismiss() },
        icon = { Icon(Icons.Default.WarningAmber, contentDescription = null, tint = ext.amber) },
        title = { Text("Ada ${prompt.pendingCount} perubahan belum terkirim") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Masih ada ${prompt.pendingCount} item di antrean sinkronisasi/nota sesi Anda yang belum diterima server.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (!prompt.errorMessage.isNullOrBlank()) {
                    Text(
                        prompt.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.rose
                    )
                }
                if (showConfirmDiscard) {
                    Text(
                        "Peringatan: seluruh perubahan yang belum terkirim akan dihapus permanen. Ketik HAPUS untuk mengonfirmasi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.rose
                    )
                    OutlinedTextField(
                        value = confirmInput,
                        onValueChange = { confirmInput = it },
                        label = { Text("Ketik HAPUS") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("logout_discard_confirm_input")
                    )
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onFlushFirst,
                    enabled = !prompt.isFlushing && prompt.canFlushOnline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("logout_flush_first_button")
                ) {
                    Text(if (prompt.isFlushing) "Mengirim antrean..." else "Kirim dulu")
                }
                if (!showConfirmDiscard) {
                    OutlinedButton(
                        onClick = { showConfirmDiscard = true },
                        enabled = !prompt.isFlushing,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.rose),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("logout_discard_step_button")
                    ) {
                        Text("Keluar & hapus (data hilang)")
                    }
                } else {
                    Button(
                        onClick = { onDiscardAndLogout(confirmInput) },
                        enabled = !prompt.isFlushing && confirmInput.trim() == "HAPUS",
                        colors = ButtonDefaults.buttonColors(containerColor = ext.rose),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("logout_discard_confirm_button")
                    ) {
                        Text("Konfirmasi Keluar & Hapus")
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !prompt.isFlushing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("logout_cancel_button")
                ) {
                    Text("Batal")
                }
            }
        }
    )
}

@Composable
fun ReauthDialog(
    prompt: com.example.ui.ReauthPromptState,
    usernameLabel: String,
    onDismiss: () -> Unit,
    onSubmitPassword: (String) -> Unit
) {
    val ext = LocalNajwaColors.current
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!prompt.isSubmitting) onDismiss() },
        icon = { Icon(Icons.Default.WarningAmber, contentDescription = null, tint = ext.amber) },
        title = { Text("Sesi Login Kedaluwarsa (HTTP 401)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    prompt.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.mutedText
                )
                Text(
                    "Akun aktif: $usernameLabel · Input layar Anda tetap tersimpan.",
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.sky
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Masukkan Password Ulang") },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reauth_password_input")
                )
                if (!prompt.errorMessage.isNullOrBlank()) {
                    Text(
                        prompt.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.rose
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmitPassword(password) },
                enabled = !prompt.isSubmitting && password.isNotBlank(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("reauth_submit_button")
            ) {
                Text(if (prompt.isSubmitting) "Memverifikasi..." else "Perbarui Sesi & Ulangi")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !prompt.isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("reauth_cancel_button")
            ) {
                Text("Batal")
            }
        }
    )
}

