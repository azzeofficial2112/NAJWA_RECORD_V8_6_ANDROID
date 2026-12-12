package com.example.util

import com.example.data.AppConstants
import com.example.data.model.AdminAccount
import com.example.data.model.Division
import com.example.data.model.DivisiDailyIncomeRecord
import com.example.data.model.Employee
import com.example.data.model.EmployeeLedgerRow
import com.example.data.model.HistoricalSaldoRow
import com.example.data.model.KasBonRecord
import com.example.data.model.KeberangkatanRecord
import com.example.data.model.MasterKasPerusahaanRecord
import com.example.data.model.MonthlyArchiveSnapshot
import com.example.data.model.PemasukanUmumRecord
import com.example.data.model.PengeluaranOperasionalRecord
import com.example.data.model.PortalRole
import com.example.data.model.ShootingOrderRecord
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

data class DivisionSummaryRow(
    val division: Division,
    val jumlahPersonel: Int,
    val totalTugas: Int,
    val totalHak: Long,
    val totalKasBon: Long,
    val saldoAkhir: Long
)

data class ReportTotals(
    val saldoAwal: Long,
    val totalTugas: Int,
    val totalHak: Long,
    val totalKasBon: Long,
    val saldoAkhir: Long
)

data class ReportFilteredResult(
    val brkRows: List<KeberangkatanRecord>,
    val ksbAllStatusRows: List<KasBonRecord>,
    val ledgerRows: List<EmployeeLedgerRow>,
    val divisionSummary: List<DivisionSummaryRow>,
    val totals: ReportTotals
)

data class Rekap3DivisiSummary(
    val periodeFilter: String,
    val omzetShooting: Long,
    val kasMasukShooting: Long,
    val piutangShooting: Long,
    val omzetCetakFoto: Long,
    val omzetPrinting: Long,
    val pemasukanUmumTotal: Long,
    val totalOmzetAkrual: Long,
    val totalKasMasuk: Long,
    val biayaShooting: Long,
    val biayaCetakFoto: Long,
    val biayaPrinting: Long,
    val biayaUmum: Long,
    val honorKruPeriode: Long,
    val kasBonCairPeriode: Long,
    val totalPengeluaranOperasional: Long,
    val labaRugiAkrual: Long,
    val arusKasBersih: Long
)

object LedgerCalculator {
    private val ID_LOCALE = Locale("id", "ID")
    private val PERIOD_MONTH_LABELS = listOf(
        "Januari", "Februari", "Maret", "April", "Mei", "Juni",
        "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    )
    private val WEEK_ORDER = listOf("Minggu 1", "Minggu 2", "Minggu 3", "Minggu 4", "Minggu 5")

    fun formatRupiah(amount: Long): String {
        val fmt = NumberFormat.getNumberInstance(ID_LOCALE).format(abs(amount))
        return if (amount < 0) "-Rp $fmt" else "Rp $fmt"
    }

    fun formatRupiah(amount: Double): String = formatRupiah(kotlin.math.round(amount).toLong())

    fun getDivisionName(divisiId: String, divisionList: List<Division>): String {
        val found = divisionList.firstOrNull { it.id == divisiId && !it.isDeleted }
        return if (found != null) "${found.kode} — ${found.nama}" else divisiId
    }

    fun formatPeriodLabel(code: String): String {
        AppConstants.AVAILABLE_PERIODS.firstOrNull { it.first == code }?.let { return it.second }
        val match = Regex("^(\\d{4})-(\\d{2})$").find(code.trim())
        if (match != null) {
            val y = match.groupValues[1].toIntOrNull() ?: 2026
            val mIdx = (match.groupValues[2].toIntOrNull() ?: 1) - 1
            if (mIdx in 0..11) return "${PERIOD_MONTH_LABELS[mIdx]} $y"
        }
        return code
    }

    fun getPreviousPeriodCode(code: String): String {
        val match = Regex("^(\\d{4})-(\\d{2})$").find(code.trim())
        if (match != null) {
            var y = match.groupValues[1].toIntOrNull() ?: 2026
            var m = (match.groupValues[2].toIntOrNull() ?: 1) - 1
            if (m < 1) {
                m = 12
                y -= 1
            }
            val prev = "%04d-%02d".format(y, m)
            return if (prev < "2026-11") "2026-11" else prev
        }
        return "2026-11"
    }

    fun getNextPeriodCode(code: String): String {
        val match = Regex("^(\\d{4})-(\\d{2})$").find(code.trim())
        if (match != null) {
            var y = match.groupValues[1].toIntOrNull() ?: 2026
            var m = (match.groupValues[2].toIntOrNull() ?: 1) + 1
            if (m > 12) {
                m = 1
                y += 1
            }
            return "%04d-%02d".format(y, m)
        }
        return AppConstants.AVAILABLE_PERIODS.lastOrNull()?.first ?: "2027-07"
    }

    fun compareAppVersions(serverVersion: String, currentVersion: String): Int {
        val cleanA = serverVersion.removePrefix("v").removePrefix("V").trim()
        val cleanB = currentVersion.removePrefix("v").removePrefix("V").trim()
        if (cleanA.isEmpty()) return 0
        val partsA = cleanA.split(".").map { it.toIntOrNull() ?: 0 }
        val partsB = cleanB.split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val a = partsA.getOrElse(i) { 0 }
            val b = partsB.getOrElse(i) { 0 }
            if (a > b) return 1
            if (a < b) return -1
        }
        return 0
    }

