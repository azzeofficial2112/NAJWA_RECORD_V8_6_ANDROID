package com.example.data.repository

import android.util.Base64
import com.example.data.AppConstants
import com.example.data.local.LocalCryptoManager
import com.example.data.local.NajwaDao
import com.example.data.local.NajwaPreferences
import com.example.data.local.PendingNotaEntity
import com.example.data.local.RecoveryOutboxEntity
import com.example.data.local.SandboxStoreEntity
import com.example.data.model.AuthSession
import com.example.data.model.CircuitState
import com.example.data.model.DatabaseMode
import com.example.data.model.DatasetBundle
import com.example.data.model.DbHealthInfo
import com.example.data.model.MeshTier
import com.example.data.model.OriginNode
import com.example.data.model.PortalRole
import com.example.data.model.ReconcileReport
import com.example.data.model.SyncPayload
import com.example.data.model.TriMeshStatus
import com.example.data.remote.AuthExpiredException
import com.example.data.remote.DatasetNormalizer
import com.example.data.remote.NajwaNetworkClient
import com.example.util.WibUtils
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

data class DbSyncResult(
    val status: String, // SYNCED, PARTIAL, QUEUED, CONFLICT, FORBIDDEN, AUTH_EXPIRED, CLIENT_ERROR, RATE_LIMITED, BUSY, ERROR
    val message: String,
    val serverTimestamp: String? = null,
    val executedOn: String = "LOCAL"
)

data class KasBonAtomicDecisionResult(
    val ok: Boolean,
    val status: String,
    val message: String,
    val requiresConfirmation: Boolean = false,
    val currentBalance: Long = 0,
    val projectedBalance: Long = 0,
    val plafon: Long = -5_000_000L
)

data class NotaUploadOutcome(
    val url: String,
    val fileId: String? = null,
    val channel: String // MULTI_PATH, DIRECT_CLOUD, CLIENT_PENDING_QUEUE
)

