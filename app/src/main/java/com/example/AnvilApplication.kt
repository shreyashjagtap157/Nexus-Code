package com.example

import android.app.Application
import android.content.Context
import com.example.core.provider.HttpClientFactory
import com.example.core.provider.ProviderRouter
import com.example.core.storage.AnvilDatabase
import com.example.core.storage.AppPreferences
import com.example.core.storage.ChangeJournalService
import com.example.core.storage.RoomJournalRepository
import com.example.core.storage.SecretVault
import com.example.core.storage.WorkspaceRepository
import com.example.core.tools.EndpointSessionTelemetryTracker
import com.example.core.tools.JGitManager
import com.example.core.tools.WorkspaceToolRegistry

class AppContainer(context: Context) {
    val database: AnvilDatabase = AnvilDatabase.getInstance(context)
    val secretVault: SecretVault = SecretVault(context)
    val preferences: AppPreferences = AppPreferences(context)
    val workspaceRepo: WorkspaceRepository = WorkspaceRepository(context, database.workspaceDao())
    val journalRepo: RoomJournalRepository = RoomJournalRepository(database.journalDao())
    val journalService: ChangeJournalService = ChangeJournalService(journalRepo)
    val gitManager: JGitManager = JGitManager()
    val telemetryTracker: EndpointSessionTelemetryTracker = EndpointSessionTelemetryTracker()

    val httpClientFactory: HttpClientFactory = HttpClientFactory(
        customCaLookup = { alias -> secretVault.getCustomCaPem(alias) },
        globalAllowCleartextLocal = { preferences.currentSync().allowCleartextLocalHosts }
    )
    val providerRouter: ProviderRouter = ProviderRouter(httpClientFactory, telemetryTracker)
    val orchestrator = com.example.core.agent.MultiProviderOrchestrator(
        router = providerRouter,
        apiKeyLookup = { pid -> secretVault.getApiKey(pid) }
    )
    val toolRegistry: WorkspaceToolRegistry = WorkspaceToolRegistry(
        gitManager = gitManager,
        journalService = journalService
    )

    var stopActiveTask: (() -> Unit)? = null
}

class AnvilApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
