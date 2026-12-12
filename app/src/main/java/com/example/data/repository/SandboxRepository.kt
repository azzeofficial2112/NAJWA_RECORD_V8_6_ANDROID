package com.example.data.repository

import com.example.data.AppConstants
import com.example.data.local.LocalCryptoManager
import com.example.data.local.NajwaDao
import com.example.data.local.SandboxStoreEntity
import com.example.data.model.AdminAccount
import com.example.data.model.AppConfig
import com.example.data.model.ApprovalLog
import com.example.data.model.AuditLog
import com.example.data.model.AuthSession
import com.example.data.model.DatasetBundle
import com.example.data.model.Division
import com.example.data.model.DivisiDailyIncomeRecord
import com.example.data.model.Employee
import com.example.data.model.KasBonRecord
import com.example.data.model.KeberangkatanRecord
import com.example.data.model.MasterCustomerRecord
import com.example.data.model.MasterKasPerusahaanRecord
import com.example.data.model.MonthlyArchiveSnapshot
import com.example.data.model.PemasukanUmumRecord
import com.example.data.model.PengaturanItem
import com.example.data.model.PengeluaranOperasionalRecord
import com.example.data.model.PetunjukItem
import com.example.data.model.PortalRole
import com.example.data.model.ShootingOrderRecord
import com.example.data.model.SyncPayload
import com.example.util.LedgerCalculator
import com.example.util.WibUtils
import com.google.gson.Gson
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class SandboxStoreData(
    val serverTimestamp: String = WibUtils.nowWibIso(),
    val appConfig: AppConfig = AppConfig(
        latestVersion = AppConstants.CURRENT_APP_VERSION,
        releaseNotes = "Mode Sandbox Offline (Penyimpanan Lokal Room Terisolasi)",
        updatedAt = WibUtils.getFullTimestampWIB()
    ),
    val masterDivisi: List<Division> = emptyList(),
    val masterKaryawan: List<Employee> = emptyList(),
    val keberangkatanList: List<KeberangkatanRecord> = emptyList(),
    val kasBonList: List<KasBonRecord> = emptyList(),
    val approvalLogs: List<ApprovalLog> = emptyList(),
    val auditLogs: List<AuditLog> = AppConstants.createInitialAuditLog(),
    val adminAccounts: List<AdminAccount> = LedgerCalculator.ensureCoreRoleAccounts(AppConstants.coreAdminPlaceholders()),
    val monthlyArchives: Map<String, MonthlyArchiveSnapshot> = emptyMap(),
    val pengaturan: List<PengaturanItem> = AppConstants.defaultPengaturan(),
    val petunjuk: List<PetunjukItem> = AppConstants.DEFAULT_PETUNJUK,
    val shootingOrders: List<ShootingOrderRecord> = emptyList(),
    val divisiDailyIncome: List<DivisiDailyIncomeRecord> = emptyList(),
    val pengeluaranOperasional: List<PengeluaranOperasionalRecord> = emptyList(),
    val pemasukanUmum: List<PemasukanUmumRecord> = emptyList(),
    val masterCustomer: List<MasterCustomerRecord> = emptyList(),
    val masterKasPerusahaan: List<MasterKasPerusahaanRecord> = AppConstants.DEFAULT_MASTER_KAS_PERUSAHAAN,
    val adminCredentials: MutableMap<String, String> = mutableMapOf(),
    val employeeCredentials: MutableMap<String, String> = mutableMapOf()
)