    fun inferAdminAccountRole(acc: AdminAccount): PortalRole {
        if (acc.role == PortalRole.TEKNISI_DEVELOPER || acc.role == PortalRole.OWNER_CEO || acc.role == PortalRole.ADMIN) {
            if (!(acc.id.startsWith("DEV-", ignoreCase = true) || acc.username.equals("develover", ignoreCase = true))) {
                if (!(acc.id.startsWith("OWN-", ignoreCase = true))) {
                    return acc.role
                }
            } else {
                return PortalRole.TEKNISI_DEVELOPER
            }
            return acc.role
        }
        val upperId = acc.id.uppercase()
        val lowerJab = acc.jabatan.lowercase()
        val lowerUser = acc.username.lowercase()
        return when {
            upperId.startsWith("DEV-") || lowerUser == "develover" || "teknisi" in lowerJab || "developer" in lowerJab ->
                PortalRole.TEKNISI_DEVELOPER
            upperId.startsWith("OWN-") || "owner" in lowerJab || "ceo" in lowerJab ->
                PortalRole.OWNER_CEO
            else -> PortalRole.ADMIN
        }
    }

    fun ensureCoreRoleAccounts(accounts: List<AdminAccount>, includeDeveloper: Boolean = false): List<AdminAccount> {
        val normalized = accounts
            .filter { !it.isDeleted }
            .map { it.copy(pin = "", role = inferAdminAccountRole(it)) }
            .filter {
                includeDeveloper || (
                    it.role != PortalRole.TEKNISI_DEVELOPER &&
                        !it.username.equals("develover", ignoreCase = true) &&
                        !it.id.equals("DEV-001", ignoreCase = true)
                    )
            }
            .toMutableList()
        val placeholders = AppConstants.coreAdminPlaceholders()
        if (normalized.none { inferAdminAccountRole(it) == PortalRole.OWNER_CEO }) {
            normalized.add(0, placeholders[1])
        }
        if (includeDeveloper && normalized.none { inferAdminAccountRole(it) == PortalRole.TEKNISI_DEVELOPER }) {
            normalized.add(0, placeholders[0])
        }
        return normalized
    }

    fun isEligibleDepartureStatus(statusTugas: String): Boolean {
        val n = statusTugas.trim().lowercase()
        return n == "berangkat" || n == "selesai"
    }

