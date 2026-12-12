package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.PortalRole
import com.example.ui.NajwaRoutes
import com.example.ui.NajwaUiState
import com.example.ui.NajwaViewModel
import com.example.ui.components.BarChartEntry
import com.example.ui.components.ComparisonBarCanvas
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.StudioCard
import com.example.ui.theme.LocalNajwaColors
import com.example.ui.theme.MonoMetricStyle
import com.example.util.LedgerCalculator

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    state: NajwaUiState,
    viewModel: NajwaViewModel,
    onNavigate: (String) -> Unit
) {
    val ext = LocalNajwaColors.current
    val ledger = remember(state.ledgerRows) { state.ledgerRows }
    val rekap = remember(state.rekapPeriode) { state.rekapPeriode }
    val totalSaldoKru = ledger.sumOf { it.saldoAkhir }
    val totalHakKru = ledger.sumOf { it.totalHak }
    val totalKasBonKru = ledger.sumOf { it.totalKasBon }
    val totalKasPerusahaan = state.kasBalances.values.sum()
    val pendingKasBon = state.activeKasBon.filter { it.statusPersetujuan.equals("Menunggu", ignoreCase = true) }
    val isOwnerOrTech = state.session?.role == PortalRole.OWNER_CEO || state.session?.role == PortalRole.TEKNISI_DEVELOPER

    val divChartEntries = remember(rekap, ext) {
        listOf(
            BarChartEntry("Shooting", rekap.omzetShooting, rekap.biayaShooting, ext.emerald, ext.rose),
            BarChartEntry("Cetak Foto", rekap.omzetCetakFoto, rekap.biayaCetakFoto, ext.emerald, ext.rose),
            BarChartEntry("Printing", rekap.omzetPrinting, rekap.biayaPrinting, ext.emerald, ext.rose),
            BarChartEntry("Umum", rekap.pemasukanUmumTotal, rekap.biayaUmum, ext.sky, ext.amber)
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            SectionHeader(
                title = "Dashboard Eksekutif",
                subtitle = "Periode ${LedgerCalculator.formatPeriodLabel(state.activePeriod)} · Sumber: ${state.activeDatasetSource}"
            )
        }

        if (state.isLoading && state.serverTimestamp == null) {
            item {
                StudioCard(containerColor = ext.skyContainer.copy(alpha = 0.2f), borderColor = ext.sky.copy(alpha = 0.45f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Column {
                            Text("Mengambil Data Studio...", style = MaterialTheme.typography.titleSmall)
                            Text("Menghubungkan ke Server PC 1 / Google Spreadsheet.", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                        }
                    }
                }
            }
        } else if (!state.dataLoadError.isNullOrBlank()) {
            item {
                StudioCard(containerColor = ext.roseContainer.copy(alpha = 0.25f), borderColor = ext.rose.copy(alpha = 0.5f)) {
                    Text("Gagal Memuat Data", style = MaterialTheme.typography.titleSmall, color = ext.rose)
                    Spacer(Modifier.height(4.dp))
                    Text(state.dataLoadError, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { viewModel.loadAllData() },
                        modifier = Modifier.testTag("dash_retry_load_button")
                    ) {
                        Text("Muat Ulang Data")
                    }
                }
            }
        }

        // 4 KPI Cards (2-column on wide / 2x2 grid or 1-column on narrow)
        item {
            BoxWithConstraints {
                val twoCols = maxWidth >= 520.dp
                if (twoCols) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            KpiMetricCard(
                                title = "Kas Perusahaan",
                                valueText = LedgerCalculator.formatRupiah(totalKasPerusahaan),
                                subtitle = "${state.activeKasAccounts.size} akun kas tunai, bank & QRIS",
                                icon = Icons.Default.AccountBalanceWallet,
                                accentColor = ext.emerald,
                                modifier = Modifier.weight(1f),
                                testTag = "kpi_kas_perusahaan"
                            )
                            KpiMetricCard(
                                title = "Laba Bersih 3 Divisi",
                                valueText = LedgerCalculator.formatRupiah(rekap.labaRugiAkrual),
                                subtitle = "Omzet ${LedgerCalculator.formatRupiah(rekap.totalOmzetAkrual)}",
                                icon = Icons.Default.Assessment,
                                accentColor = if (rekap.labaRugiAkrual >= 0) ext.sky else ext.rose,
                                modifier = Modifier.weight(1f),
                                testTag = "kpi_laba_3divisi"
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            KpiMetricCard(
                                title = "Hak Kerja Kru",
                                valueText = LedgerCalculator.formatRupiah(totalHakKru),
                                subtitle = "${state.activeKeberangkatan.count { it.periodeBulan == state.activePeriod }} tugas aktif periode ini",
                                icon = Icons.Default.DirectionsCar,
                                accentColor = ext.indigo,
                                modifier = Modifier.weight(1f),
                                testTag = "kpi_hak_kru"
                            )
                            KpiMetricCard(
                                title = "Saldo Net 32 Kru",
                                valueText = LedgerCalculator.formatRupiah(totalSaldoKru),
                                subtitle = "Kas Bon Cair: ${LedgerCalculator.formatRupiah(totalKasBonKru)}",
                                icon = Icons.Default.Groups,
                                accentColor = ext.amber,
                                modifier = Modifier.weight(1f),
                                testTag = "kpi_saldo_kru"
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiMetricCard(
                            title = "Kas Perusahaan (${state.activeKasAccounts.size} Akun)",
                            valueText = LedgerCalculator.formatRupiah(totalKasPerusahaan),
                            subtitle = "Arus kas bersih periode: ${LedgerCalculator.formatRupiah(rekap.arusKasBersih)}",
                            icon = Icons.Default.AccountBalanceWallet,
                            accentColor = ext.emerald,
                            testTag = "kpi_kas_perusahaan"
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KpiMetricCard(
                                title = "Laba 3 Divisi",
                                valueText = LedgerCalculator.formatRupiah(rekap.labaRugiAkrual),
                                subtitle = "Omzet: ${LedgerCalculator.formatRupiah(rekap.totalOmzetAkrual)}",
                                icon = Icons.Default.Assessment,
                                accentColor = if (rekap.labaRugiAkrual >= 0) ext.sky else ext.rose,
                                modifier = Modifier.weight(1f),
                                testTag = "kpi_laba_3divisi"
                            )
                            KpiMetricCard(
                                title = "Saldo Kru",
                                valueText = LedgerCalculator.formatRupiah(totalSaldoKru),
                                subtitle = "Hak: ${LedgerCalculator.formatRupiah(totalHakKru)}",
                                icon = Icons.Default.Groups,
                                accentColor = ext.amber,
                                modifier = Modifier.weight(1f),
                                testTag = "kpi_saldo_kru"
                            )
                        }
                    }
                }
            }
        }

        // Quick Actions
        item {
            StudioCard {
                Text("Aksi Cepat Operasional", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { onNavigate(NajwaRoutes.SHOOTING) },
                        modifier = Modifier.testTag("quick_action_shooting")
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Boking Shooting")
                    }
                    FilledTonalButton(
                        onClick = { onNavigate(NajwaRoutes.KEBERANGKATAN) },
                        modifier = Modifier.testTag("quick_action_keberangkatan")
                    ) {
                        Icon(Icons.Default.DirectionsCar, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Input Tugas Kru")
                    }
                    FilledTonalButton(
                        onClick = { onNavigate(NajwaRoutes.PENGELUARAN) },
                        modifier = Modifier.testTag("quick_action_pengeluaran")
                    ) {
                        Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Catat Biaya/Kas")
                    }
                    OutlinedButton(
                        onClick = { onNavigate(NajwaRoutes.LAPORAN_PDF) },
                        modifier = Modifier.testTag("quick_action_laporan")
                    ) {
                        Icon(Icons.Default.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ekspor Slip PDF")
                    }
                }
            }
        }

        // 3-Division Revenue vs Expense Chart
        item {
            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Omzet vs Biaya per Divisi", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Hijau: Pemasukan · Merah: Pengeluaran Operasional",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText
                        )
                    }
                    TextButton(onClick = { onNavigate(NajwaRoutes.REKAP_3DIV) }) {
                        Text("Detail 3 Divisi")
                    }
                }
                Spacer(Modifier.height(10.dp))
                ComparisonBarCanvas(entries = divChartEntries)
            }
        }

        // Pending Kas Bon Section
        item {
            SectionHeader(
                title = "Antrean Persetujuan Kas Bon (${pendingKasBon.size})",
                subtitle = if (isOwnerOrTech) "Tinjau dan cairkan pengajuan kru" else "Menunggu otorisasi Owner / CEO",
                trailing = {
                    TextButton(onClick = { onNavigate(NajwaRoutes.KAS_BON) }) {
                        Text("Lihat Semua")
                    }
                }
            )
        }

        if (pendingKasBon.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Payments,
                    title = "Tidak Ada Antrean Kas Bon",
                    description = "Semua pengajuan kas bon pada periode aktif sudah diproses."
                )
            }
        } else {
            items(pendingKasBon.take(5), key = { it.id }) { item ->
                StudioCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.namaKaryawan, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${item.tanggalPengajuan} · ${item.keperluan}",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.mutedText
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                LedgerCalculator.formatRupiah(item.nominalDiajukan),
                                style = MonoMetricStyle,
                                color = ext.amber
                            )
                            StatusPill("Menunggu", ext.amber)
                        }
                    }
                    if (isOwnerOrTech) {
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.decideKasBon(item, approve = false, reason = "Ditolak dari Dashboard") },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.rose),
                                modifier = Modifier.testTag("dash_reject_kasbon_${item.id}")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Tolak")
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = { viewModel.decideKasBon(item, approve = true) },
                                modifier = Modifier.testTag("dash_approve_kasbon_${item.id}")
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Cairkan")
                            }
                        }
                    }
                }
            }
        }
    }
}
