package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.data.model.ClientDeploymentRole
import com.example.data.model.DatabaseMode
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.URI
import java.util.UUID

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "najwa_settings_v8")

data class NajwaSettingsSnapshot(
    val lanServerUrl: String = BuildConfig.DEFAULT_LAN_SERVER_URL,
    val clientDeploymentRole: ClientDeploymentRole = ClientDeploymentRole.AUTO,
    val gasWebAppUrl: String = BuildConfig.DEFAULT_GAS_WEBAPP_URL,
    val activeDbMode: DatabaseMode = DatabaseMode.LOCAL_SERVER,
    val hybridAutoSync: Boolean = false,
    val isDarkTheme: Boolean = true,
    val workstationNodeId: String = ""
)

data class PersistedAttemptBucket(
    val count: Int = 0,
    val firstFailedAtMs: Long = 0L,
    val lockedUntilMs: Long = 0L
)

class NajwaPreferences(private val context: Context) {

    private val gson = Gson()
    private val rateLimitMutex = Mutex()
    private val bucketMapType = object : TypeToken<MutableMap<String, PersistedAttemptBucket>>() {}.type

    private object Keys {
        val LAN_SERVER_URL = stringPreferencesKey("lan_server_url_v81")
        val CLIENT_ROLE = stringPreferencesKey("client_role_v81")
        val GAS_WEB_APP_URL = stringPreferencesKey("gas_webapp_url")
        val ACTIVE_DB_MODE = stringPreferencesKey("active_db_mode")
        val HYBRID_AUTO_SYNC = booleanPreferencesKey("hybrid_auto_sync")
        val IS_DARK_THEME = booleanPreferencesKey("is_dark_theme")
        val WORKSTATION_NODE_ID = stringPreferencesKey("workstation_node_id")
        val AUTH_RATE_LIMITS_JSON = stringPreferencesKey("auth_rate_limits_v1")
        val LAST_ACTIVE_USER_KEY = stringPreferencesKey("last_active_user_key_v1")
        val LAST_OBSERVED_WALL_MS = androidx.datastore.preferences.core.longPreferencesKey("last_observed_wall_ms_v1")
    }

    val settingsFlow: Flow<NajwaSettingsSnapshot> = context.dataStore.data.map { prefs ->
        val savedRole = when (prefs[Keys.CLIENT_ROLE]?.uppercase()) {
            "SERVER_PC1" -> ClientDeploymentRole.SERVER_PC1
            "CLIENT_LAN" -> ClientDeploymentRole.CLIENT_LAN
            else -> ClientDeploymentRole.AUTO
        }
        val savedDbMode = if (prefs[Keys.ACTIVE_DB_MODE] == "GAS_SHEETS") {
            DatabaseMode.GAS_SHEETS
        } else {
            DatabaseMode.LOCAL_SERVER
        }
        NajwaSettingsSnapshot(
            lanServerUrl = prefs[Keys.LAN_SERVER_URL] ?: BuildConfig.DEFAULT_LAN_SERVER_URL,
            clientDeploymentRole = savedRole,
            gasWebAppUrl = prefs[Keys.GAS_WEB_APP_URL] ?: BuildConfig.DEFAULT_GAS_WEBAPP_URL,
            activeDbMode = savedDbMode,
            hybridAutoSync = prefs[Keys.HYBRID_AUTO_SYNC] ?: false,
            isDarkTheme = prefs[Keys.IS_DARK_THEME] ?: true,
            workstationNodeId = prefs[Keys.WORKSTATION_NODE_ID].orEmpty()
        )
    }

    suspend fun getSnapshot(): NajwaSettingsSnapshot = settingsFlow.first()

    suspend fun ensureWorkstationNodeId(): String {
        val current = getSnapshot().workstationNodeId
        if (current.isNotBlank()) return current
        val generated = "android-${UUID.randomUUID().toString().take(6)}"
        context.dataStore.edit { it[Keys.WORKSTATION_NODE_ID] = generated }
        return generated
    }

    suspend fun saveLanConfig(role: ClientDeploymentRole, rawServerUrl: String): String {
        val normalized = normalizeServerBaseUrl(rawServerUrl)
        context.dataStore.edit { prefs ->
            prefs[Keys.CLIENT_ROLE] = role.name
            if (rawServerUrl.isBlank()) {
                prefs[Keys.LAN_SERVER_URL] = ""
            } else if (normalized.isNotBlank()) {
                prefs[Keys.LAN_SERVER_URL] = normalized
            }
        }
        return normalized
    }

    suspend fun saveGasWebAppUrl(rawUrl: String): String {
        val safe = getSafeGasEndpointUrl(rawUrl)
        context.dataStore.edit { prefs ->
            if (safe != null) {
                prefs[Keys.GAS_WEB_APP_URL] = safe
            } else if (rawUrl.isBlank()) {
                prefs[Keys.GAS_WEB_APP_URL] = ""
            }
        }
        return safe ?: ""
    }

    suspend fun saveActiveDbMode(mode: DatabaseMode) {
        context.dataStore.edit { it[Keys.ACTIVE_DB_MODE] = mode.name }
    }