    fun isApprovedKasBonStatus(statusPersetujuan: String): Boolean {
        val n = statusPersetujuan.trim().lowercase()
        return n == "dicairkan" || n == "disetujui"
    }

    fun resolveOpeningBalanceForMonth(
        employeeId: String,
        monthCode: String,
        monthlyArchives: Map<String, MonthlyArchiveSnapshot>,
        saldoNov2026: List<HistoricalSaldoRow>
    ): Long {
        if (monthCode == "2026-12") {
            val novArch = monthlyArchives["2026-11"]
            if (novArch != null && !novArch.isDeleted) {
                novArch.rows.firstOrNull { it.employee.id == employeeId }?.let { return it.saldoAkhir }
            }
            val novHist = saldoNov2026.firstOrNull { it.idKaryawan == employeeId && !it.isDeleted }
            return novHist?.saldoAkhirNov2026 ?: 0L
        }
        val prevCode = getPreviousPeriodCode(monthCode)
        val prevArchive = monthlyArchives[prevCode]
        if (prevArchive != null && !prevArchive.isDeleted) {
            return prevArchive.rows.firstOrNull { it.employee.id == employeeId }?.saldoAkhir ?: 0L
        }
        return 0L
    }

    fun computeEmployeeLedger(
        employees: List<Employee>,
        divisions: List<Division>,
        activePeriod: String,
        monthlyArchives: Map<String, MonthlyArchiveSnapshot>,
        keberangkatanList: List<KeberangkatanRecord>,
        kasBonList: List<KasBonRecord>,
        saldoNov2026: List<HistoricalSaldoRow>
    ): List<EmployeeLedgerRow> {
        val activeEmployees = employees.filter { !it.isDeleted }
        val activeBrk = keberangkatanList.filter { !it.isDeleted }
        val activeKsb = kasBonList.filter { !it.isDeleted }

        return activeEmployees.map { emp ->
            val saldoAwal = resolveOpeningBalanceForMonth(emp.id, activePeriod, monthlyArchives, saldoNov2026)
            val empBrk = activeBrk.filter {
                it.periodeBulan == activePeriod &&
                    it.idKaryawan == emp.id &&
                    isEligibleDepartureStatus(it.statusTugas)
            }
            val empKsb = activeKsb.filter {
                it.tanggalPengajuan.startsWith(activePeriod) &&
                    it.idKaryawan == emp.id &&
                    isApprovedKasBonStatus(it.statusPersetujuan)
            }
            val totalHak = empBrk.sumOf { maxOf(0L, it.tarifManual) }
            val totalKasBon = empKsb.sumOf { maxOf(0L, it.nominalDisetujui) }
            val saldoBerjalan = totalHak - totalKasBon
            val saldoAkhir = saldoAwal + saldoBerjalan
            EmployeeLedgerRow(
                employee = emp,
                divisiNama = getDivisionName(emp.divisiId, divisions),
                saldoAwal = saldoAwal,
                jmlTugas = empBrk.size,
                totalHak = totalHak,
                totalKasBon = totalKasBon,
                saldoBerjalan = saldoBerjalan,
                saldoAkhir = saldoAkhir,
                posisi = when {
                    saldoAkhir > 0 -> "Hak Kerja Lebih Besar"
                    saldoAkhir < 0 -> "Piutang Kas Bon"
                    else -> "Imbang / Nihil"
                }
            )
        }
    }

