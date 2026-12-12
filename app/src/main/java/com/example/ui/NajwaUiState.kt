package com.example.ui

import com.example.data.AppConstants
import com.example.data.local.NajwaSettingsSnapshot
import com.example.data.model.AdminAccount
import com.example.data.model.AppConfig
import com.example.data.model.ApprovalLog
import com.example.data.model.ArsipKasBonRow
import com.example.data.model.ArsipKeberangkatanRow
import com.example.data.model.ArsipNovKasBonRow
import com.example.data.model.ArsipNovKeberangkatanRow
import com.example.data.model.AuditLog
import com.example.data.model.AuthSession
import com.example.data.model.DatasetBundle
import com.example.data.model.DbHealthInfo
import com.example.data.model.DeleteConfirmTarget
import com.example.data.model.DivisiDailyIncomeRecord
import com.example.data.model.Division
import com.example.data.model.Employee
import com.example.data.model.EmployeeLedgerRow
import com.example.data.model.HistoricalSaldoRow
import com.example.data.model.KasBonRecord
import com.example.data.model.KeberangkatanRecord
import com.example.data.model.MasterCustomerRecord
import com.example.data.model.MasterKasPerusahaanRecord
import com.example.data.model.MonthlyArchiveSnapshot
import com.example.data.model.PemasukanUmumRecord
import com.example.data.model.PengaturanItem
import com.example.data.model.PengeluaranOperasionalRecord
import com.example.data.model.PetunjukItem
import com.example.data.model.ReconcileReport
import com.example.data.model.ShootingOrderRecord
import com.example.data.model.SyncPayload
import com.example.data.model.ToastMessage
import com.example.data.model.TriMeshStatus
import com.example.data.repository.BootstrapCheckResult
import com.example.util.LedgerCalculator
import com.example.util.Rekap3DivisiSummary

object NajwaRoutes {
    const val DASHBOARD = "dashboard"
    const val SHOOTING = "shooting"
    const val CETAK_FOTO = "cetak_foto"
    const val PRINTING = "printing"
    const val PENGELUARAN = "pengeluaran"
    const val REKAP_3DIV = "rekap_3div"
    const val KEBERANGKATAN = "keberangkatan"
    const val KAS_BON = "kas_bon"
    const val BUKU_BESAR = "buku_besar"
    const val ARSIP = "arsip"
    const val LAPORAN_PDF = "laporan_pdf"
    const val AKUN_PENGGUNA = "akun_pengguna"
    const val KARYAWAN = "karyawan"
    const val DIVISI = "divisi"
    const val AKUN_KAS_KRU = "akun_kas_kru"
    const val CUSTOMER = "customer"
    const val KAS_PERUSAHAAN = "kas_perusahaan"
    const val SERVER_DB = "server_db"
    const val ANTREAN_PERUBAHAN = "antrean_perubahan"
    const val AUDIT_LOG = "audit_log"

    // Karyawan portal routes
    const val MY_PORTAL = "my_portal"
    const val MY_TUGAS = "my_tugas"
    const val MY_KASBON = "my_kasbon"
}

data class LogoutPendingPrompt(
    val pendingCount: Int,
    val canFlushOnline: Boolean,
    val isFlushing: Boolean = false,
    val errorMessage: String? = null
)

data class ReauthPromptState(
    val channel: String,
    val reason: String,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null
)

sealed interface NegativeBalanceAction {
    data class ApproveKasBon(val kasBon: KasBonRecord) : NegativeBalanceAction
    data class AddPengeluaran(val expense: PengeluaranOperasionalRecord) : NegativeBalanceAction
}

data class NegativeBalancePrompt(
    val action: NegativeBalanceAction,
    val accountLabel: String,
    val currentBalance: Long,
    val projectedBalance: Long,
    val plafon: Long,
    val isBlockedByPlafon: Boolean
)

data class NotaPreviewData(
    val title: String,
    val bytes: ByteArray,
    val mimeType: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is NotaPreviewData) return false
        return title == other.title && mimeType == other.mimeType && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = title.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + mimeType.hashCode()
        return result
    }
}

