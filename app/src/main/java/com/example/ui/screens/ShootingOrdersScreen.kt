package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.example.data.model.DeleteEntity
import com.example.data.model.PortalRole
import com.example.data.model.ShootingOrderRecord
import com.example.data.model.ToastType
import com.example.ui.NajwaUiState
import com.example.ui.NajwaViewModel
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SearchablePickerField
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.StudioCard
import com.example.ui.theme.LocalNajwaColors
import com.example.ui.theme.MonoMetricStyle
import com.example.util.LedgerCalculator
import com.example.util.WibUtils
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShootingOrdersScreen(
    state: NajwaUiState,
    viewModel: NajwaViewModel
) {
    val ext = LocalNajwaColors.current
    var query by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") }
    var periodOnly by remember { mutableStateOf(true) }
    var editingOrder by remember { mutableStateOf<ShootingOrderRecord?>(null) }
    var showFormDialog by remember { mutableStateOf(false) }

    val canDelete = state.session?.role == PortalRole.OWNER_CEO || state.session?.role == PortalRole.TEKNISI_DEVELOPER

    val filtered = remember(state.activeShootingOrders, query, statusFilter, periodOnly, state.activePeriod) {
        state.activeShootingOrders.filter { o ->
            val matchPeriod = !periodOnly || o.tanggalOrder.startsWith(state.activePeriod)
            val matchStatus = statusFilter == "ALL" || o.statusPembayaran.equals(statusFilter, ignoreCase = true)
            val matchQuery = query.isBlank() ||
                o.namaCustomer.contains(query, true) ||
                o.kodeBoking.contains(query, true) ||
                o.lokasiAcara.contains(query, true)
            matchPeriod && matchStatus && matchQuery
        }
    }

    val totalOmzet = filtered.sumOf { it.totalHargaBoking }
    val totalDp = filtered.sumOf { it.dpPembayaran }
    val totalSisa = filtered.sumOf { it.sisaPembayaran }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingOrder = null
                    showFormDialog = true
                },
                modifier = Modifier.testTag("add_shooting_order_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Tambah Boking Shooting")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionHeader(
                    title = "1. Photo & Video Shooting",
                    subtitle = "Order boking klien, DP/Pelunasan & unggah nota bukti transfer"
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(
                        title = "Omzet Boking",
                        valueText = LedgerCalculator.formatRupiah(totalOmzet),
                        subtitle = "${filtered.size} order",
                        icon = Icons.Default.CameraAlt,
                        accentColor = ext.emerald,
                        modifier = Modifier.weight(1f),
                        testTag = "shooting_kpi_omzet"
                    )
                    KpiMetricCard(
                        title = "Sisa Piutang",
                        valueText = LedgerCalculator.formatRupiah(totalSisa),
                        subtitle = "Masuk: ${LedgerCalculator.formatRupiah(totalDp)}",
                        icon = Icons.Default.CheckCircle,
                        accentColor = if (totalSisa > 0) ext.amber else ext.emerald,
                        modifier = Modifier.weight(1f),
                        testTag = "shooting_kpi_piutang"
                    )
                }
            }

            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Cari nama pelanggan, kode boking, atau lokasi") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shooting_search_input")
                )
            }

            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = periodOnly,
                        onClick = { periodOnly = !periodOnly },
                        label = { Text(if (periodOnly) "Periode ${state.activePeriod}" else "Semua Periode") }
                    )
                    listOf("ALL" to "Semua", "LUNAS" to "Lunas", "DP" to "DP", "BELUM BAYAR" to "Belum Bayar").forEach { (key, lbl) ->
                        FilterChip(
                            selected = statusFilter == key,
                            onClick = { statusFilter = key },
                            label = { Text(lbl) }
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Default.CameraAlt,
                        title = "Belum Ada Order Shooting",
                        description = "Tekan tombol + untuk menambahkan order boking Photo & Video Shooting baru."
                    )
                }
            } else {
                items(filtered, key = { it.id }) { order ->
                    val statusColor = when (order.statusPembayaran.uppercase()) {
                        "LUNAS" -> ext.emerald
                        "DP" -> ext.amber
                        else -> ext.rose
                    }
                    StudioCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(order.namaCustomer, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${order.kodeBoking} · ${order.tanggalOrder} · ${order.lokasiAcara}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText
                                )
                            }
                            StatusPill(order.statusPembayaran, statusColor)
                        }
                        Spacer(Modifier.height(8.dp))
                        if (order.keteranganOrder.isNotBlank()) {
                            Text(order.keteranganOrder, style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(6.dp))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Total Boking", style = MaterialTheme.typography.labelMedium, color = ext.mutedText)
                                Text(LedgerCalculator.formatRupiah(order.totalHargaBoking), style = MonoMetricStyle)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Terbayar / DP", style = MaterialTheme.typography.labelMedium, color = ext.mutedText)
                                Text(LedgerCalculator.formatRupiah(order.dpPembayaran), style = MonoMetricStyle, color = ext.emerald)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Sisa", style = MaterialTheme.typography.labelMedium, color = ext.mutedText)
                                Text(
                                    LedgerCalculator.formatRupiah(order.sisaPembayaran),
                                    style = MonoMetricStyle,
                                    color = if (order.sisaPembayaran > 0) ext.rose else ext.mutedText
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (order.notaDpUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { viewModel.openNotaPreview("Nota DP — ${order.namaCustomer}", order.notaDpUrl) },
                                    modifier = Modifier.testTag("preview_nota_dp_${order.id}")
                                ) {
                                    Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Nota DP")
                                }
                            }
                            if (order.notaPelunasanUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { viewModel.openNotaPreview("Nota Pelunasan — ${order.namaCustomer}", order.notaPelunasanUrl) },
                                    modifier = Modifier.testTag("preview_nota_lunas_${order.id}")
                                ) {
                                    Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Nota Lunas")
                                }
                            }
                            if (order.sisaPembayaran > 0) {
                                Button(
                                    onClick = { viewModel.quickLunaskanOrder(order) },
                                    modifier = Modifier.testTag("lunaskan_order_${order.id}")
                                ) {
                                    Text("Lunaskan")
                                }
                            }
                            TextButton(
                                onClick = {
                                    editingOrder = order
                                    showFormDialog = true
                                },
                                modifier = Modifier.testTag("edit_order_${order.id}")
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Edit")
                            }
                            if (canDelete) {
                                IconButton(
                                    onClick = {
                                        viewModel.requestDelete(
                                            DeleteEntity.SHOOTING_ORDER,
                                            order.id,
                                            "Order Shooting",
                                            "${order.kodeBoking} — ${order.namaCustomer}"
                                        )
                                    },
                                    modifier = Modifier.testTag("delete_order_${order.id}")
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Order", tint = ext.rose)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFormDialog) {
        ShootingOrderFormDialog(
            state = state,
            viewModel = viewModel,
            existing = editingOrder,
            onDismiss = { showFormDialog = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShootingOrderFormDialog(
    state: NajwaUiState,
    viewModel: NajwaViewModel,
    existing: ShootingOrderRecord?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val orderKey = remember(existing) { existing?.id ?: "SHT-${System.currentTimeMillis().toString().takeLast(6)}" }

    var kodeBoking by remember { mutableStateOf(existing?.kodeBoking ?: "BKG-${orderKey.takeLast(4)}") }
    var tanggalOrder by remember { mutableStateOf(existing?.tanggalOrder ?: WibUtils.getTodayWIB()) }
    var namaCustomer by remember { mutableStateOf(existing?.namaCustomer ?: "") }
    var nomorTelpon by remember { mutableStateOf(existing?.nomorTelpon ?: "") }
    var lokasiAcara by remember { mutableStateOf(existing?.lokasiAcara ?: "") }
    var tanggalAcaraJam by remember { mutableStateOf(existing?.tanggalAcaraJam ?: "") }
    var keterangan by remember { mutableStateOf(existing?.keteranganOrder ?: "") }
    var hargaNormalStr by remember { mutableStateOf((existing?.hargaNormal ?: 0L).takeIf { it > 0 }?.toString() ?: "") }
    var totalHargaStr by remember { mutableStateOf((existing?.totalHargaBoking ?: 0L).takeIf { it > 0 }?.toString() ?: "") }
    var dpStr by remember { mutableStateOf((existing?.dpPembayaran ?: 0L).takeIf { it > 0 }?.toString() ?: "") }
    var idAkunKas by remember { mutableStateOf(existing?.idAkunKas ?: "KAS-PT-02") }
    var notaDpUrl by remember { mutableStateOf(existing?.notaDpUrl ?: "") }
    var notaPelunasanUrl by remember { mutableStateOf(existing?.notaPelunasanUrl ?: "") }

    var pendingUploadKind by remember { mutableStateOf("DP") }
    var cameraTempUri by remember { mutableStateOf<Uri?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            viewModel.uploadNotaUri(uri, orderKey, pendingUploadKind) { uploadedUrl ->
                if (pendingUploadKind == "DP") notaDpUrl = uploadedUrl else notaPelunasanUrl = uploadedUrl
            }
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.uploadNotaUri(uri, orderKey, pendingUploadKind) { uploadedUrl ->
                if (pendingUploadKind == "DP") notaDpUrl = uploadedUrl else notaPelunasanUrl = uploadedUrl
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = cameraTempUri
        if (success && uri != null) {
            viewModel.uploadNotaUri(uri, orderKey, pendingUploadKind) { uploadedUrl ->
                if (pendingUploadKind == "DP") notaDpUrl = uploadedUrl else notaPelunasanUrl = uploadedUrl
            }
        }
    }

    fun launchCamera(kind: String) {
        pendingUploadKind = kind
        runCatching {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, "cam_nota_${kind}_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            cameraTempUri = uri
            cameraLauncher.launch(uri)
        }.onFailure { err ->
            viewModel.showToast(
                "Kamera Tidak Tersedia",
                err.message ?: "Tidak dapat membuka aplikasi kamera di perangkat ini.",
                ToastType.ERROR
            )
        }
    }

    fun launchPhotoPicker(kind: String) {
        pendingUploadKind = kind
        runCatching {
            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }.onFailure { err ->
            viewModel.showToast("Galeri Gagal Dibuka", err.message ?: "Pemilih foto tidak tersedia.", ToastType.ERROR)
        }
    }

    fun launchPdfPicker(kind: String) {
        pendingUploadKind = kind
        runCatching {
            pdfPicker.launch(arrayOf("application/pdf"))
        }.onFailure { err ->
            viewModel.showToast("Pemilih PDF Gagal Dibuka", err.message ?: "Tidak ada pemilih berkas PDF.", ToastType.ERROR)
        }
    }

    val isUploadingNota = state.uploadingNotaKind != null
    val totalHarga = totalHargaStr.toLongOrNull() ?: 0L
    val dpVal = dpStr.toLongOrNull() ?: 0L
    val sisaVal = (totalHarga - dpVal).coerceAtLeast(0L)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (existing == null) "Order Boking Shooting Baru" else "Edit Order ${existing.kodeBoking}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Tutup") }
                }

                if (state.activeCustomers.isNotEmpty()) {
                    SearchablePickerField(
                        label = "Pilih Pelanggan Tersimpan (opsional)",
                        selectedLabel = namaCustomer.ifBlank { "Ketik atau pilih customer..." },
                        items = state.activeCustomers.map { it.id to "${it.namaCustomer} (${it.nomorTelpon})" },
                        onSelect = { cid ->
                            state.activeCustomers.firstOrNull { it.id == cid }?.let { c ->
                                namaCustomer = c.namaCustomer
                                if (c.nomorTelpon.isNotBlank()) nomorTelpon = c.nomorTelpon
                            }
                        },
                        testTag = "shooting_customer_picker"
                    )
                }

                OutlinedTextField(
                    value = namaCustomer,
                    onValueChange = { namaCustomer = it },
                    label = { Text("Nama Customer *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("shooting_customer_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nomorTelpon,
                        onValueChange = { nomorTelpon = it },
                        label = { Text("No. Telepon / WA") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = tanggalOrder,
                        onValueChange = { tanggalOrder = it },
                        label = { Text("Tgl Order (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = lokasiAcara,
                    onValueChange = { lokasiAcara = it },
                    label = { Text("Lokasi Acara") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("shooting_lokasi_input")
                )
                OutlinedTextField(
                    value = tanggalAcaraJam,
                    onValueChange = { tanggalAcaraJam = it },
                    label = { Text("Tanggal & Jam Acara") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = keterangan,
                    onValueChange = { keterangan = it },
                    label = { Text("Paket / Keterangan Order") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hargaNormalStr,
                        onValueChange = { hargaNormalStr = it.filter(Char::isDigit) },
                        label = { Text("Harga Normal") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = totalHargaStr,
                        onValueChange = { totalHargaStr = it.filter(Char::isDigit) },
                        label = { Text("Total Harga Deal *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("shooting_total_input")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dpStr,
                        onValueChange = { dpStr = it.filter(Char::isDigit) },
                        label = { Text("DP / Sudah Bayar") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("shooting_dp_input")
                    )
                    Column(
                        modifier = Modifier.weight(1f).padding(top = 6.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text("Sisa Tagihan", style = MaterialTheme.typography.labelMedium)
                        Text(
                            LedgerCalculator.formatRupiah(sisaVal),
                            style = MonoMetricStyle.copy(fontWeight = FontWeight.Bold),
                            color = if (sisaVal > 0) LocalNajwaColors.current.amber else LocalNajwaColors.current.emerald
                        )
                    }
                }

                SearchablePickerField(
                    label = "Akun Kas Penerimaan",
                    selectedLabel = state.activeKasAccounts.firstOrNull { it.idAkunKas == idAkunKas }
                        ?.let { "${it.idAkunKas} — ${it.namaAkunPerusahaan}" } ?: idAkunKas,
                    items = state.activeKasAccounts.map { it.idAkunKas to "${it.idAkunKas} — ${it.namaAkunPerusahaan}" },
                    onSelect = { idAkunKas = it },
                    testTag = "shooting_kas_picker"
                )

                // Nota DP & Pelunasan Upload Actions (Photo Picker, Camera, PDF)
                if (isUploadingNota) {
                    Column(
                        modifier = Modifier.fillMaxWidth().testTag("nota_upload_progress"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "Mengompresi & mengunggah Nota ${state.uploadingNotaKind}...",
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalNajwaColors.current.amber
                        )
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
                Text("Lampiran Nota DP", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { launchPhotoPicker("DP") }, enabled = !isUploadingNota) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Galeri")
                    }
                    OutlinedButton(onClick = { launchCamera("DP") }, enabled = !isUploadingNota, modifier = Modifier.testTag("camera_nota_dp_button")) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Kamera")
                    }
                    OutlinedButton(onClick = { launchPdfPicker("DP") }, enabled = !isUploadingNota) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("PDF")
                    }
                }
                if (notaDpUrl.isNotBlank()) {
                    Text("Nota DP terlampir", style = MaterialTheme.typography.bodySmall, color = LocalNajwaColors.current.emerald)
                }

                Text("Lampiran Nota Pelunasan", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { launchPhotoPicker("PELUNASAN") }, enabled = !isUploadingNota) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Galeri")
                    }
                    OutlinedButton(onClick = { launchCamera("PELUNASAN") }, enabled = !isUploadingNota, modifier = Modifier.testTag("camera_nota_lunas_button")) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Kamera")
                    }
                    OutlinedButton(onClick = { launchPdfPicker("PELUNASAN") }, enabled = !isUploadingNota) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("PDF")
                    }
                }
                if (notaPelunasanUrl.isNotBlank()) {
                    Text("Nota Pelunasan terlampir", style = MaterialTheme.typography.bodySmall, color = LocalNajwaColors.current.emerald)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Batal") }
                    Button(
                        onClick = {
                            viewModel.saveShootingOrder(
                                existingId = existing?.id,
                                kodeBoking = kodeBoking,
                                nomorTelpon = nomorTelpon,
                                tanggalOrder = tanggalOrder,
                                namaCustomer = namaCustomer.trim(),
                                lokasiAcara = lokasiAcara.trim(),
                                tanggalAcaraJam = tanggalAcaraJam.trim(),
                                keteranganOrder = keterangan.trim(),
                                hargaNormal = hargaNormalStr.toLongOrNull() ?: totalHarga,
                                totalHargaBoking = totalHarga,
                                dpPembayaran = dpVal,
                                idAkunKas = idAkunKas,
                                notaDpUrl = notaDpUrl,
                                notaPelunasanUrl = notaPelunasanUrl,
                                onDone = onDismiss
                            )
                        },
                        enabled = namaCustomer.isNotBlank() && totalHarga > 0L,
                        modifier = Modifier.testTag("save_shooting_order_button")
                    ) {
                        Text("Simpan Order")
                    }
                }
            }
        }
    }
}