    fun computeReportFilteredData(
        employees: List<Employee>,
        divisions: List<Division>,
        reportMode: String, // "MINGGUAN", "BULANAN", "TAHUNAN"
        reportMonth: String,
        reportWeek: String,
        reportYear: String,
        keberangkatanList: List<KeberangkatanRecord>,
        kasBonList: List<KasBonRecord>,
        monthlyArchives: Map<String, MonthlyArchiveSnapshot>,
        saldoNov2026: List<HistoricalSaldoRow>
    ): ReportFilteredResult {
        val targetWeekIdx = WEEK_ORDER.indexOf(reportWeek).coerceAtLeast(0)
        val activeEmployees = employees.filter { !it.isDeleted }
        val activeDivisions = divisions.filter { !it.isDeleted }
        val activeBrk = keberangkatanList.filter { !it.isDeleted }
        val activeKsb = kasBonList.filter { !it.isDeleted }

        val brkRows = activeBrk.filter { b ->
            isEligibleDepartureStatus(b.statusTugas) && when (reportMode) {
                "MINGGUAN" -> b.periodeBulan == reportMonth && b.periodeMinggu == reportWeek
                "BULANAN" -> b.periodeBulan == reportMonth
                else -> b.periodeBulan.startsWith(reportYear)
            }
        }

        val ksbAllStatusRows = activeKsb.filter { k ->
            when (reportMode) {
                "MINGGUAN" -> k.tanggalPengajuan.startsWith(reportMonth) && WibUtils.getWeekOfMonth(k.tanggalPengajuan) == reportWeek
                "BULANAN" -> k.tanggalPengajuan.startsWith(reportMonth)
                else -> k.tanggalPengajuan.startsWith(reportYear)
            }
        }
        val ksbApprovedRows = ksbAllStatusRows.filter { isApprovedKasBonStatus(it.statusPersetujuan) }
        val archive2026 = monthlyArchives["2026-12"]

        val ledgerRows = activeEmployees.map { emp ->
            val saldoAwal = when (reportMode) {
                "BULANAN" -> resolveOpeningBalanceForMonth(emp.id, reportMonth, monthlyArchives, saldoNov2026)
                "MINGGUAN" -> {
                    val monthStart = resolveOpeningBalanceForMonth(emp.id, reportMonth, monthlyArchives, saldoNov2026)
                    val earlierWeeks = WEEK_ORDER.take(targetWeekIdx)
                    val earlierHak = activeBrk.filter {
                        it.idKaryawan == emp.id &&
                            it.periodeBulan == reportMonth &&
                            isEligibleDepartureStatus(it.statusTugas) &&
                            it.periodeMinggu in earlierWeeks
                    }.sumOf { maxOf(0L, it.tarifManual) }
                    val earlierKsb = activeKsb.filter {
                        it.idKaryawan == emp.id &&
                            it.tanggalPengajuan.startsWith(reportMonth) &&
                            isApprovedKasBonStatus(it.statusPersetujuan) &&
                            WibUtils.getWeekOfMonth(it.tanggalPengajuan) in earlierWeeks
                    }.sumOf { maxOf(0L, it.nominalDisetujui) }
                    monthStart + (earlierHak - earlierKsb)
                }
                else -> {
                    if (reportYear == "2026") {
                        resolveOpeningBalanceForMonth(emp.id, "2026-12", monthlyArchives, saldoNov2026)
                    } else if (archive2026 != null && !archive2026.isDeleted) {
                        archive2026.rows.firstOrNull { it.employee.id == emp.id }?.saldoAkhir ?: 0L
                    } else 0L
                }
            }

            val empBrk = brkRows.filter { it.idKaryawan == emp.id }
            val empKsb = ksbApprovedRows.filter { it.idKaryawan == emp.id }
            val totalHak = empBrk.sumOf { maxOf(0L, it.tarifManual) }
            val totalKasBon = empKsb.sumOf { maxOf(0L, it.nominalDisetujui) }
            val saldoBerjalan = totalHak - totalKasBon
            val saldoAkhir = saldoAwal + saldoBerjalan

            EmployeeLedgerRow(
                employee = emp,
                divisiNama = getDivisionName(emp.divisiId, activeDivisions),
                saldoAwal = saldoAwal,
                jmlTugas = empBrk.size,
                totalHak = totalHak,
                totalKasBon = totalKasBon,
                saldoBerjalan = saldoBerjalan,
                saldoAkhir = saldoAkhir,
                posisi = when {
                    saldoAkhir > 0 -> "Hak Kerja Lebih Besar"
                    saldoAkhir < 0 -> "Piutang Kas Bon"
                    else -> "Imbang / Nihil"
                }
            )
        }

        val divisionSummary = activeDivisions.map { div ->
            val divEmps = ledgerRows.filter { it.employee.divisiId == div.id }
            DivisionSummaryRow(
                division = div,
                jumlahPersonel = divEmps.size,
                totalTugas = divEmps.sumOf { it.jmlTugas },
                totalHak = divEmps.sumOf { it.totalHak },
                totalKasBon = divEmps.sumOf { it.totalKasBon },
                saldoAkhir = divEmps.sumOf { it.saldoAkhir }
            )
        }

        val totals = ReportTotals(
            saldoAwal = ledgerRows.sumOf { it.saldoAwal },
            totalTugas = ledgerRows.sumOf { it.jmlTugas },
            totalHak = ledgerRows.sumOf { it.totalHak },
            totalKasBon = ledgerRows.sumOf { it.totalKasBon },
            saldoAkhir = ledgerRows.sumOf { it.saldoAkhir }
        )
        return ReportFilteredResult(brkRows, ksbAllStatusRows, ledgerRows, divisionSummary, totals)
    }

