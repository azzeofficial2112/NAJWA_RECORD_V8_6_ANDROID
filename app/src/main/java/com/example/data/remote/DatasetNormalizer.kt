package com.example.data.remote

import com.example.data.AppConstants
import com.example.data.model.AdminAccount
import com.example.data.model.AppConfig
import com.example.data.model.ApprovalLog
import com.example.data.model.ArsipKasBonRow
import com.example.data.model.ArsipKeberangkatanRow
import com.example.data.model.ArsipNovKasBonRow
import com.example.data.model.ArsipNovKeberangkatanRow
import com.example.data.model.AuditLog
import com.example.data.model.DatasetBundle
import com.example.data.model.Division
import com.example.data.model.DivisiDailyIncomeRecord
import com.example.data.model.Employee
import com.example.data.model.EmployeeLedgerRow
import com.example.data.model.HistoricalSaldoRow
import com.example.data.model.KasBonRecord
import com.example.data.model.KeberangkatanRecord
import com.example.data.model.MasterCustomerRecord
import com.example.data.model.MasterKasPerusahaanRecord
import com.example.data.model.MonthlyArchiveSnapshot
import com.example.data.model.OriginNode
import com.example.data.model.PemasukanUmumRecord
import com.example.data.model.PengaturanItem
import com.example.data.model.PengeluaranOperasionalRecord
import com.example.data.model.PetunjukItem
import com.example.data.model.PortalRole
import com.example.data.model.ShootingOrderRecord
import com.example.util.LedgerCalculator
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlin.math.roundToLong

object DatasetNormalizer {

    private data class SyncMeta(
        val syncVersion: Int,
        val updatedAt: String,
        val originNode: OriginNode?,
        val recordHash: String,
        val isDeleted: Boolean,
        val deletedAt: String,
        val deletedBy: String
    )

    private fun JsonObject.str(vararg keys: String, default: String = ""): String {
        for (k in keys) {
            val el = get(k)
            if (el != null && !el.isJsonNull) {
                val s = runCatching { el.asString }.getOrNull()
                if (s != null) return s
            }
        }
        return default
    }

    private fun JsonObject.num(vararg keys: String, default: Double = 0.0): Double {
        for (k in keys) {
            val el = get(k)
            if (el != null && !el.isJsonNull) {
                val d = runCatching { el.asDouble }.getOrNull()
                    ?: runCatching { el.asString.replace(",", "").toDoubleOrNull() }.getOrNull()
                if (d != null && d.isFinite()) return d
            }
        }
        return default
    }

    private fun JsonObject.bool(vararg keys: String): Boolean {
        for (k in keys) {
            val el = get(k)
            if (el != null && !el.isJsonNull) {
                if (el.isJsonPrimitive) {
                    val p = el.asJsonPrimitive
                    if (p.isBoolean) return p.asBoolean
                    if (p.isNumber) return p.asInt != 0
                    val s = p.asString.trim().lowercase()
                    if (s == "true" || s == "1") return true
                    if (s == "false" || s == "0" || s.isEmpty()) return false
                }
            }
        }
        return false
    }

    private fun JsonObject.arr(vararg keys: String): JsonArray? {
        for (k in keys) {
            val el = get(k)
            if (el != null && el.isJsonArray) return el.asJsonArray
        }
        return null
    }

    private fun readMeta(r: JsonObject): SyncMeta {
        val rawOrigin = r.str("originNode", "Origin_Node", "origin_node").trim().uppercase()
        val origin = when (rawOrigin) {
            "GAS" -> OriginNode.GAS
            "LOCAL" -> OriginNode.LOCAL
            else -> null
        }
        return SyncMeta(
            syncVersion = r.num("syncVersion", "Sync_Version", "sync_version", default = 1.0).toInt().coerceAtLeast(1),
            updatedAt = r.str("updatedAt", "Updated_At", "updated_at"),
            originNode = origin,
            recordHash = r.str("recordHash", "Record_Hash", "record_hash"),
            isDeleted = r.bool("isDeleted", "is_deleted", "Is_Deleted"),
            deletedAt = r.str("deletedAt", "deleted_at", "Deleted_At"),
            deletedBy = r.str("deletedBy", "deleted_by", "Deleted_By")
        )
    }

