package com.louis.app.cavity.ui.account

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.louis.app.cavity.R
import com.louis.app.cavity.domain.repository.AccountRepository
import com.louis.app.cavity.domain.backup.BackupBuilder
import com.louis.app.cavity.domain.repository.BottleRepository
import com.louis.app.cavity.domain.repository.HistoryRepository
import com.louis.app.cavity.network.response.ApiResponse
import com.louis.app.cavity.worker.AutoUploadWorker
import com.louis.app.cavity.worker.AutoUploadWorker.Companion.WORK_DATA_HEALTHCHECK_ONLY
import com.louis.app.cavity.worker.DownloadWorker
import com.louis.app.cavity.worker.PruneWorker
import com.louis.app.cavity.worker.UploadWorker
import com.louis.app.cavity.util.save
import com.louis.app.cavity.util.toBoolean
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.*
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

sealed interface ImportExportEvent {
    data class UserFeedback(@param:StringRes val resId: Int) : ImportExportEvent
    data class UserFeedbackString(val message: String) : ImportExportEvent
    data object NavigateToLogin : ImportExportEvent
}

data class ImportExportUiState(
    val isLoading: Boolean = false,
    val health: Int? = null,
    val distantBottleCount: Int? = null,
    val localBottleCount: Int? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class ImportExportViewModel(
    app: Application,
    private val historyRepository: HistoryRepository,
    private val bottleRepository: BottleRepository,
    private val accountRepository: AccountRepository,
    private val workManager: WorkManager,
    private val backupBuilder: BackupBuilder,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {

    companion object {
        private const val MIN_BACKOFF_SECONDS = 10L
        private const val AUTO_BACKUP_PERIODICITY_IN_DAYS = 15L
        private const val AUTO_BACKUP_INITIAL_DELAY_IN_HOURS = 1L
        private const val WORK_REQUEST_ID_KEY = "workRequestId"
        private const val AUTO_BACKUP_WORK_REQUEST_ID_KEY = "autoBackupWorkRequestId"
        private const val HEALTH_CHECK_WORK_REQUEST_ID_KEY = "healthCheckWorkRequestId"
        private const val PREVENT_HEALTH_CHECK_SPAM_KEY = "preventHealthCheckSpam"

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                ImportExportViewModel(
                    app = app,
                    historyRepository = HistoryRepository.getInstance(app),
                    bottleRepository = BottleRepository.getInstance(app),
                    accountRepository = AccountRepository.getInstance(app),
                    workManager = WorkManager.getInstance(app),
                    backupBuilder = BackupBuilder(app),
                    savedStateHandle = createSavedStateHandle()
                )
            }
        }
    }

    private val _uiState = MutableStateFlow(ImportExportUiState())
    val uiState: StateFlow<ImportExportUiState> = _uiState.asStateFlow()
    private val _event = Channel<ImportExportEvent>(Channel.BUFFERED)
    val event = _event.receiveAsFlow()
    private val activeRequests = AtomicInteger(0)

    private var savedWorkRequestId: String? by savedStateHandle save WORK_REQUEST_ID_KEY
    private val workRequestId = savedStateHandle.getStateFlow<String?>(WORK_REQUEST_ID_KEY, null)
    val workProgress: Flow<WorkInfo?> = workRequestId.flatMapLatest { id ->
        id?.let { workManager.getWorkInfoByIdFlow(UUID.fromString(it)) } ?: flowOf(null)
    }

    private var savedAutoBackupWorkRequestId: String? by
        savedStateHandle save AUTO_BACKUP_WORK_REQUEST_ID_KEY
    private val autoBackupWorkRequestId =
        savedStateHandle.getStateFlow<String?>(AUTO_BACKUP_WORK_REQUEST_ID_KEY, null)
    val autoBackupWorkProgress: Flow<WorkInfo?> = autoBackupWorkRequestId.flatMapLatest { id ->
        id?.let { workManager.getWorkInfoByIdFlow(UUID.fromString(it)) } ?: flowOf(null)
    }

    private var savedHealthCheckWorkRequestId: String? by
        savedStateHandle save HEALTH_CHECK_WORK_REQUEST_ID_KEY
    private val healthCheckWorkRequestId =
        savedStateHandle.getStateFlow<String?>(HEALTH_CHECK_WORK_REQUEST_ID_KEY, null)
    val healthCheckWorkProgress: Flow<WorkInfo?> = healthCheckWorkRequestId.flatMapLatest { id ->
        id?.let { workManager.getWorkInfoByIdFlow(UUID.fromString(it)) } ?: flowOf(null)
    }

    private var savedPreventHealthCheckSpam: Boolean? by
        savedStateHandle save PREVENT_HEALTH_CHECK_SPAM_KEY
    var preventHealthCheckSpam: Boolean
        get() = (savedPreventHealthCheckSpam ?: false).also {
            savedPreventHealthCheckSpam = true
        }
        set(value) {
            savedPreventHealthCheckSpam = value
        }

    fun fetchHealth(isImport: Boolean) {
        val isExport = !isImport

        beginLoading()

        viewModelScope.launch(IO) {
            try {
                val localEntries = historyRepository.getAllEntriesNotPagedNotLive()
                accountRepository.getHistoryEntries().let { response ->
                    when (response) {
                        is ApiResponse.Success -> {
                            val distantEntries = response.value
                            val target = if (isExport) distantEntries else localEntries
                            val source = if (isExport) localEntries else distantEntries
                            val health = backupBuilder.checkHealth(source, target)
                            val stringRes = backupBuilder.getTextForHealthResult(health, isExport)
                            _uiState.update { it.copy(health = stringRes) }
                        }

                        is ApiResponse.Failure -> emitEvent(ImportExportEvent.UserFeedbackString(response.message))
                        is ApiResponse.UnknownError -> emitEvent(ImportExportEvent.UserFeedback(R.string.base_error))
                        is ApiResponse.UnauthorizedError -> emitEvent(ImportExportEvent.NavigateToLogin)
                        is ApiResponse.UnregisteredError -> Unit
                    }
                }
            } finally {
                endLoading()
            }
        }
    }

    fun fetchDistantBottleCount() {
        beginLoading()

        viewModelScope.launch(IO) {
            try {
                when (val response = accountRepository.getBottles()) {
                    is ApiResponse.Success -> {
                        val count = response.value.count { !it.consumed.toBoolean() }
                        _uiState.update { it.copy(distantBottleCount = count) }
                    }

                    is ApiResponse.Failure -> emitEvent(ImportExportEvent.UserFeedbackString(response.message))
                    is ApiResponse.UnknownError -> emitEvent(ImportExportEvent.UserFeedback(R.string.base_error))
                    is ApiResponse.UnauthorizedError -> emitEvent(ImportExportEvent.NavigateToLogin)
                    is ApiResponse.UnregisteredError -> Unit
                }
            } finally {
                endLoading()
            }
        }
    }

    fun fetchLocalBottleCount() {
        viewModelScope.launch(IO) {
            val count = bottleRepository.getAllBottlesNotLive().count { !it.consumed.toBoolean() }
            _uiState.update { it.copy(localBottleCount = count) }
        }
    }

    fun export() {
        if (uiState.value.isLoading) return

        workManager.cancelAllWorkByTag(UploadWorker.WORK_TAG)

        OneTimeWorkRequestBuilder<UploadWorker>()
            .addTag(UploadWorker.WORK_TAG)
            .setBackoffCriteria(BackoffPolicy.LINEAR, MIN_BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build().also {
                savedWorkRequestId = it.id.toString()
                workManager.enqueue(it)
            }
    }

    fun import() {
        if (uiState.value.isLoading) return

        workManager.cancelAllWorkByTag(DownloadWorker.WORK_TAG)

        OneTimeWorkRequestBuilder<DownloadWorker>()
            .addTag(DownloadWorker.WORK_TAG)
            .setBackoffCriteria(BackoffPolicy.LINEAR, MIN_BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build().also {
                savedWorkRequestId = it.id.toString()
                workManager.enqueue(it)
            }
    }

    fun pruneWorks() = workManager.pruneWork()

    fun autoBackupHealthCheck() {
        workManager.cancelAllWorkByTag(AutoUploadWorker.WORK_TAG_HEALTHCHECK)

        OneTimeWorkRequestBuilder<AutoUploadWorker>()
            .addTag(AutoUploadWorker.WORK_TAG_HEALTHCHECK)
            .setInputData(Data.Builder().putBoolean(WORK_DATA_HEALTHCHECK_ONLY, true).build())
            .build().also {
                savedHealthCheckWorkRequestId = it.id.toString()
                workManager.enqueue(it)
            }
    }

    fun enableAutoBackups() {
        cancelCurrentAutoBackup()

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .build()

        PeriodicWorkRequestBuilder<AutoUploadWorker>(AUTO_BACKUP_PERIODICITY_IN_DAYS, TimeUnit.DAYS)
            .addTag(AutoUploadWorker.WORK_TAG)
            .setInitialDelay(AUTO_BACKUP_INITIAL_DELAY_IN_HOURS, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build().also {
                savedAutoBackupWorkRequestId = it.id.toString()
                workManager.enqueue(it)
            }
    }

    fun cancelCurrentAutoBackup() {
        workManager.cancelAllWorkByTag(AutoUploadWorker.WORK_TAG)
    }

    fun cleanAccountDatabase() {
        workManager.cancelAllWorkByTag(PruneWorker.WORK_TAG)

        OneTimeWorkRequestBuilder<PruneWorker>()
            .addTag(PruneWorker.WORK_TAG)
            .setBackoffCriteria(BackoffPolicy.LINEAR, MIN_BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build().also {
                savedWorkRequestId = it.id.toString()
                workManager.enqueue(it)
            }
    }

    private fun beginLoading() {
        activeRequests.incrementAndGet()
        _uiState.update { it.copy(isLoading = true) }
    }

    private fun endLoading() {
        val isLoading = activeRequests.decrementAndGet() > 0
        _uiState.update { it.copy(isLoading = isLoading) }
    }

    private fun emitEvent(event: ImportExportEvent) {
        _event.trySend(event)
    }
}
