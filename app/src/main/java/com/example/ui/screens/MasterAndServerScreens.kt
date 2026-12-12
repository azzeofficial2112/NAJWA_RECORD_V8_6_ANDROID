package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.BuildConfig
import com.example.data.AppConstants
import com.example.data.local.NajwaPreferences
import com.example.data.model.DatabaseMode
import com.example.data.model.DeleteEntity
import com.example.data.model.Division
import com.example.data.model.Employee
import com.example.data.model.MasterCustomerRecord
import com.example.data.model.MasterKasPerusahaanRecord
import com.example.data.model.PortalRole
import com.example.ui.NajwaUiState
import com.example.ui.NajwaViewModel
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SearchablePickerField
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.StudioCard
import com.example.ui.theme.LocalNajwaColors
import com.example.ui.theme.MonoMetricStyle
import com.example.util.LedgerCalculator

@Composable
fun MasterKaryawanScreen(state: NajwaUiState, viewModel: NajwaViewModel) {
    val ext = LocalNajwaColors.current
    var editing by remember { mutableStateOf<Employee?>(null) }
    var showForm by remember { mutableStateOf(false) }
    val canDelete = state.session?.role == PortalRole.OWNER_CEO || state.session?.role == PortalRole.TEKNISI_DEVELOPER

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = null; showForm = true }, modifier = Modifier.testTag("add_emp_fab")) {
                Icon(Icons.Default.Add, contentDescription = "Tambah Karyawan")
            }
        }
    ) { inner ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(inner), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SectionHeader("Master Karyawan (${state.activeEmployees.size})", "Direktori personel, divisi, dan akun kas internal") }
            if (state.activeEmployees.isEmpty()) {
                item { EmptyStateCard(Icons.Default.Groups, "Belum Ada Karyawan", "Tekan + untuk menambahkan personel baru.") }
            } else {
                items(state.activeEmployees, key = { it.id }) { emp ->
                    StudioCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${emp.nama} (${emp.id})", style = MaterialTheme.typography.titleMedium)
                                Text("${emp.jabatan} · ${LedgerCalculator.getDivisionName(emp.divisiId, state.activeDivisions)}", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                                Text("Akun Kas: ${emp.akunKas.ifBlank { "NJKAS-${emp.id}" }} · HP: ${emp.noHp.ifBlank { "-" }}", style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { editing = emp; showForm = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit Karyawan") }
                            if (canDelete) {
                                IconButton(onClick = { viewModel.requestDelete(DeleteEntity.KARYAWAN, emp.id, "Karyawan", emp.nama) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Karyawan", tint = ext.rose)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showForm) {
        var nama by remember { mutableStateOf(editing?.nama ?: "") }
        var jabatan by remember { mutableStateOf(editing?.jabatan ?: "") }
        var divisiId by remember { mutableStateOf(editing?.divisiId ?: state.activeDivisions.firstOrNull()?.id ?: "NJO00A1") }
        var status by remember { mutableStateOf(editing?.status ?: "Tetap") }
        var noHp by remember { mutableStateOf(editing?.noHp ?: "") }
        Dialog(onDismissRequest = { showForm = false }) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (editing == null) "Tambah Karyawan" else "Edit ${editing!!.nama}", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = nama, onValueChange = { nama = it }, label = { Text("Nama Lengkap *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = jabatan, onValueChange = { jabatan = it }, label = { Text("Jabatan *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (state.activeDivisions.isNotEmpty()) {
                        SearchablePickerField(
                            label = "Divisi",
                            selectedLabel = LedgerCalculator.getDivisionName(divisiId, state.activeDivisions),
                            items = state.activeDivisions.map { it.id to "${it.kode} — ${it.nama}" },
                            onSelect = { divisiId = it }
                        )
                    }
                    OutlinedTextField(value = status, onValueChange = { status = it }, label = { Text("Status Kerja") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = noHp, onValueChange = { noHp = it }, label = { Text("No. HP / WA") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showForm = false }) { Text("Batal") }
                        Button(
                            onClick = {
                                viewModel.upsertEmployee(editing?.id, nama.trim(), jabatan.trim(), divisiId, status.trim(), noHp.trim()) {
                                    showForm = false
                                }
                            },
                            enabled = nama.isNotBlank() && jabatan.isNotBlank()
                        ) { Text("Simpan") }
                    }
                }
            }
        }
    }
}

@Composable
fun MasterDivisiScreen(state: NajwaUiState, viewModel: NajwaViewModel) {
    val ext = LocalNajwaColors.current
    var editing by remember { mutableStateOf<Division?>(null) }
    var showForm by remember { mutableStateOf(false) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = null; showForm = true }) { Icon(Icons.Default.Add, contentDescription = "Tambah Divisi") }
        }
    ) { inner ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(inner), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SectionHeader("Master Divisi (${state.activeDivisions.size})", "Unit operasional & pimpinan divisi") }
            items(state.activeDivisions, key = { it.id }) { div ->
                StudioCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${div.kode} — ${div.nama}", style = MaterialTheme.typography.titleMedium)
                            Text("Kepala: ${div.kepala} · Unit: ${div.jenisUnit}", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                        }
                        IconButton(onClick = { editing = div; showForm = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit Divisi") }
                        IconButton(onClick = { viewModel.requestDelete(DeleteEntity.DIVISI, div.id, "Divisi", div.nama) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Divisi", tint = ext.rose)
                        }
                    }
                }
            }
        }
    }

    if (showForm) {
        var kode by remember { mutableStateOf(editing?.kode ?: "") }
        var nama by remember { mutableStateOf(editing?.nama ?: "") }
        var kepala by remember { mutableStateOf(editing?.kepala ?: "") }
        var jenis by remember { mutableStateOf(editing?.jenisUnit ?: "Operasional") }
        Dialog(onDismissRequest = { showForm = false }) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (editing == null) "Tambah Divisi" else "Edit Divisi", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = kode, onValueChange = { kode = it }, label = { Text("Kode Divisi *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = nama, onValueChange = { nama = it }, label = { Text("Nama Divisi *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = kepala, onValueChange = { kepala = it }, label = { Text("Kepala Divisi") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = jenis, onValueChange = { jenis = it }, label = { Text("Jenis Unit") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showForm = false }) { Text("Batal") }
                        Button(onClick = { viewModel.upsertDivision(editing?.id, kode.trim(), nama.trim(), kepala.trim(), jenis.trim()) { showForm = false } }, enabled = kode.isNotBlank() && nama.isNotBlank()) { Text("Simpan") }
                    }
                }
            }
        }
    }
}

