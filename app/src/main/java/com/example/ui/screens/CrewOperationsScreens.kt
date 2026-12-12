package com.example.ui.screens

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
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.model.DeleteEntity
import com.example.data.model.PortalRole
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

@Composable
fun KeberangkatanScreen(
    state: NajwaUiState,
    viewModel: NajwaViewModel
) {
    val ext = LocalNajwaColors.current
    var query by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    val canDelete = state.session?.role == PortalRole.OWNER_CEO || state.session?.role == PortalRole.TEKNISI_DEVELOPER

    val rows = remember(state.activeKeberangkatan, state.activePeriod, query) {
        state.activeKeberangkatan
            .filter {
                it.periodeBulan == state.activePeriod &&
                    (query.isBlank() || it.namaKaryawan.contains(query, true) || it.detailPekerjaan.contains(query, true) || it.lokasi.contains(query, true))
            }
            .sortedByDescending { it.tanggal }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { showAdd = true }, modifier = Modifier.testTag("add_keberangkatan_fab")) {
                Icon(Icons.Default.Add, contentDescription = "Input Keberangkatan Kru")
            }
        }
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SectionHeader(
                    title = "Log Keberangkatan Kru",
                    subtitle = "Periode ${LedgerCalculator.formatPeriodLabel(state.activePeriod)} · Total Honor: ${LedgerCalculator.formatRupiah(rows.filter { LedgerCalculator.isEligibleDepartureStatus(it.statusTugas) }.sumOf { it.tarifManual })}"
                )
            }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Cari nama kru, acara, atau lokasi") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("keberangkatan_search_input")
                )
            }
            if (rows.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Default.DirectionsCar,
                        title = "Belum Ada Keberangkatan",
                        description = "Tekan tombol + untuk mencatat penugasan dan tarif honor kru."
                    )
                }
            } else {
                items(rows, key = { it.id }) { item ->
                    val statusColor = when (item.statusTugas.lowercase()) {
                        "selesai", "berangkat" -> ext.emerald
                        "batal" -> ext.rose
                        else -> ext.amber
                    }
                    StudioCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.namaKaryawan, style = MaterialTheme.typography.titleMedium)
                                Text("${item.tanggal} · ${item.detailPekerjaan}", style = MaterialTheme.typography.bodySmall)
                                Text("${item.lokasi} (${item.bagianTugas})", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(LedgerCalculator.formatRupiah(item.tarifManual), style = MonoMetricStyle, color = ext.emerald)
                                StatusPill(item.statusTugas, statusColor)
                            }
                            if (canDelete) {
                                IconButton(onClick = {
                                    viewModel.requestDelete(DeleteEntity.KEBERANGKATAN, item.id, "Keberangkatan", "${item.namaKaryawan} — ${item.detailPekerjaan}")
                                }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Tugas", tint = ext.rose)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        val activeEmps = state.activeEmployees
        var selectedEmpId by remember { mutableStateOf(activeEmps.firstOrNull()?.id ?: "") }
        var tanggal by remember { mutableStateOf(WibUtils.getTodayWIB()) }
        var jenis by remember { mutableStateOf("Event / Wedding") }
        var detail by remember { mutableStateOf("") }
        var lokasi by remember { mutableStateOf("") }
        var bagian by remember { mutableStateOf("Kameramen / Fotografer") }
        var tarifStr by remember { mutableStateOf("") }
        var statusTugas by remember { mutableStateOf("Berangkat") }
        var catatan by remember { mutableStateOf("") }

        Dialog(onDismissRequest = { showAdd = false }) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Input Tugas Keberangkatan", style = MaterialTheme.typography.titleMedium)
                    SearchablePickerField(
                        label = "Karyawan / Kru *",
                        selectedLabel = activeEmps.firstOrNull { it.id == selectedEmpId }?.let { "${it.id} — ${it.nama}" } ?: "Pilih kru...",
                        items = activeEmps.map { it.id to "${it.id} — ${it.nama} (${it.jabatan})" },
                        onSelect = { selectedEmpId = it },
                        testTag = "brk_employee_picker"
                    )
                    OutlinedTextField(value = tanggal, onValueChange = { tanggal = it }, label = { Text("Tanggal (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = jenis, onValueChange = { jenis = it }, label = { Text("Jenis Pekerjaan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = detail, onValueChange = { detail = it }, label = { Text("Detail Pekerjaan / Klien *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("brk_detail_input"))
                    OutlinedTextField(value = lokasi, onValueChange = { lokasi = it }, label = { Text("Lokasi") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = bagian, onValueChange = { bagian = it }, label = { Text("Bagian Tugas") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = tarifStr,
                        onValueChange = { tarifStr = it.filter(Char::isDigit) },
                        label = { Text("Tarif Honor Manual (Rp) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("brk_tarif_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Berangkat", "Selesai", "Batal").forEach { st ->
                            FilterChip(selected = statusTugas == st, onClick = { statusTugas = st }, label = { Text(st) })
                        }
                    }
                    OutlinedTextField(value = catatan, onValueChange = { catatan = it }, label = { Text("Catatan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showAdd = false }) { Text("Batal") }
                        Button(
                            onClick = {
                                val emp = activeEmps.firstOrNull { it.id == selectedEmpId } ?: return@Button
                                viewModel.addKeberangkatan(tanggal, emp, jenis, detail.trim(), lokasi.trim(), bagian.trim(), tarifStr.toLongOrNull() ?: 0L, statusTugas, catatan.trim()) {
                                    showAdd = false
                                }
                            },
                            enabled = selectedEmpId.isNotBlank() && detail.isNotBlank() && (tarifStr.toLongOrNull() ?: 0L) >= 0L,
                            modifier = Modifier.testTag("save_brk_button")
                        ) { Text("Simpan") }
                    }
                }
            }
        }
    }
}

@Composable
fun KasBonScreen(
    state: NajwaUiState,
    viewModel: NajwaViewModel
) {
    val ext = LocalNajwaColors.current
    var tabIdx by remember { mutableIntStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    val isOwnerOrTech = state.session?.role == PortalRole.OWNER_CEO || state.session?.role == PortalRole.TEKNISI_DEVELOPER

    val ksbRows = remember(state.activeKasBon) { state.activeKasBon.sortedByDescending { it.tanggalPengajuan } }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { showAdd = true }, modifier = Modifier.testTag("add_kasbon_fab")) {
                Icon(Icons.Default.Add, contentDescription = "Ajukan Kas Bon")
            }
        }
    ) { inner ->
        Column(modifier = Modifier.fillMaxSize().padding(inner)) {
            TabRow(selectedTabIndex = tabIdx) {
                Tab(selected = tabIdx == 0, onClick = { tabIdx = 0 }, text = { Text("Pengajuan (${ksbRows.size})") })
                Tab(selected = tabIdx == 1, onClick = { tabIdx = 1 }, text = { Text("Log Approval (${state.approvalLogs.size})") })
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (tabIdx == 0) {
                    if (ksbRows.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Default.Payments,
                                title = "Belum Ada Kas Bon",
                                description = "Tekan + untuk mengajukan kas bon kru."
                            )
                        }
                    } else {
                        items(ksbRows, key = { it.id }) { k ->
                            val stColor = when {
                                LedgerCalculator.isApprovedKasBonStatus(k.statusPersetujuan) -> ext.emerald
                                k.statusPersetujuan.equals("Ditolak", true) -> ext.rose
                                else -> ext.amber
                            }
                            StudioCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(k.namaKaryawan, style = MaterialTheme.typography.titleMedium)
                                        Text("${k.tanggalPengajuan} · ${k.keperluan}", style = MaterialTheme.typography.bodySmall)
                                        Text("Oleh: ${k.disetujuiOleh}", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(LedgerCalculator.formatRupiah(k.nominalDiajukan), style = MonoMetricStyle)
                                        StatusPill(k.statusPersetujuan, stColor)
                                    }
                                }
                                if (isOwnerOrTech && k.statusPersetujuan.equals("Menunggu", true)) {
                                    Spacer(Modifier.height(10.dp))
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    Spacer(Modifier.height(8.dp))
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        OutlinedButton(
                                            onClick = { viewModel.decideKasBon(k, approve = false, reason = "Ditolak Owner") },
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.rose)
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Tolak")
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Button(onClick = { viewModel.decideKasBon(k, approve = true) }) {
                                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Cairkan")
                                        }
                                    }
                                } else if (isOwnerOrTech) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        IconButton(onClick = {
                                            viewModel.requestDelete(DeleteEntity.KAS_BON, k.id, "Kas Bon", "${k.namaKaryawan} — ${k.keperluan}")
                                        }) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Kas Bon", tint = ext.rose)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(state.approvalLogs.filter { !it.isDeleted }, key = { it.id }) { log ->
                        StudioCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${log.karyawan} — ${log.keputusan}", style = MaterialTheme.typography.titleSmall)
                                    Text("${log.waktu} · Aktor: ${log.aktor}", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                                }
                                Text(LedgerCalculator.formatRupiah(log.nominal), style = MonoMetricStyle)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        val activeEmps = state.activeEmployees
        var selectedEmpId by remember { mutableStateOf(activeEmps.firstOrNull()?.id ?: "") }
        var tanggal by remember { mutableStateOf(WibUtils.getTodayWIB()) }
        var nominalStr by remember { mutableStateOf("") }
        var keperluan by remember { mutableStateOf("") }
        var directApprove by remember { mutableStateOf(state.session?.role == PortalRole.OWNER_CEO) }

        Dialog(onDismissRequest = { showAdd = false }) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Pengajuan Kas Bon Kru", style = MaterialTheme.typography.titleMedium)
                    SearchablePickerField(
                        label = "Karyawan *",
                        selectedLabel = activeEmps.firstOrNull { it.id == selectedEmpId }?.let { "${it.id} — ${it.nama}" } ?: "Pilih kru...",
                        items = activeEmps.map { it.id to "${it.id} — ${it.nama}" },
                        onSelect = { selectedEmpId = it }
                    )
                    OutlinedTextField(value = tanggal, onValueChange = { tanggal = it }, label = { Text("Tanggal (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = nominalStr,
                        onValueChange = { nominalStr = it.filter(Char::isDigit) },
                        label = { Text("Nominal Kas Bon (Rp) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("kasbon_amount_input")
                    )
                    OutlinedTextField(value = keperluan, onValueChange = { keperluan = it }, label = { Text("Keperluan *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("kasbon_reason_input"))
                    if (state.session?.role == PortalRole.OWNER_CEO) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Cairkan Langsung (Owner)", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = directApprove, onCheckedChange = { directApprove = it })
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showAdd = false }) { Text("Batal") }
                        Button(
                            onClick = {
                                val emp = activeEmps.firstOrNull { it.id == selectedEmpId } ?: return@Button
                                viewModel.submitKasBon(tanggal, emp, nominalStr.toLongOrNull() ?: 0L, keperluan.trim(), directApprove) {
                                    showAdd = false
                                }
                            },
                            enabled = selectedEmpId.isNotBlank() && (nominalStr.toLongOrNull() ?: 0L) > 0L && keperluan.isNotBlank(),
                            modifier = Modifier.testTag("save_kasbon_button")
                        ) { Text("Ajukan") }
                    }
                }
            }
        }
    }
}

@Composable
fun LedgerScreen(state: NajwaUiState) {
    val ext = LocalNajwaColors.current
    var query by remember { mutableStateOf("") }
    val rows = remember(state.ledgerRows, query) {
        if (query.isBlank()) state.ledgerRows
        else state.ledgerRows.filter {
            it.employee.nama.contains(query, true) ||
                it.employee.id.contains(query, true) ||
                it.divisiNama.contains(query, true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SectionHeader(
                title = "Buku Besar 32 Kru",
                subtitle = "Periode ${LedgerCalculator.formatPeriodLabel(state.activePeriod)} · Carry-forward saldo awal + hak - kas bon"
            )
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Cari nama kru, ID, atau divisi") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("ledger_search_input")
            )
        }
        if (rows.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Book,
                    title = "Belum Ada Data Kru",
                    description = "Data karyawan masih kosong atau tidak cocok dengan kata kunci."
                )
            }
        } else {
            items(rows, key = { it.employee.id }) { r ->
                val color = when {
                    r.saldoAkhir > 0 -> ext.emerald
                    r.saldoAkhir < 0 -> ext.rose
                    else -> ext.mutedText
                }
                StudioCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${r.employee.nama} (${r.employee.id})", style = MaterialTheme.typography.titleMedium)
                            Text("${r.employee.jabatan} · ${r.divisiNama}", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                        }
                        StatusPill(r.posisi, color)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("Awal", style = MaterialTheme.typography.labelMedium, color = ext.mutedText)
                            Text(LedgerCalculator.formatRupiah(r.saldoAwal), style = MonoMetricStyle)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Hak (${r.jmlTugas})", style = MaterialTheme.typography.labelMedium, color = ext.mutedText)
                            Text(LedgerCalculator.formatRupiah(r.totalHak), style = MonoMetricStyle, color = ext.emerald)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Kas Bon", style = MaterialTheme.typography.labelMedium, color = ext.mutedText)
                            Text(LedgerCalculator.formatRupiah(r.totalKasBon), style = MonoMetricStyle, color = ext.amber)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Akhir", style = MaterialTheme.typography.labelMedium, color = ext.mutedText)
                            Text(LedgerCalculator.formatRupiah(r.saldoAkhir), style = MonoMetricStyle, color = color)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArchiveScreen(
    state: NajwaUiState,
    viewModel: NajwaViewModel
) {
    val ext = LocalNajwaColors.current
    val isOwnerOrTech = state.session?.role == PortalRole.OWNER_CEO || state.session?.role == PortalRole.TEKNISI_DEVELOPER
    var confirmReset by remember { mutableStateOf(false) }

    val archives = remember(state.monthlyArchives) {
        state.monthlyArchives.values.filter { !it.isDeleted }.sortedByDescending { it.periode }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Arsip Bulanan & Tutup Buku",
                subtitle = "Periode Aktif: ${LedgerCalculator.formatPeriodLabel(state.activePeriod)}"
            )
        }
        item {
            StudioCard {
                Text("Operasi Tutup Buku & Ekspor", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.closeMonthAndArchive(state.activePeriod) },
                        modifier = Modifier.testTag("close_month_button")
                    ) {
                        Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Tutup Buku ${state.activePeriod}")
                    }
                    OutlinedButton(
                        onClick = {
                            val filtered = LedgerCalculator.computeReportFilteredData(
                                state.masterKaryawan, state.masterDivisi, "BULANAN",
                                state.activePeriod, "Minggu 1", state.activePeriod.take(4),
                                state.keberangkatanList, state.kasBonList, state.monthlyArchives, state.saldoNov2026
                            )
                            viewModel.exportCsvAndShare(state.activePeriod, filtered)
                        },
                        modifier = Modifier.testTag("export_csv_button")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ekspor CSV")
                    }
                    if (isOwnerOrTech) {
                        OutlinedButton(
                            onClick = { confirmReset = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.rose),
                            modifier = Modifier.testTag("reset_baseline_button")
                        ) {
                            Icon(Icons.Default.LockReset, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reset Baseline Rp 0")
                        }
                    }
                }
            }
        }
        if (archives.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Archive,
                    title = "Belum Ada Arsip Tutup Buku",
                    description = "Arsip snapshot bulanan akan tersimpan di sini setelah proses Tutup Buku."
                )
            }
        } else {
            items(archives, key = { it.periode }) { snap ->
                StudioCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(LedgerCalculator.formatPeriodLabel(snap.periode), style = MaterialTheme.typography.titleMedium)
                            Text("Diarsipkan: ${snap.archivedAt} · ${snap.rows.size} kru", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                            Text(
                                "Hak: ${LedgerCalculator.formatRupiah(snap.totalHakKerja)} · Kas Bon: ${LedgerCalculator.formatRupiah(snap.totalKasBon)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(LedgerCalculator.formatRupiah(snap.saldoAkhirNet), style = MonoMetricStyle, color = ext.emerald)
                            if (isOwnerOrTech) {
                                IconButton(onClick = {
                                    viewModel.requestDelete(DeleteEntity.ARSIP, snap.periode, "Arsip Bulanan", snap.periode)
                                }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Arsip", tint = ext.rose)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmReset) {
        var confirmText by remember { mutableStateOf("") }
        var actorPassword by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset Baseline Transaksi ke Rp 0?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Operasi wajib online ini akan membersihkan seluruh data transaksi berjalan sambil mempertahankan Master Karyawan, Divisi, & Akun.")
                    OutlinedTextField(
                        value = confirmText,
                        onValueChange = { confirmText = it },
                        label = { Text("Ketik HAPUS untuk konfirmasi") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("reset_baseline_confirm_text")
                    )
                    OutlinedTextField(
                        value = actorPassword,
                        onValueChange = { actorPassword = it },
                        label = { Text("Password Akun Anda") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("reset_baseline_password_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.resetBaselineZero(actorPassword, confirmText) {
                            confirmReset = false
                        }
                    },
                    enabled = confirmText.trim() == "HAPUS" && actorPassword.isNotBlank() && !state.isSyncing,
                    colors = ButtonDefaults.buttonColors(containerColor = ext.rose),
                    modifier = Modifier.testTag("confirm_reset_baseline_button")
                ) { Text("Ya, Reset Rp 0") }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("Batal") }
            }
        )
    }
}
