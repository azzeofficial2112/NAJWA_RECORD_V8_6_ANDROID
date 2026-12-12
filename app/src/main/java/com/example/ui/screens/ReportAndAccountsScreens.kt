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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.AppConstants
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportPdfScreen(
    state: NajwaUiState,
    viewModel: NajwaViewModel
) {
    val ext = LocalNajwaColors.current
    var reportMode by remember { mutableStateOf("BULANAN") } // MINGGUAN, BULANAN, TAHUNAN
    var reportMonth by remember(state.activePeriod) { mutableStateOf(state.activePeriod) }
    var reportWeek by remember { mutableStateOf("Minggu 1") }
    var reportYear by remember(state.activePeriod) { mutableStateOf(state.activePeriod.take(4)) }

    val periodTitle = when (reportMode) {
        "MINGGUAN" -> "$reportWeek — ${LedgerCalculator.formatPeriodLabel(reportMonth)}"
        "BULANAN" -> LedgerCalculator.formatPeriodLabel(reportMonth)
        else -> "Tahun $reportYear"
    }
    val periodSlug = when (reportMode) {
        "MINGGUAN" -> "${reportMonth}_${reportWeek.replace(" ", "")}"
        "BULANAN" -> reportMonth
        else -> reportYear
    }

    val filtered = remember(
        reportMode, reportMonth, reportWeek, reportYear,
        state.masterKaryawan, state.masterDivisi, state.keberangkatanList,
        state.kasBonList, state.monthlyArchives, state.saldoNov2026
    ) {
        LedgerCalculator.computeReportFilteredData(
            state.masterKaryawan, state.masterDivisi, reportMode,
            reportMonth, reportWeek, reportYear,
            state.keberangkatanList, state.kasBonList, state.monthlyArchives, state.saldoNov2026
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Laporan PDF & Slip 32 Kru",
                subtitle = "Periode Laporan: $periodTitle"
            )
        }
        item {
            StudioCard {
                Text("Filter Rentang Laporan", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("MINGGUAN" to "Mingguan", "BULANAN" to "Bulanan", "TAHUNAN" to "Tahunan").forEach { (k, lbl) ->
                        FilterChip(selected = reportMode == k, onClick = { reportMode = k }, label = { Text(lbl) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (reportMode != "TAHUNAN") {
                    SearchablePickerField(
                        label = "Bulan Periode",
                        selectedLabel = LedgerCalculator.formatPeriodLabel(reportMonth),
                        items = AppConstants.AVAILABLE_PERIODS,
                        onSelect = { reportMonth = it }
                    )
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("2026", "2027", "2028").forEach { y ->
                            FilterChip(selected = reportYear == y, onClick = { reportYear = y }, label = { Text(y) })
                        }
                    }
                }
                if (reportMode == "MINGGUAN") {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Minggu 1", "Minggu 2", "Minggu 3", "Minggu 4", "Minggu 5").forEach { w ->
                            FilterChip(selected = reportWeek == w, onClick = { reportWeek = w }, label = { Text(w) })
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.exportConsolidatedPdfAndShare(periodTitle, filtered) },
                        modifier = Modifier.testTag("export_consolidated_pdf_button")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("PDF Konsolidasi Owner")
                    }
                    OutlinedButton(
                        onClick = { viewModel.exportBulkSlipsZipAndShare(periodTitle, periodSlug, filtered) },
                        modifier = Modifier.testTag("export_bulk_zip_button")
                    ) {
                        Icon(Icons.Default.FolderZip, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Paket ZIP Semua Slip")
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiMetricCard(
                    title = "Total Hak Kerja",
                    valueText = LedgerCalculator.formatRupiah(filtered.totals.totalHak),
                    subtitle = "${filtered.totals.totalTugas} tugas",
                    icon = Icons.Default.DirectionsCar,
                    accentColor = ext.emerald,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Saldo Akhir Net",
                    valueText = LedgerCalculator.formatRupiah(filtered.totals.saldoAkhir),
                    subtitle = "Kas Bon: ${LedgerCalculator.formatRupiah(filtered.totals.totalKasBon)}",
                    icon = Icons.Default.Payments,
                    accentColor = ext.sky,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        items(filtered.ledgerRows, key = { it.employee.id }) { row ->
            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${row.employee.nama} (${row.employee.id})", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Awal: ${LedgerCalculator.formatRupiah(row.saldoAwal)} · Hak: ${LedgerCalculator.formatRupiah(row.totalHak)} · Bon: ${LedgerCalculator.formatRupiah(row.totalKasBon)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText
                        )
                        Text("Akhir: ${LedgerCalculator.formatRupiah(row.saldoAkhir)}", style = MonoMetricStyle, color = if (row.saldoAkhir >= 0) ext.emerald else ext.rose)
                    }
                    OutlinedButton(
                        onClick = { viewModel.exportEmployeeSlipPdfAndShare(periodTitle, filtered, row.employee.id) },
                        modifier = Modifier.testTag("export_slip_pdf_${row.employee.id}")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Slip PDF")
                    }
                }
            }
        }
    }
}

@Composable
fun AccountManagementScreen(
    state: NajwaUiState,
    viewModel: NajwaViewModel
) {
    val ext = LocalNajwaColors.current
    var targetType by remember { mutableStateOf("ADMIN_SYSTEM") }
    var targetId by remember { mutableStateOf("") }
    var targetRole by remember { mutableStateOf<PortalRole?>(null) }
    var targetTitle by remember { mutableStateOf("") }
    var targetCurrentUser by remember { mutableStateOf("") }
    var showEditDialog by remember { mutableStateOf(false) }

    val admins = remember(state.adminAccounts, state.session?.role) {
        LedgerCalculator.ensureCoreRoleAccounts(state.adminAccounts, state.session?.role == PortalRole.TEKNISI_DEVELOPER)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SectionHeader(
                title = "Manajemen Akun & PIN",
                subtitle = "Kelola kredensial Owner, Admin Operasional, dan Portal Karyawan"
            )
        }
        items(admins, key = { it.id }) { acc ->
            StudioCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${acc.namaOperator} (${acc.username})", style = MaterialTheme.typography.titleMedium)
                        Text("${acc.jabatan} · Status: ${acc.status}", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                    }
                    StatusPill(if (acc.hasPassword) "Password Aktif" else "Belum Aktif", if (acc.hasPassword) ext.emerald else ext.amber)
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            targetType = "ADMIN_SYSTEM"
                            targetId = acc.id
                            targetRole = LedgerCalculator.inferAdminAccountRole(acc)
                            targetTitle = acc.namaOperator
                            targetCurrentUser = acc.username
                            showEditDialog = true
                        },
                        modifier = Modifier.testTag("edit_cred_admin_${acc.id}")
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ubah")
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(4.dp))
            Text("Akun Portal Karyawan (${state.activeEmployees.size})", style = MaterialTheme.typography.titleMedium)
        }
        items(state.activeEmployees, key = { it.id }) { emp ->
            StudioCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${emp.nama} (${emp.id})", style = MaterialTheme.typography.titleMedium)
                        Text("Username: ${emp.username.ifBlank { emp.id.lowercase() }} · ${emp.jabatan}", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                    }
                    StatusPill(if (emp.hasPassword) "Aktif" else "Belum Set", if (emp.hasPassword) ext.emerald else ext.amber)
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            targetType = "KARYAWAN"
                            targetId = emp.id
                            targetRole = PortalRole.KARYAWAN
                            targetTitle = emp.nama
                            targetCurrentUser = emp.username.ifBlank { emp.id.lowercase() }
                            showEditDialog = true
                        },
                        modifier = Modifier.testTag("edit_cred_emp_${emp.id}")
                    ) {
                        Icon(Icons.Default.ManageAccounts, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Atur")
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        var newUser by remember { mutableStateOf(targetCurrentUser) }
        var newPass by remember { mutableStateOf("") }
        var actorPass by remember { mutableStateOf("") }
        Dialog(onDismissRequest = { showEditDialog = false }) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Perbarui Kredensial — $targetTitle", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = newUser, onValueChange = { newUser = it }, label = { Text("Username Baru") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = newPass,
                        onValueChange = { newPass = it },
                        label = { Text("Password / PIN Baru (min 8 karakter)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("new_cred_pass_input")
                    )
                    OutlinedTextField(
                        value = actorPass,
                        onValueChange = { actorPass = it },
                        label = { Text("Password Anda Saat Ini (Konfirmasi)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("actor_confirm_pass_input")
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showEditDialog = false }) { Text("Batal") }
                        Button(
                            onClick = {
                                viewModel.updateCredential(targetType, targetId, targetRole, newUser, newPass, null, actorPass) {
                                    showEditDialog = false
                                }
                            },
                            enabled = newPass.length >= 8 && actorPass.isNotBlank(),
                            modifier = Modifier.testTag("save_cred_button")
                        ) { Text("Simpan") }
                    }
                }
            }
        }
    }
}

