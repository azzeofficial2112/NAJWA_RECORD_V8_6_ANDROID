package com.example.data

import com.example.data.model.AdminAccount
import com.example.data.model.AuditLog
import com.example.data.model.MasterKasPerusahaanRecord
import com.example.data.model.PengaturanItem
import com.example.data.model.PetunjukItem
import com.example.data.model.PortalRole
import com.example.data.model.SheetSchemaEntry
import com.example.util.WibUtils

object AppConstants {
    const val CURRENT_APP_VERSION = "8.6.0"
    const val MIN_GAS_SCRIPT_VERSION = "8.1.2"
    const val NOTA_SOFT_LIMIT_BYTES = 4 * 1024 * 1024
    const val NOTA_MAX_BYTES = 5 * 1024 * 1024
    const val ENABLE_SANDBOX_IN_RELEASE = false

    fun isSandboxModeAllowed(): Boolean = com.example.BuildConfig.DEBUG || ENABLE_SANDBOX_IN_RELEASE

    private val INDONESIAN_MONTHS = listOf(
        "Januari", "Februari", "Maret", "April", "Mei", "Juni",
        "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    )

    fun generateDynamicPeriods(startCode: String = "2026-12", endYearOffset: Int = 2): List<Pair<String, String>> {
        val parts = startCode.split("-")
        val startY = (parts.getOrNull(0)?.toIntOrNull() ?: 2026).coerceAtLeast(2026)
        val startM = (parts.getOrNull(1)?.toIntOrNull() ?: 12).coerceIn(1, 12)
        val nowYear = WibUtils.getTodayWIB().take(4).toIntOrNull() ?: 2026
        val targetEndYear = maxOf(2028, nowYear + endYearOffset)

        val list = mutableListOf<Pair<String, String>>()
        var y = startY
        var m = startM
        while (y < targetEndYear || (y == targetEndYear && m <= 12)) {
            val code = "%04d-%02d".format(y, m)
            list.add(code to "${INDONESIAN_MONTHS[m - 1]} $y")
            m++
            if (m > 12) {
                m = 1
                y++
            }
        }
        return list
    }

    val AVAILABLE_PERIODS: List<Pair<String, String>> by lazy { generateDynamicPeriods("2026-12", 2) }

    val SHEETS_SCHEMA_18 = listOf(
        SheetSchemaEntry(1, "DASHBOARD", "Metric_Key", "SISTEM", "Ringkasan KPI eksekutif & saldo berjalan", 0),
        SheetSchemaEntry(2, "APP_CONFIG", "ID", "SISTEM", "Versi rilis & tautan pembaruan", 1),
        SheetSchemaEntry(3, "KAS_BON", "ID_KasBon", "TRANSAKSI", "Pengajuan, pencairan & penolakan kas bon kru", 0),
        SheetSchemaEntry(4, "KEBERANGKATAN", "ID_Keberangkatan", "TRANSAKSI", "Log tugas keberangkatan produksi & honor kru", 0),
        SheetSchemaEntry(5, "MASTER_DIVISI", "ID_Divisi", "MASTER", "Daftar unit divisi operasional & pimpinan", 0),
        SheetSchemaEntry(6, "MASTER_KARYAWAN", "ID_Karyawan", "MASTER", "Direktori personel, jabatan, akun kas & akses portal", 0),
        SheetSchemaEntry(7, "MASTER_AKUN_KAS", "ID_AkunKas", "MASTER", "Rekening kas internal masing-masing personel", 0),
        SheetSchemaEntry(8, "USER_AKSES", "ID_User", "SISTEM", "Akun otorisasi Teknisi, Owner/CEO & Admin Kasir", 0),
        SheetSchemaEntry(9, "APPROVAL_LOG", "ID_Approval", "SISTEM", "Jejak persetujuan & penolakan kas bon", 0),
        SheetSchemaEntry(10, "AUDIT_LOG", "ID_Audit", "SISTEM", "Log audit perubahan sistem & sinkronisasi 2-Database", 1),
        SheetSchemaEntry(11, "PENGATURAN", "Kunci", "SISTEM", "Parameter operasional perusahaan & periode aktif", 6),
        SheetSchemaEntry(12, "PETUNJUK", "Nomor", "SISTEM", "Panduan penggunaan sistem untuk operator & kru", 3),
        SheetSchemaEntry(13, "SALDO_TUTUP_NOV_2026", "ID_Karyawan", "ARSIP", "Saldo penutupan historis periode November 2026", 0),
        SheetSchemaEntry(14, "ARSIP_NOV_KEBERANGKATAN", "ID_Keberangkatan", "ARSIP", "Arsip historis keberangkatan November 2026", 0),
        SheetSchemaEntry(15, "ARSIP_NOV_KAS_BON", "ID_KasBon", "ARSIP", "Arsip historis kas bon November 2026", 0),
        SheetSchemaEntry(16, "ARSIP_BULANAN", "Periode", "ARSIP", "Snapshot tutup buku bulanan (carry-forward)", 0),
        SheetSchemaEntry(17, "ARSIP_KEBERANGKATAN", "Kode_Arsip_Tugas", "ARSIP", "Rincian arsip keberangkatan per periode tutup buku", 0),
        SheetSchemaEntry(18, "ARSIP_KAS_BON", "Kode_Arsip_KasBon", "ARSIP", "Rincian arsip kas bon per periode tutup buku", 0)
    )

    val SHEETS_SCHEMA_V10_9 = listOf(
        SheetSchemaEntry(19, "REKAP_LABA_RUGI_3DIV", "Metric_Key", "SISTEM", "Konsolidasi otomatis laba rugi 3 divisi (read-only formula)", 0),
        SheetSchemaEntry(20, "1_Photo_Video_Shooting", "ID", "TRANSAKSI", "Order boking Photo & Video Shooting (slot baris 8-105)", 0),
        SheetSchemaEntry(21, "2_Cetak_Foto", "Tanggal_Input", "TRANSAKSI", "Pemasukan harian divisi Cetak Foto (slot baris 6-370)", 0),
        SheetSchemaEntry(22, "3_Printing_Percetakan", "Tanggal_Input", "TRANSAKSI", "Pemasukan harian divisi Printing & Percetakan (slot baris 6-370)", 0),
        SheetSchemaEntry(23, "4_Pengeluaran", "ID", "TRANSAKSI", "Pengeluaran HPP & operasional per divisi (slot baris 8-205)", 0),
        SheetSchemaEntry(24, "5_Pemasukan_Umum", "ID", "TRANSAKSI", "Pemasukan umum kas perusahaan non-divisi (slot baris 8-205)", 0),
        SheetSchemaEntry(25, "MASTER_CUSTOMER", "Nama_Customer", "MASTER", "Direktori pelanggan studio & nomor telepon (slot baris 5-104)", 0),
        SheetSchemaEntry(26, "MASTER_KAS_PERUSAHAAN", "ID_AkunKas", "MASTER", "Daftar akun kas tunai, bank & QRIS perusahaan (slot baris 5-10)", 6),
        SheetSchemaEntry(27, "ARSIP_TOTAL_KAS_BON_AKHIR_NOV", "ID_Karyawan", "ARSIP", "Arsip total akumulasi kas bon penutup November 2026", 0)
    )

    val SHEETS_SCHEMA_27 = SHEETS_SCHEMA_18 + SHEETS_SCHEMA_V10_9

    val PENGELUARAN_DIVISI_OPTIONS = listOf(
        "1. Photo & Video Shotting",
        "2. Cetak Foto",
        "3. Printing dan percetakan",
        "-"
    )

    fun coreAdminPlaceholders(): List<AdminAccount> = listOf(
        AdminAccount(
            id = "DEV-001",
            username = "develover",
            namaOperator = "Teknisi / Developer",
            jabatan = "Teknisi / Developer Sistem",
            role = PortalRole.TEKNISI_DEVELOPER,
            status = "Aktif",
            dibuatOleh = "System Root",
            tanggalDibuat = WibUtils.getTodayWIB()
        ),
        AdminAccount(
            id = "OWN-001",
            username = "owner",
            namaOperator = "Owner / CEO",
            jabatan = "Owner / CEO",
            role = PortalRole.OWNER_CEO,
            status = "Aktif",
            dibuatOleh = "System Root",
            tanggalDibuat = WibUtils.getTodayWIB()
        )
    )

    fun defaultPengaturan(): List<PengaturanItem> = listOf(
        PengaturanItem("NAMA_PERUSAHAAN", "Najwa Record Production", "Nama entitas resmi pada kop laporan PDF & portal mobile", updatedAt = WibUtils.getTodayWIB()),
        PengaturanItem("PERIODE_AKTIF_DEFAULT", "2026-12", "Periode pembukuan aktif saat aplikasi dibuka", updatedAt = WibUtils.getTodayWIB()),
        PengaturanItem("ARSIP_OTOMATIS_BULANAN", "AKTIF", "Meneruskan saldo akhir periode berjalan sebagai saldo awal bulan berikutnya", updatedAt = WibUtils.getTodayWIB()),
        PengaturanItem("MODE_DUAL_SYNC", "DUAL_LAYER_2DB", "Sinkronisasi 2 database: Database Lokal (SQLite + Room) & Google Spreadsheet", updatedAt = WibUtils.getTodayWIB()),
        PengaturanItem("PLAFON_SALDO_NEGATIF", "-5000000", "Batas maksimal saldo negatif Kas Perusahaan sebelum blokir pencairan/pengeluaran", updatedAt = WibUtils.getTodayWIB()),
        PengaturanItem("KONFIRMASI_SALDO_NEGATIF", "AKTIF", "Wajib konfirmasi operator apabila transaksi membuat saldo Kas Perusahaan minus", updatedAt = WibUtils.getTodayWIB())
    )

    val DEFAULT_PETUNJUK = listOf(
        PetunjukItem("01", "Portal Login & Kredensial Aman", "Masuk sesuai peran (Owner/CEO, Admin Operasional, Teknisi, atau Karyawan). Kredensial diverifikasi secara aman melalui server lokal maupun Google Spreadsheet.", "SEMUA_PERAN"),
        PetunjukItem("02", "Pencatatan Keberangkatan & Kas Bon", "Input keberangkatan kru serta pengajuan kas bon tercatat otomatis pada buku besar karyawan dan antrean persetujuan Owner.", "ADMIN & OWNER_CEO"),
        PetunjukItem("03", "Sinkronisasi 2-Database & Tutup Buku", "Gunakan panel Monitor 2-Database untuk rekonsiliasi data antara Database Lokal dan Google Spreadsheet serta pengarsipan saldo bulanan.", "OWNER_CEO & TEKNISI_DEVELOPER")
    )

    fun createInitialAuditLog(): List<AuditLog> = listOf(
        AuditLog(
            id = "AUD-0001",
            waktu = WibUtils.getFullTimestampWIB(),
            aktor = "Najwa Record V8.1.2",
            aksi = "INIT_ZERO_BASELINE",
            entitas = "ALL_TABLES (27 Sheets V10)",
            target = "2026-12 (Rp 0)",
            detail = "Inisialisasi awal sistem siap menerima data cloud Google Spreadsheet & operasional lokal."
        )
    )

    val DEFAULT_MASTER_KAS_PERUSAHAAN = listOf(
        MasterKasPerusahaanRecord("KAS-PT-01", "Kas Tunai Utama Pusat", "Kas Tunai", "Umum / Pusat", 0, "Aktif", "Kas tunai operasional utama manajemen & kasir studio"),
        MasterKasPerusahaanRecord("KAS-PT-02", "Kas Tunai Photo & Video Shooting", "Kas Tunai", "1. Photo & Video Shotting", 0, "Aktif", "Penerimaan DP, pelunasan boking & biaya lapangan shooting"),
        MasterKasPerusahaanRecord("KAS-PT-03", "Kas Tunai Cetak Foto", "Kas Tunai", "2. Cetak Foto", 0, "Aktif", "Penerimaan harian & belanja bahan cetak foto"),
        MasterKasPerusahaanRecord("KAS-PT-04", "Kas Tunai Printing & Percetakan", "Kas Tunai", "3. Printing dan percetakan", 0, "Aktif", "Penerimaan harian & belanja bahan printing/percetakan"),
        MasterKasPerusahaanRecord("BANK-PT-01", "Rekening Bank Perusahaan", "Transfer Bank", "Semua Divisi", 0, "Aktif", "Transfer masuk DP boking, pelunasan klien & pembayaran supplier"),
        MasterKasPerusahaanRecord("QRIS-PT-01", "QRIS & E-Wallet Studio", "QRIS / Digital", "Semua Divisi", 0, "Aktif", "Pembayaran non-tunai QRIS di meja kasir studio")
    )
}