    suspend fun saveHybridAutoSync(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HYBRID_AUTO_SYNC] = enabled }
    }

    suspend fun saveDarkTheme(isDark: Boolean) {
        context.dataStore.edit { it[Keys.IS_DARK_THEME] = isDark }
    }

    suspend fun getLastActiveUserKey(): String =
        context.dataStore.data.first()[Keys.LAST_ACTIVE_USER_KEY].orEmpty()

    suspend fun setLastActiveUserKey(userKey: String) {
        context.dataStore.edit { it[Keys.LAST_ACTIVE_USER_KEY] = userKey }
    }

    suspend fun recordAndCheckClockRollback(nowWallMs: Long, toleranceMs: Long = 300_000L): Boolean {
        var rolledBack = false
        context.dataStore.edit { prefs ->
            val prev = prefs[Keys.LAST_OBSERVED_WALL_MS] ?: 0L
            if (prev > 0L && nowWallMs + toleranceMs < prev) {
                rolledBack = true
            } else if (nowWallMs > prev) {
                prefs[Keys.LAST_OBSERVED_WALL_MS] = nowWallMs
            }
        }
        return rolledBack
    }

    private fun parseBuckets(raw: String?): MutableMap<String, PersistedAttemptBucket> {
        if (raw.isNullOrBlank()) return mutableMapOf()
        return runCatching {
            gson.fromJson<MutableMap<String, PersistedAttemptBucket>>(raw, bucketMapType)
        }.getOrNull() ?: mutableMapOf()
    }

    private fun pruneExpiredBuckets(
        map: MutableMap<String, PersistedAttemptBucket>,
        now: Long,
        windowMs: Long
    ) {
        val it = map.entries.iterator()
        while (it.hasNext()) {
            val b = it.next().value
            val expiredLock = b.lockedUntilMs in 1L..now
            val expiredWindow = b.lockedUntilMs <= 0L && (now - b.firstFailedAtMs > windowMs || now < b.firstFailedAtMs)
            if (expiredLock || expiredWindow) {
                it.remove()
            }
        }
    }

    suspend fun checkRateLimit(key: String, windowMs: Long): Pair<Boolean, Int> = rateLimitMutex.withLock {
        val now = System.currentTimeMillis()
        val prefs = context.dataStore.data.first()
        val map = parseBuckets(prefs[Keys.AUTH_RATE_LIMITS_JSON])
        val bucket = map[key] ?: return@withLock false to 0
        if (bucket.lockedUntilMs > now) {
            val retrySec = ((bucket.lockedUntilMs - now) / 1000L).toInt().coerceAtLeast(1)
            return@withLock true to retrySec
        }
        if (now - bucket.firstFailedAtMs > windowMs || bucket.lockedUntilMs in 1L..now) {
            context.dataStore.edit { editPrefs ->
                val fresh = parseBuckets(editPrefs[Keys.AUTH_RATE_LIMITS_JSON])
                fresh.remove(key)
                pruneExpiredBuckets(fresh, now, windowMs)
                editPrefs[Keys.AUTH_RATE_LIMITS_JSON] = gson.toJson(fresh)
            }
        }
        false to 0
    }

    suspend fun recordRateLimitFailure(
        key: String,
        maxFailures: Int,
        windowMs: Long,
        lockMs: Long
    ): Pair<Boolean, Int> = rateLimitMutex.withLock {
        val now = System.currentTimeMillis()
        var blocked = false
        var retrySec = 0
        context.dataStore.edit { prefs ->
            val map = parseBuckets(prefs[Keys.AUTH_RATE_LIMITS_JSON])
            pruneExpiredBuckets(map, now, windowMs)
            val prev = map[key]
            val next = if (prev == null || (now - prev.firstFailedAtMs > windowMs && prev.lockedUntilMs <= now)) {
                PersistedAttemptBucket(count = 1, firstFailedAtMs = now, lockedUntilMs = 0L)
            } else {
                val nextCount = prev.count + 1
                val lockedUntil = if (nextCount >= maxFailures) now + lockMs else prev.lockedUntilMs
                prev.copy(count = nextCount, lockedUntilMs = lockedUntil)
            }
            map[key] = next
            if (next.lockedUntilMs > now) {
                blocked = true
                retrySec = ((next.lockedUntilMs - now) / 1000L).toInt().coerceAtLeast(1)
            }
            prefs[Keys.AUTH_RATE_LIMITS_JSON] = gson.toJson(map)
        }
        blocked to retrySec
    }

    suspend fun clearRateLimit(key: String) = rateLimitMutex.withLock {
        context.dataStore.edit { prefs ->
            val map = parseBuckets(prefs[Keys.AUTH_RATE_LIMITS_JSON])
            if (map.remove(key) != null) {
                prefs[Keys.AUTH_RATE_LIMITS_JSON] = gson.toJson(map)
            }
        }
    }

    companion object {
        fun normalizeServerBaseUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            return try {
                val uri = URI(trimmed)
                val scheme = uri.scheme?.lowercase()
                if (scheme != "http" && scheme != "https") return ""
                val host = uri.host ?: return ""
                val port = if (uri.port != -1) ":${uri.port}" else ""
                "$scheme://$host$port"
            } catch (_: Exception) {
                ""
            }
        }

        fun isLoopbackHostname(hostname: String): Boolean {
            val h = hostname.trim().lowercase()
            return h == "127.0.0.1" || h == "localhost" || h == "::1"
        }

        fun getSafeGasEndpointUrl(rawUrl: String): String? {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return null
            return try {
                val uri = URI(trimmed)
                if (uri.scheme.equals("https", ignoreCase = true) &&
                    uri.host.equals("script.google.com", ignoreCase = true) &&
                    trimmed.startsWith("https://script.google.com/")
                ) {
                    trimmed
                } else null
            } catch (_: Exception) {
                null
            }
        }
    }
}