    fun extractPayloadNormalized(rawJson: String, includeDeveloper: Boolean = false): DatasetBundle {
        val rawObj = runCatching { JsonParser.parseString(rawJson).asJsonObject }.getOrNull() ?: JsonObject()
        return extractPayloadNormalized(rawObj, includeDeveloper)
    }

    fun extractPayloadNormalized(raw: JsonObject, includeDeveloper: Boolean = false): DatasetBundle {
        val root = if (raw.has("data") && raw.get("data").isJsonObject) raw.getAsJsonObject("data") else raw
        val serverTimestamp = raw.str("serverTimestamp").ifBlank { null }

        val appConfig = if (root.has("appConfig") && root.get("appConfig").isJsonObject) {
            val cfg = root.getAsJsonObject("appConfig")
            val m = readMeta(cfg)
            AppConfig(
                latestVersion = cfg.str("latestVersion", default = AppConstants.CURRENT_APP_VERSION),
                downloadUrl = cfg.str("downloadUrl"),
                releaseNotes = cfg.str("releaseNotes"),
                updatedAt = cfg.str("updatedAt", default = m.updatedAt),
                syncVersion = m.syncVersion,
                originNode = m.originNode,
                recordHash = m.recordHash,
                isDeleted = m.isDeleted,
                deletedAt = m.deletedAt,
                deletedBy = m.deletedBy
            )
        } else AppConfig()

        val divList = root.arr("masterDivisi", "divisions", "MASTER_DIVISI")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                Division(
                    id = r.str("id", "ID_Divisi"),
                    kode = r.str("kode", "Kode_Divisi"),
                    nama = r.str("nama", "Nama_Divisi"),
                    kepala = r.str("kepala", "Kepala_Divisi", "Koordinator"),
                    jenisUnit = r.str("jenisUnit", "Jenis_Unit", "jenis_unit", default = "Operasional"),
                    statusAktif = r.str("statusAktif", "Status_Aktif", "status_aktif", default = "Aktif"),
                    catatan = r.str("catatan", "Catatan"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val empList = root.arr("masterKaryawan", "employees", "MASTER_KARYAWAN")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                val id = r.str("id", "ID_Karyawan")
                Employee(
                    id = id,
                    nama = r.str("nama", "Nama_Karyawan"),
                    jabatan = r.str("jabatan", "Jabatan"),
                    divisiId = r.str("divisiId", "ID_Divisi", "Divisi_ID", "divisi_id", default = "NJO00A2"),
                    status = r.str("status", "Status_Kerja", "Status_Karyawan", default = "Tetap"),
                    statusAktif = r.str("statusAktif", "Status_Aktif", default = "Aktif"),
                    tanggalMasuk = r.str("tanggalMasuk", "Tanggal_Masuk", "tanggal_masuk").take(10),
                    noHp = r.str("noHp", "No_HP"),
                    emailLogin = r.str("emailLogin", "Email_Login", "email_login"),
                    catatan = r.str("catatan", "Catatan"),
                    akunKas = r.str("akunKas", "ID_AkunKas", "Akun_Kas").trim(),
                    username = r.str("username", "Username_Portal", "Username", default = id.lowercase()),
                    hasPassword = r.bool("hasPassword"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val brkList = root.arr("keberangkatanList", "keberangkatan", "KEBERANGKATAN")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                KeberangkatanRecord(
                    id = r.str("id", "ID_Keberangkatan"),
                    tanggal = r.str("tanggal", "Tanggal_Berangkat", "Tanggal").take(10),
                    periodeBulan = r.str("periodeBulan", "Periode_Bulan"),
                    periodeMinggu = r.str("periodeMinggu", "Periode_Minggu"),
                    idKaryawan = r.str("idKaryawan", "ID_Karyawan"),
                    namaKaryawan = r.str("namaKaryawan", "Nama_Karyawan"),
                    jenisPekerjaan = r.str("jenisPekerjaan", "Jenis_Pekerjaan"),
                    detailPekerjaan = r.str("detailPekerjaan", "Detail_Pekerjaan"),
                    lokasi = r.str("lokasi", "Lokasi"),
                    bagianTugas = r.str("bagianTugas", "Bagian_Tugas"),
                    tarifManual = r.num("tarifManual", "Tarif_Manual").roundToLong().coerceAtLeast(0L),
                    statusTugas = r.str("statusTugas", "Status_Tugas", default = "Berangkat"),
                    catatan = r.str("catatan", "Catatan"),
                    diinputOleh = r.str("diinputOleh", "Diinput_Oleh"),
                    waktuInput = r.str("waktuInput", "Waktu_Input"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val ksbList = root.arr("kasBonList", "kasBon", "KAS_BON")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                KasBonRecord(
                    id = r.str("id", "ID_KasBon"),
                    tanggalPengajuan = r.str("tanggalPengajuan", "Tanggal_Pengajuan").take(10),
                    idKaryawan = r.str("idKaryawan", "ID_Karyawan"),
                    namaKaryawan = r.str("namaKaryawan", "Nama_Karyawan"),
                    idAkunKas = r.str("idAkunKas", "ID_AkunKas"),
                    nominalDiajukan = r.num("nominalDiajukan", "Nominal_Diajukan").roundToLong().coerceAtLeast(0L),
                    nominalDisetujui = r.num("nominalDisetujui", "Nominal_Disetujui").roundToLong().coerceAtLeast(0L),
                    tanggalCair = r.str("tanggalCair", "Tanggal_Cair").take(10),
                    keperluan = r.str("keperluan", "Keperluan"),
                    statusPersetujuan = r.str("statusPersetujuan", "Status_Persetujuan", default = "Menunggu"),
                    disetujuiOleh = r.str("disetujuiOleh", "Disetujui_Oleh", default = "-"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val aprList = root.arr("approvalLogs", "approvalLog", "APPROVAL_LOG")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                ApprovalLog(
                    id = r.str("id", "ID_Approval"),
                    idKasBon = r.str("idKasBon", "ID_Transaksi", "ID_KasBon"),
                    jenisTransaksi = r.str("jenisTransaksi", "Jenis_Transaksi", default = "KAS_BON"),
                    karyawan = r.str("karyawan", "Karyawan"),
                    keputusan = r.str("keputusan", "Keputusan"),
                    nominal = r.num("nominal", "Nominal").roundToLong(),
                    aktor = r.str("aktor", "Oleh_Email", "Approver"),
                    waktu = r.str("waktu", "Waktu_Approval", "Waktu"),
                    catatan = r.str("catatan", "Alasan_Catatan", "Catatan"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val audList = root.arr("auditLogs", "auditLog", "AUDIT_LOG")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                AuditLog(
                    id = r.str("id", "ID_Log", "ID_Audit"),
                    waktu = r.str("waktu", "Tanggal_Waktu", "Waktu"),
                    aktor = r.str("aktor", "Oleh_Email", "Aktor"),
                    aksi = r.str("aksi", "Aksi"),
                    entitas = r.str("entitas", "Nama_Tabel", "Entitas"),
                    target = r.str("target", "ID_Record", "Target"),
                    detail = r.str("detail", "Ringkasan_Perubahan", "Detail"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val rawAdmins = root.arr("adminAccounts", "userAkses", "USER_AKSES")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                val roleStr = r.str("role", "Role_Sistem").uppercase()
                val explicitRole = when (roleStr) {
                    "TEKNISI_DEVELOPER" -> PortalRole.TEKNISI_DEVELOPER
                    "OWNER_CEO" -> PortalRole.OWNER_CEO
                    "ADMIN" -> PortalRole.ADMIN
                    else -> PortalRole.ADMIN
                }
                val draft = AdminAccount(
                    id = r.str("id", "ID_User"),
                    username = r.str("username", "Email_User", "Username", "Operator_ID"),
                    namaOperator = r.str("namaOperator", "Nama_User", "Nama_Operator"),
                    jabatan = r.str("jabatan", "Peran", "Jabatan"),
                    pin = "",
                    status = r.str("status", "Status_Aktif", "Status", default = "Aktif"),
                    dibuatOleh = r.str("dibuatOleh", "Dibuat_Oleh", default = "Owner"),
                    tanggalDibuat = r.str("tanggalDibuat", "Tanggal_Dibuat"),
                    role = explicitRole,
                    idKaryawan = r.str("idKaryawan", "ID_Karyawan").ifBlank { null },
                    catatan = r.str("catatan", "Catatan").ifBlank { null },
                    hasPassword = r.bool("hasPassword"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
                draft.copy(role = LedgerCalculator.inferAdminAccountRole(draft))
            }
        } ?: emptyList()
        val allowDev = includeDeveloper || rawAdmins.any { it.role == PortalRole.TEKNISI_DEVELOPER }
        val adminList = if (rawAdmins.isNotEmpty()) LedgerCalculator.ensureCoreRoleAccounts(rawAdmins, allowDev) else emptyList()

        val archivesMap = linkedMapOf<String, MonthlyArchiveSnapshot>()
        val arcEl: JsonElement? = root.get("monthlyArchives") ?: root.get("arsipBulanan") ?: root.get("ARSIP_BULANAN")
        if (arcEl != null && arcEl.isJsonObject) {
            for ((periodeKey, snapEl) in arcEl.asJsonObject.entrySet()) {
                val obj = snapEl as? JsonObject ?: continue
                val m = readMeta(obj)
                val rows = obj.arr("rows")?.mapNotNull { rowEl ->
                    (rowEl as? JsonObject)?.let { rr ->
                        val empObj = if (rr.has("employee") && rr.get("employee").isJsonObject) rr.getAsJsonObject("employee") else rr
                        val emp = Employee(
                            id = empObj.str("id", "ID_Karyawan"),
                            nama = empObj.str("nama", "Nama_Karyawan"),
                            jabatan = empObj.str("jabatan", "Jabatan"),
                            divisiId = empObj.str("divisiId", "Divisi_ID"),
                            status = empObj.str("status", default = "Tetap"),
                            akunKas = empObj.str("akunKas", "ID_AkunKas", "Akun_Kas").trim()
                        )
                        EmployeeLedgerRow(
                            employee = emp,
                            divisiNama = rr.str("divisiNama", "Divisi"),
                            saldoAwal = rr.num("saldoAwal", "Saldo_Awal").roundToLong(),
                            jmlTugas = rr.num("jmlTugas", "Jml_Tugas").toInt(),
                            totalHak = rr.num("totalHak", "Total_Hak_Kerja").roundToLong(),
                            totalKasBon = rr.num("totalKasBon", "Total_Kas_Bon").roundToLong(),
                            saldoBerjalan = rr.num("saldoBerjalan").roundToLong(),
                            saldoAkhir = rr.num("saldoAkhir", "Saldo_Akhir_Bulan").roundToLong(),
                            posisi = rr.str("posisi", default = "Imbang / Nihil")
                        )
                    }
                } ?: emptyList()
                archivesMap[periodeKey] = MonthlyArchiveSnapshot(
                    periode = obj.str("periode", default = periodeKey),
                    archivedAt = obj.str("archivedAt", "Tanggal_Arsip"),
                    totalHakKerja = obj.num("totalHakKerja").roundToLong(),
                    totalKasBon = obj.num("totalKasBon").roundToLong(),
                    saldoAkhirNet = obj.num("saldoAkhirNet").roundToLong(),
                    rows = rows,
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } else if (arcEl != null && arcEl.isJsonArray) {
            val grouped = linkedMapOf<String, MutableList<EmployeeLedgerRow>>()
            val metaByPeriod = linkedMapOf<String, Pair<String, SyncMeta>>()
            for (item in arcEl.asJsonArray) {
                val r = item as? JsonObject ?: continue
                val periode = r.str("periode", "Periode").trim()
                if (periode.isEmpty()) continue
                if (!metaByPeriod.containsKey(periode)) {
                    metaByPeriod[periode] = r.str("archivedAt", "Tanggal_Arsip") to readMeta(r)
                }
                val totalHak = r.num("totalHak", "Total_Hak_Kerja").roundToLong()
                val totalKasBon = r.num("totalKasBon", "Total_Kas_Bon").roundToLong()
                val saldoAkhir = r.num("saldoAkhir", "Saldo_Akhir_Bulan").roundToLong()
                grouped.getOrPut(periode) { mutableListOf() }.add(
                    EmployeeLedgerRow(
                        employee = Employee(
                            id = r.str("id", "ID_Karyawan"),
                            nama = r.str("nama", "Nama_Karyawan"),
                            jabatan = "",
                            divisiId = r.str("divisiId", "Divisi_ID"),
                            status = "Tetap",
                            akunKas = r.str("akunKas", "ID_AkunKas", "Akun_Kas").trim()
                        ),
                        divisiNama = r.str("divisiNama", "Divisi"),
                        saldoAwal = r.num("saldoAwal", "Saldo_Awal").roundToLong(),
                        jmlTugas = r.num("jmlTugas", "Jml_Tugas").toInt(),
                        totalHak = totalHak,
                        totalKasBon = totalKasBon,
                        saldoBerjalan = totalHak - totalKasBon,
                        saldoAkhir = saldoAkhir,
                        posisi = if (saldoAkhir >= 0) "Lebih / Hak Pekerja" else "Hutang Kas Bon"
                    )
                )
            }
            for ((periode, rows) in grouped) {
                val (archAt, m) = metaByPeriod[periode]!!
                archivesMap[periode] = MonthlyArchiveSnapshot(
                    periode = periode,
                    archivedAt = archAt,
                    totalHakKerja = rows.sumOf { it.totalHak },
                    totalKasBon = rows.sumOf { it.totalKasBon },
                    saldoAkhirNet = rows.sumOf { it.saldoAkhir },
                    rows = rows,
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        }

        val pengaturanList = root.arr("pengaturan", "PENGATURAN")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                PengaturanItem(
                    kunci = r.str("kunci", "Kunci"),
                    nilai = r.str("nilai", "Nilai"),
                    keterangan = r.str("keterangan", "Keterangan"),
                    syncVersion = m.syncVersion,
                    updatedAt = r.str("updatedAt", "Updated_At", default = m.updatedAt),
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val petunjukList = root.arr("petunjuk", "PETUNJUK")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                PetunjukItem(
                    nomor = r.str("nomor", "Nomor"),
                    judul = r.str("judul", "Judul"),
                    isi = r.str("isi", "Isi"),
                    peranTerkait = r.str("peranTerkait", "Peran_Terkait"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val shootingList = root.arr("shootingOrders", "shooting_orders", "1_Photo_Video_Shooting")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                val totalHargaBoking = r.num("totalHargaBoking", "total_harga_boking", "Total Harga Boking").roundToLong().coerceAtLeast(0L)
                val dpPembayaran = r.num("dpPembayaran", "dp_pembayaran", "DP Pembayaran").roundToLong().coerceAtLeast(0L)
                val sisaCalc = (totalHargaBoking - dpPembayaran).coerceAtLeast(0L)
                val computedStatus = when {
                    totalHargaBoking > 0 && dpPembayaran >= totalHargaBoking -> "LUNAS"
                    dpPembayaran > 0 -> "DP / BELUM LUNAS"
                    else -> "BELUM BAYAR"
                }
                ShootingOrderRecord(
                    id = r.str("id", "kodeBoking", "kode_boking", "Kode Boking"),
                    kodeBoking = r.str("kodeBoking", "kode_boking", "Kode Boking"),
                    nomorTelpon = r.str("nomorTelpon", "nomor_telpon", "Nomer Telpon"),
                    tanggalOrder = r.str("tanggalOrder", "tanggal_order", "Tanggal Order").take(10),
                    namaCustomer = r.str("namaCustomer", "nama_customer", "Nama Customer"),
                    lokasiAcara = r.str("lokasiAcara", "lokasi_acara", "Lokasi Acara Detail"),
                    tanggalAcaraJam = r.str("tanggalAcaraJam", "tanggal_acara_jam", "Tanggal Acara dan Jam"),
                    keteranganOrder = r.str("keteranganOrder", "keterangan_order", "Keterangan Order"),
                    hargaNormal = r.num("hargaNormal", "harga_normal", "Harga Normal").roundToLong().coerceAtLeast(0L),
                    totalHargaBoking = totalHargaBoking,
                    statusPembayaran = computedStatus,
                    jumlahPembayaran = dpPembayaran,
                    dpPembayaran = dpPembayaran,
                    sisaPembayaran = sisaCalc,
                    idDivisi = r.str("idDivisi", "id_divisi", "ID_Divisi", default = "NJO00A1"),
                    kruTerjadwal = r.num("kruTerjadwal", "kru_terjadwal", "Kru Terjadwal").toInt().coerceAtLeast(0),
                    notaDpUrl = r.str("notaDpUrl", "nota_dp_url", "Nota DP"),
                    notaPelunasanUrl = r.str("notaPelunasanUrl", "nota_pelunasan_url", "Nota Pelunasan"),
                    notaDpFileId = r.str("notaDpFileId", "nota_dp_file_id"),
                    notaPelunasanFileId = r.str("notaPelunasanFileId", "nota_pelunasan_file_id"),
                    idAkunKas = r.str("idAkunKas", "id_akunkas", "id_akun_kas", "ID_AkunKas", default = "KAS-PT-02"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val incList = root.arr("divisiDailyIncome", "divisi_daily_income")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                val divRaw = r.str("divisiKode", "divisi_kode", default = "CETAK_FOTO").uppercase()
                val divKode = if (divRaw == "PRINTING") "PRINTING" else "CETAK_FOTO"
                val tgl = r.str("tanggalInput", "tanggal_input", "Tanggal Input").take(10)
                DivisiDailyIncomeRecord(
                    id = r.str("id", default = "$divKode-$tgl"),
                    divisiKode = divKode,
                    tanggalInput = tgl,
                    totalPemasukan = r.num("totalPemasukan", "total_pemasukan", "Total Pemasukan (Rp)").roundToLong().coerceAtLeast(0L),
                    idAkunKas = r.str(
                        "idAkunKas", "id_akunkas", "id_akun_kas", "ID_AkunKas",
                        default = if (divKode == "PRINTING") "KAS-PT-04" else "KAS-PT-03"
                    ),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val pengList = root.arr("pengeluaranOperasional", "pengeluaran_operasional", "4_Pengeluaran")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                val qty = r.num("qty", "Qty", default = 1.0).toInt().coerceAtLeast(1)
                val satuan = r.num("hargaSatuan", "harga_satuan", "Harga Satuan").roundToLong().coerceAtLeast(0L)
                PengeluaranOperasionalRecord(
                    id = r.str("id"),
                    namaDivisi = r.str("namaDivisi", "nama_divisi", "Nama Devisi", default = "-"),
                    rincianPengeluaran = r.str("rincianPengeluaran", "rincian_pengeluaran", "Rincian Pengeluaran / Belanja"),
                    qty = qty,
                    hargaSatuan = satuan,
                    hargaTotal = r.num("hargaTotal", "harga_total", "Harga Total", default = (qty * satuan).toDouble()).roundToLong().coerceAtLeast(0L),
                    tanggalPengeluaran = r.str("tanggalPengeluaran", "tanggal_pengeluaran", "Tanggal Pengeluaran").take(10),
                    idAkunKas = r.str("idAkunKas", "id_akun_kas", "ID_AkunKas"),
                    namaAkunKasPt = r.str("namaAkunKasPt", "nama_akun_kas_pt", "Nama Akun Kas Perusahaan"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val pemList = root.arr("pemasukanUmum", "pemasukan_umum", "5_Pemasukan_Umum")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                PemasukanUmumRecord(
                    id = r.str("id"),
                    tanggal = r.str("tanggal", "Tanggal").take(10),
                    keterangan = r.str("keterangan", "Keterangan"),
                    jumlahTotal = r.num("jumlahTotal", "jumlah_total", "Jumlah Total (Rp)").roundToLong().coerceAtLeast(0L),
                    idAkunKas = r.str("idAkunKas", "id_akun_kas", "ID_AkunKas"),
                    namaAkunKasPt = r.str("namaAkunKasPt", "nama_akun_kas_pt", "Nama Akun Kas Perusahaan"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val custList = root.arr("masterCustomer", "master_customer", "MASTER_CUSTOMER")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                MasterCustomerRecord(
                    id = r.str("id"),
                    namaCustomer = r.str("namaCustomer", "nama_customer", "Nama Customer"),
                    nomorTelpon = r.str("nomorTelpon", "nomor_telpon", "Nomer Telpon"),
                    catatanPelanggan = r.str("catatanPelanggan", "catatan_pelanggan", "Catatan Pelanggan"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val kasPtList = root.arr("masterKasPerusahaan", "master_kas_perusahaan", "MASTER_KAS_PERUSAHAAN")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                val idAkun = r.str("idAkunKas", "id_akun_kas", "ID_AkunKas")
                if (!Regex("^(KAS-PT-|BANK-PT-|QRIS-PT-)", RegexOption.IGNORE_CASE).containsMatchIn(idAkun)) return@mapNotNull null
                MasterKasPerusahaanRecord(
                    idAkunKas = idAkun,
                    namaAkunPerusahaan = r.str("namaAkunPerusahaan", "nama_akun_perusahaan", "Nama_Akun_Perusahaan"),
                    jenisAkun = r.str("jenisAkun", "jenis_akun", "Jenis_Akun", default = "Kas Tunai"),
                    divisiTerkait = r.str("divisiTerkait", "divisi_terkait", "Divisi_Terkait", default = "Semua Divisi"),
                    saldoAwal = r.num("saldoAwal", "saldo_awal", "Saldo_Awal").roundToLong(),
                    statusAktif = r.str("statusAktif", "status_aktif", "Status_Aktif", default = "Aktif"),
                    keteranganPenggunaan = r.str("keteranganPenggunaan", "keterangan_penggunaan", "Keterangan_Penggunaan"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val saldoNovList = root.arr("saldoNov2026", "saldoTutupNov2026", "SALDO_TUTUP_NOV_2026")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                HistoricalSaldoRow(
                    idKaryawan = r.str("idKaryawan", "id_karyawan", "ID_Karyawan"),
                    nama = r.str("nama", "Nama_Karyawan"),
                    divisiId = r.str("divisiId", "divisi_id", "Divisi_ID"),
                    saldoAkhirNov2026 = r.num("saldoAkhirNov2026", "saldo_akhir_nov_2026", "Saldo_Akhir_Nov_2026").roundToLong(),
                    status = r.str("status", "Status"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val arsipNovBrk = root.arr("arsipNovKeberangkatan", "arsip_nov_keberangkatan", "ARSIP_NOV_KEBERANGKATAN")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                ArsipNovKeberangkatanRow(
                    id = r.str("id", "ID_Keberangkatan"),
                    tanggal = r.str("tanggal", "Tanggal_Berangkat").take(10),
                    idKaryawan = r.str("idKaryawan", "id_karyawan", "ID_Karyawan"),
                    namaKaryawan = r.str("namaKaryawan", "nama_karyawan", "Nama_Karyawan"),
                    detailPekerjaan = r.str("detailPekerjaan", "detail_pekerjaan", "Detail_Pekerjaan"),
                    tarifManual = r.num("tarifManual", "tarif_manual", "Tarif_Manual").roundToLong().coerceAtLeast(0L),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val arsipNovKsb = root.arr("arsipNovKasBon", "arsip_nov_kas_bon", "ARSIP_NOV_KAS_BON")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                ArsipNovKasBonRow(
                    id = r.str("id", "ID_KasBon"),
                    tanggalPengajuan = r.str("tanggalPengajuan", "tanggal_pengajuan", "Tanggal_Pengajuan").take(10),
                    idKaryawan = r.str("idKaryawan", "id_karyawan", "ID_Karyawan"),
                    namaKaryawan = r.str("namaKaryawan", "nama_karyawan", "Nama_Karyawan"),
                    nominalDisetujui = r.num("nominalDisetujui", "nominal_disetujui", "Nominal_Disetujui").roundToLong().coerceAtLeast(0L),
                    statusPersetujuan = r.str("statusPersetujuan", "status_persetujuan", "Status_Persetujuan", default = "Dicairkan"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val arsipBrk = root.arr("arsipKeberangkatan", "arsip_keberangkatan", "ARSIP_KEBERANGKATAN")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                ArsipKeberangkatanRow(
                    kodeArsipTugas = r.str("kodeArsipTugas", "kode_arsip_tugas", "Kode_Arsip_Tugas"),
                    periode = r.str("periode", "Periode"),
                    idKeberangkatan = r.str("idKeberangkatan", "id_keberangkatan", "ID_Keberangkatan"),
                    idKaryawan = r.str("idKaryawan", "id_karyawan", "ID_Karyawan"),
                    namaKaryawan = r.str("namaKaryawan", "nama_karyawan", "Nama_Karyawan"),
                    tanggal = r.str("tanggal", "Tanggal").take(10),
                    detailPekerjaan = r.str("detailPekerjaan", "detail_pekerjaan", "Detail_Pekerjaan"),
                    tarifManual = r.num("tarifManual", "tarif_manual", "Tarif_Manual").roundToLong().coerceAtLeast(0L),
                    statusTugas = r.str("statusTugas", "status_tugas", "Status_Tugas"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        val arsipKsb = root.arr("arsipKasBon", "arsip_kas_bon", "ARSIP_KAS_BON")?.mapNotNull { el ->
            (el as? JsonObject)?.let { r ->
                val m = readMeta(r)
                ArsipKasBonRow(
                    kodeArsipKasBon = r.str("kodeArsipKasBon", "kode_arsip_kas_bon", "Kode_Arsip_KasBon"),
                    periode = r.str("periode", "Periode"),
                    idKasBon = r.str("idKasBon", "id_kas_bon", "ID_KasBon"),
                    idKaryawan = r.str("idKaryawan", "id_karyawan", "ID_Karyawan"),
                    namaKaryawan = r.str("namaKaryawan", "nama_karyawan", "Nama_Karyawan"),
                    tanggalPengajuan = r.str("tanggalPengajuan", "tanggal_pengajuan", "Tanggal_Pengajuan").take(10),
                    nominalDisetujui = r.num("nominalDisetujui", "nominal_disetujui", "Nominal_Disetujui").roundToLong().coerceAtLeast(0L),
                    statusPersetujuan = r.str("statusPersetujuan", "status_persetujuan", "Status_Persetujuan", default = "Dicairkan"),
                    syncVersion = m.syncVersion,
                    updatedAt = m.updatedAt,
                    originNode = m.originNode,
                    recordHash = m.recordHash,
                    isDeleted = m.isDeleted,
                    deletedAt = m.deletedAt,
                    deletedBy = m.deletedBy
                )
            }
        } ?: emptyList()

        return DatasetBundle(
            serverTimestamp = serverTimestamp,
            appConfig = appConfig,
            masterDivisi = divList,
            masterKaryawan = empList,
            keberangkatanList = brkList,
            kasBonList = ksbList,
            approvalLogs = aprList,
            auditLogs = audList,
            adminAccounts = adminList,
            monthlyArchives = archivesMap,
            pengaturan = pengaturanList,
            petunjuk = petunjukList,
            shootingOrders = shootingList,
            divisiDailyIncome = incList,
            pengeluaranOperasional = pengList,
            pemasukanUmum = pemList,
            masterCustomer = custList,
            masterKasPerusahaan = kasPtList,
            saldoNov2026 = saldoNovList,
            arsipNovKeberangkatan = arsipNovBrk,
            arsipNovKasBon = arsipNovKsb,
            arsipKeberangkatan = arsipBrk,
            arsipKasBon = arsipKsb
        )
    }
}
