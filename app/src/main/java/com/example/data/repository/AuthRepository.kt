package com.example.data.repository

import android.os.SystemClock
import com.example.data.AppConstants
import com.example.data.local.CachedAccountEntity
import com.example.data.local.LocalCryptoManager
import com.example.data.local.NajwaDao
import com.example.data.local.NajwaPreferences
import com.example.data.model.AuthSession
import com.example.data.model.DatabaseMode
import com.example.data.model.PortalRole
import com.example.data.remote.NajwaNetworkClient
import com.example.util.WibUtils
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LoginOutcome(
    val status: String, // OK, UNAUTHORIZED, UNACTIVATED, RATE_LIMITED, ERROR
    val message: String,
    val session: AuthSession? = null,
    val failoverTier: String? = null, // TIER_1_LOCAL, TIER_2_GAS, SANDBOX
    val serverTimestamp: String? = null
)

data class BootstrapCheckResult(
    val online: Boolean,
    val needsInitialClaim: Boolean,
    val claimedAdminCount: Int = 0,
    val source: String = "OFFLINE"
)

data class ActorVerifyResult(
    val ok: Boolean,
    val status: String, // OK, UNAUTHORIZED, RATE_LIMITED, UNACTIVATED, OFFLINE, CLIENT_GUARD
    val message: String,
    val retryAfterSec: Int = 0
)