data class NajwaUiState(
    val session: AuthSession? = null,
    val isSandbox: Boolean = false,
    val isDarkTheme: Boolean = true,
    val activePeriod: String = "2026-12",
    val isLoading: Boolean = false,
    val isSyncing: Boolean = false,
    val isLoginBusy: Boolean = false,
    val uploadingNotaKind: String? = null,
    val loginError: String? = null,
    val dataLoadError: String? = null,
    val activeDatasetSource: String = "SANDBOX",
    val settings: NajwaSettingsSnapshot = NajwaSettingsSnapshot(),
    val bootstrapCheck: BootstrapCheckResult? = null,
    val triMeshStatus: TriMeshStatus = TriMeshStatus(),
    val dbHealthList: List<DbHealthInfo> = emptyList(),
    val lastReconcileReport: ReconcileReport? = null,
    val serverTimestamp: String? = null,
    val appConfig: AppConfig = AppConfig(),
    val masterDivisi: List<Division> = emptyList(),
    val masterKaryawan: List<Employee> = emptyList(),
    val keberangkatanList: List<KeberangkatanRecord> = emptyList(),
    val kasBonList: List<KasBonRecord> = emptyList(),
    val approvalLogs: List<ApprovalLog> = emptyList(),
    val auditLogs: List<AuditLog> = emptyList(),
    val adminAccounts: List<AdminAccount> = emptyList(),
    val monthlyArchives: Map<String, MonthlyArchiveSnapshot> = emptyMap(),
    val pengaturan: List<PengaturanItem> = AppConstants.defaultPengaturan(),
    val petunjuk: List<PetunjukItem> = AppConstants.DEFAULT_PETUNJUK,
    val shootingOrders: List<ShootingOrderRecord> = emptyList(),
    val divisiDailyIncome: List<DivisiDailyIncomeRecord> = emptyList(),
    val pengeluaranOperasional: List<PengeluaranOperasionalRecord> = emptyList(),
    val pemasukanUmum: List<PemasukanUmumRecord> = emptyList(),
    val masterCustomer: List<MasterCustomerRecord> = emptyList(),
    val masterKasPerusahaan: List<MasterKasPerusahaanRecord> = AppConstants.DEFAULT_MASTER_KAS_PERUSAHAAN,
    val saldoNov2026: List<HistoricalSaldoRow> = emptyList(),
    val arsipNovKeberangkatan: List<ArsipNovKeberangkatanRow> = emptyList(),
    val arsipNovKasBon: List<ArsipNovKasBonRow> = emptyList(),
    val arsipKeberangkatan: List<ArsipKeberangkatanRow> = emptyList(),
    val arsipKasBon: List<ArsipKasBonRow> = emptyList(),
    val outboxItems: List<com.example.data.local.RecoveryOutboxEntity> = emptyList(),
    val pendingNotaItems: List<com.example.data.local.PendingNotaEntity> = emptyList(),
    val toast: ToastMessage? = null,
    val deleteTarget: DeleteConfirmTarget? = null,
    val negativeBalancePrompt: NegativeBalancePrompt? = null,
    val notaPreview: NotaPreviewData? = null,
    val logoutPendingPrompt: LogoutPendingPrompt? = null,
    val reauthPrompt: ReauthPromptState? = null
) {
    val activeEmployees: List<Employee>
        get() = masterKaryawan.filter { !it.isDeleted }

    val activeDivisions: List<Division>
        get() = masterDivisi.filter { !it.isDeleted }

    val activeShootingOrders: List<ShootingOrderRecord>
        get() = shootingOrders.filter { !it.isDeleted }

    val activeDailyIncomes: List<DivisiDailyIncomeRecord>
        get() = divisiDailyIncome.filter { !it.isDeleted }

    val activePengeluaran: List<PengeluaranOperasionalRecord>
        get() = pengeluaranOperasional.filter { !it.isDeleted }

    val activePemasukanUmum: List<PemasukanUmumRecord>
        get() = pemasukanUmum.filter { !it.isDeleted }

    val activeKeberangkatan: List<KeberangkatanRecord>
        get() = keberangkatanList.filter { !it.isDeleted }

    val activeKasBon: List<KasBonRecord>
        get() = kasBonList.filter { !it.isDeleted }

    val activeCustomers: List<MasterCustomerRecord>
        get() = masterCustomer.filter { !it.isDeleted }

    val activeKasAccounts: List<MasterKasPerusahaanRecord>
        get() = masterKasPerusahaan.filter { !it.isDeleted }

    val pendingKasBonCount: Int
        get() = activeKasBon.count { it.statusPersetujuan.equals("Menunggu", ignoreCase = true) }

    val ledgerRows: List<EmployeeLedgerRow>
        get() = LedgerCalculator.computeEmployeeLedger(
            employees = masterKaryawan,
            divisions = masterDivisi,
            activePeriod = activePeriod,
            monthlyArchives = monthlyArchives,
            keberangkatanList = keberangkatanList,
            kasBonList = kasBonList,
            saldoNov2026 = saldoNov2026
        )

    val kasBalances: Map<String, Long>
        get() = LedgerCalculator.computeKasPerusahaanBalances(
            kasAccounts = masterKasPerusahaan,
            shootingOrders = shootingOrders,
            divisiDailyIncome = divisiDailyIncome,
            pemasukanUmum = pemasukanUmum,
            pengeluaranOperasional = pengeluaranOperasional,
            kasBonList = kasBonList
        )

    val rekapPeriode: Rekap3DivisiSummary
        get() = LedgerCalculator.computeRekap3Divisi(
            periodeFilter = activePeriod,
            shootingOrders = shootingOrders,
            divisiDailyIncome = divisiDailyIncome,
            pemasukanUmum = pemasukanUmum,
            pengeluaranOperasional = pengeluaranOperasional,
            keberangkatanList = keberangkatanList,
            kasBonList = kasBonList
        )

    val plafonSaldoNegatif: Long
        get() = pengaturan.firstOrNull { it.kunci == "PLAFON_SALDO_NEGATIF" }?.nilai?.toLongOrNull() ?: -5_000_000L

    val konfirmasiSaldoNegatifAktif: Boolean
        get() = !pengaturan.firstOrNull { it.kunci == "KONFIRMASI_SALDO_NEGATIF" }?.nilai.equals("NONAKTIF", ignoreCase = true)

    fun toSyncPayload(confirmNegativeBalance: Boolean = false): SyncPayload = SyncPayload(
        masterKaryawan = masterKaryawan,
        masterDivisi = masterDivisi,
        keberangkatanList = keberangkatanList,
        kasBonList = kasBonList,
        approvalLogs = approvalLogs,
        auditLogs = auditLogs,
        adminAccounts = adminAccounts,
        monthlyArchives = monthlyArchives,
        pengaturan = pengaturan,
        petunjuk = petunjuk,
        appConfig = appConfig,
        shootingOrders = shootingOrders,
        divisiDailyIncome = divisiDailyIncome,
        pengeluaranOperasional = pengeluaranOperasional,
        pemasukanUmum = pemasukanUmum,
        masterCustomer = masterCustomer,
        masterKasPerusahaan = masterKasPerusahaan,
        saldoNov2026 = saldoNov2026,
        arsipNovKeberangkatan = arsipNovKeberangkatan,
        arsipNovKasBon = arsipNovKasBon,
        arsipKeberangkatan = arsipKeberangkatan,
        arsipKasBon = arsipKasBon,
        lastKnownServerTimestamp = serverTimestamp,
        confirmNegativeBalance = confirmNegativeBalance
    )

    fun withBundle(bundle: DatasetBundle, source: String): NajwaUiState = copy(
        activeDatasetSource = source,
        serverTimestamp = bundle.serverTimestamp ?: serverTimestamp,
        appConfig = bundle.appConfig,
        masterDivisi = bundle.masterDivisi,
        masterKaryawan = bundle.masterKaryawan,
        keberangkatanList = bundle.keberangkatanList,
        kasBonList = bundle.kasBonList,
        approvalLogs = bundle.approvalLogs,
        auditLogs = bundle.auditLogs,
        adminAccounts = bundle.adminAccounts,
        monthlyArchives = bundle.monthlyArchives,
        pengaturan = bundle.pengaturan.ifEmpty { AppConstants.defaultPengaturan() },
        petunjuk = bundle.petunjuk.ifEmpty { AppConstants.DEFAULT_PETUNJUK },
        shootingOrders = bundle.shootingOrders,
        divisiDailyIncome = bundle.divisiDailyIncome,
        pengeluaranOperasional = bundle.pengeluaranOperasional,
        pemasukanUmum = bundle.pemasukanUmum,
        masterCustomer = bundle.masterCustomer,
        masterKasPerusahaan = bundle.masterKasPerusahaan.ifEmpty { AppConstants.DEFAULT_MASTER_KAS_PERUSAHAAN },
        saldoNov2026 = bundle.saldoNov2026,
        arsipNovKeberangkatan = bundle.arsipNovKeberangkatan,
        arsipNovKasBon = bundle.arsipNovKasBon,
        arsipKeberangkatan = bundle.arsipKeberangkatan,
        arsipKasBon = bundle.arsipKasBon
    )
}
