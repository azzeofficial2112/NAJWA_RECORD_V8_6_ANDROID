package com.example.data.model

enum class PortalRole {
    KARYAWAN,
    ADMIN,
    OWNER_CEO,
    TEKNISI_DEVELOPER
}

enum class DatabaseMode {
    LOCAL_SERVER,
    GAS_SHEETS
}

enum class OriginNode {
    LOCAL,
    GAS
}

enum class MeshTier {
    TIER_1_LOCAL,
    TIER_2_GAS,
    OFFLINE_SANDBOX
}

enum class CircuitState {
    CLOSED,
    OPEN,
    HALF_OPEN
}

enum class ClientDeploymentRole {
    AUTO,
    SERVER_PC1,
    CLIENT_LAN
}

data class AppConfig(
    val latestVersion: String = "8.1.2",
    val downloadUrl: String = "",
    val releaseNotes: String = "",
    val updatedAt: String = "",
    val syncVersion: Int = 1,
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class Division(
    val id: String,
    val kode: String,
    val nama: String,
    val kepala: String,
    val jenisUnit: String = "Operasional",
    val statusAktif: String = "Aktif",
    val catatan: String = "",
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class Employee(
    val id: String,
    val nama: String,
    val jabatan: String,
    val divisiId: String,
    val status: String = "Tetap",
    val statusAktif: String = "Aktif",
    val tanggalMasuk: String = "",
    val noHp: String = "",
    val emailLogin: String = "",
    val catatan: String = "",
    val akunKas: String = "",
    val username: String = "",
    val hasPassword: Boolean = false,
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class AdminAccount(
    val id: String,
    val username: String,
    val namaOperator: String,
    val jabatan: String,
    val pin: String = "",
    val status: String = "Aktif",
    val dibuatOleh: String = "Owner",
    val tanggalDibuat: String = "",
    val role: PortalRole = PortalRole.ADMIN,
    val idKaryawan: String? = null,
    val catatan: String? = null,
    val hasPassword: Boolean = false,
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class KeberangkatanRecord(
    val id: String,
    val tanggal: String,
    val periodeBulan: String,
    val periodeMinggu: String,
    val idKaryawan: String,
    val namaKaryawan: String,
    val jenisPekerjaan: String,
    val detailPekerjaan: String,
    val lokasi: String,
    val bagianTugas: String,
    val tarifManual: Long,
    val statusTugas: String = "Berangkat",
    val catatan: String = "",
    val diinputOleh: String = "",
    val waktuInput: String = "",
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class KasBonRecord(
    val id: String,
    val tanggalPengajuan: String,
    val idKaryawan: String,
    val namaKaryawan: String,
    val idAkunKas: String,
    val nominalDiajukan: Long,
    val nominalDisetujui: Long = 0,
    val tanggalCair: String = "",
    val keperluan: String,
    val statusPersetujuan: String = "Menunggu",
    val disetujuiOleh: String = "-",
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class ApprovalLog(
    val id: String,
    val idKasBon: String,
    val jenisTransaksi: String = "KAS_BON",
    val karyawan: String = "",
    val keputusan: String,
    val nominal: Long,
    val aktor: String,
    val waktu: String,
    val catatan: String = "",
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class AuditLog(
    val id: String,
    val waktu: String,
    val aktor: String,
    val aksi: String,
    val entitas: String,
    val target: String,
    val detail: String,
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class PengaturanItem(
    val kunci: String,
    val nilai: String,
    val keterangan: String,
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class PetunjukItem(
    val nomor: String,
    val judul: String,
    val isi: String,
    val peranTerkait: String,
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class HistoricalSaldoRow(
    val idKaryawan: String,
    val nama: String,
    val divisiId: String,
    val saldoAkhirNov2026: Long,
    val status: String = "",
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class ArsipNovKeberangkatanRow(
    val id: String,
    val tanggal: String,
    val idKaryawan: String,
    val namaKaryawan: String,
    val detailPekerjaan: String,
    val tarifManual: Long,
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class ArsipNovKasBonRow(
    val id: String,
    val tanggalPengajuan: String,
    val idKaryawan: String,
    val namaKaryawan: String,
    val nominalDisetujui: Long,
    val statusPersetujuan: String,
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class ArsipKeberangkatanRow(
    val kodeArsipTugas: String,
    val periode: String,
    val idKeberangkatan: String,
    val idKaryawan: String,
    val namaKaryawan: String,
    val tanggal: String,
    val detailPekerjaan: String,
    val tarifManual: Long,
    val statusTugas: String,
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class ArsipKasBonRow(
    val kodeArsipKasBon: String,
    val periode: String,
    val idKasBon: String,
    val idKaryawan: String,
    val namaKaryawan: String,
    val tanggalPengajuan: String,
    val nominalDisetujui: Long,
    val statusPersetujuan: String,
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class EmployeeLedgerRow(
    val employee: Employee,
    val divisiNama: String,
    val saldoAwal: Long,
    val jmlTugas: Int,
    val totalHak: Long,
    val totalKasBon: Long,
    val saldoBerjalan: Long,
    val saldoAkhir: Long,
    val posisi: String
)

data class MonthlyArchiveSnapshot(
    val periode: String,
    val archivedAt: String,
    val totalHakKerja: Long,
    val totalKasBon: Long,
    val saldoAkhirNet: Long,
    val rows: List<EmployeeLedgerRow> = emptyList(),
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class ShootingOrderRecord(
    val id: String,
    val kodeBoking: String = "",
    val nomorTelpon: String = "",
    val tanggalOrder: String,
    val namaCustomer: String,
    val lokasiAcara: String,
    val tanggalAcaraJam: String,
    val keteranganOrder: String,
    val hargaNormal: Long,
    val totalHargaBoking: Long,
    val statusPembayaran: String = "BELUM BAYAR",
    val jumlahPembayaran: Long = 0,
    val dpPembayaran: Long = 0,
    val sisaPembayaran: Long = 0,
    val idDivisi: String = "NJO00A1",
    val kruTerjadwal: Int = 0,
    val notaDpUrl: String = "",
    val notaPelunasanUrl: String = "",
    val notaDpFileId: String = "",
    val notaPelunasanFileId: String = "",
    val idAkunKas: String = "KAS-PT-02",
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class DivisiDailyIncomeRecord(
    val id: String,
    val divisiKode: String, // "CETAK_FOTO" or "PRINTING"
    val tanggalInput: String,
    val totalPemasukan: Long,
    val idAkunKas: String = "",
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class PengeluaranOperasionalRecord(
    val id: String,
    val namaDivisi: String,
    val rincianPengeluaran: String,
    val qty: Int,
    val hargaSatuan: Long,
    val hargaTotal: Long,
    val tanggalPengeluaran: String,
    val idAkunKas: String,
    val namaAkunKasPt: String = "",
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class PemasukanUmumRecord(
    val id: String,
    val tanggal: String,
    val keterangan: String,
    val jumlahTotal: Long,
    val idAkunKas: String,
    val namaAkunKasPt: String = "",
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class MasterCustomerRecord(
    val id: String,
    val namaCustomer: String,
    val nomorTelpon: String,
    val catatanPelanggan: String = "",
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class MasterKasPerusahaanRecord(
    val idAkunKas: String,
    val namaAkunPerusahaan: String,
    val jenisAkun: String,
    val divisiTerkait: String,
    val saldoAwal: Long,
    val statusAktif: String = "Aktif",
    val keteranganPenggunaan: String = "",
    val syncVersion: Int = 1,
    val updatedAt: String = "",
    val originNode: OriginNode? = null,
    val recordHash: String = "",
    val isDeleted: Boolean = false,
    val deletedAt: String = "",
    val deletedBy: String = ""
)

data class AuthSession(
    val role: PortalRole,
    val roleLabel: String,
    val userId: String,
    val userName: String,
    val jabatan: String,
    val akunKas: String,
    val divisiId: String,
    val authMode: String = "LOCAL_SERVER", // LOCAL_SERVER, GAS_SHEETS, SANDBOX
    val requiresPinUpgrade: Boolean = false,
    val username: String = userId,
    val status: String = ""
)

enum class DeleteEntity {
    KEBERANGKATAN,
    KAS_BON,
    ARSIP,
    KARYAWAN,
    DIVISI,
    ADMIN,
    SHOOTING_ORDER,
    DIVISI_INCOME,
    PENGELUARAN,
    PEMASUKAN_UMUM,
    CUSTOMER,
    KAS_PERUSAHAAN
}

data class DeleteConfirmTarget(
    val entity: DeleteEntity,
    val id: String,
    val label: String,
    val detail: String
)

enum class ToastType { SUCCESS, WARNING, ERROR }

data class ToastMessage(
    val title: String,
    val desc: String,
    val type: ToastType = ToastType.SUCCESS
)

data class SheetSchemaEntry(
    val index: Int,
    val name: String,
    val primaryKey: String,
    val category: String,
    val description: String,
    val baseRows: Int
)

data class DbHealthInfo(
    val mode: DatabaseMode,
    val label: String,
    val connected: Boolean,
    val configured: Boolean,
    val latencyMs: Long,
    val detail: String,
    val serverTimestamp: String? = null,
    val schemaVersion: String? = null,
    val gasConnectivity: Boolean = false,
    val gasAuthValid: Boolean = false
)

data class NodeCircuitStatus(
    val node: OriginNode,
    val mode: DatabaseMode,
    val label: String,
    val online: Boolean,
    val configured: Boolean,
    val circuit: CircuitState,
    val latencyMs: Long,
    val consecutiveFailures: Int,
    val lastCheckedAt: String,
    val lastError: String? = null
)

data class TriMeshStatus(
    val activeTier: MeshTier = MeshTier.TIER_1_LOCAL,
    val activeNode: OriginNode = OriginNode.LOCAL,
    val activeDbMode: DatabaseMode = DatabaseMode.LOCAL_SERVER,
    val bannerText: String = "Menunggu inisialisasi koneksi...",
    val localNode: NodeCircuitStatus = NodeCircuitStatus(
        node = OriginNode.LOCAL,
        mode = DatabaseMode.LOCAL_SERVER,
        label = "Database Lokal (SQLite WAL)",
        online = false,
        configured = false,
        circuit = CircuitState.CLOSED,
        latencyMs = 0,
        consecutiveFailures = 0,
        lastCheckedAt = ""
    ),
    val gasNode: NodeCircuitStatus = NodeCircuitStatus(
        node = OriginNode.GAS,
        mode = DatabaseMode.GAS_SHEETS,
        label = "Google Spreadsheet (GAS V10)",
        online = false,
        configured = false,
        circuit = CircuitState.CLOSED,
        latencyMs = 0,
        consecutiveFailures = 0,
        lastCheckedAt = ""
    ),
    val localOutboxPending: Int = 0,
    val localOutboxPartial: Int = 0,
    val localOutboxFailed: Int = 0,
    val localOutboxBlocked: Int = 0,
    val localOutboxConflict: Int = 0,
    val clientPendingCount: Int = 0,
    val clientQueueIssueCount: Int = 0,
    val lastHeartbeatAt: String = "",
    val lastReconcileAt: String? = null,
    val lastSuccessfulSyncAt: String? = null,
    val lastBackupAt: String? = null,
    val gasAuthValid: Boolean? = null,
    val gasConnectivity: Boolean? = null,
    val dbIntegrityOk: Boolean = true,
    val isReconciling: Boolean = false
)

data class ReconcileTableSummary(
    val table: String,
    val totalMerged: Int,
    val pushedToLocal: Int,
    val pushedToGas: Int,
    val conflictsResolved: Int
)

data class ReconcileReport(
    val ok: Boolean,
    val reconciledAt: String,
    val participatingNodes: List<OriginNode>,
    val skippedNodes: List<Pair<OriginNode, String>>,
    val totalRecordsMerged: Int,
    val totalDeltasPushed: Int,
    val conflictsResolved: Int,
    val tables: List<ReconcileTableSummary>,
    val message: String
)

data class DatasetBundle(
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
    val pengaturan: List<PengaturanItem> = emptyList(),
    val petunjuk: List<PetunjukItem> = emptyList(),
    val shootingOrders: List<ShootingOrderRecord> = emptyList(),
    val divisiDailyIncome: List<DivisiDailyIncomeRecord> = emptyList(),
    val pengeluaranOperasional: List<PengeluaranOperasionalRecord> = emptyList(),
    val pemasukanUmum: List<PemasukanUmumRecord> = emptyList(),
    val masterCustomer: List<MasterCustomerRecord> = emptyList(),
    val masterKasPerusahaan: List<MasterKasPerusahaanRecord> = emptyList(),
    val saldoNov2026: List<HistoricalSaldoRow> = emptyList(),
    val arsipNovKeberangkatan: List<ArsipNovKeberangkatanRow> = emptyList(),
    val arsipNovKasBon: List<ArsipNovKasBonRow> = emptyList(),
    val arsipKeberangkatan: List<ArsipKeberangkatanRow> = emptyList(),
    val arsipKasBon: List<ArsipKasBonRow> = emptyList()
)

data class SyncPayload(
    val masterKaryawan: List<Employee>? = null,
    val masterDivisi: List<Division>? = null,
    val keberangkatanList: List<KeberangkatanRecord> = emptyList(),
    val kasBonList: List<KasBonRecord> = emptyList(),
    val approvalLogs: List<ApprovalLog> = emptyList(),
    val auditLogs: List<AuditLog> = emptyList(),
    val adminAccounts: List<AdminAccount> = emptyList(),
    val monthlyArchives: Map<String, MonthlyArchiveSnapshot> = emptyMap(),
    val pengaturan: List<PengaturanItem>? = null,
    val petunjuk: List<PetunjukItem>? = null,
    val appConfig: AppConfig? = null,
    val shootingOrders: List<ShootingOrderRecord>? = null,
    val divisiDailyIncome: List<DivisiDailyIncomeRecord>? = null,
    val pengeluaranOperasional: List<PengeluaranOperasionalRecord>? = null,
    val pemasukanUmum: List<PemasukanUmumRecord>? = null,
    val masterCustomer: List<MasterCustomerRecord>? = null,
    val masterKasPerusahaan: List<MasterKasPerusahaanRecord>? = null,
    val saldoNov2026: List<HistoricalSaldoRow>? = null,
    val arsipNovKeberangkatan: List<ArsipNovKeberangkatanRow>? = null,
    val arsipNovKasBon: List<ArsipNovKasBonRow>? = null,
    val arsipKeberangkatan: List<ArsipKeberangkatanRow>? = null,
    val arsipKasBon: List<ArsipKasBonRow>? = null,
    val forceClear: Boolean = false,
    val allowEmptyTables: List<String>? = null,
    val lastKnownServerTimestamp: String? = null,
    val syncClientId: String? = null,
    val originNode: OriginNode? = null,
    val operationId: String? = null,
    val confirmNegativeBalance: Boolean = false
)