class AuthRepository(
    private val dao: NajwaDao,
    private val prefs: NajwaPreferences,
    private val net: NajwaNetworkClient,
    private val sandbox: SandboxRepository,
    private val crypto: LocalCryptoManager
) {
    companion object {
        private const val MAX_FAILURES = 5
        private const val WINDOW_MS = 60_000L
        private const val LOCK_MS = 60_000L

        // Batas pra-penjagaan klien untuk verifyActorPassword (< ambang lockout 5x server)
        private const val DESTRUCTIVE_VERIFY_MAX_FAILURES = 3
        private const val DESTRUCTIVE_VERIFY_WINDOW_MS = 90_000L
        private const val DESTRUCTIVE_VERIFY_LOCK_MS = 60_000L

        const val OFFLINE_CREDENTIAL_MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L
        private const val MAX_CLOCK_SKEW_TOLERANCE_MS = 300_000L
        private val PRODUCTION_STORE_KEYS = listOf("live_cache", "offline_pending", "default")
    }

    @Volatile
    var isSandboxSessionActive: Boolean = false
        private set

    fun buildUserKey(role: PortalRole, identifier: String): String =
        "${role.name}:${identifier.trim().lowercase()}"

    fun formatRoleLabel(role: PortalRole): String = when (role) {
        PortalRole.TEKNISI_DEVELOPER -> "TEKNISI / DEVELOPER"
        PortalRole.OWNER_CEO -> "OWNER / CEO"
        PortalRole.ADMIN -> "ADMIN OPERASIONAL"
        PortalRole.KARYAWAN -> "PORTAL KARYAWAN"
    }

    private fun normalizePortalRole(raw: String, fallback: PortalRole): PortalRole {
        return when (raw.trim().uppercase()) {
            "TEKNISI_DEVELOPER" -> PortalRole.TEKNISI_DEVELOPER
            "OWNER_CEO" -> PortalRole.OWNER_CEO
            "ADMIN" -> PortalRole.ADMIN
            "KARYAWAN" -> PortalRole.KARYAWAN
            else -> fallback
        }
    }

    private fun isDeactivationOutcome(outcome: LoginOutcome): Boolean {
        if (outcome.status == "UNACTIVATED") return true
        val m = outcome.message.lowercase()
        return "nonaktif" in m || "dinonaktifkan" in m || "tidak aktif" in m ||
            "dihapus" in m || "deleted" in m || "disabled" in m || "suspended" in m
    }

    private suspend fun handleAccountSwitchWipe(currentUserKey: String) {
        val lastUser = prefs.getLastActiveUserKey()
        if (lastUser.isNotBlank() && lastUser != currentUserKey) {
            dao.deleteSandboxStoresByKeys(PRODUCTION_STORE_KEYS)
            dao.deletePendingNotasForActor(lastUser)
            dao.deleteOutboxForActor(lastUser)
        }
        prefs.setLastActiveUserKey(currentUserKey)
    }

    suspend fun fetchBootstrapStatus(): BootstrapCheckResult {
        val lanHealth = net.lanGet("/api/health", fast = true)
        if (lanHealth.ok) {
            val bs = net.lanGet("/api/auth/bootstrap-status", fast = true)
            if (bs.ok) {
                return BootstrapCheckResult(
                    online = true,
                    needsInitialClaim = bs.body.get("needsInitialClaim")?.asBoolean ?: false,
                    claimedAdminCount = bs.body.get("claimedAdminCount")?.asInt ?: 0,
                    source = "LOCAL_SERVER"
                )
            }
        }
        if (AppConstants.isSandboxModeAllowed()) {
            val sb = sandbox.getBootstrapStatus()
            return BootstrapCheckResult(
                online = false,
                needsInitialClaim = sb.first,
                claimedAdminCount = sb.second,
                source = "SANDBOX"
            )
        }
        return BootstrapCheckResult(
            online = false,
            needsInitialClaim = false,
            claimedAdminCount = 0,
            source = "OFFLINE"
        )
    }

    suspend fun claimInitialCredentials(
        ownerUsername: String,
        ownerPassword: String,
        teknisiUsername: String,
        teknisiPassword: String
    ): Result<String> {
        val lanHealth = net.lanGet("/api/health", fast = true)
        if (lanHealth.ok) {
            val res = net.lanPost(
                "/api/auth/claim-initial",
                mapOf(
                    "ownerUsername" to ownerUsername.trim(),
                    "ownerPassword" to ownerPassword,
                    "teknisiUsername" to teknisiUsername.trim(),
                    "teknisiPassword" to teknisiPassword
                )
            )
            val status = res.body.get("status")?.asString?.uppercase().orEmpty()
            val msg = res.body.get("message")?.asString ?: res.error ?: "Gagal klaim akun awal."
            if (res.ok && status == "OK") {
                if (AppConstants.isSandboxModeAllowed()) {
                    withContext(Dispatchers.Default) {
                        sandbox.claimInitialCredentials(ownerUsername, ownerPassword, teknisiUsername, teknisiPassword)
                    }
                }
                return Result.success(msg)
            }
            return Result.failure(IllegalStateException(msg))
        }
        if (!AppConstants.isSandboxModeAllowed()) {
            return Result.failure(IllegalStateException("Aktivasi awal wajib terhubung ke Server Pusat PC 1."))
        }
        return withContext(Dispatchers.Default) {
            sandbox.claimInitialCredentials(ownerUsername, ownerPassword, teknisiUsername, teknisiPassword)
        }
    }

    suspend fun resetOrCreateOwnerAccount(
        verificationCode: String,
        username: String,
        password: String,
        namaOperator: String
    ): Pair<Boolean, String> {
        val (blocked, retrySec) = prefs.checkRateLimit("__reset_owner__", WINDOW_MS)
        if (blocked) {
            return false to "Terlalu banyak percobaan kode verifikasi gagal. Coba lagi dalam $retrySec detik."
        }
        val code = verificationCode.trim()
        if (code.isEmpty()) {
            prefs.recordRateLimitFailure("__reset_owner__", MAX_FAILURES, WINDOW_MS, LOCK_MS)
            return false to "Kode verifikasi keamanan aplikasi wajib diisi."
        }
        val cleanUser = username.trim().lowercase()
        val cleanPass = password.trim()
        val cleanNama = namaOperator.trim().ifBlank { "Ahmad Kosim (Owner)" }
        if (cleanUser.length < 3) return false to "Username Owner minimal 3 karakter."
        if (cleanPass.length < 8) return false to "PIN / Password Owner minimal 8 karakter."

        val syncedTargets = mutableListOf<String>()
        val lanHealth = net.lanGet("/api/health", fast = true)
        if (lanHealth.ok) {
            val res = net.lanPost(
                "/api/auth/reset-owner",
                mapOf(
                    "verificationCode" to code,
                    "username" to cleanUser,
                    "password" to cleanPass,
                    "namaOperator" to cleanNama
                )
            )
            if (!res.ok) {
                prefs.recordRateLimitFailure("__reset_owner__", MAX_FAILURES, WINDOW_MS, LOCK_MS)
                return false to (res.body.get("message")?.asString ?: res.error ?: "Kode verifikasi keamanan aplikasi tidak valid.")
            }
            res.body.getAsJsonArray("syncedTargets")?.forEach {
                val t = it.asString
                if (t !in syncedTargets) syncedTargets.add(t)
            }
        } else {
            val gasEndpoint = net.getGasEndpointUrl()
            if (gasEndpoint.isBlank()) {
                return false to "Endpoint Google Spreadsheet belum diatur & Server Lokal sedang offline."
            }
            val gasRes = net.gasPost(
                mapOf(
                    "action" to "RESET_OWNER_ACCOUNT",
                    "apiKey" to code,
                    "username" to cleanUser,
                    "password" to cleanPass,
                    "namaOperator" to cleanNama
                )
            )
            val st = gasRes.body.get("status")?.asString?.uppercase().orEmpty()
            if (!gasRes.ok || (st != "OK" && st != "SYNCED")) {
                prefs.recordRateLimitFailure("__reset_owner__", MAX_FAILURES, WINDOW_MS, LOCK_MS)
                return false to (gasRes.body.get("message")?.asString ?: "Kode verifikasi keamanan aplikasi tidak valid.")
            }
            syncedTargets.add("GAS_SHEETS")
        }

        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        prefs.recordAndCheckClockRollback(nowWall, MAX_CLOCK_SKEW_TOLERANCE_MS)
        val encryptedPinHash = withContext(Dispatchers.Default) {
            crypto.encrypt(sandbox.hashSecret(cleanPass))
        }
        dao.upsertCachedAccounts(
            listOf(
                CachedAccountEntity(
                    cacheKey = "OWNER_CEO:$cleanUser",
                    id = "OWN-001",
                    username = cleanUser,
                    namaOperator = cleanNama,
                    jabatan = "Owner / CEO",
                    role = PortalRole.OWNER_CEO.name,
                    akunKas = "NJKAS-0001",
                    divisiId = "NJO00A1",
                    status = "Aktif",
                    pinHash = encryptedPinHash,
                    hasPassword = true,
                    source = if (lanHealth.ok) "LOCAL" else "GAS",
                    updatedAt = WibUtils.nowWibIso(),
                    verifiedAt = nowWall,
                    verifiedElapsedMs = nowElapsed
                )
            )
        )
        if (AppConstants.isSandboxModeAllowed()) {
            withContext(Dispatchers.Default) {
                sandbox.upsertOwnerAccount(cleanUser, cleanPass, cleanNama)
            }
        }
        if ("CACHE_LOKAL" !in syncedTargets) syncedTargets.add("CACHE_LOKAL")
        prefs.clearRateLimit("__reset_owner__")
        return true to "Akun Owner \"$cleanUser\" berhasil disimpan (${syncedTargets.joinToString(", ")}). Silakan masuk sekarang."
    }

    suspend fun login(
        portalRole: PortalRole,
        username: String,
        password: String,
        dbMode: DatabaseMode = DatabaseMode.LOCAL_SERVER,
        apiKey: String = "",
        sandboxMode: Boolean = false
    ): LoginOutcome {
        val cleanUser = username.trim().lowercase()
        val cleanPass = password.trim()
        if (cleanUser.isEmpty() || cleanPass.isEmpty()) {
            return LoginOutcome("UNAUTHORIZED", "Username dan PIN/Password wajib diisi.")
        }

        val rateKey = buildUserKey(portalRole, cleanUser)
        val (blocked, retrySec) = prefs.checkRateLimit(rateKey, WINDOW_MS)
        if (blocked) {
            return LoginOutcome("RATE_LIMITED", "Terlalu banyak percobaan login gagal. Coba lagi dalam $retrySec detik.")
        }

        val effectiveSandbox = sandboxMode && AppConstants.isSandboxModeAllowed()
        if (sandboxMode && !effectiveSandbox) {
            return LoginOutcome("UNAUTHORIZED", "Mode Sandbox tidak tersedia pada build rilis.")
        }

        var lastAuthError: LoginOutcome? = null

        suspend fun attemptLanLogin(): LoginOutcome? {
            if (net.getLanBaseUrl().isBlank()) return null
            val health = net.lanGet("/api/health", fast = true)
            if (!health.ok) return null
            val res = net.lanPost(
                "/api/auth/login",
                buildMap<String, Any> {
                    put("portalRole", portalRole.name)
                    put("username", cleanUser)
                    put("password", cleanPass)
                    put("dbMode", dbMode.name)
                    put("autoCascade", true)
                    if (apiKey.isNotBlank()) put("apiKey", apiKey.trim())
                },
                fast = true
            )
            val st = res.body.get("status")?.asString?.uppercase() ?: if (res.ok) "OK" else "ERROR"
            val msg = res.body.get("message")?.asString ?: res.error ?: "Autentikasi diproses."
            val token = res.body.get("token")?.asString
            val userObj = res.body.getAsJsonObject("user")

            if (st == "OK" && !token.isNullOrBlank() && userObj != null) {
                prefs.clearRateLimit(rateKey)
                net.isAuthPausedFor401 = false
                net.bearerToken = token
                net.gasSessionToken = res.body.get("gasSessionToken")?.asString?.ifBlank { null }
                isSandboxSessionActive = false
                val session = parseAuthSession(userObj, portalRole, "LOCAL_SERVER", cleanUser)
                val tier = res.body.get("failoverTier")?.asString ?: "TIER_1_LOCAL"
                handleAccountSwitchWipe(buildUserKey(session.role, cleanUser))
                cacheVerifiedCredential(session, cleanUser, cleanPass, if (tier == "TIER_2_GAS") "GAS" else "LOCAL")
                return LoginOutcome(
                    status = "OK",
                    message = msg,
                    session = session,
                    failoverTier = tier,
                    serverTimestamp = res.body.get("serverTimestamp")?.asString
                )
            }
            if (st == "RATE_LIMITED" || res.code == 429) return LoginOutcome("RATE_LIMITED", msg)
            if (st == "UNAUTHORIZED" || st == "UNACTIVATED") return LoginOutcome(st, msg)
            return null
        }

        suspend fun attemptGasLogin(): LoginOutcome? {
            if (net.getGasEndpointUrl().isBlank()) return null
            val gasRes = tryDirectGasLogin(portalRole, cleanUser, cleanPass, apiKey) ?: return null
            if (gasRes.status == "OK" && gasRes.session != null) {
                prefs.clearRateLimit(rateKey)
                net.isAuthPausedFor401 = false
                isSandboxSessionActive = false
                handleAccountSwitchWipe(buildUserKey(gasRes.session.role, cleanUser))
                cacheVerifiedCredential(gasRes.session, cleanUser, cleanPass, "GAS")
                return gasRes
            }
            if (gasRes.status == "RATE_LIMITED" || gasRes.status == "UNAUTHORIZED" || gasRes.status == "UNACTIVATED") {
                return gasRes
            }
            return null
        }

        if (!effectiveSandbox) {
            val primary = if (dbMode == DatabaseMode.GAS_SHEETS) attemptGasLogin() else attemptLanLogin()
            if (primary != null) {
                if (primary.status == "OK" || primary.status == "RATE_LIMITED") return primary
                if (isDeactivationOutcome(primary)) {
                    dao.deleteCachedAccount(portalRole.name, cleanUser)
                }
                lastAuthError = primary
            }
            val secondary = if (dbMode == DatabaseMode.GAS_SHEETS) attemptLanLogin() else attemptGasLogin()
            if (secondary != null) {
                if (secondary.status == "OK" || secondary.status == "RATE_LIMITED") return secondary
                if (isDeactivationOutcome(secondary)) {
                    dao.deleteCachedAccount(portalRole.name, cleanUser)
                }
                lastAuthError = secondary
            }

            if (lastAuthError == null) {
                val cachedRes = tryCachedRoomLogin(portalRole, cleanUser, cleanPass)
                if (cachedRes?.status == "OK" && cachedRes.session != null) {
                    prefs.clearRateLimit(rateKey)
                    net.isAuthPausedFor401 = false
                    isSandboxSessionActive = false
                    net.bearerToken = null
                    net.gasSessionToken = null
                    handleAccountSwitchWipe(buildUserKey(cachedRes.session.role, cleanUser))
                    return cachedRes
                }
                if (cachedRes != null) lastAuthError = cachedRes
            }

            val (nowBlocked, nowRetry) = prefs.recordRateLimitFailure(rateKey, MAX_FAILURES, WINDOW_MS, LOCK_MS)
            if (nowBlocked) {
                return LoginOutcome("RATE_LIMITED", "Terlalu banyak percobaan login gagal. Coba lagi dalam $nowRetry detik.")
            }
            if (lastAuthError != null) return lastAuthError
            return LoginOutcome(
                "ERROR",
                "Tidak dapat terhubung ke Server PC 1 maupun Google Apps Script. Pastikan internet/Wi-Fi aktif sebelum masuk kembali."
            )
        }

        val sbRes = withContext(Dispatchers.Default) {
            sandbox.loginInSandbox(portalRole, cleanUser, cleanPass)
        }
        if (sbRes.status == "OK" && sbRes.session != null) {
            prefs.clearRateLimit(rateKey)
            net.isAuthPausedFor401 = false
            isSandboxSessionActive = true
            net.bearerToken = null
            net.gasSessionToken = null
            return sbRes
        }

        val (nowBlocked, nowRetry) = prefs.recordRateLimitFailure(rateKey, MAX_FAILURES, WINDOW_MS, LOCK_MS)
        if (nowBlocked) {
            return LoginOutcome("RATE_LIMITED", "Terlalu banyak percobaan login gagal. Coba lagi dalam $nowRetry detik.")
        }
        if (sbRes.status == "UNAUTHORIZED" || sbRes.status == "UNACTIVATED") return sbRes
        return LoginOutcome(
            "UNACTIVATED",
            "Akun belum teraktivasi di Mode Sandbox. Gunakan \"Aktivasi\" di layar login."
        )
    }

    /**
     * Re-autentikasi sesi aktif setelah server mengembalikan HTTP 401 tanpa keluar atau mereset form UI.
     */
    suspend fun reauthenticateSession(
        session: AuthSession,
        password: String,
        dbMode: DatabaseMode
    ): LoginOutcome {
        val cleanPass = password.trim()
        if (cleanPass.isEmpty()) {
            return LoginOutcome("UNAUTHORIZED", "Password wajib diisi untuk memperbarui sesi.")
        }
        if (isSandboxSessionActive && AppConstants.isSandboxModeAllowed()) {
            net.isAuthPausedFor401 = false
            return LoginOutcome("OK", "Sesi Sandbox aktif.", session = session, failoverTier = "SANDBOX")
        }
        val actorUsername = resolveActorUsername(session)

        suspend fun tryLanReauth(): LoginOutcome? {
            if (net.getLanBaseUrl().isBlank()) return null
            val health = net.lanGet("/api/health", fast = true)
            if (!health.ok) return null
            val res = net.lanPost(
                "/api/auth/login",
                mapOf(
                    "portalRole" to session.role.name,
                    "username" to actorUsername,
                    "password" to cleanPass,
                    "dbMode" to dbMode.name,
                    "autoCascade" to true
                ),
                fast = true
            )
            val st = res.body.get("status")?.asString?.uppercase() ?: if (res.ok) "OK" else "ERROR"
            val msg = res.body.get("message")?.asString ?: res.error ?: "Autentikasi ulang diproses."
            val token = res.body.get("token")?.asString
            val userObj = res.body.getAsJsonObject("user")
            if (st == "OK" && !token.isNullOrBlank() && userObj != null) {
                net.bearerToken = token
                net.gasSessionToken = res.body.get("gasSessionToken")?.asString?.ifBlank { null } ?: net.gasSessionToken
                net.isAuthPausedFor401 = false
                val updated = parseAuthSession(userObj, session.role, "LOCAL_SERVER", actorUsername)
                cacheVerifiedCredential(updated, actorUsername, cleanPass, "LOCAL")
                return LoginOutcome("OK", "Sesi diperbarui.", session = updated, failoverTier = "TIER_1_LOCAL")
            }
            if (st == "RATE_LIMITED" || res.code == 429) return LoginOutcome("RATE_LIMITED", msg)
            if (st == "UNAUTHORIZED" || st == "UNACTIVATED") return LoginOutcome(st, msg)
            return null
        }

        val lanOutcome = tryLanReauth()
        if (lanOutcome != null) {
            if (lanOutcome.status != "OK" && isDeactivationOutcome(lanOutcome)) {
                dao.deleteCachedAccount(session.role.name, actorUsername)
            }
            return lanOutcome
        }

        if (net.getGasEndpointUrl().isNotBlank()) {
            val gasOutcome = tryDirectGasLogin(session.role, actorUsername, cleanPass, "")
            if (gasOutcome != null) {
                if (gasOutcome.status == "OK" && gasOutcome.session != null) {
                    net.isAuthPausedFor401 = false
                    cacheVerifiedCredential(gasOutcome.session, actorUsername, cleanPass, "GAS")
                } else if (isDeactivationOutcome(gasOutcome)) {
                    dao.deleteCachedAccount(session.role.name, actorUsername)
                }
                return gasOutcome
            }
        }

        return LoginOutcome("ERROR", "Server PC 1 & GAS tidak terjangkau. Periksa koneksi jaringan sebelum masuk ulang.")
    }

    private suspend fun tryDirectGasLogin(
        portalRole: PortalRole,
        cleanUser: String,
        cleanPass: String,
        apiKey: String
    ): LoginOutcome? {
        fun buildPayload(includeKey: Boolean) = buildMap<String, Any> {
            put("action", "VERIFY_LOGIN")
            put("directFailover", true)
            put("portalRole", portalRole.name)
            put("username", cleanUser)
            put("password", cleanPass)
            if (includeKey && apiKey.isNotBlank()) put("apiKey", apiKey.trim())
        }

        var res = net.gasPost(buildPayload(apiKey.isNotBlank()), fast = false)
        if (!res.ok) return null
        var st = res.body.get("status")?.asString?.uppercase().orEmpty()
        val msgLower = res.body.get("message")?.asString?.lowercase().orEmpty()
        if (st == "UNAUTHORIZED" && "api secret key" in msgLower && "belum diatur" in msgLower) {
            res = net.gasPost(buildPayload(false), fast = false)
            if (!res.ok) return null
            st = res.body.get("status")?.asString?.uppercase().orEmpty()
        }

        if (st == "UNACTIVATED" || st == "UNAUTHORIZED" || st == "RATE_LIMITED") {
            return LoginOutcome(st, res.body.get("message")?.asString ?: "Autentikasi ditolak Google Apps Script.")
        }
        val userObj = res.body.getAsJsonObject("user")
        val gasToken = res.body.get("sessionToken")?.asString
        if (st == "OK" && userObj != null && !gasToken.isNullOrBlank()) {
            net.gasSessionToken = gasToken
            net.bearerToken = null
            net.isAuthPausedFor401 = false
            val session = parseAuthSession(userObj, portalRole, "GAS_SHEETS", cleanUser)
            return LoginOutcome(
                status = "OK",
                message = "${res.body.get("message")?.asString ?: "Login berhasil"} (Google Spreadsheet Langsung)",
                session = session,
                failoverTier = "TIER_2_GAS",
                serverTimestamp = res.body.get("serverTimestamp")?.asString
            )
        }
        return null
    }

    private suspend fun tryCachedRoomLogin(portalRole: PortalRole, cleanUser: String, cleanPass: String): LoginOutcome? {
        val entries = dao.getAllCachedAccounts()
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val wallClockRolledBack = prefs.recordAndCheckClockRollback(nowWall, MAX_CLOCK_SKEW_TOLERANCE_MS)

        for (acc in entries) {
            if (acc.role != portalRole.name) continue
            if (!acc.username.equals(cleanUser, true) && !acc.id.equals(cleanUser, true)) continue
            if (acc.status.isNotBlank() && !acc.status.equals("Aktif", true)) {
                return LoginOutcome("UNAUTHORIZED", "Akun operator sedang dinonaktifkan (${acc.status}).")
            }

            if (wallClockRolledBack) {
                return LoginOutcome(
                    "UNAUTHORIZED",
                    "Perubahan waktu perangkat ke belakang terdeteksi. Wajib login online terlebih dahulu."
                )
            }

            val wallAgeMs = nowWall - acc.verifiedAt
            if (acc.verifiedAt <= 0L || wallAgeMs < -MAX_CLOCK_SKEW_TOLERANCE_MS || wallAgeMs > OFFLINE_CREDENTIAL_MAX_AGE_MS) {
                return LoginOutcome(
                    "UNAUTHORIZED",
                    "Sesi verifikasi offline sudah melewati batas 7 hari atau kedaluwarsa. Wajib login online terlebih dahulu."
                )
            }

            if (acc.verifiedElapsedMs > 0L && nowElapsed >= acc.verifiedElapsedMs) {
                val elapsedAgeMs = nowElapsed - acc.verifiedElapsedMs
                if (elapsedAgeMs > OFFLINE_CREDENTIAL_MAX_AGE_MS ||
                    (elapsedAgeMs - wallAgeMs) > MAX_CLOCK_SKEW_TOLERANCE_MS
                ) {
                    return LoginOutcome(
                        "UNAUTHORIZED",
                        "Masa verifikasi offline 7 hari telah habis (elapsedRealtime). Wajib login online terlebih dahulu."
                    )
                }
            }

            if (acc.pinHash.isBlank()) continue
            val decryptedHash = crypto.decryptOrNull(acc.pinHash)
            if (decryptedHash.isNullOrBlank()) {
                // Kunci Keystore hilang/rusak: perlakukan sebagai cache kosong tanpa crash
                return LoginOutcome(
                    "UNAUTHORIZED",
                    "Kredensial cache lokal tidak dapat didekripsi (kunci perangkat berubah). Silakan login online."
                )
            }

            val verified = withContext(Dispatchers.Default) {
                sandbox.verifySecret(cleanPass, decryptedHash)
            }
            if (!verified) {
                return LoginOutcome("UNAUTHORIZED", "Username atau PIN/Password tidak cocok.")
            }

            if (sandbox.needsHashUpgrade(decryptedHash) || !crypto.isEncrypted(acc.pinHash)) {
                val upgradedEncrypted = withContext(Dispatchers.Default) {
                    val upgradedHash = if (sandbox.needsHashUpgrade(decryptedHash)) {
                        sandbox.hashSecret(cleanPass)
                    } else {
                        decryptedHash
                    }
                    crypto.encrypt(upgradedHash)
                }
                dao.upsertCachedAccounts(
                    listOf(acc.copy(pinHash = upgradedEncrypted, updatedAt = WibUtils.nowWibIso()))
                )
            }
            return LoginOutcome(
                status = "OK",
                message = "Login berhasil (Cache Offline Lokal — Terverifikasi)",
                failoverTier = if (acc.source == "GAS") "TIER_2_GAS" else "TIER_1_LOCAL",
                session = AuthSession(
                    role = portalRole,
                    roleLabel = formatRoleLabel(portalRole),
                    userId = acc.id.ifBlank { cleanUser },
                    userName = acc.namaOperator,
                    jabatan = acc.jabatan,
                    akunKas = acc.akunKas,
                    divisiId = acc.divisiId,
                    authMode = if (acc.source == "GAS") "GAS_SHEETS" else "LOCAL_SERVER",
                    requiresPinUpgrade = cleanPass.length < 8,
                    username = acc.username.ifBlank { cleanUser },
                    status = acc.status
                )
            )
        }
        return null
    }

    private suspend fun cacheVerifiedCredential(
        session: AuthSession,
        username: String,
        password: String,
        source: String
    ) {
        val encryptedPinHash = withContext(Dispatchers.Default) {
            crypto.encrypt(sandbox.hashSecret(password))
        }
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        prefs.recordAndCheckClockRollback(nowWall, MAX_CLOCK_SKEW_TOLERANCE_MS)
        val cacheKey = "${session.role.name}:$username"
        dao.upsertCachedAccounts(
            listOf(
                CachedAccountEntity(
                    cacheKey = cacheKey,
                    id = session.userId,
                    username = username,
                    namaOperator = session.userName,
                    jabatan = session.jabatan,
                    role = session.role.name,
                    akunKas = session.akunKas,
                    divisiId = session.divisiId,
                    status = session.status,
                    pinHash = encryptedPinHash,
                    hasPassword = true,
                    source = source,
                    updatedAt = WibUtils.nowWibIso(),
                    verifiedAt = nowWall,
                    verifiedElapsedMs = nowElapsed
                )
            )
        )
    }

    private fun parseAuthSession(
        u: JsonObject,
        fallbackRole: PortalRole,
        defaultMode: String,
        fallbackUsername: String
    ): AuthSession {
        val role = normalizePortalRole(u.get("role")?.asString.orEmpty(), fallbackRole)
        val userId = (u.get("id")?.asString ?: u.get("userId")?.asString ?: u.get("username")?.asString ?: "operator").trim()
        val username = (u.get("username")?.asString ?: fallbackUsername).trim().lowercase()
        val rawStatus = (u.get("status")?.asString
            ?: u.get("statusAktif")?.asString
            ?: u.get("Status")?.asString
            ?: u.get("Status_Aktif")?.asString)
            ?.trim().orEmpty()
        return AuthSession(
            role = role,
            roleLabel = formatRoleLabel(role),
            userId = userId,
            userName = u.get("namaOperator")?.asString ?: u.get("nama")?.asString ?: userId,
            jabatan = u.get("jabatan")?.asString ?: "Staff Studio",
            akunKas = u.get("akunKas")?.asString ?: when (role) {
                PortalRole.TEKNISI_DEVELOPER -> "NJKAS-SYSTEM"
                PortalRole.OWNER_CEO -> "NJKAS-0001"
                PortalRole.ADMIN -> "NJKAS-ADMIN"
                PortalRole.KARYAWAN -> "NJKAS-$userId"
            },
            divisiId = u.get("divisiId")?.asString ?: when (role) {
                PortalRole.ADMIN -> "NJO00A4"
                PortalRole.KARYAWAN -> "NJO00A2"
                else -> "NJO00A1"
            },
            authMode = defaultMode,
            requiresPinUpgrade = u.get("requiresPinUpgrade")?.asBoolean ?: false,
            username = username,
            status = rawStatus
        )
    }

    suspend fun updateCredential(
        actor: AuthSession,
        dbMode: DatabaseMode,
        targetType: String,
        targetId: String,
        targetRole: PortalRole?,
        newUsername: String?,
        newPassword: String,
        newNamaOperator: String?,
        actorPassword: String
    ): Pair<String, String> {
        if (isSandboxSessionActive && AppConstants.isSandboxModeAllowed()) {
            return withContext(Dispatchers.Default) {
                sandbox.updateSandboxCredential(actor, actorPassword, targetType, targetId, newUsername, newPassword)
            }
        }
        val payload = buildMap<String, Any> {
            put("dbMode", dbMode.name)
            put("targetType", targetType)
            put("targetId", targetId)
            if (targetRole != null) put("targetRole", targetRole.name)
            if (!newUsername.isNullOrBlank()) put("newUsername", newUsername.trim())
            put("newPassword", newPassword.trim())
            if (!newNamaOperator.isNullOrBlank()) put("newNamaOperator", newNamaOperator.trim())
            put("actorPassword", actorPassword)
        }
        if (!net.bearerToken.isNullOrBlank()) {
            val res = net.lanPost("/api/auth/update-credential", payload)
            if (res.code != 0 && res.code != 404 && res.code < 502) {
                val st = res.body.get("status")?.asString?.uppercase() ?: "ERROR"
                val msg = res.body.get("message")?.asString ?: res.error ?: "Pembaruan kredensial diproses."
                return st to msg
            }
        }
        if (!net.gasSessionToken.isNullOrBlank() && net.getGasEndpointUrl().isNotBlank()) {
            val gasRes = net.gasPost(
                payload + mapOf("action" to "UPDATE_CREDENTIAL", "sessionToken" to net.gasSessionToken!!)
            )
            val st = gasRes.body.get("status")?.asString?.uppercase() ?: "ERROR"
            val msg = gasRes.body.get("message")?.asString ?: "Pembaruan kredensial via Google Spreadsheet selesai."
            return st to msg
        }
        return "ERROR" to "Server lokal sedang offline dan sesi Google Spreadsheet tidak aktif."
    }

    private suspend fun resolveActorUsername(session: AuthSession): String {
        if (session.username.isNotBlank()) return session.username.trim().lowercase()
        val cached = dao.getAllCachedAccounts().firstOrNull { acc ->
            acc.role == session.role.name &&
                (acc.id.equals(session.userId, ignoreCase = true) ||
                    acc.username.equals(session.userId, ignoreCase = true))
        }
        return (cached?.username?.ifBlank { session.userId } ?: session.userId).trim().lowercase()
    }

    /**
     * Verifikasi ulang kata sandi aktor untuk operasi destruktif.
     * - Menerapkan pra-penjagaan lokal (maks 3x gagal sebelum jeda 60 detik) agar kesalahan ketik
     *   berulang pada dialog destruktif tidak memicu lockout penuh akun di server (ambang 5x).
     * - Mengembalikan pesan spesifik apabila server mengembalikan RATE_LIMITED / HTTP 429 / UNACTIVATED.
     * - Saat sepenuhnya offline: selalu menolak operasi destruktif.
     */
    suspend fun verifyActorPassword(session: AuthSession, password: String): ActorVerifyResult {
        val cleanPass = password.trim()
        if (cleanPass.isEmpty()) {
            return ActorVerifyResult(false, "UNAUTHORIZED", "Password konfirmasi wajib diisi.")
        }
        val actorUsername = resolveActorUsername(session)
        if (isSandboxSessionActive && AppConstants.isSandboxModeAllowed()) {
            val ok = withContext(Dispatchers.Default) {
                sandbox.loginInSandbox(session.role, actorUsername, cleanPass).status == "OK"
            }
            return if (ok) ActorVerifyResult(true, "OK", "Terverifikasi (Sandbox).")
            else ActorVerifyResult(false, "UNAUTHORIZED", "Password konfirmasi Sandbox salah.")
        }

        val guardKey = "__actor_verify__:${buildUserKey(session.role, actorUsername)}"
        val (guarded, guardRetrySec) = prefs.checkRateLimit(guardKey, DESTRUCTIVE_VERIFY_WINDOW_MS)
        if (guarded) {
            return ActorVerifyResult(
                ok = false,
                status = "CLIENT_GUARD",
                message = "Terlalu banyak percobaan password salah. Tunggu $guardRetrySec detik agar akun tidak terkunci di server.",
                retryAfterSec = guardRetrySec
            )
        }

        // 1. Jika Server PC 1 online -> wajib verifikasi langsung ke server PC 1
        if (net.getLanBaseUrl().isNotBlank()) {
            val health = net.lanGet("/api/health", fast = true)
            if (health.ok) {
                val res = net.lanPost(
                    "/api/auth/login",
                    mapOf(
                        "portalRole" to session.role.name,
                        "username" to actorUsername,
                        "password" to cleanPass,
                        "dbMode" to DatabaseMode.LOCAL_SERVER.name,
                        "autoCascade" to false
                    ),
                    fast = true
                )
                val st = res.body.get("status")?.asString?.uppercase() ?: if (res.ok) "OK" else "ERROR"
                val serverMsg = res.body.get("message")?.asString ?: res.error.orEmpty()
                val token = res.body.get("token")?.asString
                val userObj = res.body.getAsJsonObject("user")
                if (st == "OK" && !token.isNullOrBlank() && userObj != null) {
                    prefs.clearRateLimit(guardKey)
                    net.bearerToken = token
                    net.isAuthPausedFor401 = false
                    val refreshed = parseAuthSession(userObj, session.role, "LOCAL_SERVER", actorUsername)
                    cacheVerifiedCredential(refreshed, actorUsername, cleanPass, "LOCAL")
                    return ActorVerifyResult(true, "OK", "Identitas aktor terverifikasi di Server PC 1.")
                }
                if (st == "RATE_LIMITED" || res.code == 429) {
                    return ActorVerifyResult(
                        ok = false,
                        status = "RATE_LIMITED",
                        message = serverMsg.ifBlank { "Akun sementara dibatasi oleh server (HTTP 429). Tunggu beberapa saat sebelum mencoba lagi." }
                    )
                }
                if (st == "UNACTIVATED" || (st == "UNAUTHORIZED" && isDeactivationOutcome(LoginOutcome(st, serverMsg)))) {
                    dao.deleteCachedAccount(session.role.name, actorUsername)
                    return ActorVerifyResult(false, "UNACTIVATED", serverMsg.ifBlank { "Akun dinonaktifkan di server." })
                }
                val (nowGuarded, waitSec) = prefs.recordRateLimitFailure(
                    guardKey,
                    DESTRUCTIVE_VERIFY_MAX_FAILURES,
                    DESTRUCTIVE_VERIFY_WINDOW_MS,
                    DESTRUCTIVE_VERIFY_LOCK_MS
                )
                val finalMsg = if (nowGuarded) {
                    "Password salah ($DESTRUCTIVE_VERIFY_MAX_FAILURES kali). Verifikasi ditahan $waitSec detik di perangkat untuk mencegah penguncian akun di server."
                } else {
                    serverMsg.ifBlank { "Password konfirmasi tidak cocok." }
                }
                return ActorVerifyResult(false, if (nowGuarded) "CLIENT_GUARD" else "UNAUTHORIZED", finalMsg, waitSec)
            }
        }

        // 2. Jika PC 1 offline namun sesi GAS aktif & online -> verifikasi ke endpoint VERIFY_LOGIN GAS
        if (!net.gasSessionToken.isNullOrBlank() && net.getGasEndpointUrl().isNotBlank()) {
            val gasRes = tryDirectGasLogin(session.role, actorUsername, cleanPass, "")
            if (gasRes != null) {
                if (gasRes.status == "OK" && gasRes.session != null) {
                    prefs.clearRateLimit(guardKey)
                    cacheVerifiedCredential(gasRes.session, actorUsername, cleanPass, "GAS")
                    return ActorVerifyResult(true, "OK", "Identitas aktor terverifikasi di Google Spreadsheet.")
                }
                if (gasRes.status == "RATE_LIMITED") {
                    return ActorVerifyResult(false, "RATE_LIMITED", gasRes.message)
                }
                if (isDeactivationOutcome(gasRes)) {
                    dao.deleteCachedAccount(session.role.name, actorUsername)
                    return ActorVerifyResult(false, "UNACTIVATED", gasRes.message)
                }
                val (nowGuarded, waitSec) = prefs.recordRateLimitFailure(
                    guardKey,
                    DESTRUCTIVE_VERIFY_MAX_FAILURES,
                    DESTRUCTIVE_VERIFY_WINDOW_MS,
                    DESTRUCTIVE_VERIFY_LOCK_MS
                )
                val finalMsg = if (nowGuarded) {
                    "Password salah ($DESTRUCTIVE_VERIFY_MAX_FAILURES kali). Verifikasi ditahan $waitSec detik di perangkat agar akun GAS tidak terkunci."
                } else {
                    gasRes.message
                }
                return ActorVerifyResult(false, if (nowGuarded) "CLIENT_GUARD" else "UNAUTHORIZED", finalMsg, waitSec)
            }
        }

        return ActorVerifyResult(
            ok = false,
            status = "OFFLINE",
            message = "Server PC 1 & GAS sedang offline. Operasi destruktif ditolak demi keamanan data."
        )
    }

    suspend fun logout(session: AuthSession? = null) {
        val token = net.bearerToken
        net.bearerToken = null
        net.gasSessionToken = null
        net.isAuthPausedFor401 = false
        val wasSandbox = isSandboxSessionActive
        isSandboxSessionActive = false
        if (!token.isNullOrBlank()) {
            runCatching { net.lanPost("/api/auth/logout", emptyMap<String, Any>(), fast = true) }
        }
        dao.deleteSandboxStoresByKeys(PRODUCTION_STORE_KEYS)
        if (!wasSandbox) {
            val actorKey = session?.let {
                buildUserKey(it.role, it.username.ifBlank { it.userId })
            }.orEmpty()
            if (actorKey.isNotBlank()) {
                dao.deleteOutboxForActor(actorKey)
                dao.deletePendingNotasForActor(actorKey)
            } else {
                dao.clearOutbox()
                dao.clearPendingNotas()
            }
        } else {
            dao.clearPendingNotas()
        }
    }
}