class SandboxRepository(
    private val dao: NajwaDao,
    private val gson: Gson,
    private val crypto: LocalCryptoManager
) {
    companion object {
        const val STORE_KEY_SANDBOX_DEMO = "sandbox_demo"
        private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        const val PBKDF2_MIN_ITERATIONS = 310_000
        private const val PBKDF2_MAX_ITERATIONS = 1_200_000
        private const val PBKDF2_TARGET_MS = 400.0
        private const val PBKDF2_SALT_BYTES = 16
        private const val PBKDF2_KEY_BITS = 256

        @Volatile
        private var calibratedIterations: Int? = null
    }

    private val secureRandom = SecureRandom()

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytesOrNull(): ByteArray? {
        val clean = trim()
        if (clean.length % 2 != 0 || clean.isEmpty()) return null
        return runCatching {
            ByteArray(clean.length / 2) { idx ->
                clean.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        }.getOrNull()
    }

    private fun pbkdf2(plain: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(plain.toCharArray(), salt, iterations, PBKDF2_KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /**
     * Benchmark cepat PBKDF2WithHmacSHA256 di perangkat untuk menargetkan durasi ~300–500 ms
     * dengan batas bawah mutlak minimal 310.000 iterasi.
     */
    fun getCalibratedPbkdf2Iterations(): Int {
        calibratedIterations?.let { return it }
        synchronized(this) {
            calibratedIterations?.let { return it }
            val probeIter = 50_000
            val probeSalt = ByteArray(PBKDF2_SALT_BYTES).apply { secureRandom.nextBytes(this) }
            val t0 = System.nanoTime()
            pbkdf2("najwa_benchmark_probe", probeSalt, probeIter)
            val elapsedMs = ((System.nanoTime() - t0) / 1_000_000.0).coerceAtLeast(1.0)
            val estimated = ((probeIter.toDouble() / elapsedMs) * PBKDF2_TARGET_MS).toInt()
            val chosen = estimated.coerceIn(PBKDF2_MIN_ITERATIONS, PBKDF2_MAX_ITERATIONS)
            calibratedIterations = chosen
            return chosen
        }
    }

    fun hashSecret(plain: String): String {
        val iterations = getCalibratedPbkdf2Iterations()
        val salt = ByteArray(PBKDF2_SALT_BYTES)
        secureRandom.nextBytes(salt)
        val derived = pbkdf2(plain.trim(), salt, iterations)
        return "pbkdf2\$$iterations\$${salt.toHex()}\$${derived.toHex()}"
    }

    fun needsHashUpgrade(stored: String): Boolean {
        val trimmed = stored.trim()
        if (!trimmed.startsWith("pbkdf2$")) return true
        val parts = trimmed.split("$")
        val iter = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return iter < PBKDF2_MIN_ITERATIONS
    }

    fun verifySecret(plain: String, stored: String): Boolean {
        val clean = plain.trim()
        val s = stored.trim()
        if (clean.isEmpty() || s.isEmpty()) return false

        if (s.startsWith("pbkdf2$")) {
            val parts = s.split("$")
            if (parts.size != 4) return false
            val iterations = parts[1].toIntOrNull()?.takeIf { it >= 10_000 } ?: return false
            val salt = parts[2].hexToBytesOrNull() ?: return false
            val expectedHash = parts[3].hexToBytesOrNull() ?: return false
            val actualHash = pbkdf2(clean, salt, iterations)
            return MessageDigest.isEqual(actualHash, expectedHash)
        }

        if (s.startsWith("sha256$")) {
            val parts = s.split("$")
            if (parts.size != 3) return false
            val actualBytes = MessageDigest.getInstance("SHA-256")
                .digest("${parts[1]}:$clean".toByteArray(Charsets.UTF_8))
            val expectedBytes = parts[2].hexToBytesOrNull() ?: return false
            return MessageDigest.isEqual(actualBytes, expectedBytes)
        }

        return false
    }

    private suspend fun loadStore(): SandboxStoreData {
        val existing = dao.getSandboxStore(STORE_KEY_SANDBOX_DEMO)
        if (existing != null) {
            val plainJson = crypto.decryptOrNull(existing.storeJson)
            if (!plainJson.isNullOrBlank()) {
                val parsed = runCatching { gson.fromJson(plainJson, SandboxStoreData::class.java) }.getOrNull()
                if (parsed != null) {
                    return parsed.copy(
                        adminAccounts = LedgerCalculator.ensureCoreRoleAccounts(parsed.adminAccounts),
                        masterKasPerusahaan = parsed.masterKasPerusahaan.ifEmpty { AppConstants.DEFAULT_MASTER_KAS_PERUSAHAAN }
                    )
                }
            }
        }
        val fresh = SandboxStoreData()
        saveStore(fresh)
        return fresh
    }

    private suspend fun saveStore(store: SandboxStoreData) {
        val encrypted = crypto.encrypt(gson.toJson(store))
        dao.saveSandboxStore(
            SandboxStoreEntity(
                storeKey = STORE_KEY_SANDBOX_DEMO,
                storeJson = encrypted,
                updatedAt = WibUtils.nowWibIso()
            )
        )
    }

    suspend fun getBootstrapStatus(): Pair<Boolean, Int> {
        val store = loadStore()
        val count = store.adminCredentials.size
        return (count == 0) to count
    }

    suspend fun claimInitialCredentials(
        ownerUsername: String,
        ownerPassword: String,
        teknisiUsername: String,
        teknisiPassword: String
    ): Result<String> {
        val store = loadStore()
        if (store.adminCredentials.isNotEmpty()) {
            return Result.failure(IllegalStateException("Aktivasi Sandbox awal sudah dilakukan sebelumnya."))
        }
        if (ownerPassword.trim().length < 8 || teknisiPassword.trim().length < 8) {
            return Result.failure(IllegalArgumentException("Password Owner dan Teknisi minimal 8 karakter."))
        }
        val ownerUser = ownerUsername.trim().ifBlank { "owner" }
        val techUser = teknisiUsername.trim().ifBlank { "develover" }
        val ownerHash = hashSecret(ownerPassword)
        val techHash = hashSecret(teknisiPassword)

        val updatedAdmins = store.adminAccounts.map { acc ->
            when (LedgerCalculator.inferAdminAccountRole(acc)) {
                PortalRole.OWNER_CEO -> acc.copy(username = ownerUser, hasPassword = true)
                PortalRole.TEKNISI_DEVELOPER -> acc.copy(username = techUser, hasPassword = true)
                else -> acc
            }
        }
        val nextCreds = store.adminCredentials.toMutableMap().apply {
            put(ownerUser.lowercase(), ownerHash)
            put(techUser.lowercase(), techHash)
        }
        saveStore(store.copy(adminAccounts = updatedAdmins, adminCredentials = nextCreds, serverTimestamp = WibUtils.nowWibIso()))
        return Result.success("Kredensial Sandbox Lokal aktif (tersimpan ter-hash PBKDF2 di database Room).")
    }

    suspend fun upsertOwnerAccount(username: String, password: String, namaOperator: String) {
        val store = loadStore()
        val cleanUser = username.trim().lowercase()
        val cleanPass = password.trim()
        if (cleanUser.isEmpty() || cleanPass.isEmpty()) return
        val hash = hashSecret(cleanPass)
        var updated = false
        val nextAdmins = store.adminAccounts.map { a ->
            val role = LedgerCalculator.inferAdminAccountRole(a)
            if (role == PortalRole.OWNER_CEO || a.id == "OWN-001") {
                updated = true
                a.copy(
                    username = cleanUser,
                    namaOperator = namaOperator.trim().ifBlank { a.namaOperator },
                    hasPassword = true,
                    status = "Aktif"
                )
            } else a
        }.toMutableList()
        if (!updated) {
            nextAdmins.add(
                0,
                AdminAccount(
                    id = "OWN-001",
                    username = cleanUser,
                    namaOperator = namaOperator.trim().ifBlank { "Ahmad Kosim (Owner)" },
                    jabatan = "Owner / CEO",
                    status = "Aktif",
                    dibuatOleh = "Owner Recovery Setup",
                    tanggalDibuat = WibUtils.getTodayWIB(),
                    role = PortalRole.OWNER_CEO,
                    hasPassword = true
                )
            )
        }
        val nextCreds = store.adminCredentials.toMutableMap().apply { put(cleanUser, hash) }
        saveStore(store.copy(adminAccounts = nextAdmins, adminCredentials = nextCreds, serverTimestamp = WibUtils.nowWibIso()))
    }

    suspend fun loginInSandbox(portalRole: PortalRole, username: String, password: String): LoginOutcome {
        val store = loadStore()
        val cleanUser = username.trim().lowercase()
        val cleanPass = password.trim()

        if (portalRole == PortalRole.KARYAWAN) {
            val emp = store.masterKaryawan.firstOrNull {
                !it.isDeleted && (it.id.equals(cleanUser, true) || it.username.equals(cleanUser, true))
            } ?: return LoginOutcome("UNAUTHORIZED", "Akun karyawan tidak ditemukan di Sandbox.")
            val stored = store.employeeCredentials[emp.id]
                ?: return LoginOutcome("UNACTIVATED", "Password karyawan belum diaktivasi di Mode Sandbox.")
            if (!verifySecret(cleanPass, stored)) {
                return LoginOutcome("UNAUTHORIZED", "Password karyawan salah.")
            }
            if (needsHashUpgrade(stored)) {
                val nextCreds = store.employeeCredentials.toMutableMap().apply {
                    put(emp.id, hashSecret(cleanPass))
                }
                saveStore(store.copy(employeeCredentials = nextCreds))
            }
            return LoginOutcome(
                status = "OK",
                message = "Masuk dalam Mode Sandbox Lokal.",
                failoverTier = "SANDBOX",
                serverTimestamp = store.serverTimestamp,
                session = AuthSession(
                    role = PortalRole.KARYAWAN,
                    roleLabel = "PORTAL KARYAWAN (SANDBOX)",
                    userId = emp.id,
                    userName = emp.nama,
                    jabatan = emp.jabatan,
                    akunKas = emp.akunKas,
                    divisiId = emp.divisiId,
                    authMode = "SANDBOX",
                    requiresPinUpgrade = cleanPass.length < 8,
                    username = emp.username.ifBlank { emp.id },
                    status = emp.statusAktif
                )
            )
        }

        val acc = store.adminAccounts.firstOrNull {
            !it.isDeleted && it.username.equals(cleanUser, true) && LedgerCalculator.inferAdminAccountRole(it) == portalRole
        } ?: return LoginOutcome("UNAUTHORIZED", "Akun $portalRole tidak ditemukan di Sandbox.")

        val stored = store.adminCredentials[acc.username.lowercase()]
            ?: return LoginOutcome("UNACTIVATED", "Gunakan form Aktivasi Awal pada layar login untuk menyetel password Sandbox.")
        if (!verifySecret(cleanPass, stored)) {
            return LoginOutcome("UNAUTHORIZED", "Username atau PIN/Password Sandbox salah.")
        }
        if (needsHashUpgrade(stored)) {
            val nextCreds = store.adminCredentials.toMutableMap().apply {
                put(acc.username.lowercase(), hashSecret(cleanPass))
            }
            saveStore(store.copy(adminCredentials = nextCreds))
        }

        val role = LedgerCalculator.inferAdminAccountRole(acc)
        return LoginOutcome(
            status = "OK",
            message = "Masuk dalam Mode Sandbox Lokal.",
            failoverTier = "SANDBOX",
            serverTimestamp = store.serverTimestamp,
            session = AuthSession(
                role = role,
                roleLabel = when (role) {
                    PortalRole.TEKNISI_DEVELOPER -> "TEKNISI / DEVELOPER (SANDBOX)"
                    PortalRole.OWNER_CEO -> "OWNER / CEO (SANDBOX)"
                    else -> "ADMIN OPERASIONAL (SANDBOX)"
                },
                userId = acc.username,
                userName = acc.namaOperator,
                jabatan = acc.jabatan,
                akunKas = when (role) {
                    PortalRole.TEKNISI_DEVELOPER -> "NJKAS-SYSTEM"
                    PortalRole.OWNER_CEO -> "NJKAS-0001"
                    else -> "NJKAS-ADMIN"
                },
                divisiId = if (role == PortalRole.ADMIN) "NJO00A4" else "NJO00A1",
                authMode = "SANDBOX",
                requiresPinUpgrade = cleanPass.length < 8,
                username = acc.username,
                status = acc.status
            )
        )
    }

    suspend fun updateSandboxCredential(
        actor: AuthSession,
        actorPassword: String,
        targetType: String, // "ADMIN_SYSTEM" or "KARYAWAN"
        targetId: String,
        newUsername: String?,
        newPassword: String
    ): Pair<String, String> {
        val actorCheck = loginInSandbox(actor.role, actor.username.ifBlank { actor.userId }, actorPassword)
        if (actorCheck.status != "OK") {
            return "UNAUTHORIZED" to "Password konfirmasi pemohon salah."
        }
        if (actor.role == PortalRole.KARYAWAN && (targetType != "KARYAWAN" || targetId != actor.userId)) {
            return "UNAUTHORIZED" to "Karyawan hanya boleh mengubah kata sandinya sendiri."
        }
        if (newPassword.trim().length < 8) {
            return "ERROR" to "Password/PIN baru minimal 8 karakter."
        }

        val store = loadStore()
        val nextHash = hashSecret(newPassword)
        var nextAdmins = store.adminAccounts
        var nextEmps = store.masterKaryawan
        val nextAdminCreds = store.adminCredentials.toMutableMap()
        val nextEmpCreds = store.employeeCredentials.toMutableMap()

        if (targetType == "KARYAWAN") {
            nextEmpCreds[targetId] = nextHash
            nextEmps = nextEmps.map { e ->
                if (e.id == targetId) e.copy(username = newUsername?.ifBlank { null } ?: e.username.ifBlank { e.id.lowercase() }, hasPassword = true)
                else e
            }
        } else {
            val targetAcc = nextAdmins.firstOrNull { it.id == targetId || it.username.equals(targetId, true) }
                ?: return "ERROR" to "Akun operator tidak ditemukan di Sandbox."
            val nextUser = newUsername?.trim()?.ifBlank { null } ?: targetAcc.username
            nextAdminCreds.remove(targetAcc.username.lowercase())
            nextAdminCreds[nextUser.lowercase()] = nextHash
            nextAdmins = nextAdmins.map { a ->
                if (a.id == targetAcc.id) a.copy(username = nextUser, hasPassword = true) else a
            }
        }
        saveStore(
            store.copy(
                adminAccounts = nextAdmins,
                masterKaryawan = nextEmps,
                adminCredentials = nextAdminCreds,
                employeeCredentials = nextEmpCreds,
                serverTimestamp = WibUtils.nowWibIso()
            )
        )
        return "OK" to "Kredensial Sandbox diperbarui."
    }

    suspend fun readAllSandbox(session: AuthSession): DatasetBundle {
        val store = loadStore()
        val isKaryawan = session.role == PortalRole.KARYAWAN
        return DatasetBundle(
            serverTimestamp = store.serverTimestamp,
            appConfig = store.appConfig,
            masterDivisi = store.masterDivisi,
            masterKaryawan = if (isKaryawan) {
                store.masterKaryawan.filter { it.id == session.userId }
            } else {
                store.masterKaryawan.map { it.copy(hasPassword = store.employeeCredentials.containsKey(it.id)) }
            },
            keberangkatanList = if (isKaryawan) store.keberangkatanList.filter { it.idKaryawan == session.userId } else store.keberangkatanList,
            kasBonList = if (isKaryawan) store.kasBonList.filter { it.idKaryawan == session.userId } else store.kasBonList,
            approvalLogs = if (isKaryawan) emptyList() else store.approvalLogs,
            auditLogs = if (isKaryawan) emptyList() else store.auditLogs,
            adminAccounts = if (isKaryawan) emptyList() else store.adminAccounts.map {
                it.copy(pin = "", hasPassword = store.adminCredentials.containsKey(it.username.lowercase()))
            },
            monthlyArchives = store.monthlyArchives,
            pengaturan = store.pengaturan,
            petunjuk = store.petunjuk,
            shootingOrders = if (isKaryawan) emptyList() else store.shootingOrders,
            divisiDailyIncome = if (isKaryawan) emptyList() else store.divisiDailyIncome,
            pengeluaranOperasional = if (isKaryawan) emptyList() else store.pengeluaranOperasional,
            pemasukanUmum = if (isKaryawan) emptyList() else store.pemasukanUmum,
            masterCustomer = if (isKaryawan) emptyList() else store.masterCustomer,
            masterKasPerusahaan = if (isKaryawan) emptyList() else store.masterKasPerusahaan
        )
    }

    suspend fun syncSandboxState(payload: SyncPayload, actor: AuthSession): String {
        val store = loadStore()
        val updated = if (actor.role == PortalRole.KARYAWAN) {
            val existingIds = store.kasBonList.map { it.id }.toSet()
            val ownNew = payload.kasBonList.filter {
                it.idKaryawan == actor.userId && it.statusPersetujuan == "Menunggu" && it.id !in existingIds
            }
            store.copy(
                kasBonList = ownNew + store.kasBonList,
                serverTimestamp = WibUtils.nowWibIso()
            )
        } else {
            store.copy(
                appConfig = payload.appConfig ?: store.appConfig,
                masterDivisi = payload.masterDivisi ?: store.masterDivisi,
                masterKaryawan = payload.masterKaryawan ?: store.masterKaryawan,
                keberangkatanList = payload.keberangkatanList,
                kasBonList = payload.kasBonList,
                approvalLogs = payload.approvalLogs,
                auditLogs = payload.auditLogs,
                adminAccounts = payload.adminAccounts,
                monthlyArchives = payload.monthlyArchives,
                pengaturan = payload.pengaturan ?: store.pengaturan,
                petunjuk = payload.petunjuk ?: store.petunjuk,
                shootingOrders = payload.shootingOrders ?: store.shootingOrders,
                divisiDailyIncome = payload.divisiDailyIncome ?: store.divisiDailyIncome,
                pengeluaranOperasional = payload.pengeluaranOperasional ?: store.pengeluaranOperasional,
                pemasukanUmum = payload.pemasukanUmum ?: store.pemasukanUmum,
                masterCustomer = payload.masterCustomer ?: store.masterCustomer,
                masterKasPerusahaan = if (payload.masterKasPerusahaan != null && actor.role != PortalRole.ADMIN) {
                    payload.masterKasPerusahaan
                } else store.masterKasPerusahaan,
                serverTimestamp = WibUtils.nowWibIso()
            )
        }
        saveStore(updated)
        return updated.serverTimestamp
    }
}