@Composable
fun EmployeePortalScreen(
    initialTab: Int,
    state: NajwaUiState,
    viewModel: NajwaViewModel
) {
    val ext = LocalNajwaColors.current
    val session = state.session ?: return
    var tab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var showRequestDialog by remember { mutableStateOf(false) }

    val myLedger = remember(state.ledgerRows, session.userId) {
        state.ledgerRows.firstOrNull { it.employee.id == session.userId }
    }
    val myBrk = remember(state.activeKeberangkatan, session.userId, state.activePeriod) {
        state.activeKeberangkatan.filter { it.idKaryawan == session.userId && it.periodeBulan == state.activePeriod }
            .sortedByDescending { it.tanggal }
    }
    val myKsb = remember(state.activeKasBon, session.userId) {
        state.activeKasBon.filter { it.idKaryawan == session.userId }.sortedByDescending { it.tanggalPengajuan }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Ringkasan Saya") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Tugas (${myBrk.size})") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Kas Bon (${myKsb.size})") })
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (tab) {
                0 -> {
                    item {
                        SectionHeader(
                            title = "Halo, ${session.userName}",
                            subtitle = "${session.jabatan} · Periode ${LedgerCalculator.formatPeriodLabel(state.activePeriod)}"
                        )
                    }
                    if (!state.dataLoadError.isNullOrBlank()) {
                        item {
                            StudioCard(containerColor = ext.roseContainer.copy(alpha = 0.25f), borderColor = ext.rose.copy(alpha = 0.5f)) {
                                Text("Gagal Memuat Data", style = MaterialTheme.typography.titleSmall, color = ext.rose)
                                Spacer(Modifier.height(4.dp))
                                Text(state.dataLoadError, style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = { viewModel.loadAllData() }) {
                                    Text("Muat Ulang")
                                }
                            }
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KpiMetricCard(
                                title = "Hak Kerja Periode",
                                valueText = LedgerCalculator.formatRupiah(myLedger?.totalHak ?: 0L),
                                subtitle = "${myLedger?.jmlTugas ?: 0} tugas produksi",
                                icon = Icons.Default.DirectionsCar,
                                accentColor = ext.emerald,
                                modifier = Modifier.weight(1f)
                            )
                            KpiMetricCard(
                                title = "Saldo Akhir Saya",
                                valueText = LedgerCalculator.formatRupiah(myLedger?.saldoAkhir ?: 0L),
                                subtitle = myLedger?.posisi ?: "Imbang",
                                icon = Icons.Default.Payments,
                                accentColor = if ((myLedger?.saldoAkhir ?: 0L) >= 0) ext.sky else ext.rose,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    item {
                        Button(
                            onClick = { showRequestDialog = true },
                            modifier = Modifier.fillMaxWidth().testTag("emp_portal_request_kasbon")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Ajukan Kas Bon Pribadi")
                        }
                    }
                }
                1 -> {
                    if (myBrk.isEmpty()) {
                        item { EmptyStateCard(Icons.Default.DirectionsCar, "Belum Ada Tugas", "Belum ada tugas keberangkatan pada periode ini.") }
                    } else {
                        items(myBrk, key = { it.id }) { b ->
                            StudioCard {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(b.detailPekerjaan, style = MaterialTheme.typography.titleMedium)
                                        Text("${b.tanggal} · ${b.lokasi}", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                                    }
                                    Text(LedgerCalculator.formatRupiah(b.tarifManual), style = MonoMetricStyle, color = ext.emerald)
                                }
                            }
                        }
                    }
                }
                else -> {
                    item {
                        Button(onClick = { showRequestDialog = true }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Ajukan Kas Bon Baru")
                        }
                    }
                    if (myKsb.isEmpty()) {
                        item { EmptyStateCard(Icons.Default.Payments, "Belum Ada Kas Bon", "Riwayat pengajuan kas bon Anda akan muncul di sini.") }
                    } else {
                        items(myKsb, key = { it.id }) { k ->
                            StudioCard {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(k.keperluan, style = MaterialTheme.typography.titleMedium)
                                        Text(k.tanggalPengajuan, style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(LedgerCalculator.formatRupiah(k.nominalDiajukan), style = MonoMetricStyle)
                                        StatusPill(k.statusPersetujuan, if (LedgerCalculator.isApprovedKasBonStatus(k.statusPersetujuan)) ext.emerald else ext.amber)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRequestDialog) {
        val emp = state.activeEmployees.firstOrNull { it.id == session.userId }
            ?: com.example.data.model.Employee(session.userId, session.userName, session.jabatan, session.divisiId, akunKas = session.akunKas)
        var nominalStr by remember { mutableStateOf("") }
        var keperluan by remember { mutableStateOf("") }
        Dialog(onDismissRequest = { showRequestDialog = false }) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Ajukan Kas Bon Pribadi", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = nominalStr,
                        onValueChange = { nominalStr = it.filter(Char::isDigit) },
                        label = { Text("Nominal Diajukan (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(value = keperluan, onValueChange = { keperluan = it }, label = { Text("Keperluan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showRequestDialog = false }) { Text("Batal") }
                        Button(
                            onClick = {
                                viewModel.submitKasBon(WibUtils.getTodayWIB(), emp, nominalStr.toLongOrNull() ?: 0L, keperluan.trim()) {
                                    showRequestDialog = false
                                }
                            },
                            enabled = (nominalStr.toLongOrNull() ?: 0L) > 0L && keperluan.isNotBlank()
                        ) { Text("Kirim Pengajuan") }
                    }
                }
            }
        }
    }
}
