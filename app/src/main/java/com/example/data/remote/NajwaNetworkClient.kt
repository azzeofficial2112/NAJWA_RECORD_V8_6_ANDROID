package com.example.data.remote

import com.example.data.local.NajwaPreferences
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.util.concurrent.TimeUnit

data class HttpJsonResult(
    val ok: Boolean,
    val code: Int,
    val body: JsonObject,
    val rawBody: String = "",
    val error: String? = null
)

data class AuthExpiredEvent(
    val channel: String, // LOCAL_SERVER or GAS_SHEETS
    val message: String,
    val timestampMs: Long = System.currentTimeMillis()
)

class AuthExpiredException(message: String) : IllegalStateException(message)

class NajwaNetworkClient(
    private val prefs: NajwaPreferences,
    val gson: Gson = Gson()
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val textMedia = "text/plain; charset=utf-8".toMediaType()

    private val fastClient = OkHttpClient.Builder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(4500, TimeUnit.MILLISECONDS)
        .writeTimeout(4500, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    private val standardClient = OkHttpClient.Builder()
        .connectTimeout(5000, TimeUnit.MILLISECONDS)
        .readTimeout(15000, TimeUnit.MILLISECONDS)
        .writeTimeout(15000, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    private val gasHeartbeatClient = OkHttpClient.Builder()
        .connectTimeout(6000, TimeUnit.MILLISECONDS)
        .readTimeout(12000, TimeUnit.MILLISECONDS)
        .writeTimeout(10000, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    private val gasClient = OkHttpClient.Builder()
        .connectTimeout(10000, TimeUnit.MILLISECONDS)
        .readTimeout(30000, TimeUnit.MILLISECONDS)
        .writeTimeout(20000, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    @Volatile
    var bearerToken: String? = null

    @Volatile
    var gasSessionToken: String? = null

    @Volatile
    var isAuthPausedFor401: Boolean = false

    private val _authExpiredEvents = MutableSharedFlow<AuthExpiredEvent>(extraBufferCapacity = 4)
    val authExpiredEvents: SharedFlow<AuthExpiredEvent> = _authExpiredEvents.asSharedFlow()

    private fun isPublicLanPath(path: String): Boolean {
        val clean = path.substringBefore('?').trimEnd('/')
        return clean == "/api/health" ||
            clean == "/api/auth/login" ||
            clean == "/api/auth/bootstrap-status" ||
            clean == "/api/auth/claim-initial" ||
            clean == "/api/auth/reset-owner" ||
            clean == "/api/auth/logout"
    }

    private fun notifyAuthExpired(channel: String, message: String) {
        if (!isAuthPausedFor401) {
            isAuthPausedFor401 = true
            _authExpiredEvents.tryEmit(AuthExpiredEvent(channel = channel, message = message))
        }
    }

    suspend fun getLanBaseUrl(): String {
        val snap = prefs.getSnapshot()
        return NajwaPreferences.normalizeServerBaseUrl(snap.lanServerUrl)
    }

    suspend fun getGasEndpointUrl(): String {
        val snap = prefs.getSnapshot()
        return NajwaPreferences.getSafeGasEndpointUrl(snap.gasWebAppUrl) ?: ""
    }

    suspend fun getWorkstationNodeId(): String = prefs.ensureWorkstationNodeId()

    suspend fun lanGet(path: String, fast: Boolean = false): HttpJsonResult = withContext(Dispatchers.IO) {
        val base = getLanBaseUrl()
        if (base.isBlank()) {
            return@withContext HttpJsonResult(false, 0, JsonObject(), error = "Alamat Server Pusat PC 1 belum diatur.")
        }
        val url = "$base${if (path.startsWith("/")) path else "/$path"}"
        val nodeId = getWorkstationNodeId()
        val builder = Request.Builder()
            .url(url)
            .get()
            .header("X-Najwa-Node-Id", nodeId)
            .header("Cache-Control", "no-store")
        val hadToken = !bearerToken.isNullOrBlank()
        bearerToken?.takeIf { it.isNotBlank() }?.let { builder.header("Authorization", "Bearer $it") }

        val res = executeJson(if (fast) fastClient else standardClient, builder.build())
        if (res.code == 401 && !isPublicLanPath(path) && hadToken) {
            notifyAuthExpired(
                "LOCAL_SERVER",
                res.error ?: "Token sesi Server PC 1 kedaluwarsa (HTTP 401). Silakan masukkan password Anda kembali."
            )
        }
        res
    }

    suspend fun lanPost(path: String, payloadObj: Any, fast: Boolean = false): HttpJsonResult = withContext(Dispatchers.IO) {
        val base = getLanBaseUrl()
        if (base.isBlank()) {
            return@withContext HttpJsonResult(false, 0, JsonObject(), error = "Alamat Server Pusat PC 1 belum diatur.")
        }
        val url = "$base${if (path.startsWith("/")) path else "/$path"}"
        val nodeId = getWorkstationNodeId()
        val jsonStr = if (payloadObj is String) payloadObj else gson.toJson(payloadObj)
        val builder = Request.Builder()
            .url(url)
            .post(jsonStr.toRequestBody(jsonMedia))
            .header("Content-Type", "application/json")
            .header("X-Najwa-Node-Id", nodeId)
        val hadToken = !bearerToken.isNullOrBlank()
        bearerToken?.takeIf { it.isNotBlank() }?.let { builder.header("Authorization", "Bearer $it") }

        val res = executeJson(if (fast) fastClient else standardClient, builder.build())
        if (res.code == 401 && !isPublicLanPath(path) && hadToken) {
            notifyAuthExpired(
                "LOCAL_SERVER",
                res.error ?: "Token sesi Server PC 1 kedaluwarsa (HTTP 401). Silakan masukkan password Anda kembali."
            )
        }
        res
    }

    private fun isSameLanOrigin(targetUrl: String, lanBaseUrl: String): Boolean {
        if (lanBaseUrl.isBlank()) return false
        return runCatching {
            val target = URI(targetUrl)
            val base = URI(lanBaseUrl)
            val targetScheme = target.scheme?.lowercase() ?: return false
            val baseScheme = base.scheme?.lowercase() ?: return false
            val targetPort = if (target.port != -1) target.port else if (targetScheme == "https") 443 else 80
            val basePort = if (base.port != -1) base.port else if (baseScheme == "https") 443 else 80
            targetScheme == baseScheme &&
                target.host != null &&
                target.host.equals(base.host, ignoreCase = true) &&
                targetPort == basePort
        }.getOrDefault(false)
    }

    suspend fun lanGetBytes(pathOrUrl: String): Pair<ByteArray, String>? = withContext(Dispatchers.IO) {
        val base = getLanBaseUrl()
        val isAbsolute = pathOrUrl.startsWith("http://", ignoreCase = true) ||
            pathOrUrl.startsWith("https://", ignoreCase = true)
        val url = if (isAbsolute) {
            pathOrUrl
        } else {
            if (base.isBlank()) return@withContext null
            "$base${if (pathOrUrl.startsWith("/")) pathOrUrl else "/$pathOrUrl"}"
        }
        val sendBearer = !isAbsolute || isSameLanOrigin(url, base)
        val builder = Request.Builder().url(url).get()
        if (sendBearer) {
            bearerToken?.takeIf { it.isNotBlank() }?.let { builder.header("Authorization", "Bearer $it") }
        }
        runCatching {
            standardClient.newCall(builder.build()).execute().use { resp ->
                if (resp.code == 401 && sendBearer && !bearerToken.isNullOrBlank()) {
                    notifyAuthExpired(
                        "LOCAL_SERVER",
                        "Token sesi kedaluwarsa saat mengunduh lampiran (HTTP 401)."
                    )
                    throw AuthExpiredException("Sesi login kedaluwarsa (HTTP 401). Silakan masukkan password kembali.")
                }
                if (!resp.isSuccessful) return@use null
                val bytes = resp.body?.bytes() ?: return@use null
                val mime = resp.header("Content-Type") ?: "application/octet-stream"
                bytes to mime
            }
        }.getOrElse { err ->
            if (err is AuthExpiredException) throw err
            null
        }
    }

    suspend fun gasGetHeartbeat(endpointOverride: String? = null): HttpJsonResult = withContext(Dispatchers.IO) {
        val endpoint = NajwaPreferences.getSafeGasEndpointUrl(endpointOverride ?: getGasEndpointUrl())
            ?: return@withContext HttpJsonResult(false, 0, JsonObject(), error = "URL GAS belum diatur.")
        val sep = if ("?" in endpoint) "&" else "?"
        val url = "${endpoint}${sep}action=PUBLIC_HEARTBEAT&t=${System.currentTimeMillis()}"
        val req = Request.Builder().url(url).get().header("Cache-Control", "no-store").build()
        executeJson(gasHeartbeatClient, req)
    }

    suspend fun gasPost(payloadObj: Any, endpointOverride: String? = null, fast: Boolean = false): HttpJsonResult = withContext(Dispatchers.IO) {
        val endpoint = NajwaPreferences.getSafeGasEndpointUrl(endpointOverride ?: getGasEndpointUrl())
            ?: return@withContext HttpJsonResult(false, 0, JsonObject(), error = "URL GAS belum diatur.")
        val jsonStr = if (payloadObj is String) payloadObj else gson.toJson(payloadObj)
        val actionName = (payloadObj as? Map<*, *>)?.get("action")?.toString().orEmpty().uppercase()
        val isAuthenticatedAction = actionName.isNotEmpty() &&
            actionName != "VERIFY_LOGIN" &&
            actionName != "RESET_OWNER_ACCOUNT" &&
            actionName != "PUBLIC_HEARTBEAT"

        val req = Request.Builder()
            .url(endpoint)
            .post(jsonStr.toRequestBody(textMedia))
            .header("Content-Type", "text/plain;charset=utf-8")
            .build()
        val res = executeJson(if (fast) gasHeartbeatClient else gasClient, req)
        val st = res.body.get("status")?.asString?.uppercase().orEmpty()
        val msg = res.body.get("message")?.asString ?: res.error.orEmpty()
        if (isAuthenticatedAction &&
            !gasSessionToken.isNullOrBlank() &&
            (res.code == 401 || st == "SESSION_EXPIRED" || (st == "UNAUTHORIZED" && ("sesi" in msg.lowercase() || "token" in msg.lowercase() || "expired" in msg.lowercase())))
        ) {
            notifyAuthExpired(
                "GAS_SHEETS",
                msg.ifBlank { "Sesi Google Apps Script telah kedaluwarsa. Silakan masukkan password Anda kembali." }
            )
        }
        res
    }

    private fun executeJson(client: OkHttpClient, request: Request): HttpJsonResult {
        return try {
            client.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val parsed = runCatching {
                    val el = JsonParser.parseString(raw)
                    if (el.isJsonObject) el.asJsonObject else null
                }.getOrNull()
                if (resp.isSuccessful && parsed == null) {
                    return HttpJsonResult(
                        ok = false,
                        code = resp.code,
                        body = JsonObject(),
                        rawBody = raw,
                        error = "Respons server bukan JSON valid (HTTP ${resp.code})."
                    )
                }
                val safeBody = parsed ?: JsonObject()
                HttpJsonResult(
                    ok = resp.isSuccessful,
                    code = resp.code,
                    body = safeBody,
                    rawBody = raw,
                    error = if (resp.isSuccessful) null else safeBody.get("message")?.asString ?: "HTTP ${resp.code}"
                )
            }
        } catch (e: Exception) {
            HttpJsonResult(false, 0, JsonObject(), error = e.message ?: "Koneksi jaringan gagal")
        }
    }
}
