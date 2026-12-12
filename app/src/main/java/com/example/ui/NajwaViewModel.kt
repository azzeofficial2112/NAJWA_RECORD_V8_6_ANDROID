package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.NajwaRecordApp
import com.example.data.AppConstants
import com.example.data.model.ApprovalLog
import com.example.data.model.ArsipKasBonRow
import com.example.data.model.ArsipKeberangkatanRow
import com.example.data.model.AuditLog
import com.example.data.model.AuthSession
import com.example.data.model.ClientDeploymentRole
import com.example.data.model.DatabaseMode
import com.example.data.model.DeleteConfirmTarget
import com.example.data.model.DeleteEntity
import com.example.data.model.DivisiDailyIncomeRecord
import com.example.data.model.Division
import com.example.data.model.Employee
import com.example.data.model.KasBonRecord
import com.example.data.model.KeberangkatanRecord
import com.example.data.model.MasterCustomerRecord
import com.example.data.model.MasterKasPerusahaanRecord
import com.example.data.model.MonthlyArchiveSnapshot
import com.example.data.model.PemasukanUmumRecord
import com.example.data.model.PengaturanItem
import com.example.data.model.PengeluaranOperasionalRecord
import com.example.data.model.PortalRole
import com.example.data.model.ShootingOrderRecord
import com.example.data.model.SyncPayload
import com.example.data.model.ToastMessage
import com.example.data.model.ToastType
import com.example.data.remote.AuthExpiredException
import com.example.util.LedgerCalculator
import com.example.util.ReportExporter
import com.example.util.ReportFilteredResult
import com.example.util.WibUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.google.gson.JsonParser
import java.io.File
import java.util.UUID

class NajwaViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as NajwaRecordApp).container
    private val prefs = container.preferences
    private val authRepo = container.authRepository
    private val syncRepo = container.syncRepository
    private val net = container.networkClient

    private val _uiState = MutableStateFlow(NajwaUiState())
    val uiState: StateFlow<NajwaUiState> = _uiState.asStateFlow()

    private val _isAppInForeground = MutableStateFlow(true)
    private var heartbeatJob: Job? = null
    private var toastJob: Job? = null
    private var pendingRetryAfterReauth: (suspend () -> Unit)? = null
    private var pendingRollbackState: NajwaUiState? = null

    init {
        viewModelScope.launch {
            prefs.settingsFlow.collect { snap ->
                _uiState.update { it.copy(settings = snap, isDarkTheme = snap.isDarkTheme) }
            }
        }
        viewModelScope.launch {
            syncRepo.status.collect { mesh ->
                _uiState.update { it.copy(triMeshStatus = mesh) }
            }
        }
        viewModelScope.launch {
            syncRepo.observeOutbox().collect { items ->
                _uiState.update { it.copy(outboxItems = items) }
            }
        }
        viewModelScope.launch {
            syncRepo.observePendingNotas().collect { items ->
                _uiState.update { it.copy(pendingNotaItems = items) }
            }
        }
        viewModelScope.launch {
            net.authExpiredEvents.collect { ev ->
                if (_uiState.value.session != null) {
                    _uiState.update { cur ->
                        if (cur.reauthPrompt == null) {
                            cur.copy(reauthPrompt = ReauthPromptState(channel = ev.channel, reason = ev.message))
                        } else cur
                    }
                }
            }
        }
        refreshBootstrapAndPing()
    }

    fun setAppInForeground(foreground: Boolean) {
        val wasForeground = _isAppInForeground.value
        _isAppInForeground.value = foreground
        if (foreground && !wasForeground && _uiState.value.session != null) {
            startHeartbeatLoop()
        }
    }

    fun showToast(title: String, desc: String, type: ToastType = ToastType.SUCCESS) {
        toastJob?.cancel()
        _uiState.update { it.copy(toast = ToastMessage(title, desc, type)) }
        toastJob = viewModelScope.launch {
            delay(4200L)
            _uiState.update { it.copy(toast = null) }
        }
    }

    fun dismissToast() {
        toastJob?.cancel()
        _uiState.update { it.copy(toast = null) }
    }

    fun toggleDarkTheme() {
        val next = !_uiState.value.isDarkTheme
        _uiState.update { it.copy(isDarkTheme = next) }
        viewModelScope.launch { prefs.saveDarkTheme(next) }
    }

    fun setActivePeriod(periodCode: String) {
        _uiState.update { it.copy(activePeriod = periodCode) }
    }

    fun refreshBootstrapAndPing() {
        viewModelScope.launch {
            val bs = authRepo.fetchBootstrapStatus()
            val health = syncRepo.pingTwoDatabases()
            _uiState.update { it.copy(bootstrapCheck = bs, dbHealthList = health) }
            syncRepo.refreshHeartbeat(_uiState.value.session, _uiState.value.isSandbox)
        }
    }

    fun login(
        role: PortalRole,
        username: String,
        password: String,
        dbMode: DatabaseMode,
        apiKey: String,
        sandboxMode: Boolean
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoginBusy = true, loginError = null) }
            val effectiveSandbox = sandboxMode && AppConstants.isSandboxModeAllowed()
            val outcome = authRepo.login(role, username, password, dbMode, apiKey, effectiveSandbox)
            if (outcome.status == "OK" && outcome.session != null) {
                val sandbox = authRepo.isSandboxSessionActive
                _uiState.update {
                    it.copy(
                        session = outcome.session,
                        isSandbox = sandbox,
                        isLoginBusy = false,
                        loginError = null
                    )
                }
                showToast("Login Berhasil", outcome.message, ToastType.SUCCESS)
                startHeartbeatLoop()
                loadAllData(silent = false)
            } else {
                _uiState.update {
                    it.copy(
                        isLoginBusy = false,
                        loginError = outcome.message
                    )
                }
            }
        }
    }

    fun claimInitialCredentials(
        ownerUser: String,
        ownerPass: String,
        techUser: String,
        techPass: String,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoginBusy = true, loginError = null) }
            val res = authRepo.claimInitialCredentials(ownerUser, ownerPass, techUser, techPass)
            _uiState.update { it.copy(isLoginBusy = false) }
            res.onSuccess { msg ->
                refreshBootstrapAndPing()
                showToast("Aktivasi Awal Berhasil", msg, ToastType.SUCCESS)
                onSuccess()
            }.onFailure { err ->
                val msg = err.message ?: "Gagal melakukan aktivasi awal."
                _uiState.update { it.copy(loginError = msg) }
                showToast("Aktivasi Gagal", msg, ToastType.ERROR)
            }
        }
    }

    fun resetOrCreateOwner(
        verificationCode: String,
        username: String,
        password: String,
        namaOperator: String,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoginBusy = true, loginError = null) }
            val (ok, msg) = authRepo.resetOrCreateOwnerAccount(verificationCode, username, password, namaOperator)
            _uiState.update { it.copy(isLoginBusy = false) }
            if (ok) {
                refreshBootstrapAndPing()
                showToast("Akun Owner Diperbarui", msg, ToastType.SUCCESS)
                onSuccess()
            } else {
                _uiState.update { it.copy(loginError = msg) }
                showToast("Reset Gagal", msg, ToastType.ERROR)
            }
        }
    }

    fun requestLogout() {
        val st = _uiState.value
        val session = st.session ?: return
        if (st.isSandbox) {
            performActualLogout()
            return
        }
        viewModelScope.launch {
            val count = syncRepo.getSessionPendingCount(session)
            if (count <= 0) {
                performActualLogout()
            } else {
                _uiState.update {
                    it.copy(
                        logoutPendingPrompt = LogoutPendingPrompt(
                            pendingCount = count,
                            canFlushOnline = it.triMeshStatus.localNode.online && !net.isAuthPausedFor401
                        )
                    )
                }
            }
        }
    }

    fun dismissLogoutPendingPrompt() {
        _uiState.update { it.copy(logoutPendingPrompt = null) }
    }

    fun flushBeforeLogout() {
        val st = _uiState.value
        val session = st.session ?: return
        val prompt = st.logoutPendingPrompt ?: return
        _uiState.update {
            it.copy(logoutPendingPrompt = prompt.copy(isFlushing = true, errorMessage = null))
        }
        viewModelScope.launch {
            val remaining = runCatching { syncRepo.flushSessionQueueForLogout(session) }
                .getOrElse { err ->
                    _uiState.update {
                        it.copy(
                            logoutPendingPrompt = prompt.copy(
                                isFlushing = false,
                                errorMessage = err.message ?: "Gagal mengirim antrean."
                            )
                        )
                    }
                    return@launch
                }
            if (remaining <= 0) {
                _uiState.update { it.copy(logoutPendingPrompt = null) }
                performActualLogout()
            } else {
                _uiState.update {
                    it.copy(
                        logoutPendingPrompt = LogoutPendingPrompt(
                            pendingCount = remaining,
                            canFlushOnline = it.triMeshStatus.localNode.online && !net.isAuthPausedFor401,
                            isFlushing = false,
                            errorMessage = "Masih tersisa $remaining item belum terkirim (status gagal/konflik/offline). Buka Antrean Perubahan atau pilih Keluar & hapus."
                        )
                    )
                }
            }
        }
    }

    fun forceLogoutAndDiscard(confirmText: String) {
        if (confirmText.trim() != "HAPUS") {
            _uiState.update { cur ->
                cur.copy(
                    logoutPendingPrompt = cur.logoutPendingPrompt?.copy(
                        errorMessage = "Ketik persis kata HAPUS untuk mengonfirmasi penghapusan antrean."
                    )
                )
            }
            return
        }
        _uiState.update { it.copy(logoutPendingPrompt = null) }
        performActualLogout()
    }

    fun logout() = requestLogout()

    private fun performActualLogout() {
        val currentSession = _uiState.value.session
        heartbeatJob?.cancel()
        heartbeatJob = null
        pendingRetryAfterReauth = null
        pendingRollbackState = null
        viewModelScope.launch {
            authRepo.logout(currentSession)
            withContext(Dispatchers.IO) {
                ReportExporter.cleanupBackupExports(getApplication(), ReportExporter.BACKUP_EXPORT_MAX_AGE_MS)
            }
            _uiState.update {
                NajwaUiState(
                    isDarkTheme = it.isDarkTheme,
                    settings = it.settings,
                    triMeshStatus = it.triMeshStatus
                )
            }
            refreshBootstrapAndPing()
        }
    }

    fun submitReauth(password: String) {
        val st = _uiState.value
        val session = st.session ?: return
        val prompt = st.reauthPrompt ?: return
        _uiState.update {
            it.copy(reauthPrompt = prompt.copy(isSubmitting = true, errorMessage = null))
        }
        viewModelScope.launch {
            val outcome = authRepo.reauthenticateSession(session, password, st.settings.activeDbMode)
            if (outcome.status == "OK") {
                val retryAction = pendingRetryAfterReauth
                pendingRetryAfterReauth = null
                pendingRollbackState = null
                _uiState.update {
                    it.copy(
                        session = outcome.session ?: it.session,
                        reauthPrompt = null
                    )
                }
                showToast("Sesi Diperbarui", "Autentikasi ulang berhasil.", ToastType.SUCCESS)
                if (retryAction != null) {
                    retryAction()
                } else {
                    syncRepo.refreshHeartbeat(_uiState.value.session, _uiState.value.isSandbox)
                }
            } else {
                _uiState.update {
                    it.copy(
                        reauthPrompt = prompt.copy(
                            isSubmitting = false,
                            errorMessage = outcome.message
                        )
                    )
                }
            }
        }
    }

    fun dismissReauthPrompt() {
        val rollback = pendingRollbackState
        pendingRollbackState = null
        pendingRetryAfterReauth = null
        if (rollback != null) {
            _uiState.update {
                rollback.copy(
                    isSyncing = false,
                    isLoading = false,
                    reauthPrompt = null
                )
            }
            showToast("Dibatalkan", "Perubahan lokal dikembalikan karena re-autentikasi dibatalkan.", ToastType.WARNING)
        } else {
            _uiState.update { it.copy(reauthPrompt = null) }
        }
    }

    private fun handleAuthExpiredException(err: Throwable, retryAction: suspend () -> Unit): Boolean {
        if (err !is AuthExpiredException) return false
        pendingRetryAfterReauth = retryAction
        _uiState.update { cur ->
            cur.copy(
                isLoading = false,
                isSyncing = false,
                reauthPrompt = cur.reauthPrompt ?: ReauthPromptState(
                    channel = "LOCAL_SERVER",
                    reason = err.message ?: "Sesi berakhir (HTTP 401). Masukkan password untuk melanjutkan."
                )
            )
        }
        return true
    }

    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = viewModelScope.launch {
            var offlineBackoffMs = 15_000L
            while (isActive) {
                _isAppInForeground.first { it }
                if (net.isAuthPausedFor401) {
                    delay(2_000L)
                    continue
                }
                val st = _uiState.value
                if (st.session != null) {
                    val mesh = syncRepo.refreshHeartbeat(st.session, st.isSandbox)
                    val anyOnline = st.isSandbox || mesh.localNode.online || mesh.gasNode.online
                    offlineBackoffMs = if (anyOnline) 15_000L else (offlineBackoffMs * 2L).coerceAtMost(120_000L)
                } else {
                    offlineBackoffMs = 15_000L
                }
                delay(offlineBackoffMs)
            }
        }
    }

    fun loadAllData(silent: Boolean = false) {
        val session = _uiState.value.session ?: return
        val sandboxFlag = _uiState.value.isSandbox
        viewModelScope.launch {
            if (!silent) _uiState.update { it.copy(isLoading = true, dataLoadError = null) }
            launch { syncRepo.refreshHeartbeat(session, sandboxFlag) }
            runCatching {
                syncRepo.readAll(session, sandboxFlag)
            }.onSuccess { (bundle, source) ->
                _uiState.update { cur ->
                    val defaultPeriod = bundle.pengaturan
                        .firstOrNull { it.kunci == "PERIODE_AKTIF_DEFAULT" }?.nilai
                        ?.takeIf { Regex("^\\d{4}-\\d{2}$").matches(it) }
                        ?: cur.activePeriod
                    cur.withBundle(bundle, source).copy(
                        isLoading = false,
                        dataLoadError = null,
                        activePeriod = if (cur.serverTimestamp == null) defaultPeriod else cur.activePeriod
                    )
                }
            }.onFailure { err ->
                if (!handleAuthExpiredException(err) { loadAllData(silent) }) {
                    val msg = err.message ?: "Terjadi kendala saat membaca dataset."
                    _uiState.update { it.copy(isLoading = false, dataLoadError = msg) }
                    showToast("Gagal Memuat Data", msg, ToastType.ERROR)
                }
            }
        }
    }

    private fun appendAuditLog(aksi: String, entitas: String, target: String, detail: String): AuditLog {
        val actor = _uiState.value.session?.userName ?: "Operator"
        return AuditLog(
            id = "AUD-${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(4)}",
            waktu = WibUtils.getFullTimestampWIB(),
            aktor = actor,
            aksi = aksi,
            entitas = entitas,
            target = target,
            detail = detail,
            updatedAt = WibUtils.nowWibIso()
        )
    }

    private fun pushSyncState(
        triggerLabel: String,
        nextState: NajwaUiState,
        confirmNegativeBalance: Boolean = false,
        onDone: (() -> Unit)? = null
    ) {
        val previousState = _uiState.value
        val session = nextState.session ?: return
        _uiState.update { nextState.copy(isSyncing = true) }
        viewModelScope.launch {
            val payload = nextState.toSyncPayload(confirmNegativeBalance)
            val result = syncRepo.writeSync(triggerLabel, payload, session, nextState.isSandbox)
            if (result.status == "AUTH_EXPIRED") {
                pendingRollbackState = previousState
                pendingRetryAfterReauth = { pushSyncState(triggerLabel, nextState, confirmNegativeBalance, onDone) }
                _uiState.update { cur ->
                    cur.copy(
                        isSyncing = false,
                        reauthPrompt = cur.reauthPrompt ?: ReauthPromptState(
                            channel = result.executedOn,
                            reason = result.message
                        )
                    )
                }
                return@launch
            }
            if (result.status == "CONFLICT" || result.status == "FORBIDDEN" ||
                result.status == "CLIENT_ERROR" || result.status == "RATE_LIMITED" || result.status == "ERROR"
            ) {
                _uiState.update {
                    previousState.copy(
                        isSyncing = false,
                        serverTimestamp = result.serverTimestamp ?: previousState.serverTimestamp
                    )
                }
                showToast(triggerLabel, result.message, ToastType.ERROR)
                loadAllData(silent = true)
                return@launch
            }
            _uiState.update {
                it.copy(
                    isSyncing = false,
                    serverTimestamp = result.serverTimestamp ?: it.serverTimestamp
                )
            }
            val toastType = when (result.status) {
                "SYNCED" -> ToastType.SUCCESS
                else -> ToastType.WARNING
            }
            showToast(triggerLabel, result.message, toastType)
            onDone?.invoke()
        }
    }

    // ==================== KEBERANGKATAN ====================

    fun addKeberangkatan(
        tanggal: String,
        employee: Employee,
        jenisPekerjaan: String,
        detailPekerjaan: String,
        lokasi: String,
        bagianTugas: String,
        tarifManual: Long,
        statusTugas: String,
        catatan: String,
        onDone: () -> Unit = {}
    ) {
        val st = _uiState.value
        val session = st.session ?: return
        val record = KeberangkatanRecord(
            id = "BRK-${System.currentTimeMillis().toString().takeLast(6)}",
            tanggal = tanggal,
            periodeBulan = tanggal.take(7).ifBlank { st.activePeriod },
            periodeMinggu = WibUtils.getWeekOfMonth(tanggal),
            idKaryawan = employee.id,
            namaKaryawan = employee.nama,
            jenisPekerjaan = jenisPekerjaan,
            detailPekerjaan = detailPekerjaan,
            lokasi = lokasi,
            bagianTugas = bagianTugas,
            tarifManual = tarifManual.coerceAtLeast(0L),
            statusTugas = statusTugas,
            catatan = catatan,
            diinputOleh = session.userName,
            waktuInput = WibUtils.getFullTimestampWIB(),
            updatedAt = WibUtils.nowWibIso()
        )
        val audit = appendAuditLog("CREATE_KEBERANGKATAN", "KEBERANGKATAN", record.id, "${employee.nama} — $detailPekerjaan (${LedgerCalculator.formatRupiah(tarifManual)})")
        val next = st.copy(
            keberangkatanList = listOf(record) + st.keberangkatanList,
            auditLogs = listOf(audit) + st.auditLogs
        )
        pushSyncState("Simpan Keberangkatan", next, onDone = onDone)
    }

    // ==================== KAS BON ====================

    fun submitKasBon(
        tanggal: String,
        employee: Employee,
        nominalDiajukan: Long,
        keperluan: String,
        directApproveByOwner: Boolean = false,
        onDone: () -> Unit = {}
    ) {
        val st = _uiState.value
        val session = st.session ?: return
        val canDirectApprove = directApproveByOwner && session.role == PortalRole.OWNER_CEO
        val ksb = KasBonRecord(
            id = "KSB-${System.currentTimeMillis().toString().takeLast(6)}",
            tanggalPengajuan = tanggal,
            idKaryawan = employee.id,
            namaKaryawan = employee.nama,
            idAkunKas = employee.akunKas.ifBlank { "NJKAS-${employee.id}" },
            nominalDiajukan = nominalDiajukan.coerceAtLeast(0L),
            nominalDisetujui = if (canDirectApprove) nominalDiajukan.coerceAtLeast(0L) else 0L,
            tanggalCair = if (canDirectApprove) tanggal else "",
            keperluan = keperluan,
            statusPersetujuan = if (canDirectApprove) "Dicairkan" else "Menunggu",
            disetujuiOleh = if (canDirectApprove) session.userName else "-",
            updatedAt = WibUtils.nowWibIso()
        )
        val nextLogs = if (canDirectApprove) {
            listOf(
                ApprovalLog(
                    id = "APR-${System.currentTimeMillis()}",
                    idKasBon = ksb.id,
                    karyawan = employee.nama,
                    keputusan = "Dicairkan Langsung",
                    nominal = nominalDiajukan,
                    aktor = session.userName,
                    waktu = WibUtils.getFullTimestampWIB(),
                    catatan = keperluan,
                    updatedAt = WibUtils.nowWibIso()
                )
            ) + st.approvalLogs
        } else st.approvalLogs

        val audit = appendAuditLog("CREATE_KAS_BON", "KAS_BON", ksb.id, "${employee.nama} — ${LedgerCalculator.formatRupiah(nominalDiajukan)}")
        val next = st.copy(
            kasBonList = listOf(ksb) + st.kasBonList,
            approvalLogs = nextLogs,
            auditLogs = listOf(audit) + st.auditLogs
        )
        pushSyncState("Pengajuan Kas Bon", next, onDone = onDone)
    }

    fun decideKasBon(ksb: KasBonRecord, approve: Boolean, reason: String = "", confirmNegativeBalance: Boolean = false) {
        val st = _uiState.value
        val session = st.session ?: return
        if (session.role != PortalRole.OWNER_CEO && session.role != PortalRole.TEKNISI_DEVELOPER) {
            showToast("Otoritas Terbatas", "Hanya Owner / CEO yang dapat menyetujui pencairan Kas Bon.", ToastType.ERROR)
            return
        }

        if (approve && !confirmNegativeBalance) {
            val currentKas = st.kasBalances["KAS-PT-01"] ?: 0L
            val projected = currentKas - ksb.nominalDiajukan
            val plafon = st.plafonSaldoNegatif
            if (projected < plafon) {
                _uiState.update {
                    it.copy(
                        negativeBalancePrompt = NegativeBalancePrompt(
                            action = NegativeBalanceAction.ApproveKasBon(ksb),
                            accountLabel = "KAS-PT-01 (Kas Tunai Utama Pusat)",
                            currentBalance = currentKas,
                            projectedBalance = projected,
                            plafon = plafon,
                            isBlockedByPlafon = true
                        )
                    )
                }
                return
            }
            if (projected < 0L && st.konfirmasiSaldoNegatifAktif) {
                _uiState.update {
                    it.copy(
                        negativeBalancePrompt = NegativeBalancePrompt(
                            action = NegativeBalanceAction.ApproveKasBon(ksb),
                            accountLabel = "KAS-PT-01 (Kas Tunai Utama Pusat)",
                            currentBalance = currentKas,
                            projectedBalance = projected,
                            plafon = plafon,
                            isBlockedByPlafon = false
                        )
                    )
                }
                return
            }
        }

        val decisionLabel = if (approve) "Dicairkan" else "Ditolak"
        viewModelScope.launch {
            val atomic = runCatching {
                syncRepo.decideKasBonAtomic(ksb.id, decisionLabel, reason, confirmNegativeBalance)
            }.getOrElse { err ->
                if (handleAuthExpiredException(err) { decideKasBon(ksb, approve, reason, confirmNegativeBalance) }) {
                    return@launch
                }
                null
            }
            if (atomic != null) {
                if (atomic.requiresConfirmation) {
                    _uiState.update {
                        it.copy(
                            negativeBalancePrompt = NegativeBalancePrompt(
                                action = NegativeBalanceAction.ApproveKasBon(ksb),
                                accountLabel = "KAS-PT-01 (Kas Tunai Utama Pusat)",
                                currentBalance = atomic.currentBalance,
                                projectedBalance = atomic.projectedBalance,
                                plafon = atomic.plafon,
                                isBlockedByPlafon = false
                            )
                        )
                    }
                    return@launch
                }
                if (atomic.ok) {
                    showToast("Kas Bon $decisionLabel", atomic.message, ToastType.SUCCESS)
                    loadAllData(silent = true)
                    return@launch
                }
                if (atomic.status == "FORBIDDEN" || atomic.status == "CONFLICT") {
                    showToast("Ditolak Server", atomic.message, ToastType.ERROR)
                    return@launch
                }
            }

            // Fallback to full state sync (GAS direct or Sandbox)
            val updatedKsb = st.kasBonList.map {
                if (it.id == ksb.id) it.copy(
                    statusPersetujuan = decisionLabel,
                    nominalDisetujui = if (approve) it.nominalDiajukan else 0L,
                    tanggalCair = if (approve) WibUtils.getTodayWIB() else "",
                    disetujuiOleh = session.userName,
                    updatedAt = WibUtils.nowWibIso()
                ) else it
            }
            val appLog = ApprovalLog(
                id = "APR-${System.currentTimeMillis()}",
                idKasBon = ksb.id,
                karyawan = ksb.namaKaryawan,
                keputusan = decisionLabel,
                nominal = if (approve) ksb.nominalDiajukan else 0L,
                aktor = session.userName,
                waktu = WibUtils.getFullTimestampWIB(),
                catatan = reason.ifBlank { ksb.keperluan },
                updatedAt = WibUtils.nowWibIso()
            )
            val audit = appendAuditLog(
                if (approve) "APPROVE_KAS_BON" else "REJECT_KAS_BON",
                "KAS_BON",
                ksb.id,
                "${ksb.namaKaryawan}: $decisionLabel (${LedgerCalculator.formatRupiah(ksb.nominalDiajukan)})"
            )
            pushSyncState(
                "Keputusan Kas Bon",
                st.copy(
                    kasBonList = updatedKsb,
                    approvalLogs = listOf(appLog) + st.approvalLogs,
                    auditLogs = listOf(audit) + st.auditLogs
                ),
                confirmNegativeBalance = confirmNegativeBalance
            )
        }
    }

    // ==================== SHOOTING ORDERS ====================

    fun saveShootingOrder(
        existingId: String?,
        kodeBoking: String,
        nomorTelpon: String,
        tanggalOrder: String,
        namaCustomer: String,
        lokasiAcara: String,
        tanggalAcaraJam: String,
        keteranganOrder: String,
        hargaNormal: Long,
        totalHargaBoking: Long,
        dpPembayaran: Long,
        idAkunKas: String,
        notaDpUrl: String,
        notaPelunasanUrl: String,
        onDone: () -> Unit = {}
    ) {
        val st = _uiState.value
        val orderId = existingId ?: "SHT-${System.currentTimeMillis().toString().takeLast(6)}"
        val sisa = (totalHargaBoking - dpPembayaran).coerceAtLeast(0L)
        val statusBayar = when {
            totalHargaBoking > 0 && dpPembayaran >= totalHargaBoking -> "LUNAS"
            dpPembayaran > 0 -> "DP"
            else -> "BELUM BAYAR"
        }

        val record = ShootingOrderRecord(
            id = orderId,
            kodeBoking = kodeBoking.ifBlank { "BKG-${orderId.takeLast(4)}" },
            nomorTelpon = nomorTelpon,
            tanggalOrder = tanggalOrder,
            namaCustomer = namaCustomer,
            lokasiAcara = lokasiAcara,
            tanggalAcaraJam = tanggalAcaraJam,
            keteranganOrder = keteranganOrder,
            hargaNormal = hargaNormal.coerceAtLeast(0L),
            totalHargaBoking = totalHargaBoking.coerceAtLeast(0L),
            statusPembayaran = statusBayar,
            jumlahPembayaran = totalHargaBoking.coerceAtLeast(0L),
            dpPembayaran = dpPembayaran.coerceAtLeast(0L),
            sisaPembayaran = sisa,
            idDivisi = "NJO00A1",
            notaDpUrl = notaDpUrl,
            notaPelunasanUrl = notaPelunasanUrl,
            idAkunKas = idAkunKas.ifBlank { "KAS-PT-02" },
            updatedAt = WibUtils.nowWibIso()
        )

        val nextOrders = if (existingId != null) {
            st.shootingOrders.map { if (it.id == existingId) record else it }
        } else {
            listOf(record) + st.shootingOrders
        }

        // Auto-upsert Customer directory
        val cleanCust = namaCustomer.trim()
        val existingCust = st.masterCustomer.firstOrNull { !it.isDeleted && it.namaCustomer.equals(cleanCust, ignoreCase = true) }
        val nextCustomers = if (cleanCust.isNotBlank() && existingCust == null) {
            listOf(
                MasterCustomerRecord(
                    id = "CST-${System.currentTimeMillis().toString().takeLast(5)}",
                    namaCustomer = cleanCust,
                    nomorTelpon = nomorTelpon,
                    catatanPelanggan = "Auto-saved dari boking $lokasiAcara",
                    updatedAt = WibUtils.nowWibIso()
                )
            ) + st.masterCustomer
        } else st.masterCustomer

        val audit = appendAuditLog(
            if (existingId != null) "UPDATE_SHOOTING_ORDER" else "CREATE_SHOOTING_ORDER",
            "1_Photo_Video_Shooting",
            orderId,
            "$cleanCust — Total ${LedgerCalculator.formatRupiah(totalHargaBoking)} ($statusBayar)"
        )
        pushSyncState(
            "Simpan Boking Shooting",
            st.copy(shootingOrders = nextOrders, masterCustomer = nextCustomers, auditLogs = listOf(audit) + st.auditLogs),
            onDone = onDone
        )
    }

    fun quickLunaskanOrder(order: ShootingOrderRecord) {
        val st = _uiState.value
        val nextOrders = st.shootingOrders.map {
            if (it.id == order.id) it.copy(
                dpPembayaran = it.totalHargaBoking,
                sisaPembayaran = 0L,
                statusPembayaran = "LUNAS",
                updatedAt = WibUtils.nowWibIso()
            ) else it
        }
        val audit = appendAuditLog("LUNASKAN_ORDER", "1_Photo_Video_Shooting", order.id, "Pelunasan ${order.namaCustomer}")
        pushSyncState(
            "Pelunasan Order",
            st.copy(shootingOrders = nextOrders, auditLogs = listOf(audit) + st.auditLogs)
        )
    }

    fun uploadNotaUri(
        uri: Uri,
        orderId: String,
        jenisNota: String,
        onUploaded: (String) -> Unit
    ) {
        val session = _uiState.value.session ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(uploadingNotaKind = jenisNota) }
            try {
                val outcome = withContext(Dispatchers.IO) {
                    val prepared = ReportExporter.prepareNotaFromUri(getApplication(), uri)
                    syncRepo.uploadNotaMultiPath(prepared.bytes, prepared.fileName, prepared.mimeType, orderId, jenisNota, session)
                }
                showToast(
                    "Nota $jenisNota Diunggah",
                    when (outcome.channel) {
                        "MULTI_PATH" -> "Tersimpan di Server Pusat & Google Drive."
                        "DIRECT_CLOUD" -> "Tersimpan langsung ke Google Drive."
                        else -> "Disimpan di antrean lokal, akan dikirim otomatis saat koneksi pulih."
                    },
                    if (outcome.channel == "CLIENT_PENDING_QUEUE") ToastType.WARNING else ToastType.SUCCESS
                )
                onUploaded(outcome.url)
            } catch (err: Throwable) {
                if (!handleAuthExpiredException(err) { uploadNotaUri(uri, orderId, jenisNota, onUploaded) }) {
                    showToast("Gagal Unggah Nota", err.message ?: "Berkas tidak valid atau gagal diproses.", ToastType.ERROR)
                }
            } finally {
                _uiState.update { it.copy(uploadingNotaKind = null) }
            }
        }
    }

    fun openNotaPreview(title: String, rawUrl: String) {
        viewModelScope.launch {
            runCatching {
                syncRepo.fetchNotaBytes(rawUrl)
            }.onSuccess { (bytes, mime) ->
                if (mime == "application/pdf") {
                    val uri = ReportExporter.saveTempNotaAndOpen(getApplication(), bytes, mime, title)
                    val ctx = getApplication<Application>()
                    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, mime)
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { ctx.startActivity(intent) }.onFailure {
                        showToast("Tidak Ada Pembaca PDF", "Berkas PDF diunduh ke cache aplikasi.", ToastType.WARNING)
                    }
                } else {
                    _uiState.update { it.copy(notaPreview = NotaPreviewData(title, bytes, mime)) }
                }
            }.onFailure { err ->
                if (!handleAuthExpiredException(err) { openNotaPreview(title, rawUrl) }) {
                    showToast("Gagal Membuka Nota", err.message ?: "Berkas tidak ditemukan.", ToastType.ERROR)
                }
            }
        }
    }

    fun dismissNotaPreview() {
        _uiState.update { it.copy(notaPreview = null) }
    }

    // ==================== DIVISI INCOME & KAS ====================

    fun saveDivisiDailyIncome(divisiKode: String, tanggal: String, totalPemasukan: Long, idAkunKas: String, onDone: () -> Unit = {}) {
        val st = _uiState.value
        val cleanKode = if (divisiKode == "PRINTING") "PRINTING" else "CETAK_FOTO"
        val defaultKas = if (cleanKode == "PRINTING") "KAS-PT-04" else "KAS-PT-03"
        val existing = st.divisiDailyIncome.firstOrNull { !it.isDeleted && it.divisiKode == cleanKode && it.tanggalInput == tanggal }
        val rec = DivisiDailyIncomeRecord(
            id = existing?.id ?: "INC-${cleanKode.take(3)}-${tanggal.replace("-", "")}",
            divisiKode = cleanKode,
            tanggalInput = tanggal,
            totalPemasukan = totalPemasukan.coerceAtLeast(0L),
            idAkunKas = idAkunKas.ifBlank { defaultKas },
            updatedAt = WibUtils.nowWibIso()
        )
        val nextList = if (existing != null) {
            st.divisiDailyIncome.map { if (it.id == existing.id) rec else it }
        } else {
            listOf(rec) + st.divisiDailyIncome
        }
        val audit = appendAuditLog("UPSERT_DIVISI_INCOME", cleanKode, rec.id, "$tanggal: ${LedgerCalculator.formatRupiah(totalPemasukan)}")
        pushSyncState("Simpan Omzet Harian", st.copy(divisiDailyIncome = nextList, auditLogs = listOf(audit) + st.auditLogs), onDone = onDone)
    }

    fun addPengeluaranOperasional(
        namaDivisi: String,
        rincian: String,
        qty: Int,
        hargaSatuan: Long,
        tanggal: String,
        idAkunKas: String,
        confirmNegativeBalance: Boolean = false,
        onDone: () -> Unit = {}
    ) {
        val st = _uiState.value
        val cleanQty = qty.coerceAtLeast(1)
        val total = cleanQty.toLong() * hargaSatuan.coerceAtLeast(0L)
        val akunObj = st.activeKasAccounts.firstOrNull { it.idAkunKas == idAkunKas }
        val expense = PengeluaranOperasionalRecord(
            id = "OUT-${System.currentTimeMillis().toString().takeLast(6)}",
            namaDivisi = namaDivisi,
            rincianPengeluaran = rincian,
            qty = cleanQty,
            hargaSatuan = hargaSatuan.coerceAtLeast(0L),
            hargaTotal = total,
            tanggalPengeluaran = tanggal,
            idAkunKas = idAkunKas.ifBlank { "KAS-PT-01" },
            namaAkunKasPt = akunObj?.namaAkunPerusahaan ?: idAkunKas,
            updatedAt = WibUtils.nowWibIso()
        )

        if (!confirmNegativeBalance) {
            val currentBal = st.kasBalances[expense.idAkunKas] ?: 0L
            val projected = currentBal - total
            val plafon = st.plafonSaldoNegatif
            if (projected < plafon) {
                _uiState.update {
                    it.copy(
                        negativeBalancePrompt = NegativeBalancePrompt(
                            action = NegativeBalanceAction.AddPengeluaran(expense),
                            accountLabel = "${expense.idAkunKas} (${expense.namaAkunKasPt})",
                            currentBalance = currentBal,
                            projectedBalance = projected,
                            plafon = plafon,
                            isBlockedByPlafon = true
                        )
                    )
                }
                return
            }
            if (projected < 0L && st.konfirmasiSaldoNegatifAktif) {
                _uiState.update {
                    it.copy(
                        negativeBalancePrompt = NegativeBalancePrompt(
                            action = NegativeBalanceAction.AddPengeluaran(expense),
                            accountLabel = "${expense.idAkunKas} (${expense.namaAkunKasPt})",
                            currentBalance = currentBal,
                            projectedBalance = projected,
                            plafon = plafon,
                            isBlockedByPlafon = false
                        )
                    )
                }
                return
            }
        }

        val audit = appendAuditLog("CREATE_PENGELUARAN", "4_Pengeluaran", expense.id, "$rincian (${LedgerCalculator.formatRupiah(total)})")
        pushSyncState(
            "Simpan Pengeluaran",
            st.copy(pengeluaranOperasional = listOf(expense) + st.pengeluaranOperasional, auditLogs = listOf(audit) + st.auditLogs),
            confirmNegativeBalance = confirmNegativeBalance,
            onDone = onDone
        )
    }

    fun addPemasukanUmum(tanggal: String, keterangan: String, jumlahTotal: Long, idAkunKas: String, onDone: () -> Unit = {}) {
        val st = _uiState.value
        val akunObj = st.activeKasAccounts.firstOrNull { it.idAkunKas == idAkunKas }
        val rec = PemasukanUmumRecord(
            id = "INU-${System.currentTimeMillis().toString().takeLast(6)}",
            tanggal = tanggal,
            keterangan = keterangan,
            jumlahTotal = jumlahTotal.coerceAtLeast(0L),
            idAkunKas = idAkunKas.ifBlank { "KAS-PT-01" },
            namaAkunKasPt = akunObj?.namaAkunPerusahaan ?: idAkunKas,
            updatedAt = WibUtils.nowWibIso()
        )
        val audit = appendAuditLog("CREATE_PEMASUKAN_UMUM", "5_Pemasukan_Umum", rec.id, "$keterangan (${LedgerCalculator.formatRupiah(jumlahTotal)})")
        pushSyncState(
            "Simpan Pemasukan Umum",
            st.copy(pemasukanUmum = listOf(rec) + st.pemasukanUmum, auditLogs = listOf(audit) + st.auditLogs),
            onDone = onDone
        )
    }

    fun confirmNegativeBalanceProceed() {
        val prompt = _uiState.value.negativeBalancePrompt ?: return
        _uiState.update { it.copy(negativeBalancePrompt = null) }
        if (prompt.isBlockedByPlafon) return
        when (val act = prompt.action) {
            is NegativeBalanceAction.ApproveKasBon -> decideKasBon(act.kasBon, approve = true, confirmNegativeBalance = true)
            is NegativeBalanceAction.AddPengeluaran -> {
                val e = act.expense
                val st = _uiState.value
                val audit = appendAuditLog("CREATE_PENGELUARAN", "4_Pengeluaran", e.id, "${e.rincianPengeluaran} (${LedgerCalculator.formatRupiah(e.hargaTotal)}) [Saldo Negatif Dikonfirmasi]")
                pushSyncState(
                    "Simpan Pengeluaran",
                    st.copy(pengeluaranOperasional = listOf(e) + st.pengeluaranOperasional, auditLogs = listOf(audit) + st.auditLogs),
                    confirmNegativeBalance = true
                )
            }
        }
    }

    fun dismissNegativeBalancePrompt() {
        _uiState.update { it.copy(negativeBalancePrompt = null) }
    }

    // ==================== ARCHIVE & MASTER DATA ====================

    fun closeMonthAndArchive(periodToClose: String) {
        val st = _uiState.value
        val ledger = LedgerCalculator.computeEmployeeLedger(
            st.masterKaryawan, st.masterDivisi, periodToClose, st.monthlyArchives, st.keberangkatanList, st.kasBonList, st.saldoNov2026
        )
        val snapshot = MonthlyArchiveSnapshot(
            periode = periodToClose,
            archivedAt = WibUtils.getFullTimestampWIB(),
            totalHakKerja = ledger.sumOf { it.totalHak },
            totalKasBon = ledger.sumOf { it.totalKasBon },
            saldoAkhirNet = ledger.sumOf { it.saldoAkhir },
            rows = ledger,
            updatedAt = WibUtils.nowWibIso()
        )
        val brkArchive = st.activeKeberangkatan.filter { it.periodeBulan == periodToClose }.map { b ->
            ArsipKeberangkatanRow(
                kodeArsipTugas = "ARK-${periodToClose}-${b.id}",
                periode = periodToClose,
                idKeberangkatan = b.id,
                idKaryawan = b.idKaryawan,
                namaKaryawan = b.namaKaryawan,
                tanggal = b.tanggal,
                detailPekerjaan = b.detailPekerjaan,
                tarifManual = b.tarifManual,
                statusTugas = b.statusTugas,
                updatedAt = WibUtils.nowWibIso()
            )
        }
        val ksbArchive = st.activeKasBon.filter { it.tanggalPengajuan.startsWith(periodToClose) }.map { k ->
            ArsipKasBonRow(
                kodeArsipKasBon = "AKS-${periodToClose}-${k.id}",
                periode = periodToClose,
                idKasBon = k.id,
                idKaryawan = k.idKaryawan,
                namaKaryawan = k.namaKaryawan,
                tanggalPengajuan = k.tanggalPengajuan,
                nominalDisetujui = k.nominalDisetujui,
                statusPersetujuan = k.statusPersetujuan,
                updatedAt = WibUtils.nowWibIso()
            )
        }
        val nextArchives = st.monthlyArchives.toMutableMap().apply { put(periodToClose, snapshot) }
        val audit = appendAuditLog("CLOSE_MONTH_ARCHIVE", "ARSIP_BULANAN", periodToClose, "Tutup buku periode $periodToClose (${ledger.size} kru)")
        val nextPeriod = LedgerCalculator.getNextPeriodCode(periodToClose)
        pushSyncState(
            "Tutup Buku $periodToClose",
            st.copy(
                monthlyArchives = nextArchives,
                arsipKeberangkatan = (st.arsipKeberangkatan.filter { it.periode != periodToClose }) + brkArchive,
                arsipKasBon = (st.arsipKasBon.filter { it.periode != periodToClose }) + ksbArchive,
                activePeriod = nextPeriod,
                auditLogs = listOf(audit) + st.auditLogs
            )
        )
    }

    fun resetBaselineZero(
        actorPassword: String,
        confirmText: String,
        onDone: () -> Unit = {}
    ) {
        val st = _uiState.value
        val session = st.session ?: return
        if (session.role != PortalRole.OWNER_CEO && session.role != PortalRole.TEKNISI_DEVELOPER) {
            showToast("Ditolak", "Hanya Owner / Teknisi yang dapat mereset baseline.", ToastType.ERROR)
            return
        }
        if (confirmText.trim() != "HAPUS") {
            showToast("Konfirmasi Tidak Sesuai", "Ketik persis kata HAPUS untuk melanjutkan reset baseline.", ToastType.WARNING)
            return
        }
        val isOnline = !st.isSandbox && (st.triMeshStatus.localNode.online || st.triMeshStatus.gasNode.online)
        if (!isOnline) {
            showToast(
                "Server Sedang Offline",
                "Reset Baseline adalah operasi destruktif wajib online dan tidak dapat diantrekan saat offline.",
                ToastType.ERROR
            )
            return
        }
        val targetPeriod = st.activePeriod.ifBlank { WibUtils.getTodayWIB().take(7) }
        val audit = appendAuditLog("RESET_BASELINE_ZERO", "ALL_TRANSACTIONS", targetPeriod, "Reset baseline transaksi ke Rp 0")
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val verifyRes = authRepo.verifyActorPassword(session, actorPassword)
            if (!verifyRes.ok) {
                _uiState.update { it.copy(isSyncing = false) }
                val title = if (verifyRes.status == "RATE_LIMITED" || verifyRes.status == "CLIENT_GUARD") {
                    "Verifikasi Dibatasi"
                } else {
                    "Verifikasi Gagal"
                }
                showToast(title, verifyRes.message, ToastType.ERROR)
                return@launch
            }
            val payload = SyncPayload(
                masterKaryawan = st.masterKaryawan,
                masterDivisi = st.masterDivisi,
                keberangkatanList = emptyList(),
                kasBonList = emptyList(),
                approvalLogs = emptyList(),
                auditLogs = listOf(audit),
                adminAccounts = st.adminAccounts,
                monthlyArchives = emptyMap(),
                pengaturan = st.pengaturan,
                petunjuk = st.petunjuk,
                appConfig = st.appConfig,
                shootingOrders = emptyList(),
                divisiDailyIncome = emptyList(),
                pengeluaranOperasional = emptyList(),
                pemasukanUmum = emptyList(),
                masterCustomer = st.masterCustomer,
                masterKasPerusahaan = st.masterKasPerusahaan,
                forceClear = true,
                allowEmptyTables = listOf("keberangkatan", "kas_bon", "approval_logs", "monthly_archives", "shooting_orders", "divisi_daily_income", "pengeluaran_operasional", "pemasukan_umum"),
                lastKnownServerTimestamp = st.serverTimestamp
            )
            val res = syncRepo.writeSync("Reset Baseline Rp 0", payload, session, isSandbox = false)
            _uiState.update { it.copy(isSyncing = false) }
            if (res.status == "AUTH_EXPIRED") {
                pendingRetryAfterReauth = { resetBaselineZero(actorPassword, confirmText, onDone) }
                _uiState.update { cur ->
                    cur.copy(reauthPrompt = cur.reauthPrompt ?: ReauthPromptState("LOCAL_SERVER", res.message))
                }
                return@launch
            }
            showToast("Reset Baseline", res.message, if (res.status == "SYNCED") ToastType.SUCCESS else ToastType.ERROR)
            if (res.status == "SYNCED") {
                onDone()
                loadAllData(silent = true)
            }
        }
    }

    fun upsertEmployee(existingId: String?, nama: String, jabatan: String, divisiId: String, status: String, noHp: String, onDone: () -> Unit = {}) {
        val st = _uiState.value
        val id = existingId ?: "NJR%04d".format((st.masterKaryawan.size + 1).coerceAtLeast(1))
        val akunKas = "NJKAS-$id"
        val emp = Employee(
            id = id,
            nama = nama,
            jabatan = jabatan,
            divisiId = divisiId,
            status = status,
            statusAktif = "Aktif",
            tanggalMasuk = WibUtils.getTodayWIB(),
            noHp = noHp,
            akunKas = akunKas,
            username = id.lowercase(),
            updatedAt = WibUtils.nowWibIso()
        )
        val next = if (existingId != null) st.masterKaryawan.map { if (it.id == existingId) emp else it } else st.masterKaryawan + emp
        val audit = appendAuditLog(if (existingId != null) "UPDATE_KARYAWAN" else "CREATE_KARYAWAN", "MASTER_KARYAWAN", id, nama)
        pushSyncState("Simpan Karyawan", st.copy(masterKaryawan = next, auditLogs = listOf(audit) + st.auditLogs), onDone = onDone)
    }

    fun upsertDivision(existingId: String?, kode: String, nama: String, kepala: String, jenisUnit: String, onDone: () -> Unit = {}) {
        val st = _uiState.value
        val id = existingId ?: "NJO00A${st.masterDivisi.size + 1}"
        val div = Division(id = id, kode = kode, nama = nama, kepala = kepala, jenisUnit = jenisUnit, updatedAt = WibUtils.nowWibIso())
        val next = if (existingId != null) st.masterDivisi.map { if (it.id == existingId) div else it } else st.masterDivisi + div
        val audit = appendAuditLog(if (existingId != null) "UPDATE_DIVISI" else "CREATE_DIVISI", "MASTER_DIVISI", id, "$kode — $nama")
        pushSyncState("Simpan Divisi", st.copy(masterDivisi = next, auditLogs = listOf(audit) + st.auditLogs), onDone = onDone)
    }

    fun upsertCustomer(existingId: String?, nama: String, telp: String, catatan: String, onDone: () -> Unit = {}) {
        val st = _uiState.value
        val id = existingId ?: "CST-${System.currentTimeMillis().toString().takeLast(5)}"
        val cust = MasterCustomerRecord(id = id, namaCustomer = nama, nomorTelpon = telp, catatanPelanggan = catatan, updatedAt = WibUtils.nowWibIso())
        val next = if (existingId != null) st.masterCustomer.map { if (it.id == existingId) cust else it } else listOf(cust) + st.masterCustomer
        val audit = appendAuditLog(if (existingId != null) "UPDATE_CUSTOMER" else "CREATE_CUSTOMER", "MASTER_CUSTOMER", id, nama)
        pushSyncState("Simpan Customer", st.copy(masterCustomer = next, auditLogs = listOf(audit) + st.auditLogs), onDone = onDone)
    }

    fun upsertKasPerusahaan(existingId: String?, nama: String, jenis: String, divisiTerkait: String, saldoAwal: Long, keterangan: String, onDone: () -> Unit = {}) {
        val st = _uiState.value
        val id = existingId ?: "KAS-PT-${(st.masterKasPerusahaan.size + 1).toString().padStart(2, '0')}"
        val rec = MasterKasPerusahaanRecord(
            idAkunKas = id,
            namaAkunPerusahaan = nama,
            jenisAkun = jenis,
            divisiTerkait = divisiTerkait,
            saldoAwal = saldoAwal,
            statusAktif = "Aktif",
            keteranganPenggunaan = keterangan,
            updatedAt = WibUtils.nowWibIso()
        )
        val next = if (existingId != null) st.masterKasPerusahaan.map { if (it.idAkunKas == existingId) rec else it } else st.masterKasPerusahaan + rec
        val audit = appendAuditLog(if (existingId != null) "UPDATE_KAS_PT" else "CREATE_KAS_PT", "MASTER_KAS_PERUSAHAAN", id, nama)
        pushSyncState("Simpan Akun Kas PT", st.copy(masterKasPerusahaan = next, auditLogs = listOf(audit) + st.auditLogs), onDone = onDone)
    }

    fun savePengaturanParameter(plafonNegatif: String, konfirmasiNegatifAktif: Boolean, namaPerusahaan: String) {
        val st = _uiState.value
        val updated = st.pengaturan.map { item ->
            when (item.kunci) {
                "PLAFON_SALDO_NEGATIF" -> item.copy(nilai = plafonNegatif, updatedAt = WibUtils.nowWibIso())
                "KONFIRMASI_SALDO_NEGATIF" -> item.copy(nilai = if (konfirmasiNegatifAktif) "AKTIF" else "NONAKTIF", updatedAt = WibUtils.nowWibIso())
                "NAMA_PERUSAHAAN" -> item.copy(nilai = namaPerusahaan, updatedAt = WibUtils.nowWibIso())
                else -> item
            }
        }
        val audit = appendAuditLog("UPDATE_PENGATURAN", "PENGATURAN", "SYSTEM_PARAMS", "Plafon=$plafonNegatif, Konfirmasi=${if (konfirmasiNegatifAktif) "AKTIF" else "NONAKTIF"}")
        pushSyncState("Simpan Pengaturan Sistem", st.copy(pengaturan = updated, auditLogs = listOf(audit) + st.auditLogs))
    }

    // ==================== TOMBSTONE SOFT DELETE ====================

    fun requestDelete(entity: DeleteEntity, id: String, label: String, detail: String) {
        _uiState.update { it.copy(deleteTarget = DeleteConfirmTarget(entity, id, label, detail)) }
    }

    fun dismissDelete() {
        _uiState.update { it.copy(deleteTarget = null) }
    }

    fun confirmTombstoneDelete(reason: String) {
        val target = _uiState.value.deleteTarget ?: return
        val st = _uiState.value
        val actor = st.session?.userName ?: "Operator"
        val nowIso = WibUtils.nowWibIso()
        _uiState.update { it.copy(deleteTarget = null) }

        val audit = appendAuditLog(
            "TOMBSTONE_DELETE",
            target.entity.name,
            target.id,
            "${target.label} (${target.detail}) — Alasan: $reason"
        )
        val nextState = when (target.entity) {
            DeleteEntity.KEBERANGKATAN -> st.copy(
                keberangkatanList = st.keberangkatanList.map { if (it.id == target.id) it.copy(isDeleted = true, deletedAt = nowIso, deletedBy = actor, updatedAt = nowIso) else it }
            )
            DeleteEntity.KAS_BON -> st.copy(
                kasBonList = st.kasBonList.map { if (it.id == target.id) it.copy(isDeleted = true, deletedAt = nowIso, deletedBy = actor, updatedAt = nowIso) else it }
            )
            DeleteEntity.ARSIP -> st.copy(
                monthlyArchives = st.monthlyArchives.mapValues { (k, v) -> if (k == target.id) v.copy(isDeleted = true, deletedAt = nowIso, deletedBy = actor, updatedAt = nowIso) else v }
            )
            DeleteEntity.KARYAWAN -> st.copy(
                masterKaryawan = st.masterKaryawan.map { if (it.id == target.id) it.copy(isDeleted = true, deletedAt = nowIso, deletedBy = actor, updatedAt = nowIso) else it }
            )
            DeleteEntity.DIVISI -> st.copy(
                masterDivisi = st.masterDivisi.map { if (it.id == target.id) it.copy(isDeleted = true, deletedAt = nowIso, deletedBy = actor, updatedAt = nowIso) else it }
            )
            DeleteEntity.ADMIN -> st.copy(
                adminAccounts = st.adminAccounts.map { if (it.id == target.id) it.copy(isDeleted = true, deletedAt = nowIso, deletedBy = actor, updatedAt = nowIso) else it }
            )
            DeleteEntity.SHOOTING_ORDER -> st.copy(
                shootingOrders = st.shootingOrders.map { if (it.id == target.id) it.copy(isDeleted = true, deletedAt = nowIso, deletedBy = actor, updatedAt = nowIso) else it }
            )
            DeleteEntity.DIVISI_INCOME -> st.copy(
                divisiDailyIncome = st.divisiDailyIncome.map { if (it.id == target.id) it.copy(isDeleted = true, deletedAt = nowIso, deletedBy = actor, updatedAt = nowIso) else it }
            )
            DeleteEntity.PENGELUARAN -> st.copy(
                pengeluaranOperasional = st.pengeluaranOperasional.map { if (it.id == target.id) it.copy(isDeleted = true, deletedAt = nowIso, deletedBy = actor, updatedAt = nowIso) else it }
            )
            DeleteEntity.PEMASUKAN_UMUM -> st.copy(
                pemasukanUmum = st.pemasukanUmum.map { if (it.id == target.id) it.copy(isDeleted = true, deletedAt = nowIso, deletedBy = actor, updatedAt = nowIso) else it }
            )
            DeleteEntity.CUSTOMER -> st.copy(
                masterCustomer = st.masterCustomer.map { if (it.id == target.id) it.copy(isDeleted = true, deletedAt = nowIso, deletedBy = actor, updatedAt = nowIso) else it }
            )
            DeleteEntity.KAS_PERUSAHAAN -> st.copy(
                masterKasPerusahaan = st.masterKasPerusahaan.map { if (it.idAkunKas == target.id) it.copy(isDeleted = true, deletedAt = nowIso, deletedBy = actor, updatedAt = nowIso) else it }
            )
        }.copy(auditLogs = listOf(audit) + st.auditLogs)

        pushSyncState("Hapus Data (${target.label})", nextState)
    }

    // ==================== ACCOUNTS, SERVER & EXPORTS ====================

    fun updateCredential(
        targetType: String,
        targetId: String,
        targetRole: PortalRole?,
        newUsername: String?,
        newPassword: String,
        newNamaOperator: String?,
        actorPassword: String,
        onDone: () -> Unit = {}
    ) {
        val actor = _uiState.value.session ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val (st, msg) = authRepo.updateCredential(
                actor, _uiState.value.settings.activeDbMode,
                targetType, targetId, targetRole, newUsername, newPassword, newNamaOperator, actorPassword
            )
            _uiState.update { it.copy(isSyncing = false) }
            showToast("Kredensial $st", msg, if (st == "OK") ToastType.SUCCESS else ToastType.ERROR)
            if (st == "OK") {
                loadAllData(silent = true)
                onDone()
            }
        }
    }

    fun saveLanAndGasConfig(role: ClientDeploymentRole, lanUrl: String, gasUrl: String, dbMode: DatabaseMode) {
        viewModelScope.launch {
            val savedLan = prefs.saveLanConfig(role, lanUrl)
            val savedGas = prefs.saveGasWebAppUrl(gasUrl)
            prefs.saveActiveDbMode(dbMode)
            refreshBootstrapAndPing()
            val invalidLan = lanUrl.isNotBlank() && savedLan.isBlank()
            val invalidGas = gasUrl.isNotBlank() && savedGas.isBlank()
            if (invalidLan || invalidGas) {
                val issue = buildString {
                    if (invalidLan) append("Alamat PC 1 harus diawali http:// atau https:// (contoh: http://192.168.1.10:3001). ")
                    if (invalidGas) append("URL GAS harus diawali https://script.google.com/.")
                }
                showToast("Format Alamat Belum Valid", issue.trim(), ToastType.WARNING)
                return@launch
            }
            val msg = buildString {
                if (savedLan.isNotBlank()) append("LAN: $savedLan")
                if (savedGas.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append("GAS Tersimpan")
                }
                if (isEmpty()) append("Konfigurasi koneksi dibersihkan.")
            }
            showToast("Konfigurasi Jaringan Disimpan", msg, ToastType.SUCCESS)
        }
    }

    fun retryOutboxItem(id: String) {
        val session = _uiState.value.session ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val (ok, msg) = syncRepo.manualRetryOutboxItem(id, session)
            _uiState.update { it.copy(isSyncing = false) }
            showToast("Kirim Ulang Antrean", msg, if (ok) ToastType.SUCCESS else ToastType.WARNING)
            if (ok) loadAllData(silent = true)
        }
    }

    fun cancelOutboxItem(id: String) {
        val session = _uiState.value.session ?: return
        viewModelScope.launch {
            val ok = syncRepo.cancelOutboxItem(id, session)
            showToast(
                "Antrean Dibatalkan",
                if (ok) "Item outbox dihapus dari antrean lokal." else "Item tidak dapat dihapus (bukan milik sesi aktif).",
                if (ok) ToastType.SUCCESS else ToastType.ERROR
            )
        }
    }

    fun retryPendingNota(uploadId: String) {
        val session = _uiState.value.session ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val (ok, msg) = syncRepo.manualRetryPendingNota(uploadId, session)
            _uiState.update { it.copy(isSyncing = false) }
            showToast("Unggah Ulang Nota", msg, if (ok) ToastType.SUCCESS else ToastType.WARNING)
        }
    }

    fun cancelPendingNota(uploadId: String) {
        val session = _uiState.value.session ?: return
        viewModelScope.launch {
            val ok = syncRepo.cancelPendingNota(uploadId, session)
            showToast(
                "Unggahan Nota Dibatalkan",
                if (ok) "Lampiran nota dihapus dari antrean lokal." else "Item tidak dapat dihapus (bukan milik sesi aktif).",
                if (ok) ToastType.SUCCESS else ToastType.ERROR
            )
        }
    }

    fun runManualReconcile() {
        val session = _uiState.value.session ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            runCatching { syncRepo.triggerManualReconcile(session) }
                .onSuccess { rep ->
                    _uiState.update { it.copy(isSyncing = false, lastReconcileReport = rep) }
                    showToast("Rekonsiliasi 2-Database", rep.message, ToastType.SUCCESS)
                    loadAllData(silent = true)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isSyncing = false) }
                    if (!handleAuthExpiredException(err) { runManualReconcile() }) {
                        showToast("Rekonsiliasi Gagal", err.message ?: "Error rekonsiliasi.", ToastType.ERROR)
                    }
                }
        }
    }

    fun flushOutboxManual(retryFailed: Boolean = true) {
        viewModelScope.launch {
            runCatching { syncRepo.flushOutboxManual(retryFailed = retryFailed) }
                .onSuccess { msg ->
                    showToast("Antrean Cloud Diproses", msg, ToastType.SUCCESS)
                    syncRepo.refreshHeartbeat(_uiState.value.session, _uiState.value.isSandbox)
                }
                .onFailure { err ->
                    if (!handleAuthExpiredException(err) { flushOutboxManual(retryFailed) }) {
                        showToast("Flush Gagal", err.message ?: "Gagal mengirim antrean.", ToastType.ERROR)
                    }
                }
        }
    }

    fun initGasHeaders() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            runCatching { syncRepo.initGasHeaders() }
                .onSuccess { (ok, msg) ->
                    _uiState.update { it.copy(isSyncing = false) }
                    showToast("Header GAS V10", msg, if (ok) ToastType.SUCCESS else ToastType.ERROR)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isSyncing = false) }
                    if (!handleAuthExpiredException(err) { initGasHeaders() }) {
                        showToast("Header GAS V10", err.message ?: "Gagal inisialisasi header.", ToastType.ERROR)
                    }
                }
        }
    }

    fun runHybridSyncBoth() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            runCatching {
                syncRepo.runHybridSync(listOf(DatabaseMode.LOCAL_SERVER, DatabaseMode.GAS_SHEETS), _uiState.value.toSyncPayload())
            }.onSuccess { report ->
                _uiState.update { it.copy(isSyncing = false) }
                val summary = report.entries.joinToString(" | ") { (k, v) -> "$k: ${if (v.first) "OK" else "GAGAL"}" }
                showToast("Sinkronisasi Hybrid 2-DB", summary.ifBlank { "Selesai." }, ToastType.SUCCESS)
            }.onFailure { err ->
                _uiState.update { it.copy(isSyncing = false) }
                if (!handleAuthExpiredException(err) { runHybridSyncBoth() }) {
                    showToast("Sync Hybrid Gagal", err.message ?: "Error sync.", ToastType.ERROR)
                }
            }
        }
    }

    fun shareBackupJson() {
        val st = _uiState.value
        val session = st.session ?: return
        if (session.role != PortalRole.OWNER_CEO && session.role != PortalRole.TEKNISI_DEVELOPER) {
            showToast("Akses Ditolak", "Hanya Owner / Teknisi yang dapat mengekspor backup.", ToastType.ERROR)
            return
        }
        if (st.isSandbox || !st.triMeshStatus.localNode.online) {
            showToast("Server PC 1 Offline", "Ekspor backup JSON wajib terhubung ke Server Pusat PC 1.", ToastType.ERROR)
            return
        }
        viewModelScope.launch {
            var createdFile: File? = null
            runCatching {
                val json = syncRepo.downloadLocalBackupJson()
                val obj = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
                    ?: throw IllegalStateException("Respons backup dari server bukan JSON valid.")
                if (obj.size() == 0) throw IllegalStateException("Data backup kosong.")
                val app = getApplication<Application>()
                ReportExporter.cleanupBackupExports(app, ReportExporter.BACKUP_EXPORT_MAX_AGE_MS)
                val dir = File(app.cacheDir, "exports").apply { mkdirs() }
                File(dir, "Najwa_Backup_${WibUtils.getTodayWIB()}.json").apply {
                    writeText(json)
                    createdFile = this
                }
            }.onSuccess { file ->
                val ok = ReportExporter.shareFile(getApplication(), file, "application/json", "Bagikan Backup Najwa Record")
                if (!ok) {
                    file.delete()
                    showToast("Gagal Membagikan", "Tidak ada aplikasi target untuk menerima file backup.", ToastType.ERROR)
                }
            }.onFailure { err ->
                createdFile?.delete()
                if (!handleAuthExpiredException(err) { shareBackupJson() }) {
                    showToast("Backup Gagal", err.message ?: "Gagal mengunduh cadangan server.", ToastType.ERROR)
                }
            }
        }
    }

    fun restoreBackupFromUri(
        uri: Uri,
        actorPassword: String,
        confirmText: String,
        onDone: () -> Unit = {}
    ) {
        val st = _uiState.value
        val session = st.session ?: return
        if (session.role != PortalRole.OWNER_CEO && session.role != PortalRole.TEKNISI_DEVELOPER) {
            showToast("Akses Ditolak", "Hanya Owner / Teknisi yang dapat memulihkan backup.", ToastType.ERROR)
            return
        }
        if (confirmText.trim() != "PULIHKAN") {
            showToast("Konfirmasi Tidak Sesuai", "Ketik persis kata PULIHKAN untuk melanjutkan pemulihan.", ToastType.WARNING)
            return
        }
        if (st.isSandbox || !st.triMeshStatus.localNode.online) {
            showToast(
                "Server PC 1 Offline",
                "Pemulihan backup adalah operasi destruktif wajib online ke Server Pusat PC 1 dan tidak diantrekan.",
                ToastType.ERROR
            )
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val verifyRes = authRepo.verifyActorPassword(session, actorPassword)
            if (!verifyRes.ok) {
                _uiState.update { it.copy(isSyncing = false) }
                val title = if (verifyRes.status == "RATE_LIMITED" || verifyRes.status == "CLIENT_GUARD") {
                    "Verifikasi Dibatasi"
                } else {
                    "Verifikasi Gagal"
                }
                showToast(title, verifyRes.message, ToastType.ERROR)
                return@launch
            }
            runCatching {
                val raw = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: throw IllegalStateException("File cadangan tidak dapat dibaca.")
                }
                val parsed = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
                    ?: throw IllegalStateException("File bukan objek JSON cadangan yang valid.")
                val root = if (parsed.has("data") && parsed.get("data").isJsonObject) parsed.getAsJsonObject("data") else parsed
                val validSchemaKeys = listOf("masterKaryawan", "masterDivisi", "pengaturan", "keberangkatanList", "kasBonList", "shootingOrders")
                if (validSchemaKeys.none { root.has(it) }) {
                    throw IllegalStateException("Struktur file JSON tidak sesuai skema backup Najwa Record.")
                }
                syncRepo.restoreLocalBackupJson(raw)
            }.onSuccess { msg ->
                _uiState.update { it.copy(isSyncing = false) }
                showToast("Pemulihan Berhasil", msg, ToastType.SUCCESS)
                onDone()
                loadAllData(silent = true)
            }.onFailure { err ->
                _uiState.update { it.copy(isSyncing = false) }
                if (!handleAuthExpiredException(err) { restoreBackupFromUri(uri, actorPassword, confirmText, onDone) }) {
                    showToast("Pemulihan Gagal", err.message ?: "Format JSON cadangan tidak valid.", ToastType.ERROR)
                }
            }
        }
    }

    fun exportCsvAndShare(periodCode: String, filtered: ReportFilteredResult) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    ReportExporter.exportCsvFile(
                        getApplication(),
                        LedgerCalculator.formatPeriodLabel(periodCode),
                        periodCode,
                        filtered.ledgerRows,
                        filtered.brkRows,
                        filtered.ksbAllStatusRows
                    )
                }
            }.onSuccess { file ->
                ReportExporter.shareFile(getApplication(), file, "text/csv", "Ekspor Laporan CSV")
            }.onFailure { err ->
                showToast("Ekspor CSV Gagal", err.message ?: "Gagal membuat CSV.", ToastType.ERROR)
            }
        }
    }

    fun exportConsolidatedPdfAndShare(periodTitle: String, filtered: ReportFilteredResult) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    ReportExporter.generateConsolidatedPdf(getApplication(), periodTitle, _uiState.value.activeDivisions, filtered)
                }
            }.onSuccess { file ->
                ReportExporter.shareFile(getApplication(), file, "application/pdf", "Ekspor Laporan PDF Owner")
            }.onFailure { err ->
                showToast("Ekspor PDF Gagal", err.message ?: "Gagal membuat PDF.", ToastType.ERROR)
            }
        }
    }

    fun exportEmployeeSlipPdfAndShare(periodTitle: String, filtered: ReportFilteredResult, employeeId: String) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val row = filtered.ledgerRows.firstOrNull { it.employee.id == employeeId }
                        ?: throw IllegalStateException("Data buku besar kru tidak ditemukan.")
                    val empBrk = filtered.brkRows.filter { it.idKaryawan == employeeId }
                    val empKsb = filtered.ksbAllStatusRows.filter { it.idKaryawan == employeeId }
                    val bytes = ReportExporter.generateEmployeeSlipPdfBytes(periodTitle, row, empBrk, empKsb)
                    val dir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
                    File(dir, "Slip_${row.employee.id}_${System.currentTimeMillis()}.pdf").apply { writeBytes(bytes) }
                }
            }.onSuccess { file ->
                ReportExporter.shareFile(getApplication(), file, "application/pdf", "Bagikan Slip Karyawan PDF")
            }.onFailure { err ->
                showToast("Ekspor Slip Gagal", err.message ?: "Gagal membuat slip PDF.", ToastType.ERROR)
            }
        }
    }

    fun exportBulkSlipsZipAndShare(periodTitle: String, periodSlug: String, filtered: ReportFilteredResult) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    ReportExporter.exportBulkEmployeeSlipsZip(getApplication(), periodTitle, periodSlug, filtered)
                }
            }.onSuccess { file ->
                ReportExporter.shareFile(getApplication(), file, "application/zip", "Bagikan Paket ZIP Slip Kru")
            }.onFailure { err ->
                showToast("Ekspor ZIP Gagal", err.message ?: "Gagal membuat ZIP slip.", ToastType.ERROR)
            }
        }
    }
}
