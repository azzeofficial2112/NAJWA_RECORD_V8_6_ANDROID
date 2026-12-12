package com.example

import android.app.Application
import com.example.data.local.LocalCryptoManager
import com.example.data.local.NajwaDatabase
import com.example.data.local.NajwaPreferences
import com.example.data.remote.NajwaNetworkClient
import com.example.data.repository.AuthRepository
import com.example.data.repository.SandboxRepository
import com.example.data.repository.SyncRepository
import com.example.util.ReportExporter
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val gson: Gson = Gson()
    val cryptoManager: LocalCryptoManager = LocalCryptoManager()
    val database: NajwaDatabase = NajwaDatabase.getInstance(application, cryptoManager)
    val dao = database.najwaDao()
    val preferences: NajwaPreferences = NajwaPreferences(application)
    val networkClient: NajwaNetworkClient = NajwaNetworkClient(preferences, gson)
    val sandboxRepository: SandboxRepository = SandboxRepository(dao, gson, cryptoManager)
    val authRepository: AuthRepository = AuthRepository(dao, preferences, networkClient, sandboxRepository, cryptoManager)
    val syncRepository: SyncRepository = SyncRepository(dao, preferences, networkClient, sandboxRepository, gson, cryptoManager)
}

class NajwaRecordApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            ReportExporter.cleanupBackupExports(this@NajwaRecordApp, ReportExporter.BACKUP_EXPORT_MAX_AGE_MS)
        }
    }
}