    fun computeKasPerusahaanBalances(
        kasAccounts: List<MasterKasPerusahaanRecord>,
        shootingOrders: List<ShootingOrderRecord>,
        divisiDailyIncome: List<DivisiDailyIncomeRecord>,
        pemasukanUmum: List<PemasukanUmumRecord>,
        pengeluaranOperasional: List<PengeluaranOperasionalRecord>,
        kasBonList: List<KasBonRecord>
    ): Map<String, Long> {
        val map = linkedMapOf<String, Long>()
        kasAccounts.filter { !it.isDeleted }.forEach { acc ->
            map[acc.idAkunKas] = acc.saldoAwal
        }
        shootingOrders.filter { !it.isDeleted }.forEach { o ->
            val kasId = o.idAkunKas.ifBlank { "KAS-PT-02" }
            val cashIn = o.dpPembayaran.coerceAtMost(o.totalHargaBoking.coerceAtLeast(o.dpPembayaran))
            map[kasId] = (map[kasId] ?: 0L) + cashIn
        }
        divisiDailyIncome.filter { !it.isDeleted }.forEach { d ->
            val kasId = d.idAkunKas.ifBlank { if (d.divisiKode == "PRINTING") "KAS-PT-04" else "KAS-PT-03" }
            map[kasId] = (map[kasId] ?: 0L) + d.totalPemasukan
        }
        pemasukanUmum.filter { !it.isDeleted }.forEach { p ->
            val kasId = p.idAkunKas.ifBlank { "KAS-PT-01" }
            map[kasId] = (map[kasId] ?: 0L) + p.jumlahTotal
        }
        pengeluaranOperasional.filter { !it.isDeleted }.forEach { e ->
            val kasId = e.idAkunKas.ifBlank { "KAS-PT-01" }
            map[kasId] = (map[kasId] ?: 0L) - e.hargaTotal
        }
        kasBonList.filter { !it.isDeleted && isApprovedKasBonStatus(it.statusPersetujuan) }.forEach { k ->
            map["KAS-PT-01"] = (map["KAS-PT-01"] ?: 0L) - k.nominalDisetujui
        }
        return map
    }