@Composable
fun MasterAkunKasKruScreen(state: NajwaUiState) {
    val ext = LocalNajwaColors.current
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SectionHeader("Master Akun Kas Kru", "Rekening internal pencairan honor & kas bon per personel") }
        items(state.ledgerRows, key = { it.employee.id }) { row ->
            StudioCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(row.employee.akunKas.ifBlank { "NJKAS-${row.employee.id}" }, style = MonoMetricStyle, color = ext.sky)
                        Text("${row.employee.nama} · ${row.divisiNama}", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(LedgerCalculator.formatRupiah(row.saldoAkhir), style = MonoMetricStyle, color = if (row.saldoAkhir >= 0) ext.emerald else ext.rose)
                }
            }
        }
    }
}

@Composable
fun MasterCustomerScreen(state: NajwaUiState, viewModel: NajwaViewModel) {
    val ext = LocalNajwaColors.current
    var editing by remember { mutableStateOf<MasterCustomerRecord?>(null) }
    var showForm by remember { mutableStateOf(false) }

    Scaffold(floatingActionButton = {
        FloatingActionButton(onClick = { editing = null; showForm = true }) { Icon(Icons.Default.Add, contentDescription = "Tambah Customer") }
    }) { inner ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(inner), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SectionHeader("Master Customer (${state.activeCustomers.size})", "Direktori pelanggan studio") }
            if (state.activeCustomers.isEmpty()) {
                item { EmptyStateCard(Icons.Default.People, "Belum Ada Customer", "Pelanggan tersimpan otomatis saat input boking atau melalui tombol +.") }
            } else {
                items(state.activeCustomers, key = { it.id }) { c ->
                    StudioCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(c.namaCustomer, style = MaterialTheme.typography.titleMedium)
                                Text("Telp: ${c.nomorTelpon.ifBlank { "-" }} · ${c.catatanPelanggan}", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                            }
                            IconButton(onClick = { editing = c; showForm = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit Customer") }
                            IconButton(onClick = { viewModel.requestDelete(DeleteEntity.CUSTOMER, c.id, "Customer", c.namaCustomer) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Customer", tint = ext.rose)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showForm) {
        var nama by remember { mutableStateOf(editing?.namaCustomer ?: "") }
        var telp by remember { mutableStateOf(editing?.nomorTelpon ?: "") }
        var catatan by remember { mutableStateOf(editing?.catatanPelanggan ?: "") }
        Dialog(onDismissRequest = { showForm = false }) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (editing == null) "Tambah Customer" else "Edit Customer", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = nama, onValueChange = { nama = it }, label = { Text("Nama Customer *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = telp, onValueChange = { telp = it }, label = { Text("Nomor Telepon") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = catatan, onValueChange = { catatan = it }, label = { Text("Catatan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showForm = false }) { Text("Batal") }
                        Button(onClick = { viewModel.upsertCustomer(editing?.id, nama.trim(), telp.trim(), catatan.trim()) { showForm = false } }, enabled = nama.isNotBlank()) { Text("Simpan") }
                    }
                }
            }
        }
    }
}

@Composable
fun MasterKasPerusahaanScreen(state: NajwaUiState, viewModel: NajwaViewModel) {
    val ext = LocalNajwaColors.current
    var editing by remember { mutableStateOf<MasterKasPerusahaanRecord?>(null) }
    var showForm by remember { mutableStateOf(false) }

    Scaffold(floatingActionButton = {
        FloatingActionButton(onClick = { editing = null; showForm = true }) { Icon(Icons.Default.Add, contentDescription = "Tambah Akun Kas PT") }
    }) { inner ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(inner), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SectionHeader("Master Kas Perusahaan (${state.activeKasAccounts.size})", "Akun kas tunai, rekening bank & QRIS studio") }
            items(state.activeKasAccounts, key = { it.idAkunKas }) { acc ->
                val bal = state.kasBalances[acc.idAkunKas] ?: acc.saldoAwal
                StudioCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${acc.idAkunKas} · ${acc.namaAkunPerusahaan}", style = MaterialTheme.typography.titleMedium)
                            Text("${acc.jenisAkun} · ${acc.divisiTerkait}", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                            Text("Saldo Awal: ${LedgerCalculator.formatRupiah(acc.saldoAwal)} · Saldo Berjalan: ${LedgerCalculator.formatRupiah(bal)}", style = MonoMetricStyle, color = if (bal >= 0) ext.emerald else ext.rose)
                        }
                        IconButton(onClick = { editing = acc; showForm = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit Kas PT") }
                        IconButton(onClick = { viewModel.requestDelete(DeleteEntity.KAS_PERUSAHAAN, acc.idAkunKas, "Akun Kas PT", acc.namaAkunPerusahaan) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Kas PT", tint = ext.rose)
                        }
                    }
                }
            }
        }
    }

    if (showForm) {
        var nama by remember { mutableStateOf(editing?.namaAkunPerusahaan ?: "") }
        var jenis by remember { mutableStateOf(editing?.jenisAkun ?: "Kas Tunai") }
        var divisi by remember { mutableStateOf(editing?.divisiTerkait ?: "Semua Divisi") }
        var saldoAwalStr by remember { mutableStateOf((editing?.saldoAwal ?: 0L).toString()) }
        var ket by remember { mutableStateOf(editing?.keteranganPenggunaan ?: "") }
        Dialog(onDismissRequest = { showForm = false }) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (editing == null) "Tambah Akun Kas PT" else "Edit ${editing!!.idAkunKas}", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = nama, onValueChange = { nama = it }, label = { Text("Nama Akun *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = jenis, onValueChange = { jenis = it }, label = { Text("Jenis Akun") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = divisi, onValueChange = { divisi = it }, label = { Text("Divisi Terkait") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = saldoAwalStr, onValueChange = { saldoAwalStr = it.filter { c -> c.isDigit() || c == '-' } }, label = { Text("Saldo Awal (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = ket, onValueChange = { ket = it }, label = { Text("Keterangan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showForm = false }) { Text("Batal") }
                        Button(onClick = { viewModel.upsertKasPerusahaan(editing?.idAkunKas, nama.trim(), jenis.trim(), divisi.trim(), saldoAwalStr.toLongOrNull() ?: 0L, ket.trim()) { showForm = false } }, enabled = nama.isNotBlank()) { Text("Simpan") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServerAndDbScreen(state: NajwaUiState, viewModel: NajwaViewModel) {
    val ext = LocalNajwaColors.current
    var lanUrl by remember(state.settings.lanServerUrl) { mutableStateOf(state.settings.lanServerUrl) }
    var gasUrl by remember(state.settings.gasWebAppUrl) { mutableStateOf(state.settings.gasWebAppUrl) }
    var dbMode by remember(state.settings.activeDbMode) { mutableStateOf(state.settings.activeDbMode) }
    var plafonStr by remember(state.pengaturan) { mutableStateOf(state.plafonSaldoNegatif.toString()) }
    var konfirmasiNegatif by remember(state.pengaturan) { mutableStateOf(state.konfirmasiSaldoNegatifAktif) }
    var namaPt by remember(state.pengaturan) {
        mutableStateOf(state.pengaturan.firstOrNull { it.kunci == "NAMA_PERUSAHAAN" }?.nilai ?: "Najwa Record Production")
    }

    var pendingRestoreUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val isOwnerOrTech = state.session?.role == PortalRole.OWNER_CEO || state.session?.role == PortalRole.TEKNISI_DEVELOPER

    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && isOwnerOrTech) pendingRestoreUri = uri
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader("Server Pusat & Sinkronisasi 2-Database", state.triMeshStatus.bannerText)
        }
        item {
            StudioCard {
                Text("Status Node & Circuit Breaker", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                listOf(state.triMeshStatus.localNode, state.triMeshStatus.gasNode).forEach { node ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(node.label, style = MaterialTheme.typography.bodyMedium)
                            Text("Circuit: ${node.circuit} · Latency: ${node.latencyMs}ms", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                            if (!node.lastError.isNullOrBlank()) Text(node.lastError, style = MaterialTheme.typography.bodySmall, color = ext.rose)
                        }
                        StatusPill(if (node.online) "Online" else "Offline", if (node.online) ext.emerald else ext.rose)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Outbox Server: ${state.triMeshStatus.localOutboxPending} pending, ${state.triMeshStatus.localOutboxFailed} gagal · Antrean HP: ${state.triMeshStatus.clientPendingCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.mutedText
                )
            }
        }
        item {
            val lanTrim = lanUrl.trim()
            val lanValid = lanTrim.isEmpty() ||
                NajwaPreferences.normalizeServerBaseUrl(lanTrim).isNotBlank()
            val gasTrim = gasUrl.trim()
            val gasValid = gasTrim.isEmpty() ||
                NajwaPreferences.getSafeGasEndpointUrl(gasTrim) != null

            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Atur LAN PC 1 & Cloud GAS", style = MaterialTheme.typography.titleMedium)
                    StatusPill("Sesi sessionToken", ext.emerald)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Akses jarak jauh memakai sessionToken hasil login terverifikasi tanpa menyimpan API Secret di perangkat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.mutedText
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = lanUrl,
                    onValueChange = { lanUrl = it },
                    label = { Text("Alamat Komputer Kasir / PC 1") },
                    placeholder = { Text("http://192.168.1.40:3000") },
                    isError = !lanValid,
                    supportingText = {
                        if (!lanValid) {
                            Text("Format belum tepat. Sertakan http:// di depan IP, misalnya http://192.168.1.40:3000")
                        } else {
                            Text("Default studio: ${BuildConfig.DEFAULT_LAN_SERVER_URL}")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("server_lan_url_input")
                )
                if (!lanValid && !lanTrim.startsWith("http://", true) && !lanTrim.startsWith("https://", true)) {
                    TextButton(
                        onClick = { lanUrl = "http://$lanTrim" },
                        modifier = Modifier.testTag("server_fix_lan_scheme_btn")
                    ) {
                        Text("Perbaiki otomatis menjadi http://$lanTrim")
                    }
                }
                if (lanTrim.startsWith("http://", ignoreCase = true)) {
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        color = ext.amberContainer.copy(alpha = 0.25f),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, ext.amber.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "Peringatan Keamanan: Alamat LAN memakai http:// tanpa enkripsi. Aplikasi membatasi HTTP hanya ke host terdaftar (192.168.1.40 / loopback). Gunakan HTTPS di jaringan produksi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.amber,
                            modifier = Modifier.fillMaxWidth().padding(10.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = gasUrl,
                    onValueChange = { gasUrl = it },
                    label = { Text("Link Web App Google Sheets (GAS)") },
                    placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                    isError = !gasValid,
                    supportingText = {
                        if (!gasValid) {
                            Text("Link harus diawali https://script.google.com/ dan berakhir /exec")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("server_gas_url_input")
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = dbMode == DatabaseMode.LOCAL_SERVER,
                        onClick = { dbMode = DatabaseMode.LOCAL_SERVER },
                        label = { Text("Prioritas LAN") },
                        modifier = Modifier.testTag("server_mode_lan_chip")
                    )
                    FilterChip(
                        selected = dbMode == DatabaseMode.GAS_SHEETS,
                        onClick = { dbMode = DatabaseMode.GAS_SHEETS },
                        label = { Text("Prioritas GAS") },
                        modifier = Modifier.testTag("server_mode_gas_chip")
                    )
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.saveLanAndGasConfig(state.settings.clientDeploymentRole, lanUrl, gasUrl, dbMode) },
                        enabled = lanValid && gasValid,
                        modifier = Modifier.testTag("server_save_config_btn")
                    ) {
                        Text("Simpan & Ping")
                    }
                    TextButton(
                        onClick = {
                            lanUrl = BuildConfig.DEFAULT_LAN_SERVER_URL
                            gasUrl = BuildConfig.DEFAULT_GAS_WEBAPP_URL
                        },
                        modifier = Modifier.testTag("server_default_studio_btn")
                    ) {
                        Text("Default Studio")
                    }
                    OutlinedButton(onClick = { viewModel.runManualReconcile() }, modifier = Modifier.testTag("server_reconcile_btn")) {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Rekonsiliasi 2-DB")
                    }
                    OutlinedButton(onClick = { viewModel.runHybridSyncBoth() }) {
                        Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Sync Hybrid")
                    }
                    OutlinedButton(onClick = { viewModel.flushOutboxManual(true) }) { Text("Flush Outbox") }
                    OutlinedButton(onClick = { viewModel.initGasHeaders() }) { Text("Init Header GAS") }
                    if (isOwnerOrTech) {
                        OutlinedButton(
                            onClick = { viewModel.shareBackupJson() },
                            modifier = Modifier.testTag("server_backup_json_btn")
                        ) {
                            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Backup JSON")
                        }
                        OutlinedButton(
                            onClick = { restorePicker.launch(arrayOf("application/json", "*/*")) },
                            modifier = Modifier.testTag("server_restore_json_btn")
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Restore JSON")
                        }
                    }
                }
            }
        }
        item {
            StudioCard {
                Text("Parameter Operasional & Plafon Kas", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = namaPt, onValueChange = { namaPt = it }, label = { Text("Nama Perusahaan (Kop PDF)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = plafonStr,
                    onValueChange = { plafonStr = it.filter { c -> c.isDigit() || c == '-' } },
                    label = { Text("Plafon Saldo Negatif (cth: -5000000)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Wajib Konfirmasi Saat Kas Minus", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = konfirmasiNegatif, onCheckedChange = { konfirmasiNegatif = it })
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = { viewModel.savePengaturanParameter(plafonStr, konfirmasiNegatif, namaPt) }) {
                    Text("Simpan Parameter Sistem")
                }
            }
        }
        item {
            Text("Matriks Skema 27 Tabel (V10)", style = MaterialTheme.typography.titleMedium)
        }
        items(AppConstants.SHEETS_SCHEMA_27, key = { it.index }) { schema ->
            StudioCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${schema.index}. ${schema.name}", style = MaterialTheme.typography.titleSmall)
                        Text(schema.description, style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                    }
                    StatusPill(schema.category, ext.sky)
                }
            }
        }
    }

    pendingRestoreUri?.let { uri ->
        var confirmText by remember(uri) { mutableStateOf("") }
        var actorPassword by remember(uri) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text("Pulihkan Database dari Backup JSON?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Pemulihan akan menimpa dataset Server Pusat PC 1 dari berkas cadangan yang dipilih dan wajib dilakukan dalam kondisi online.")
                    OutlinedTextField(
                        value = confirmText,
                        onValueChange = { confirmText = it },
                        label = { Text("Ketik PULIHKAN untuk konfirmasi") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("restore_confirm_text")
                    )
                    OutlinedTextField(
                        value = actorPassword,
                        onValueChange = { actorPassword = it },
                        label = { Text("Password Akun Anda") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("restore_password_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.restoreBackupFromUri(uri, actorPassword, confirmText) {
                            pendingRestoreUri = null
                        }
                    },
                    enabled = confirmText.trim() == "PULIHKAN" && actorPassword.isNotBlank() && !state.isSyncing,
                    colors = ButtonDefaults.buttonColors(containerColor = ext.rose),
                    modifier = Modifier.testTag("confirm_restore_button")
                ) { Text("Pulihkan Sekarang") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) { Text("Batal") }
            }
        )
    }
}

@Composable
fun AuditAndPetunjukScreen(state: NajwaUiState) {
    val ext = LocalNajwaColors.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { SectionHeader("Panduan Operasional (${state.petunjuk.size})", "Referensi alur kerja portal") }
        items(state.petunjuk, key = { it.nomor }) { p ->
            StudioCard {
                Text("${p.nomor}. ${p.judul}", style = MaterialTheme.typography.titleMedium, color = ext.emerald)
                Spacer(Modifier.height(4.dp))
                Text(p.isi, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(4.dp))
                StatusPill(p.peranTerkait, ext.sky)
            }
        }
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader("Log Audit Sistem (${state.auditLogs.size})", "Jejak aktivitas perubahan & sinkronisasi")
        }
        items(state.auditLogs.take(50), key = { it.id }) { log ->
            StudioCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${log.aksi} · ${log.entitas}", style = MaterialTheme.typography.titleSmall, color = ext.amber)
                    Text(log.waktu, style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                }
                Text("Aktor: ${log.aktor} · Target: ${log.target}", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                Text(log.detail, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
