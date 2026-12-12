package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.AppConstants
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
fun DivisiIncomeScreen(
    divisiKode: String,
    state: NajwaUiState,
    viewModel: NajwaViewModel
) {
    val ext = LocalNajwaColors.current
    val isPrinting = divisiKode == "PRINTING"
    val title = if (isPrinting) "3. Printing & Percetakan" else "2. Cetak Foto Studio"
    val defaultKas = if (isPrinting) "KAS-PT-04" else "KAS-PT-03"
    val canDelete = state.session?.role == PortalRole.OWNER_CEO || state.session?.role == PortalRole.TEKNISI_DEVELOPER
    var showAdd by remember { mutableStateOf(false) }

    val rows = remember(state.activeDailyIncomes, divisiKode, state.activePeriod) {
        state.activeDailyIncomes
            .filter { it.divisiKode == divisiKode && it.tanggalInput.startsWith(state.activePeriod) }
            .sortedByDescending { it.tanggalInput }
    }
    val total = rows.sumOf { it.totalPemasukan }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAdd = true },
                modifier = Modifier.testTag("add_divisi_income_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Input Omzet Harian")
            }
        }
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionHeader(
                    title = title,
                    subtitle = "Pemasukan harian periode ${LedgerCalculator.formatPeriodLabel(state.activePeriod)}"
                )
            }
            item {
                KpiMetricCard(
                    title = "Total Pemasukan $title",
                    valueText = LedgerCalculator.formatRupiah(total),
                    subtitle = "${rows.size} entri hari kerja tercatat",
                    icon = if (isPrinting) Icons.Default.Print else Icons.Default.PhotoLibrary,
                    accentColor = ext.emerald,
                    testTag = "divisi_income_kpi"
                )
            }
            if (rows.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = if (isPrinting) Icons.Default.Print else Icons.Default.PhotoLibrary,
                        title = "Belum Ada Omzet Harian",
                        description = "Tekan tombol + untuk mencatat pemasukan harian $title."
                    )
                }
            } else {
                items(rows, key = { it.id }) { row ->
                    StudioCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(row.tanggalInput, style = MaterialTheme.typography.titleMedium)
                                Text("Akun Kas: ${row.idAkunKas.ifBlank { defaultKas }}", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                            }
                            Text(LedgerCalculator.formatRupiah(row.totalPemasukan), style = MonoMetricStyle, color = ext.emerald)
                            if (canDelete) {
                                IconButton(
                                    onClick = {
                                        viewModel.requestDelete(
                                            DeleteEntity.DIVISI_INCOME,
                                            row.id,
                                            "Omzet $title",
                                            "${row.tanggalInput} — ${LedgerCalculator.formatRupiah(row.totalPemasukan)}"
                                        )
                                    },
                                    modifier = Modifier.testTag("delete_income_${row.id}")
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Entri", tint = ext.rose)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var tanggal by remember { mutableStateOf(WibUtils.getTodayWIB()) }
        var nominalStr by remember { mutableStateOf("") }
        var idAkunKas by remember { mutableStateOf(defaultKas) }
        Dialog(onDismissRequest = { showAdd = false }) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Input Pemasukan $title", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = tanggal,
                        onValueChange = { tanggal = it },
                        label = { Text("Tanggal (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = nominalStr,
                        onValueChange = { nominalStr = it.filter(Char::isDigit) },
                        label = { Text("Total Pemasukan Harian (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("divisi_income_amount_input")
                    )
                    SearchablePickerField(
                        label = "Akun Kas Penerimaan",
                        selectedLabel = state.activeKasAccounts.firstOrNull { it.idAkunKas == idAkunKas }
                            ?.let { "${it.idAkunKas} — ${it.namaAkunPerusahaan}" } ?: idAkunKas,
                        items = state.activeKasAccounts.map { it.idAkunKas to "${it.idAkunKas} — ${it.namaAkunPerusahaan}" },
                        onSelect = { idAkunKas = it }
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showAdd = false }) { Text("Batal") }
                        Button(
                            onClick = {
                                viewModel.saveDivisiDailyIncome(divisiKode, tanggal, nominalStr.toLongOrNull() ?: 0L, idAkunKas) {
                                    showAdd = false
                                }
                            },
                            enabled = (nominalStr.toLongOrNull() ?: 0L) > 0L,
                            modifier = Modifier.testTag("save_divisi_income_button")
                        ) {
                            Text("Simpan")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PengeluaranAndPemasukanUmumScreen(
    state: NajwaUiState,
    viewModel: NajwaViewModel
) {
    val ext = LocalNajwaColors.current
    var tabIdx by remember { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    val canDelete = state.session?.role == PortalRole.OWNER_CEO || state.session?.role == PortalRole.TEKNISI_DEVELOPER

    val expenses = remember(state.activePengeluaran, state.activePeriod) {
        state.activePengeluaran.filter { it.tanggalPengeluaran.startsWith(state.activePeriod) }.sortedByDescending { it.tanggalPengeluaran }
    }
    val generalIncomes = remember(state.activePemasukanUmum, state.activePeriod) {
        state.activePemasukanUmum.filter { it.tanggal.startsWith(state.activePeriod) }.sortedByDescending { it.tanggal }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                modifier = Modifier.testTag("add_cash_entry_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Tambah Transaksi Kas")
            }
        }
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
        ) {
            TabRow(selectedTabIndex = tabIdx) {
                Tab(
                    selected = tabIdx == 0,
                    onClick = { tabIdx = 0 },
                    text = { Text("4. Pengeluaran (${expenses.size})") },
                    modifier = Modifier.testTag("tab_pengeluaran")
                )
                Tab(
                    selected = tabIdx == 1,
                    onClick = { tabIdx = 1 },
                    text = { Text("5. Pemasukan Umum (${generalIncomes.size})") },
                    modifier = Modifier.testTag("tab_pemasukan_umum")
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (tabIdx == 0) {
                    item {
                        KpiMetricCard(
                            title = "Total Pengeluaran Operasional",
                            valueText = LedgerCalculator.formatRupiah(expenses.sumOf { it.hargaTotal }),
                            subtitle = "Periode ${LedgerCalculator.formatPeriodLabel(state.activePeriod)}",
                            icon = Icons.Default.ReceiptLong,
                            accentColor = ext.rose
                        )
                    }
                    if (expenses.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Default.ReceiptLong,
                                title = "Belum Ada Pengeluaran",
                                description = "Tekan + untuk mencatat belanja bahan atau biaya operasional divisi."
                            )
                        }
                    } else {
                        items(expenses, key = { it.id }) { item ->
                            StudioCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.rincianPengeluaran, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "${item.tanggalPengeluaran} · ${item.namaDivisi} · ${item.qty}x ${LedgerCalculator.formatRupiah(item.hargaSatuan)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.mutedText
                                        )
                                        Text("Akun: ${item.idAkunKas}", style = MaterialTheme.typography.labelSmall, color = ext.sky)
                                    }
                                    Text(LedgerCalculator.formatRupiah(item.hargaTotal), style = MonoMetricStyle, color = ext.rose)
                                    if (canDelete) {
                                        IconButton(onClick = {
                                            viewModel.requestDelete(DeleteEntity.PENGELUARAN, item.id, "Pengeluaran", item.rincianPengeluaran)
                                        }) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Pengeluaran", tint = ext.rose)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    item {
                        KpiMetricCard(
                            title = "Total Pemasukan Umum",
                            valueText = LedgerCalculator.formatRupiah(generalIncomes.sumOf { it.jumlahTotal }),
                            subtitle = "Pemasukan kas non-divisi periode ${state.activePeriod}",
                            icon = Icons.Default.AccountBalance,
                            accentColor = ext.emerald
                        )
                    }
                    if (generalIncomes.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Default.AccountBalance,
                                title = "Belum Ada Pemasukan Umum",
                                description = "Tekan + untuk menambah pemasukan umum kas perusahaan."
                            )
                        }
                    } else {
                        items(generalIncomes, key = { it.id }) { item ->
                            StudioCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.keterangan, style = MaterialTheme.typography.titleMedium)
                                        Text("${item.tanggal} · Akun ${item.idAkunKas}", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                                    }
                                    Text(LedgerCalculator.formatRupiah(item.jumlahTotal), style = MonoMetricStyle, color = ext.emerald)
                                    if (canDelete) {
                                        IconButton(onClick = {
                                            viewModel.requestDelete(DeleteEntity.PEMASUKAN_UMUM, item.id, "Pemasukan Umum", item.keterangan)
                                        }) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Pemasukan", tint = ext.rose)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        if (tabIdx == 0) {
            var divisi by remember { mutableStateOf(AppConstants.PENGELUARAN_DIVISI_OPTIONS.first()) }
            var rincian by remember { mutableStateOf("") }
            var qtyStr by remember { mutableStateOf("1") }
            var hargaStr by remember { mutableStateOf("") }
            var tanggal by remember { mutableStateOf(WibUtils.getTodayWIB()) }
            var idAkunKas by remember { mutableStateOf("KAS-PT-01") }
            val qty = qtyStr.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val harga = hargaStr.toLongOrNull() ?: 0L

            Dialog(onDismissRequest = { showAddDialog = false }) {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Catat Pengeluaran Operasional", style = MaterialTheme.typography.titleMedium)
                            IconButton(onClick = { showAddDialog = false }) { Icon(Icons.Default.Close, contentDescription = "Tutup") }
                        }
                        SearchablePickerField(
                            label = "Divisi Terkait",
                            selectedLabel = divisi,
                            items = AppConstants.PENGELUARAN_DIVISI_OPTIONS.map { it to it },
                            onSelect = { divisi = it }
                        )
                        OutlinedTextField(
                            value = rincian,
                            onValueChange = { rincian = it },
                            label = { Text("Rincian Belanja / Biaya *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("expense_rincian_input")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = qtyStr,
                                onValueChange = { qtyStr = it.filter(Char::isDigit) },
                                label = { Text("Qty") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(0.35f)
                            )
                            OutlinedTextField(
                                value = hargaStr,
                                onValueChange = { hargaStr = it.filter(Char::isDigit) },
                                label = { Text("Harga Satuan (Rp)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(0.65f).testTag("expense_price_input")
                            )
                        }
                        Text("Total Biaya: ${LedgerCalculator.formatRupiah(qty.toLong() * harga)}", style = MonoMetricStyle, color = ext.rose)
                        OutlinedTextField(value = tanggal, onValueChange = { tanggal = it }, label = { Text("Tanggal (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        SearchablePickerField(
                            label = "Sumber Akun Kas",
                            selectedLabel = state.activeKasAccounts.firstOrNull { it.idAkunKas == idAkunKas }
                                ?.let { "${it.idAkunKas} — ${it.namaAkunPerusahaan}" } ?: idAkunKas,
                            items = state.activeKasAccounts.map { it.idAkunKas to "${it.idAkunKas} — ${it.namaAkunPerusahaan}" },
                            onSelect = { idAkunKas = it }
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { showAddDialog = false }) { Text("Batal") }
                            Button(
                                onClick = {
                                    viewModel.addPengeluaranOperasional(divisi, rincian.trim(), qty, harga, tanggal, idAkunKas) {
                                        showAddDialog = false
                                    }
                                },
                                enabled = rincian.isNotBlank() && harga > 0L,
                                modifier = Modifier.testTag("save_expense_button")
                            ) { Text("Simpan") }
                        }
                    }
                }
            }
        } else {
            var tanggal by remember { mutableStateOf(WibUtils.getTodayWIB()) }
            var keterangan by remember { mutableStateOf("") }
            var jumlahStr by remember { mutableStateOf("") }
            var idAkunKas by remember { mutableStateOf("KAS-PT-01") }
            Dialog(onDismissRequest = { showAddDialog = false }) {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Catat Pemasukan Umum", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(value = tanggal, onValueChange = { tanggal = it }, label = { Text("Tanggal (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = keterangan, onValueChange = { keterangan = it }, label = { Text("Keterangan Pemasukan *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("general_income_desc_input"))
                        OutlinedTextField(
                            value = jumlahStr,
                            onValueChange = { jumlahStr = it.filter(Char::isDigit) },
                            label = { Text("Jumlah Total (Rp)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("general_income_amount_input")
                        )
                        SearchablePickerField(
                            label = "Akun Kas Penerimaan",
                            selectedLabel = state.activeKasAccounts.firstOrNull { it.idAkunKas == idAkunKas }
                                ?.let { "${it.idAkunKas} — ${it.namaAkunPerusahaan}" } ?: idAkunKas,
                            items = state.activeKasAccounts.map { it.idAkunKas to "${it.idAkunKas} — ${it.namaAkunPerusahaan}" },
                            onSelect = { idAkunKas = it }
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { showAddDialog = false }) { Text("Batal") }
                            Button(
                                onClick = {
                                    viewModel.addPemasukanUmum(tanggal, keterangan.trim(), jumlahStr.toLongOrNull() ?: 0L, idAkunKas) {
                                        showAddDialog = false
                                    }
                                },
                                enabled = keterangan.isNotBlank() && (jumlahStr.toLongOrNull() ?: 0L) > 0L,
                                modifier = Modifier.testTag("save_general_income_button")
                            ) { Text("Simpan") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Rekap3DivisiScreen(state: NajwaUiState) {
    val ext = LocalNajwaColors.current
    var allPeriods by remember { mutableStateOf(false) }
    val filterCode = if (allPeriods) "ALL" else state.activePeriod
    val rekap = remember(
        filterCode, state.shootingOrders, state.divisiDailyIncome,
        state.pemasukanUmum, state.pengeluaranOperasional, state.keberangkatanList, state.kasBonList
    ) {
        LedgerCalculator.computeRekap3Divisi(
            filterCode, state.shootingOrders, state.divisiDailyIncome,
            state.pemasukanUmum, state.pengeluaranOperasional, state.keberangkatanList, state.kasBonList
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Rekap Laba Rugi 3 Divisi",
                subtitle = if (allPeriods) "Konsolidasi seluruh periode" else "Periode ${LedgerCalculator.formatPeriodLabel(state.activePeriod)}",
                trailing = {
                    FilterChip(
                        selected = allPeriods,
                        onClick = { allPeriods = !allPeriods },
                        label = { Text(if (allPeriods) "Semua" else state.activePeriod) },
                        modifier = Modifier.testTag("rekap_period_toggle")
                    )
                }
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiMetricCard(
                    title = "Laba Rugi Akrual",
                    valueText = LedgerCalculator.formatRupiah(rekap.labaRugiAkrual),
                    subtitle = "Omzet Akrual: ${LedgerCalculator.formatRupiah(rekap.totalOmzetAkrual)}",
                    icon = Icons.Default.Assessment,
                    accentColor = if (rekap.labaRugiAkrual >= 0) ext.emerald else ext.rose,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Arus Kas Bersih",
                    valueText = LedgerCalculator.formatRupiah(rekap.arusKasBersih),
                    subtitle = "Kas Masuk: ${LedgerCalculator.formatRupiah(rekap.totalKasMasuk)}",
                    icon = Icons.Default.AccountBalance,
                    accentColor = if (rekap.arusKasBersih >= 0) ext.sky else ext.rose,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            StudioCard {
                Text("Rincian Laba / Rugi per Unit Usaha", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                RekapLine("1. Photo & Video Shooting (Omzet Boking)", rekap.omzetShooting, ext.emerald)
                RekapLine("   ↳ Kas Masuk DP/Lunas Shooting", rekap.kasMasukShooting, ext.sky)
                RekapLine("   ↳ Piutang Belum Terbayar", rekap.piutangShooting, ext.amber)
                RekapLine("   ↳ Biaya Operasional Shooting", -rekap.biayaShooting, ext.rose)
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                RekapLine("2. Cetak Foto Studio (Omzet)", rekap.omzetCetakFoto, ext.emerald)
                RekapLine("   ↳ Biaya Bahan Cetak Foto", -rekap.biayaCetakFoto, ext.rose)
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                RekapLine("3. Printing & Percetakan (Omzet)", rekap.omzetPrinting, ext.emerald)
                RekapLine("   ↳ Biaya Produksi Printing", -rekap.biayaPrinting, ext.rose)
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                RekapLine("5. Pemasukan Umum Non-Divisi", rekap.pemasukanUmumTotal, ext.emerald)
                RekapLine("   ↳ Biaya Umum / Lain-lain", -rekap.biayaUmum, ext.rose)
                RekapLine("   ↳ Honor Kru Periode (Akrual)", -rekap.honorKruPeriode, ext.rose)
                RekapLine("   ↳ Kas Bon Cair (Kas Keluar)", -rekap.kasBonCairPeriode, ext.amber)
            }
        }
        item {
            StudioCard {
                Text("Saldo Berjalan Akun Kas Perusahaan", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                state.activeKasAccounts.forEach { acc ->
                    val bal = state.kasBalances[acc.idAkunKas] ?: acc.saldoAwal
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${acc.idAkunKas} · ${acc.namaAkunPerusahaan}", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                            Text(acc.divisiTerkait, style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                        }
                        StatusPill(
                            LedgerCalculator.formatRupiah(bal),
                            if (bal >= 0) ext.emerald else ext.rose
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RekapLine(label: String, value: Long, color: androidx.compose.ui.graphics.Color) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(LedgerCalculator.formatRupiah(value), style = MonoMetricStyle, color = color)
    }
}