    fun computeRekap3Divisi(
        periodeFilter: String, // "ALL" or "YYYY-MM"
        shootingOrders: List<ShootingOrderRecord>,
        divisiDailyIncome: List<DivisiDailyIncomeRecord>,
        pemasukanUmum: List<PemasukanUmumRecord>,
        pengeluaranOperasional: List<PengeluaranOperasionalRecord>,
        keberangkatanList: List<KeberangkatanRecord>,
        kasBonList: List<KasBonRecord>
    ): Rekap3DivisiSummary {
        fun matchDate(dateStr: String): Boolean = periodeFilter == "ALL" || dateStr.startsWith(periodeFilter)

        val orders = shootingOrders.filter { !it.isDeleted && matchDate(it.tanggalOrder) }
        val omzetShooting = orders.sumOf { maxOf(0L, it.totalHargaBoking) }
        val kasMasukShooting = orders.sumOf { maxOf(0L, it.dpPembayaran) }
        val piutangShooting = orders.sumOf { maxOf(0L, it.totalHargaBoking - it.dpPembayaran) }

        val daily = divisiDailyIncome.filter { !it.isDeleted && matchDate(it.tanggalInput) }
        val omzetCetakFoto = daily.filter { it.divisiKode == "CETAK_FOTO" }.sumOf { maxOf(0L, it.totalPemasukan) }
        val omzetPrinting = daily.filter { it.divisiKode == "PRINTING" }.sumOf { maxOf(0L, it.totalPemasukan) }

        val pemUmum = pemasukanUmum.filter { !it.isDeleted && matchDate(it.tanggal) }.sumOf { maxOf(0L, it.jumlahTotal) }

        val peng = pengeluaranOperasional.filter { !it.isDeleted && matchDate(it.tanggalPengeluaran) }
        val biayaShooting = peng.filter { "shooting" in it.namaDivisi.lowercase() || "shotting" in it.namaDivisi.lowercase() }.sumOf { maxOf(0L, it.hargaTotal) }
        val biayaCetakFoto = peng.filter { "cetak foto" in it.namaDivisi.lowercase() }.sumOf { maxOf(0L, it.hargaTotal) }
        val biayaPrinting = peng.filter { "printing" in it.namaDivisi.lowercase() }.sumOf { maxOf(0L, it.hargaTotal) }
        val biayaUmum = peng.filter {
            val l = it.namaDivisi.lowercase()
            "shooting" !in l && "shotting" !in l && "cetak foto" !in l && "printing" !in l
        }.sumOf { maxOf(0L, it.hargaTotal) }

        val honorKru = keberangkatanList
            .filter { !it.isDeleted && (periodeFilter == "ALL" || it.periodeBulan == periodeFilter) && isEligibleDepartureStatus(it.statusTugas) }
            .sumOf { maxOf(0L, it.tarifManual) }
        val kasBonCair = kasBonList
            .filter { !it.isDeleted && matchDate(it.tanggalPengajuan) && isApprovedKasBonStatus(it.statusPersetujuan) }
            .sumOf { maxOf(0L, it.nominalDisetujui) }

        val totalOmzetAkrual = omzetShooting + omzetCetakFoto + omzetPrinting + pemUmum
        val totalKasMasuk = kasMasukShooting + omzetCetakFoto + omzetPrinting + pemUmum
        val totalPengeluaran = biayaShooting + biayaCetakFoto + biayaPrinting + biayaUmum
        val labaRugiAkrual = totalOmzetAkrual - totalPengeluaran - honorKru
        val arusKasBersih = totalKasMasuk - totalPengeluaran - kasBonCair

        return Rekap3DivisiSummary(
            periodeFilter = periodeFilter,
            omzetShooting = omzetShooting,
            kasMasukShooting = kasMasukShooting,
            piutangShooting = piutangShooting,
            omzetCetakFoto = omzetCetakFoto,
            omzetPrinting = omzetPrinting,
            pemasukanUmumTotal = pemUmum,
            totalOmzetAkrual = totalOmzetAkrual,
            totalKasMasuk = totalKasMasuk,
            biayaShooting = biayaShooting,
            biayaCetakFoto = biayaCetakFoto,
            biayaPrinting = biayaPrinting,
            biayaUmum = biayaUmum,
            honorKruPeriode = honorKru,
            kasBonCairPeriode = kasBonCair,
            totalPengeluaranOperasional = totalPengeluaran,
            labaRugiAkrual = labaRugiAkrual,
            arusKasBersih = arusKasBersih
        )
    }
}