class SyncRepository(
    private val dao: NajwaDao,
    private val prefs: NajwaPreferences,
    private val net: NajwaNetworkClient,
    private val sandbox: SandboxRepository,
    private val gson: Gson,
    private val crypto: LocalCryptoManager
) {
    companion object {
        const val STORE_KEY_LIVE_CACHE = "live_cache"
        const val STORE_KEY_OFFLINE_PENDING = "offline_pending"
        const val MAX_QUEUE_RETRIES = 5
        private const val BASE_BACKOFF_MS = 30_000L
        private const val MAX_BACKOFF_MS = 900_000L
    }

    private val syncMutex = Mutex()

    private val _status = MutableStateFlow(TriMeshStatus())
    val status: StateFlow<TriMeshStatus> = _status.asStateFlow()

    private val openedAtMs = mutableMapOf(OriginNode.LOCAL to 0L, OriginNode.GAS to 0L)
    private val circuitCooldownMs = 30_000L

    fun observeOutbox(): Flow<List<RecoveryOutboxEntity>> = dao.observeOutbox()
    fun observePendingNotas(): Flow<List<PendingNotaEntity>> = dao.observePendingNotas()

    fun sessionActorKey(session: AuthSession): String {
        val idPart = session.username.ifBlank { session.userId }.trim().lowercase()
        return "${session.role.name}:$idPart"
    }

    private fun isTransientHttpError(code: Int, statusStr: String): Boolean {
        if (code == 0 || code == 408 || code == 429 || code >= 500) return true
        return statusStr == "TIMEOUT" || statusStr == "UNAVAILABLE" || statusStr == "RATE_LIMITED"
    }

    private fun isNonRetryableClientReject(code: Int): Boolean =
        code == 400 || code == 401 || code == 422 || code == 429

    private fun computeBackoffMs(retryCount: Int): Long {
        val shift = retryCount.coerceIn(0, 6)
        return minOf(BASE_BACKOFF_MS * (1L shl shift), MAX_BACKOFF_MS)
    }

    private fun nextCircuit(prevFailures: Int, online: Boolean, lastOpenedAt: Long): Triple<CircuitState, Int, Long> {
        if (online) return Triple(CircuitState.CLOSED, 0, 0L)
        val failures = prevFailures + 1
        val now = System.currentTimeMillis()
        if (failures == 1) return Triple(CircuitState.HALF_OPEN, failures, now)
        if (lastOpenedAt > 0L && now - lastOpenedAt >= circuitCooldownMs) {
            return Triple(CircuitState.HALF_OPEN, failures, now)
        }
        return Triple(CircuitState.OPEN, failures, if (lastOpenedAt > 0L) lastOpenedAt else now)
    }

    private fun updateNode(
        node: OriginNode,
        online: Boolean,
        configured: Boolean,
        latencyMs: Long,
        errorDetail: String? = null
    ) {
        val current = _status.value
        val prev = if (node == OriginNode.LOCAL) current.localNode else current.gasNode
        val (circuit, failures, opened) = nextCircuit(prev.consecutiveFailures, online, openedAtMs[node] ?: 0L)
        openedAtMs[node] = opened
        val updated = prev.copy(
            online = online,
            configured = configured,
            circuit = circuit,
            latencyMs = latencyMs,
            consecutiveFailures = failures,
            lastCheckedAt = WibUtils.nowWibIso(),
            lastError = if (online) null else errorDetail ?: prev.lastError
        )
        _status.value = if (node == OriginNode.LOCAL) current.copy(localNode = updated) else current.copy(gasNode = updated)
    }

    private suspend fun recomputeBanner(isSandbox: Boolean) {
        val cur = _status.value
        if (isSandbox && AppConstants.isSandboxModeAllowed()) {
            _status.value = cur.copy(
                activeTier = MeshTier.OFFLINE_SANDBOX,
                activeNode = OriginNode.LOCAL,
                activeDbMode = DatabaseMode.LOCAL_SERVER,
                bannerText = "SANDBOX LOKAL: PENYIMPANAN PERANGKAT TERISOLASI"
            )
            return
        }
        val lanBase = net.getLanBaseUrl()
        val originLabel = if (lanBase.isNotBlank()) "Server Pusat LAN ($lanBase)" else "Server Pusat LAN"
        val localUp = cur.localNode.online && cur.localNode.circuit != CircuitState.OPEN
        val gasUp = cur.gasNode.online && cur.gasNode.circuit != CircuitState.OPEN && cur.gasAuthValid != false

        val next = when {
            net.isAuthPausedFor401 -> cur.copy(
                activeTier = if (localUp) MeshTier.TIER_1_LOCAL else if (gasUp) MeshTier.TIER_2_GAS else MeshTier.OFFLINE_SANDBOX,
                activeNode = if (localUp) OriginNode.LOCAL else OriginNode.GAS,
                activeDbMode = if (localUp) DatabaseMode.LOCAL_SERVER else DatabaseMode.GAS_SHEETS,
                bannerText = "Sesi kedaluwarsa (HTTP 401) — menunggu verifikasi password ulang"
            )
            cur.clientPendingCount > 0 && !localUp -> cur.copy(
                activeTier = if (gasUp) MeshTier.TIER_2_GAS else MeshTier.OFFLINE_SANDBOX,
                activeNode = if (gasUp) OriginNode.GAS else OriginNode.LOCAL,
                activeDbMode = if (gasUp) DatabaseMode.GAS_SHEETS else DatabaseMode.LOCAL_SERVER,
                bannerText = "CLIENT_PENDING (${cur.clientPendingCount} Belum Terkirim ke Server Pusat)"
            )
            localUp -> {
                val msg = when {
                    cur.localOutboxConflict > 0 -> "CONFLICT: ${cur.localOutboxConflict} item outbox konflik — perlu review operator"
                    cur.localOutboxBlocked > 0 -> "BLOCKED: ${cur.localOutboxBlocked} item sinkron Cloud diblokir"
                    cur.localOutboxPartial > 0 -> "PARTIAL: ${cur.localOutboxPartial} operasi Google Sheets belum lengkap"
                    cur.gasAuthValid == false && cur.gasConnectivity == true ->
                        "Tersimpan di $originLabel (SERVER_SAVED) — Token/API Key GAS Tidak Valid"
                    gasUp && cur.localOutboxPending == 0 && cur.localOutboxFailed == 0 && cur.clientPendingCount == 0 ->
                        "Tersinkron ke Spreadsheet ($originLabel + Google Sheets)"
                    gasUp ->
                        "SERVER_SAVED di $originLabel — Antrean Cloud (${cur.localOutboxPending} Pending, ${cur.localOutboxFailed} Gagal)"
                    else ->
                        "SERVER_SAVED di $originLabel — Google Spreadsheet Offline (${cur.localOutboxPending} Cloud Pending)"
                }
                cur.copy(
                    activeTier = MeshTier.TIER_1_LOCAL,
                    activeNode = OriginNode.LOCAL,
                    activeDbMode = DatabaseMode.LOCAL_SERVER,
                    bannerText = msg
                )
            }
            gasUp -> cur.copy(
                activeTier = MeshTier.TIER_2_GAS,
                activeNode = OriginNode.GAS,
                activeDbMode = DatabaseMode.GAS_SHEETS,
                bannerText = "Mode Cloud Langsung: Google Spreadsheet Aktif"
            )
            else -> cur.copy(
                activeTier = MeshTier.OFFLINE_SANDBOX,
                activeNode = OriginNode.LOCAL,
                activeDbMode = DatabaseMode.LOCAL_SERVER,
                bannerText = if (cur.clientPendingCount > 0) {
                    "CLIENT_PENDING — ${cur.clientPendingCount} perubahan ditahan di Room (terenkripsi)"
                } else {
                    "Offline — Menunggu Koneksi $originLabel / Google Spreadsheet"
                }
            )
        }
        _status.value = next
    }

    suspend fun getSessionPendingCount(session: AuthSession?): Int {
        if (session == null) return 0
        val actorKey = sessionActorKey(session)
        return dao.getOutboxForActorExact(actorKey).size + dao.getPendingNotasForActorExact(actorKey).size
    }

    suspend fun refreshHeartbeat(session: AuthSession?, isSandbox: Boolean): TriMeshStatus {
        val effectiveSandbox = isSandbox && AppConstants.isSandboxModeAllowed()
        refreshPendingCountOnly(session?.let { sessionActorKey(it) })

        if (effectiveSandbox) {
            updateNode(OriginNode.LOCAL, online = false, configured = false, latencyMs = 0)
            updateNode(OriginNode.GAS, online = false, configured = false, latencyMs = 0)
            recomputeBanner(true)
            return _status.value
        }

        if (net.isAuthPausedFor401) {
            recomputeBanner(false)
            return _status.value
        }

        val lanConfigured = net.getLanBaseUrl().isNotBlank()
        val t0 = System.currentTimeMillis()
        if (lanConfigured) {
            val res = net.lanGet("/api/mesh/health", fast = true)
            val latency = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            if (res.ok) {
                val nodesObj = res.body.getAsJsonObject("nodes")
                val localObj = nodesObj?.getAsJsonObject("LOCAL")
                val gasObj = nodesObj?.getAsJsonObject("GAS")
                val outboxObj = res.body.getAsJsonObject("outbox")
                val integrityObj = res.body.getAsJsonObject("dbIntegrity")

                updateNode(
                    OriginNode.LOCAL,
                    online = localObj?.get("connected")?.asBoolean ?: true,
                    configured = true,
                    latencyMs = localObj?.get("latencyMs")?.asLong?.takeIf { it > 0L } ?: latency
                )
                val gasConn = res.body.get("gasConnectivity")?.asBoolean
                    ?: gasObj?.get("gasConnectivity")?.asBoolean
                    ?: gasObj?.get("connected")?.asBoolean ?: false
                val gasAuth = res.body.get("gasAuthValid")?.asBoolean
                    ?: gasObj?.get("gasAuthValid")?.asBoolean ?: false
                val gasConfigured = gasObj?.get("configured")?.asBoolean ?: net.getGasEndpointUrl().isNotBlank()
                val gasOnline = (gasObj?.get("connected")?.asBoolean ?: false) && gasAuth

                updateNode(
                    OriginNode.GAS,
                    online = gasOnline,
                    configured = gasConfigured,
                    latencyMs = gasObj?.get("latencyMs")?.asLong?.takeIf { it >= 0L } ?: 0L,
                    errorDetail = gasObj?.get("detail")?.asString
                )

                _status.value = _status.value.copy(
                    localOutboxPending = outboxObj?.get("totalPending")?.asInt ?: 0,
                    localOutboxPartial = outboxObj?.get("partial")?.asInt ?: 0,
                    localOutboxFailed = outboxObj?.get("failed")?.asInt ?: 0,
                    localOutboxBlocked = outboxObj?.get("blocked")?.asInt ?: 0,
                    localOutboxConflict = outboxObj?.get("conflict")?.asInt ?: 0,
                    lastSuccessfulSyncAt = res.body.get("lastSuccessfulSyncAt")?.asString ?: _status.value.lastSuccessfulSyncAt,
                    lastBackupAt = res.body.get("lastBackupAt")?.asString ?: _status.value.lastBackupAt,
                    gasConnectivity = gasConn,
                    gasAuthValid = gasAuth,
                    dbIntegrityOk = integrityObj?.get("ok")?.asBoolean ?: true,
                    lastHeartbeatAt = WibUtils.nowWibIso()
                )
                recomputeBanner(false)
                if (session != null && !net.isAuthPausedFor401) {
                    replayQueuedItems(session, bypassBackoff = false)
                }
                return _status.value
            } else {
                updateNode(OriginNode.LOCAL, online = false, configured = true, latencyMs = latency, errorDetail = res.error)
            }
        } else {
            updateNode(OriginNode.LOCAL, online = false, configured = false, latencyMs = 0, errorDetail = "Alamat PC 1 belum diatur")
        }

        // Fallback check direct GAS
        val gasEndpoint = net.getGasEndpointUrl()
        if (gasEndpoint.isNotBlank()) {
            val gt0 = System.currentTimeMillis()
            val gRes = net.gasGetHeartbeat(gasEndpoint)
            val gLat = (System.currentTimeMillis() - gt0).coerceAtLeast(1L)
            val hbOk = gRes.ok && gRes.body.get("status")?.asString.equals("OK", true)
            val hasGasToken = !net.gasSessionToken.isNullOrBlank()
            val gasVer = gRes.body.get("scriptVersion")?.asString.orEmpty()
            val detail = when {
                !hbOk -> gRes.error ?: "GAS heartbeat error"
                com.example.util.LedgerCalculator.compareAppVersions(AppConstants.MIN_GAS_SCRIPT_VERSION, gasVer.ifBlank { "0" }) > 0 ->
                    "Code.gs versi $gasVer lebih lama dari minimum ${AppConstants.MIN_GAS_SCRIPT_VERSION}"
                !hasGasToken -> "Endpoint GAS terjangkau; login GAS diperlukan untuk token sesi."
                else -> null
            }
            updateNode(OriginNode.GAS, online = hbOk && hasGasToken, configured = true, latencyMs = gLat, errorDetail = detail)
            _status.value = _status.value.copy(
                gasConnectivity = hbOk,
                gasAuthValid = hasGasToken,
                lastHeartbeatAt = WibUtils.nowWibIso()
            )
        } else {
            updateNode(OriginNode.GAS, online = false, configured = false, latencyMs = 0, errorDetail = "URL GAS belum diatur.")
            _status.value = _status.value.copy(gasConnectivity = false, gasAuthValid = false, lastHeartbeatAt = WibUtils.nowWibIso())
        }

        recomputeBanner(false)
        if (session != null && !net.isAuthPausedFor401) {
            replayQueuedItems(session, bypassBackoff = false)
        }
        return _status.value
    }

    suspend fun replayQueuedItems(session: AuthSession, bypassBackoff: Boolean = false) {
        syncMutex.withLock {
            replayQueuedItemsLocked(session, bypassBackoff)
        }
    }

    private suspend fun replayQueuedItemsLocked(session: AuthSession, bypassBackoff: Boolean) {
        if (net.isAuthPausedFor401) return
        val cur = _status.value
        val localUp = cur.localNode.online && !net.bearerToken.isNullOrBlank()
        if (!localUp) return

        val actorKey = sessionActorKey(session)
        val now = System.currentTimeMillis()

        // 1. Flush pending nota uploads milik actorKey sesi aktif
        if (session.role != PortalRole.KARYAWAN) {
            val notas = dao.getPendingNotasForActorExact(actorKey)
                .filter { it.status == "CLIENT_PENDING" }
            for (n in notas) {
                if (!bypassBackoff && n.nextRetryAtMs > now) continue
                val plainBase64 = crypto.decryptOrNull(n.base64Data)
                if (plainBase64 == null) {
                    dao.markPendingNotaAttempt(
                        uploadId = n.uploadId,
                        lastError = "Lampiran nota tidak dapat didekripsi (kunci perangkat hilang/berubah).",
                        status = "UNREADABLE",
                        nextRetryAtMs = 0L
                    )
                    continue
                }
                val res = net.lanPost(
                    "/api/upload-nota",
                    mapOf(
                        "fileName" to n.fileName,
                        "mimeType" to n.mimeType,
                        "base64Data" to plainBase64,
                        "orderId" to n.orderId,
                        "jenisNota" to n.jenisNota
                    )
                )
                if (res.code == 401) {
                    return
                }
                val st = res.body.get("status")?.asString?.uppercase().orEmpty()
                val errMsg = res.body.get("message")?.asString ?: res.error ?: "HTTP ${res.code}"
                when {
                    res.ok && st == "OK" -> dao.deletePendingNota(n.uploadId)
                    res.code == 409 || st == "CONFLICT" -> {
                        dao.markPendingNotaAttempt(n.uploadId, errMsg, "CONFLICT", 0L)
                        continue
                    }
                    res.code == 403 || st == "FORBIDDEN" -> {
                        dao.markPendingNotaAttempt(n.uploadId, errMsg, "BLOCKED", 0L)
                        continue
                    }
                    isTransientHttpError(res.code, st) -> {
                        val nextAttempt = n.retryCount + 1
                        if (nextAttempt >= MAX_QUEUE_RETRIES) {
                            dao.markPendingNotaAttempt(
                                n.uploadId,
                                "Gagal setelah $MAX_QUEUE_RETRIES percobaan: $errMsg",
                                "FAILED",
                                0L
                            )
                        } else {
                            dao.markPendingNotaAttempt(
                                n.uploadId,
                                errMsg,
                                "CLIENT_PENDING",
                                now + computeBackoffMs(n.retryCount)
                            )
                        }
                        continue
                    }
                    else -> {
                        dao.markPendingNotaAttempt(
                            n.uploadId,
                            "Galat permanen (HTTP ${res.code}): $errMsg",
                            "FAILED",
                            0L
                        )
                        continue
                    }
                }
            }
        }

        // 2. Flush queued sync items milik actorKey sesi aktif (tanpa menyumbat antrean)
        val outbox = dao.getOutboxForActorExact(actorKey)
            .filter { it.status == "CLIENT_PENDING" }
        val syncedIds = mutableListOf<String>()
        for (item in outbox) {
            if (!bypassBackoff && item.nextRetryAtMs > now) continue
            val plainPayload = crypto.decryptOrNull(item.payloadJson)
            if (plainPayload == null) {
                dao.markOutboxAttempt(
                    id = item.id,
                    lastError = "Payload lokal tidak dapat didekripsi (kunci perangkat hilang/berubah).",
                    status = "UNREADABLE",
                    nextRetryAtMs = 0L
                )
                continue
            }
            val res = net.lanPost("/api/mesh/sync", plainPayload)
            if (res.code == 401) {
                break
            }
            val st = res.body.get("status")?.asString?.uppercase().orEmpty()
            val errMsg = res.body.get("message")?.asString ?: res.error ?: "HTTP ${res.code}"
            when {
                res.ok && (st == "SYNCED" || st == "OK" || st == "SAVED" || st == "DUPLICATE") -> {
                    syncedIds.add(item.id)
                }
                res.code == 409 || st == "CONFLICT" -> {
                    dao.markOutboxAttempt(item.id, errMsg, "CONFLICT", 0L)
                    continue
                }
                res.code == 403 || st == "FORBIDDEN" -> {
                    dao.markOutboxAttempt(item.id, errMsg, "BLOCKED", 0L)
                    continue
                }
                isTransientHttpError(res.code, st) -> {
                    val nextAttempt = item.retryCount + 1
                    if (nextAttempt >= MAX_QUEUE_RETRIES) {
                        dao.markOutboxAttempt(
                            item.id,
                            "Batas $MAX_QUEUE_RETRIES percobaan tercapai: $errMsg",
                            "FAILED",
                            0L
                        )
                    } else {
                        dao.markOutboxAttempt(
                            item.id,
                            errMsg,
                            "CLIENT_PENDING",
                            now + computeBackoffMs(item.retryCount)
                        )
                    }
                    continue
                }
                else -> {
                    // Galat permanen seperti 400 / 422 -> tandai FAILED dan lanjut ke item berikutnya
                    dao.markOutboxAttempt(
                        item.id,
                        "Galat permanen (HTTP ${res.code}): $errMsg",
                        "FAILED",
                        0L
                    )
                    continue
                }
            }
        }
        if (syncedIds.isNotEmpty()) {
            dao.deleteOutboxByIds(syncedIds)
        }
        val remaining = refreshPendingCountOnly(actorKey)
        if (remaining == 0) {
            dao.deleteSandboxStoresByKeys(listOf(STORE_KEY_OFFLINE_PENDING))
        }
        recomputeBanner(false)
    }

    suspend fun flushSessionQueueForLogout(session: AuthSession): Int {
        refreshHeartbeat(session, isSandbox = false)
        replayQueuedItems(session, bypassBackoff = true)
        return getSessionPendingCount(session)
    }

    suspend fun manualRetryOutboxItem(id: String, session: AuthSession): Pair<Boolean, String> {
        val actorKey = sessionActorKey(session)
        val item = dao.getOutboxForActorExact(actorKey).firstOrNull { it.id == id }
            ?: return false to "Item outbox bukan milik sesi aktif atau tidak ditemukan."
        if (item.status == "UNREADABLE") {
            return false to "Item berstatus UNREADABLE tidak dapat dikirim ulang karena kunci dekripsi tidak tersedia."
        }
        dao.resetOutboxForRetry(id)
        refreshPendingCountOnly(actorKey)
        refreshHeartbeat(session, isSandbox = false)
        replayQueuedItems(session, bypassBackoff = true)
        val after = dao.getOutboxForActorExact(actorKey).firstOrNull { it.id == id }
        return if (after == null) true to "Item outbox berhasil dikirim ke server."
        else false to "Percobaan ulang selesai dengan status ${after.status}: ${after.lastError}"
    }

    suspend fun cancelOutboxItem(id: String, session: AuthSession): Boolean {
        val actorKey = sessionActorKey(session)
        val item = dao.getOutboxForActorExact(actorKey).firstOrNull { it.id == id } ?: return false
        dao.deleteOutboxById(item.id)
        val remaining = refreshPendingCountOnly(actorKey)
        if (remaining == 0) {
            dao.deleteSandboxStoresByKeys(listOf(STORE_KEY_OFFLINE_PENDING))
        }
        recomputeBanner(false)
        return true
    }

    suspend fun manualRetryPendingNota(uploadId: String, session: AuthSession): Pair<Boolean, String> {
        val actorKey = sessionActorKey(session)
        val item = dao.getPendingNotasForActorExact(actorKey).firstOrNull { it.uploadId == uploadId }
            ?: return false to "Lampiran nota bukan milik sesi aktif atau tidak ditemukan."
        if (item.status == "UNREADABLE") {
            return false to "Lampiran nota berstatus UNREADABLE dan tidak dapat didekripsi ulang."
        }
        dao.resetPendingNotaForRetry(uploadId)
        refreshPendingCountOnly(actorKey)
        refreshHeartbeat(session, isSandbox = false)
        replayQueuedItems(session, bypassBackoff = true)
        val after = dao.getPendingNotasForActorExact(actorKey).firstOrNull { it.uploadId == uploadId }
        return if (after == null) true to "Lampiran nota berhasil diunggah ke server."
        else false to "Unggah ulang selesai dengan status ${after.status}: ${after.lastError}"
    }

    suspend fun cancelPendingNota(uploadId: String, session: AuthSession): Boolean {
        val actorKey = sessionActorKey(session)
        val item = dao.getPendingNotasForActorExact(actorKey).firstOrNull { it.uploadId == uploadId } ?: return false
        dao.deletePendingNota(item.uploadId)
        refreshPendingCountOnly(actorKey)
        recomputeBanner(false)
        return true
    }

    private suspend fun cacheLiveBundle(bundle: DatasetBundle) {
        runCatching {
            val encrypted = crypto.encrypt(gson.toJson(bundle))
            dao.saveSandboxStore(
                SandboxStoreEntity(
                    storeKey = STORE_KEY_LIVE_CACHE,
                    storeJson = encrypted,
                    updatedAt = WibUtils.nowWibIso()
                )
            )
            if (_status.value.clientPendingCount == 0) {
                dao.deleteSandboxStoresByKeys(listOf(STORE_KEY_OFFLINE_PENDING))
            }
        }
    }

    private suspend fun saveOfflinePendingSnapshot(payload: SyncPayload, session: AuthSession) {
        runCatching {
            val base = loadCachedLiveBundle(session) ?: DatasetBundle()
            val updatedBundle = if (session.role == PortalRole.KARYAWAN) {
                val existingIds = base.kasBonList.map { it.id }.toSet()
                val ownNew = payload.kasBonList.filter {
                    it.idKaryawan == session.userId && it.statusPersetujuan == "Menunggu" && it.id !in existingIds
                }
                base.copy(
                    serverTimestamp = WibUtils.nowWibIso(),
                    kasBonList = ownNew + base.kasBonList
                )
            } else {
                base.copy(
                    serverTimestamp = WibUtils.nowWibIso(),
                    appConfig = payload.appConfig ?: base.appConfig,
                    masterDivisi = payload.masterDivisi ?: base.masterDivisi,
                    masterKaryawan = payload.masterKaryawan ?: base.masterKaryawan,
                    keberangkatanList = payload.keberangkatanList,
                    kasBonList = payload.kasBonList,
                    approvalLogs = payload.approvalLogs,
                    auditLogs = payload.auditLogs,
                    adminAccounts = payload.adminAccounts,
                    monthlyArchives = payload.monthlyArchives,
                    pengaturan = payload.pengaturan ?: base.pengaturan,
                    petunjuk = payload.petunjuk ?: base.petunjuk,
                    shootingOrders = payload.shootingOrders ?: base.shootingOrders,
                    divisiDailyIncome = payload.divisiDailyIncome ?: base.divisiDailyIncome,
                    pengeluaranOperasional = payload.pengeluaranOperasional ?: base.pengeluaranOperasional,
                    pemasukanUmum = payload.pemasukanUmum ?: base.pemasukanUmum,
                    masterCustomer = payload.masterCustomer ?: base.masterCustomer,
                    masterKasPerusahaan = if (payload.masterKasPerusahaan != null && session.role != PortalRole.ADMIN) {
                        payload.masterKasPerusahaan
                    } else base.masterKasPerusahaan
                )
            }
            val encrypted = crypto.encrypt(gson.toJson(updatedBundle))
            dao.saveSandboxStore(
                SandboxStoreEntity(
                    storeKey = STORE_KEY_OFFLINE_PENDING,
                    storeJson = encrypted,
                    updatedAt = WibUtils.nowWibIso()
                )
            )
        }
    }

    private suspend fun loadCachedLiveBundle(session: AuthSession): DatasetBundle? {
        val pendingRow = dao.getSandboxStore(STORE_KEY_OFFLINE_PENDING)
        val liveRow = dao.getSandboxStore(STORE_KEY_LIVE_CACHE)
        val chosen = pendingRow ?: liveRow ?: return null
        val plainJson = crypto.decryptOrNull(chosen.storeJson) ?: return null
        val bundle = runCatching { gson.fromJson(plainJson, DatasetBundle::class.java) }.getOrNull() ?: return null
        if (session.role != PortalRole.KARYAWAN) return bundle
        return bundle.copy(
            masterKaryawan = bundle.masterKaryawan.filter { it.id == session.userId },
            keberangkatanList = bundle.keberangkatanList.filter { it.idKaryawan == session.userId },
            kasBonList = bundle.kasBonList.filter { it.idKaryawan == session.userId },
            approvalLogs = emptyList(),
            auditLogs = emptyList(),
            adminAccounts = emptyList(),
            shootingOrders = emptyList(),
            divisiDailyIncome = emptyList(),
            pengeluaranOperasional = emptyList(),
            pemasukanUmum = emptyList(),
            masterCustomer = emptyList(),
            masterKasPerusahaan = emptyList()
        )
    }

    suspend fun readAll(session: AuthSession, isSandbox: Boolean): Pair<DatasetBundle, String> {
        if (isSandbox && AppConstants.isSandboxModeAllowed()) {
            return sandbox.readAllSandbox(session) to "SANDBOX"
        }

        val cur = _status.value
        if (cur.localNode.circuit != CircuitState.OPEN && !net.bearerToken.isNullOrBlank()) {
            val t0 = System.currentTimeMillis()
            val res = net.lanGet("/api/local/read-all")
            val lanLat = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            if (res.code == 401) {
                throw AuthExpiredException(res.error ?: "Token sesi kedaluwarsa (HTTP 401).")
            }
            if (res.ok) {
                val bundle = DatasetNormalizer.extractPayloadNormalized(res.body, session.role == PortalRole.TEKNISI_DEVELOPER)
                updateNode(OriginNode.LOCAL, online = true, configured = true, latencyMs = lanLat)
                cacheLiveBundle(bundle)
                recomputeBanner(false)
                return bundle to "LOCAL"
            }
            updateNode(OriginNode.LOCAL, online = false, configured = true, latencyMs = lanLat, errorDetail = res.error)
            recomputeBanner(false)
        }

        val gasToken = net.gasSessionToken
        val gasUrl = net.getGasEndpointUrl()
        if (!gasToken.isNullOrBlank() && gasUrl.isNotBlank()) {
            val gt0 = System.currentTimeMillis()
            val res = net.gasPost(
                mapOf(
                    "action" to "READ_ALL",
                    "sessionToken" to gasToken,
                    "portalRole" to session.role.name,
                    "actorId" to session.userId
                )
            )
            val gasLat = (System.currentTimeMillis() - gt0).coerceAtLeast(1L)
            val st = res.body.get("status")?.asString?.uppercase().orEmpty()
            if (res.code == 401 || st == "SESSION_EXPIRED") {
                throw AuthExpiredException(res.body.get("message")?.asString ?: "Sesi GAS kedaluwarsa (HTTP 401).")
            }
            if (res.ok && st == "OK") {
                val bundle = DatasetNormalizer.extractPayloadNormalized(res.body, session.role == PortalRole.TEKNISI_DEVELOPER)
                updateNode(OriginNode.GAS, online = true, configured = true, latencyMs = gasLat)
                cacheLiveBundle(bundle)
                recomputeBanner(false)
                return bundle to "GAS"
            }
            updateNode(OriginNode.GAS, online = false, configured = true, latencyMs = gasLat, errorDetail = res.error)
            throw IllegalStateException(res.body.get("message")?.asString ?: res.error ?: "Gagal membaca Google Spreadsheet.")
        }

        val cached = loadCachedLiveBundle(session)
        if (cached != null) {
            return cached to "CACHE_OFFLINE"
        }
        throw IllegalStateException("Sesi server belum aktif dan cache data lokal belum tersedia. Silakan login ulang saat terhubung ke Server PC 1 atau internet.")
    }

    suspend fun writeSync(
        triggerLabel: String,
        payload: SyncPayload,
        session: AuthSession,
        isSandbox: Boolean
    ): DbSyncResult = syncMutex.withLock {
        if (isSandbox && AppConstants.isSandboxModeAllowed()) {
            if (payload.forceClear) {
                return@withLock DbSyncResult(
                    status = "ERROR",
                    message = "Operasi Reset / Force Clear wajib dilakukan saat terhubung online ke server (tidak diizinkan di Mode Sandbox).",
                    executedOn = "LOCAL"
                )
            }
            val ts = sandbox.syncSandboxState(payload, session)
            return@withLock DbSyncResult("SYNCED", "Tersimpan sementara di Mode Sandbox Lokal.", ts, "SANDBOX")
        }

        val opId = payload.operationId ?: "OP-${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(5)}"
        val nodeId = net.getWorkstationNodeId()
        val actorKey = sessionActorKey(session)
        val stampedLocal = payload.copy(
            operationId = opId,
            originNode = OriginNode.LOCAL,
            syncClientId = payload.syncClientId ?: nodeId
        )

        val cur = _status.value
        if (cur.localNode.online && cur.localNode.circuit != CircuitState.OPEN && !net.bearerToken.isNullOrBlank()) {
            val t0 = System.currentTimeMillis()
            val res = net.lanPost("/api/mesh/sync", stampedLocal, fast = true)
            val lanLat = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            if (res.code != 0 && res.code != 404 && res.code < 500) {
                val st = res.body.get("status")?.asString?.uppercase().orEmpty()
                val msg = res.body.get("message")?.asString ?: res.error
                val serverTs = res.body.get("serverTimestamp")?.asString
                val cloudStatus = res.body.get("cloudStatus")?.asString ?: "CLOUD_PENDING"

                res.body.getAsJsonObject("outbox")?.let { ob ->
                    _status.value = _status.value.copy(
                        localOutboxPending = ob.get("totalPending")?.asInt ?: 0,
                        localOutboxPartial = ob.get("partial")?.asInt ?: 0,
                        localOutboxFailed = ob.get("failed")?.asInt ?: 0,
                        localOutboxBlocked = ob.get("blocked")?.asInt ?: 0,
                        localOutboxConflict = ob.get("conflict")?.asInt ?: 0
                    )
                }

                // Kode 401 tidak boleh jatuh ke GAS atau antrean outbox
                if (res.code == 401) {
                    return@withLock DbSyncResult(
                        status = "AUTH_EXPIRED",
                        message = msg ?: "Sesi login berakhir (HTTP 401). Masukkan password kembali untuk mengirim ulang.",
                        serverTimestamp = serverTs,
                        executedOn = "LOCAL"
                    )
                }
                // Kode 400 / 422 / 429 tidak boleh jatuh ke GAS atau antrean outbox
                if (isNonRetryableClientReject(res.code)) {
                    return@withLock DbSyncResult(
                        status = if (res.code == 429) "RATE_LIMITED" else "CLIENT_ERROR",
                        message = msg ?: "Permintaan ditolak server (HTTP ${res.code}).",
                        serverTimestamp = serverTs,
                        executedOn = "LOCAL"
                    )
                }
                if (res.code == 409 || st == "CONFLICT") {
                    return@withLock DbSyncResult("CONFLICT", msg ?: "Konflik data di Server Lokal.", serverTs, "LOCAL")
                }
                if (res.code == 403 || st == "FORBIDDEN") {
                    return@withLock DbSyncResult("FORBIDDEN", msg ?: "Operasi ditolak oleh aturan akses.", serverTs, "LOCAL")
                }
                if (res.ok) {
                    updateNode(OriginNode.LOCAL, online = true, configured = true, latencyMs = lanLat)
                    recomputeBanner(false)
                    val defaultMsg = when (cloudStatus) {
                        "CLOUD_SYNCED" -> "$triggerLabel: Tersimpan di Server Pusat & tersinkron ke Google Spreadsheet."
                        "PARTIAL" -> "$triggerLabel: SERVER_SAVED di SQLite, namun sinkronisasi Cloud PARTIAL."
                        else -> "$triggerLabel: SERVER_SAVED di Database Lokal ($cloudStatus)."
                    }
                    return@withLock DbSyncResult(
                        status = if (cloudStatus == "PARTIAL") "PARTIAL" else "SYNCED",
                        message = msg ?: defaultMsg,
                        serverTimestamp = serverTs,
                        executedOn = "LOCAL"
                    )
                }
                // Kode 4xx lain (mis. 405/406) -> laporkan langsung tanpa fallback/outbox
                return@withLock DbSyncResult(
                    status = "CLIENT_ERROR",
                    message = msg ?: "Permintaan gagal di server (HTTP ${res.code}).",
                    serverTimestamp = serverTs,
                    executedOn = "LOCAL"
                )
            } else {
                updateNode(OriginNode.LOCAL, online = false, configured = true, latencyMs = lanLat, errorDetail = res.error)
                recomputeBanner(false)
            }
        }

        // Tier 2: Direct GAS failover
        val gasToken = net.gasSessionToken
        val gasUrl = net.getGasEndpointUrl()
        val stampedGas = stampedLocal.copy(originNode = OriginNode.GAS)
        if (!gasToken.isNullOrBlank() && gasUrl.isNotBlank()) {
            val gasBody = buildGasWriteBody(stampedGas, session, gasToken, opId)
            val gt0 = System.currentTimeMillis()
            val res = net.gasPost(gasBody)
            val gasLat = (System.currentTimeMillis() - gt0).coerceAtLeast(1L)
            val st = res.body.get("status")?.asString?.uppercase().orEmpty()
            val opSt = res.body.get("opStatus")?.asString?.uppercase().orEmpty()
            val gasMsg = res.body.get("message")?.asString ?: res.error

            if (res.code == 401 || st == "SESSION_EXPIRED") {
                return@withLock DbSyncResult(
                    status = "AUTH_EXPIRED",
                    message = gasMsg ?: "Sesi Google Apps Script berakhir (HTTP 401).",
                    executedOn = "GAS"
                )
            }
            if (isNonRetryableClientReject(res.code) || st == "BAD_REQUEST" || st == "VALIDATION_ERROR" || st == "RATE_LIMITED") {
                return@withLock DbSyncResult(
                    status = if (res.code == 429 || st == "RATE_LIMITED") "RATE_LIMITED" else "CLIENT_ERROR",
                    message = gasMsg ?: "Data ditolak oleh Google Apps Script ($st).",
                    executedOn = "GAS"
                )
            }
            if (res.ok && (st == "OK" || st == "SYNCED" || st == "DUPLICATE")) {
                if (!payload.forceClear) {
                    dao.upsertOutboxItem(
                        RecoveryOutboxEntity(
                            id = "BRQ-$opId",
                            originNode = OriginNode.GAS.name,
                            operation = if (session.role == PortalRole.KARYAWAN) "KAS_BON_REQUEST" else "SYNC_FULL",
                            operationId = opId,
                            deltaRequestJson = "",
                            payloadJson = crypto.encrypt(gson.toJson(stampedGas)),
                            status = "CLIENT_PENDING",
                            createdAt = WibUtils.nowWibIso(),
                            retryCount = 0,
                            lastError = "",
                            actorKey = actorKey,
                            nextRetryAtMs = 0L
                        )
                    )
                    refreshPendingCountOnly(actorKey)
                }
                updateNode(OriginNode.GAS, online = true, configured = true, latencyMs = gasLat)
                recomputeBanner(false)
                return@withLock DbSyncResult("SYNCED", gasMsg ?: "Tersinkron ke Google Spreadsheet.", res.body.get("serverTimestamp")?.asString, "GAS")
            }
            if (st == "CONFLICT" || opSt == "CONFLICT") {
                return@withLock DbSyncResult("CONFLICT", gasMsg ?: "Konflik di Google Spreadsheet.", executedOn = "GAS")
            }
            if (st == "FORBIDDEN" || st == "UNAUTHORIZED") {
                return@withLock DbSyncResult("FORBIDDEN", gasMsg ?: "Otorisasi Google Spreadsheet ditolak.", executedOn = "GAS")
            }
            updateNode(OriginNode.GAS, online = false, configured = true, latencyMs = gasLat, errorDetail = gasMsg)
        }

        if (payload.forceClear) {
            return@withLock DbSyncResult(
                status = "ERROR",
                message = "Operasi destruktif (Reset / Force Clear) dibatalkan: server sedang offline dan tidak boleh masuk antrean outbox.",
                executedOn = "LOCAL"
            )
        }

        // Offline Queue in Room (terenkripsi AES-GCM & terikat ketat ke actorKey sesi)
        dao.upsertOutboxItem(
            RecoveryOutboxEntity(
                id = "BRQ-$opId",
                originNode = OriginNode.LOCAL.name,
                operation = if (session.role == PortalRole.KARYAWAN) "KAS_BON_REQUEST" else "SYNC_FULL",
                operationId = opId,
                deltaRequestJson = "",
                payloadJson = crypto.encrypt(gson.toJson(stampedLocal)),
                status = "CLIENT_PENDING",
                createdAt = WibUtils.nowWibIso(),
                retryCount = 0,
                lastError = "Menunggu koneksi ke Server Pusat / Google Spreadsheet.",
                actorKey = actorKey,
                nextRetryAtMs = 0L
            )
        )
        saveOfflinePendingSnapshot(stampedLocal, session)
        refreshPendingCountOnly(actorKey)
        recomputeBanner(false)
        DbSyncResult(
            status = "QUEUED",
            message = "CLIENT_PENDING: Perubahan ditahan di cache terenkripsi (offline_pending) & akan dikirim otomatis saat koneksi pulih.",
            executedOn = "LOCAL"
        )
    }

    private suspend fun refreshPendingCountOnly(actorKey: String? = null): Int {
        val outboxItems = if (actorKey != null) dao.getOutboxForActorExact(actorKey) else dao.getAllOutbox()
        val notaItems = if (actorKey != null) dao.getPendingNotasForActorExact(actorKey) else dao.getAllPendingNotas()
        val actionableOutbox = outboxItems.count { it.status == "CLIENT_PENDING" }
        val actionableNotas = notaItems.count { it.status == "CLIENT_PENDING" }
        val issueCount = outboxItems.count { it.status != "CLIENT_PENDING" } + notaItems.count { it.status != "CLIENT_PENDING" }
        _status.value = _status.value.copy(
            clientPendingCount = actionableOutbox + actionableNotas,
            clientQueueIssueCount = issueCount
        )
        return outboxItems.size + notaItems.size
    }

    private fun buildGasWriteBody(payload: SyncPayload, session: AuthSession, gasToken: String, opId: String): Map<String, Any?> {
        if (session.role == PortalRole.KARYAWAN) {
            val first = payload.kasBonList.firstOrNull { !it.isDeleted && it.idKaryawan == session.userId && it.statusPersetujuan == "Menunggu" }
                ?: throw IllegalStateException("Karyawan hanya diizinkan mengirim pengajuan Kas Bon pribadi.")
            return mapOf(
                "action" to "REQUEST_KAS_BON",
                "sessionToken" to gasToken,
                "operationId" to opId,
                "originNode" to "GAS",
                "syncClientId" to payload.syncClientId,
                "kasBonRecord" to mapOf(
                    "id" to first.id,
                    "tanggalPengajuan" to first.tanggalPengajuan,
                    "idKaryawan" to session.userId,
                    "namaKaryawan" to session.userName,
                    "idAkunKas" to session.akunKas,
                    "nominalDiajukan" to first.nominalDiajukan,
                    "keperluan" to first.keperluan
                )
            )
        }
        val baseMap = gson.fromJson(gson.toJson(payload), Map::class.java) as Map<String, Any?>
        return baseMap + mapOf("action" to "SYNC", "sessionToken" to gasToken, "operationId" to opId)
    }

    suspend fun decideKasBonAtomic(
        idKasBon: String,
        decision: String, // "Dicairkan" or "Ditolak"
        reason: String = "",
        confirmNegativeBalance: Boolean = false
    ): KasBonAtomicDecisionResult? {
        if (net.bearerToken.isNullOrBlank() || !_status.value.localNode.online) return null
        val res = net.lanPost(
            "/api/local/kas-bon/$idKasBon/decision",
            mapOf(
                "decision" to decision,
                "reason" to reason,
                "confirmNegativeBalance" to confirmNegativeBalance
            )
        )
        if (res.code == 401) {
            throw AuthExpiredException(res.error ?: "Token sesi kedaluwarsa saat memproses kas bon (HTTP 401).")
        }
        val statusStr = res.body.get("status")?.asString ?: if (res.ok) "OK" else "ERROR"
        return KasBonAtomicDecisionResult(
            ok = res.ok && (res.body.get("ok")?.asBoolean ?: false),
            status = statusStr,
            message = res.body.get("message")?.asString ?: res.error ?: "Gagal memproses kas bon.",
            requiresConfirmation = res.code == 409 && statusStr == "CONFIRM_NEGATIVE_BALANCE",
            currentBalance = res.body.get("currentBalance")?.asLong ?: 0L,
            projectedBalance = res.body.get("projectedBalance")?.asLong ?: 0L,
            plafon = res.body.get("plafon")?.asLong ?: -5_000_000L
        )
    }

    suspend fun uploadNotaMultiPath(
        bytes: ByteArray,
        fileName: String,
        mimeType: String,
        orderId: String,
        jenisNota: String, // "DP" or "PELUNASAN"
        session: AuthSession
    ): NotaUploadOutcome {
        val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val actorKey = sessionActorKey(session)
        // 1. Primary: LAN Server
        if (!net.bearerToken.isNullOrBlank()) {
            val res = net.lanPost(
                "/api/upload-nota",
                mapOf(
                    "fileName" to fileName,
                    "mimeType" to mimeType,
                    "base64Data" to base64,
                    "orderId" to orderId,
                    "jenisNota" to jenisNota
                )
            )
            if (res.code == 401) {
                throw AuthExpiredException(res.error ?: "Sesi berakhir saat mengunggah nota (HTTP 401).")
            }
            if (isNonRetryableClientReject(res.code)) {
                throw IllegalStateException(res.body.get("message")?.asString ?: res.error ?: "Unggah nota ditolak server (HTTP ${res.code}).")
            }
            if (res.ok && res.body.get("status")?.asString == "OK") {
                val localUrl = res.body.get("localUrl")?.asString.orEmpty()
                val driveUrl = res.body.get("driveUrl")?.asString.orEmpty()
                val preferred = res.body.get("preferredUrl")?.asString ?: localUrl.ifBlank { driveUrl }
                if (preferred.isNotBlank()) {
                    return NotaUploadOutcome(preferred, res.body.get("fileId")?.asString, "MULTI_PATH")
                }
            }
        }
        // 2. Fallback: Direct GAS Drive
        val gasToken = net.gasSessionToken
        val gasUrl = net.getGasEndpointUrl()
        val safeOrder = orderId.replace(Regex("[^a-zA-Z0-9_-]"), "").take(24).ifBlank { "BKG" }
        val ext = when (mimeType) {
            "image/png" -> ".png"
            "image/webp" -> ".webp"
            "application/pdf" -> ".pdf"
            else -> ".jpg"
        }
        val safeFile = "NOTA_${jenisNota}_${safeOrder}_${System.currentTimeMillis()}$ext"
        if (!gasToken.isNullOrBlank() && gasUrl.isNotBlank()) {
            val gasRes = net.gasPost(
                mapOf(
                    "action" to "UPLOAD_NOTA_DRIVE",
                    "sessionToken" to gasToken,
                    "fileName" to safeFile,
                    "mimeType" to mimeType,
                    "base64Data" to base64,
                    "orderId" to safeOrder,
                    "jenisNota" to jenisNota
                )
            )
            val st = gasRes.body.get("status")?.asString?.uppercase().orEmpty()
            if (gasRes.code == 401 || st == "SESSION_EXPIRED") {
                throw AuthExpiredException(gasRes.body.get("message")?.asString ?: "Sesi GAS berakhir saat unggah nota (HTTP 401).")
            }
            if (isNonRetryableClientReject(gasRes.code) || st == "BAD_REQUEST" || st == "VALIDATION_ERROR") {
                throw IllegalStateException(gasRes.body.get("message")?.asString ?: gasRes.error ?: "Unggah nota ditolak Google Apps Script.")
            }
            val url = gasRes.body.get("url")?.asString.orEmpty()
            if (gasRes.ok && st == "OK" && url.isNotBlank()) {
                return NotaUploadOutcome(url, gasRes.body.get("fileId")?.asString, "DIRECT_CLOUD")
            }
        }
        // 3. Offline Queue in Room (base64Data terenkripsi AES-GCM & terikat actorKey)
        val uploadId = "PNU-${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(5)}"
        dao.upsertPendingNota(
            PendingNotaEntity(
                uploadId = uploadId,
                orderId = safeOrder,
                jenisNota = jenisNota,
                fileName = safeFile,
                mimeType = mimeType,
                base64Data = crypto.encrypt(base64),
                createdAt = WibUtils.nowWibIso(),
                retryCount = 0,
                lastError = "Menunggu koneksi ke Server Pusat / Google Drive.",
                status = "CLIENT_PENDING",
                actorKey = actorKey,
                nextRetryAtMs = 0L
            )
        )
        refreshPendingCountOnly(actorKey)
        recomputeBanner(false)
        return NotaUploadOutcome("pending-nota://$uploadId", null, "CLIENT_PENDING_QUEUE")
    }

    suspend fun fetchNotaBytes(rawUrl: String): Pair<ByteArray, String> {
        val clean = rawUrl.trim()
        if (clean.startsWith("pending-nota://")) {
            val uploadId = clean.removePrefix("pending-nota://").trim()
            val found = dao.getAllPendingNotas().firstOrNull { it.uploadId == uploadId }
                ?: throw IllegalStateException("Berkas nota tertunda tidak ditemukan di antrean lokal.")
            val plainBase64 = crypto.decryptOrNull(found.base64Data)
            if (plainBase64 == null) {
                dao.markPendingNotaAttempt(
                    uploadId = found.uploadId,
                    lastError = "Lampiran nota tidak dapat didekripsi (kunci perangkat hilang/berubah).",
                    status = "UNREADABLE",
                    nextRetryAtMs = 0L
                )
                throw IllegalStateException("Gagal mendekripsi berkas nota lokal (ditandai UNREADABLE).")
            }
            return Base64.decode(plainBase64, Base64.DEFAULT) to found.mimeType
        }
        val fetched = net.lanGetBytes(clean)
            ?: throw IllegalStateException("Gagal membuka berkas nota dari server.")
        return fetched
    }

    suspend fun flushOutboxManual(retryFailed: Boolean = false, includeBlocked: Boolean = false, includeConflict: Boolean = false): String {
        val res = net.lanPost(
            "/api/mesh/outbox/flush",
            mapOf("retryFailed" to retryFailed, "includeBlocked" to includeBlocked, "includeConflict" to includeConflict)
        )
        if (res.code == 401) throw AuthExpiredException(res.error ?: "Token sesi kedaluwarsa (HTTP 401).")
        if (!res.ok) throw IllegalStateException(res.error ?: "Gagal memproses antrean outbox.")
        val processed = res.body.get("processed")?.asInt ?: 0
        val succeeded = res.body.get("succeeded")?.asInt ?: 0
        val remaining = res.body.get("remaining")?.asInt ?: 0
        return "Diproses: $processed · Berhasil: $succeeded · Tersisa: $remaining"
    }

    suspend fun triggerManualReconcile(session: AuthSession): ReconcileReport = syncMutex.withLock {
        _status.value = _status.value.copy(isReconciling = true)
        try {
            if (_status.value.localNode.online && !net.bearerToken.isNullOrBlank()) {
                val actorKey = sessionActorKey(session)
                val outbox = dao.getOutboxForActorExact(actorKey).filter { it.status == "CLIENT_PENDING" }
                val sentIds = mutableListOf<String>()
                val browserDeltas = outbox.mapNotNull { item ->
                    val plain = crypto.decryptOrNull(item.payloadJson)
                    if (plain == null) {
                        dao.markOutboxAttempt(item.id, "Payload tidak dapat didekripsi.", "UNREADABLE", 0L)
                        return@mapNotNull null
                    }
                    val obj = runCatching { JsonParser.parseString(plain).asJsonObject }.getOrNull()
                    if (obj != null) sentIds.add(item.id)
                    obj
                }
                val res = net.lanPost("/api/mesh/reconcile", mapOf("browserDeltas" to browserDeltas))
                if (res.code == 401) {
                    throw AuthExpiredException(res.error ?: "Token sesi kedaluwarsa saat rekonsiliasi (HTTP 401).")
                }
                if (res.ok && (res.body.get("ok")?.asBoolean == true)) {
                    if (sentIds.isNotEmpty()) dao.deleteOutboxByIds(sentIds)
                    val remaining = refreshPendingCountOnly(actorKey)
                    if (remaining == 0) dao.deleteSandboxStoresByKeys(listOf(STORE_KEY_OFFLINE_PENDING))
                    _status.value = _status.value.copy(lastReconcileAt = WibUtils.nowWibIso())
                    return@withLock ReconcileReport(
                        ok = true,
                        reconciledAt = WibUtils.nowWibIso(),
                        participatingNodes = listOf(OriginNode.LOCAL, OriginNode.GAS),
                        skippedNodes = emptyList(),
                        totalRecordsMerged = res.body.get("totalRecordsMerged")?.asInt ?: 0,
                        totalDeltasPushed = res.body.get("totalDeltasPushed")?.asInt ?: 0,
                        conflictsResolved = res.body.get("conflictsResolved")?.asInt ?: 0,
                        tables = emptyList(),
                        message = res.body.get("message")?.asString ?: "Rekonsiliasi 2-Database selesai."
                    )
                }
                throw IllegalStateException(res.error ?: "Gagal menjalankan rekonsiliasi 2-Database di server.")
            }
            throw IllegalStateException("Server Pusat LAN sedang offline. Rekonsiliasi 2-arah memerlukan Server Pusat aktif.")
        } finally {
            _status.value = _status.value.copy(isReconciling = false)
        }
    }

    suspend fun pingTwoDatabases(): List<DbHealthInfo> {
        val lanBase = net.getLanBaseUrl()
        val t0 = System.currentTimeMillis()
        val lanHealth = if (lanBase.isNotBlank()) net.lanGet("/api/health", fast = true) else null
        val lanLat = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
        val localInfo = DbHealthInfo(
            mode = DatabaseMode.LOCAL_SERVER,
            label = "Database Lokal (SQLite WAL)",
            connected = lanHealth?.ok == true,
            configured = lanBase.isNotBlank(),
            latencyMs = lanLat,
            detail = if (lanHealth?.ok == true) "Terhubung ke $lanBase" else (lanHealth?.error ?: "Alamat LAN PC 1 belum diatur.")
        )

        val gt0 = System.currentTimeMillis()
        val gasRes = if (lanHealth?.ok == true) {
            net.lanPost("/api/gas/ping", emptyMap<String, Any>(), fast = true)
        } else {
            net.gasGetHeartbeat()
        }
        val gasLat = (System.currentTimeMillis() - gt0).coerceAtLeast(1L)
        val gasOk = gasRes.ok && gasRes.body.get("status")?.asString.equals("OK", true)
        val gasInfo = DbHealthInfo(
            mode = DatabaseMode.GAS_SHEETS,
            label = "Google Spreadsheet (GAS V10)",
            connected = gasOk,
            configured = net.getGasEndpointUrl().isNotBlank() || lanHealth?.ok == true,
            latencyMs = gasLat,
            detail = gasRes.body.get("message")?.asString ?: gasRes.error ?: if (gasOk) "GAS V10 merespons normal." else "GAS belum terjangkau."
        )
        return listOf(localInfo, gasInfo)
    }

    suspend fun initGasHeaders(): Pair<Boolean, String> {
        val res = net.lanPost("/api/gas/init-headers", emptyMap<String, Any>())
        if (res.code == 401) throw AuthExpiredException(res.error ?: "Token sesi kedaluwarsa (HTTP 401).")
        val ok = res.ok && res.body.get("status")?.asString.equals("OK", true)
        return ok to (res.body.get("message")?.asString ?: res.error ?: "Inisialisasi header selesai.")
    }

    suspend fun runHybridSync(targets: List<DatabaseMode>, payload: SyncPayload): Map<String, Pair<Boolean, String>> {
        val res = net.lanPost(
            "/api/sync/hybrid",
            mapOf("targets" to targets.map { it.name }, "payload" to payload)
        )
        if (res.code == 401) throw AuthExpiredException(res.error ?: "Token sesi kedaluwarsa (HTTP 401).")
        if (!res.ok) throw IllegalStateException(res.error ?: "Gagal menjalankan Sinkronisasi 2-Database.")
        val reportObj = res.body.getAsJsonObject("report") ?: return emptyMap()
        return reportObj.entrySet().associate { (k, el) ->
            val obj = el.asJsonObject
            k to ((obj.get("ok")?.asBoolean ?: false) to (obj.get("message")?.asString.orEmpty()))
        }
    }

    suspend fun downloadLocalBackupJson(): String {
        val res = net.lanGet("/api/local/backup")
        if (res.code == 401) throw AuthExpiredException(res.error ?: "Token sesi kedaluwarsa (HTTP 401).")
        if (!res.ok) throw IllegalStateException(res.error ?: "Gagal mengunduh backup database lokal.")
        return res.rawBody
    }

    suspend fun restoreLocalBackupJson(rawJson: String): String {
        val res = net.lanPost("/api/local/restore", rawJson)
        if (res.code == 401) throw AuthExpiredException(res.error ?: "Token sesi kedaluwarsa (HTTP 401).")
        if (!res.ok) throw IllegalStateException(res.error ?: "Gagal memulihkan cadangan ke Server Lokal.")
        return res.body.get("message")?.asString ?: "Backup berhasil dipulihkan."
    }
}
