package com.pynb.app.ui.update

import com.pynb.app.domain.model.AppSettings
import com.pynb.app.domain.model.OtaReleaseInfo
import com.pynb.app.domain.model.OtaStatus
import com.pynb.app.domain.repository.OtaUpdateRepository
import com.pynb.app.domain.repository.SettingsRepository
import com.pynb.app.domain.usecase.CanPostOtaNotificationsUseCase
import com.pynb.app.domain.usecase.CancelOtaNotificationUseCase
import com.pynb.app.domain.usecase.CheckForOtaUpdateUseCase
import com.pynb.app.domain.usecase.DownloadOtaApkUseCase
import com.pynb.app.domain.usecase.GetInstalledVersionUseCase
import com.pynb.app.domain.usecase.NotifyOtaUpdateUseCase
import com.pynb.app.domain.usecase.ObserveOtaStatusUseCase
import com.pynb.app.domain.usecase.ObserveSettingsUseCase
import com.pynb.app.domain.usecase.SyncOtaScheduleUseCase
import com.pynb.app.domain.usecase.UpdateSettingsUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UpdatePromptViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val sampleRelease = OtaReleaseInfo(
        versionName = "1.2.0",
        tagName = "v1.2.0",
        releaseNotes = "Bug fixes and faster plots",
        apkDownloadUrl = "https://example.com/py-nb-1.2.0.apk",
        sizeBytes = 72_000_000L,
        expectedSha256 = null,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun autoCheckOpensPopupAndPostsNotificationForNewRelease() = runTest {
        val settingsRepo = FakeSettingsRepository(AppSettings(autoCheckOta = true, otaNotificationsEnabled = true))
        val otaRepo = FakeOtaRepository(
            nextCheckStatus = OtaStatus.UpdateAvailable(sampleRelease),
            notificationsAllowed = true,
        )
        val vm = buildViewModel(settingsRepo, otaRepo)

        advanceUntilIdle()

        assertTrue(vm.state.value.showUpdatePopup)
        assertEquals(listOf(sampleRelease), otaRepo.notifiedReleases)
        assertEquals("1.2.0", settingsRepo.settings.value.lastNotifiedOtaVersion)
        assertFalse(vm.state.value.showNotificationPermissionDialog)
        assertEquals(listOf(true), otaRepo.scheduleCalls)
    }

    @Test
    fun skippedVersionSuppressesAutoPopupAndNotificationUntilOpenedFromNotification() = runTest {
        val settingsRepo = FakeSettingsRepository(
            AppSettings(autoCheckOta = true, skippedOtaVersion = "1.2.0"),
        )
        val otaRepo = FakeOtaRepository(
            nextCheckStatus = OtaStatus.UpdateAvailable(sampleRelease),
            notificationsAllowed = true,
        )
        val vm = buildViewModel(settingsRepo, otaRepo)

        advanceUntilIdle()

        assertFalse(vm.state.value.showUpdatePopup)
        assertTrue(otaRepo.notifiedReleases.isEmpty())

        vm.onEvent(UpdatePromptUiEvent.OpenFromNotification)
        advanceUntilIdle()

        assertTrue(vm.state.value.showUpdatePopup)
        assertEquals(1, otaRepo.cancelCount)
    }

    @Test
    fun alreadyNotifiedVersionDoesNotSendDuplicateNotification() = runTest {
        val settingsRepo = FakeSettingsRepository(
            AppSettings(autoCheckOta = true, lastNotifiedOtaVersion = "1.2.0"),
        )
        val otaRepo = FakeOtaRepository(
            nextCheckStatus = OtaStatus.UpdateAvailable(sampleRelease),
            notificationsAllowed = true,
        )
        val vm = buildViewModel(settingsRepo, otaRepo)

        advanceUntilIdle()

        assertTrue(vm.state.value.showUpdatePopup)
        assertTrue(otaRepo.notifiedReleases.isEmpty())
    }

    @Test
    fun notificationPermissionPromptWaitsUntilUpdatePopupIsDismissed() = runTest {
        val settingsRepo = FakeSettingsRepository(
            AppSettings(
                autoCheckOta = true,
                otaNotificationsEnabled = true,
                notificationPermissionPrompted = false,
            ),
        )
        val otaRepo = FakeOtaRepository(
            nextCheckStatus = OtaStatus.UpdateAvailable(sampleRelease),
            notificationsAllowed = false,
        )
        val vm = buildViewModel(settingsRepo, otaRepo)

        advanceUntilIdle()

        assertTrue(vm.state.value.showUpdatePopup)
        assertFalse(vm.state.value.showNotificationPermissionDialog)

        vm.onEvent(UpdatePromptUiEvent.DismissUpdatePopup)
        advanceUntilIdle()

        assertFalse(vm.state.value.showUpdatePopup)
        assertTrue(vm.state.value.showNotificationPermissionDialog)

        vm.onEvent(UpdatePromptUiEvent.ConfirmNotificationPermissionPrompt)
        advanceUntilIdle()
        val effect = vm.effects.first()
        assertEquals(UpdatePromptUiEffect.RequestSystemNotificationPermission, effect)
        assertTrue(settingsRepo.settings.value.notificationPermissionPrompted)
        assertFalse(vm.state.value.showNotificationPermissionDialog)
    }

    @Test
    fun notificationPermissionPromptShowsWhenUpToDateAndDismissPersistsFlag() = runTest {
        val settingsRepo = FakeSettingsRepository(
            AppSettings(
                autoCheckOta = true,
                otaNotificationsEnabled = true,
                notificationPermissionPrompted = false,
            ),
        )
        val otaRepo = FakeOtaRepository(
            nextCheckStatus = OtaStatus.UpToDate("1.1.0"),
            notificationsAllowed = false,
        )
        val vm = buildViewModel(settingsRepo, otaRepo)

        advanceUntilIdle()

        assertTrue(vm.state.value.showNotificationPermissionDialog)

        vm.onEvent(UpdatePromptUiEvent.DismissNotificationPermissionPrompt)
        advanceUntilIdle()

        assertFalse(vm.state.value.showNotificationPermissionDialog)
        assertTrue(settingsRepo.settings.value.notificationPermissionPrompted)
    }

    @Test
    fun downloadWithoutInstallPermissionShowsPermissionDialogAndCanOpenSettingsOrDownloadAnyway() = runTest {
        val settingsRepo = FakeSettingsRepository(AppSettings(autoCheckOta = true))
        val otaRepo = FakeOtaRepository(
            nextCheckStatus = OtaStatus.UpdateAvailable(sampleRelease),
            notificationsAllowed = true,
            downloadApkPath = "/cache/updates/py-nb-update.apk",
        )
        val vm = buildViewModel(settingsRepo, otaRepo)
        advanceUntilIdle()

        vm.onEvent(UpdatePromptUiEvent.SyncPermissions(notificationsGranted = true, installGranted = false))
        vm.onEvent(UpdatePromptUiEvent.DownloadUpdate(sampleRelease))
        advanceUntilIdle()

        assertEquals(sampleRelease, vm.state.value.pendingInstallPermissionRelease)
        assertEquals(0, otaRepo.downloadCalls)

        vm.onEvent(UpdatePromptUiEvent.ConfirmOpenInstallPermissionSettings)
        advanceUntilIdle()
        val openSettingsEffect = vm.effects.first()
        assertEquals(UpdatePromptUiEffect.OpenInstallUnknownAppsSettings, openSettingsEffect)
        assertNull(vm.state.value.pendingInstallPermissionRelease)
        assertTrue(vm.state.value.showUpdatePopup)

        vm.onEvent(UpdatePromptUiEvent.DownloadAnywayWithoutInstallPermission(sampleRelease))
        advanceUntilIdle()

        assertEquals(1, otaRepo.downloadCalls)
        assertEquals(OtaStatus.ReadyToInstall("/cache/updates/py-nb-update.apk"), vm.state.value.otaStatus)
        assertTrue(vm.state.value.showUpdatePopup)
    }

    @Test
    fun downloadWithInstallPermissionEmitsInstallApkEffectOnCompletion() = runTest {
        val settingsRepo = FakeSettingsRepository(AppSettings(autoCheckOta = true))
        val otaRepo = FakeOtaRepository(
            nextCheckStatus = OtaStatus.UpdateAvailable(sampleRelease),
            notificationsAllowed = true,
            downloadApkPath = "/cache/updates/py-nb-update.apk",
        )
        val vm = buildViewModel(settingsRepo, otaRepo)
        advanceUntilIdle()

        vm.onEvent(UpdatePromptUiEvent.SyncPermissions(notificationsGranted = true, installGranted = true))
        vm.onEvent(UpdatePromptUiEvent.DownloadUpdate(sampleRelease))
        advanceUntilIdle()
        val effect = vm.effects.first()

        assertEquals(UpdatePromptUiEffect.InstallApk("/cache/updates/py-nb-update.apk"), effect)
        assertEquals(1, otaRepo.downloadCalls)
    }

    @Test
    fun grantingNotificationPermissionDoesNotNotifyForSkippedVersion() = runTest {
        val settingsRepo = FakeSettingsRepository(
            AppSettings(
                autoCheckOta = true,
                otaNotificationsEnabled = true,
                skippedOtaVersion = "1.2.0",
            ),
        )
        val otaRepo = FakeOtaRepository(
            nextCheckStatus = OtaStatus.UpdateAvailable(sampleRelease),
            notificationsAllowed = false,
        )
        val vm = buildViewModel(settingsRepo, otaRepo)
        advanceUntilIdle()

        vm.onEvent(UpdatePromptUiEvent.NotificationPermissionResult(granted = true))
        advanceUntilIdle()

        assertTrue(otaRepo.notifiedReleases.isEmpty())
    }

    @Test
    fun skipVersionPersistsAndCancelsNotification() = runTest {
        val settingsRepo = FakeSettingsRepository(AppSettings(autoCheckOta = true))
        val otaRepo = FakeOtaRepository(
            nextCheckStatus = OtaStatus.UpdateAvailable(sampleRelease),
            notificationsAllowed = true,
        )
        val vm = buildViewModel(settingsRepo, otaRepo)
        advanceUntilIdle()

        vm.onEvent(UpdatePromptUiEvent.SkipVersion("1.2.0"))
        advanceUntilIdle()

        assertEquals("1.2.0", settingsRepo.settings.value.skippedOtaVersion)
        assertFalse(vm.state.value.showUpdatePopup)
        assertEquals(1, otaRepo.cancelCount)
    }

    @Test
    fun autoCheckDisabledDoesNotCheckAndCancelsSchedule() = runTest {
        val settingsRepo = FakeSettingsRepository(AppSettings(autoCheckOta = false))
        val otaRepo = FakeOtaRepository(
            nextCheckStatus = OtaStatus.UpdateAvailable(sampleRelease),
            notificationsAllowed = false,
        )
        val vm = buildViewModel(settingsRepo, otaRepo)
        advanceUntilIdle()

        assertEquals(0, otaRepo.checkCalls)
        assertFalse(vm.state.value.showUpdatePopup)
        assertFalse(vm.state.value.showNotificationPermissionDialog)
        assertEquals(listOf(false), otaRepo.scheduleCalls)
    }

    @Test
    fun autoCheckSkipsWhenApkIsAlreadyReadyToInstall() = runTest {
        val settingsRepo = FakeSettingsRepository(AppSettings(autoCheckOta = true))
        val otaRepo = FakeOtaRepository(
            nextCheckStatus = OtaStatus.UpdateAvailable(sampleRelease),
            notificationsAllowed = true,
            initialStatus = OtaStatus.ReadyToInstall("/cache/updates/py-nb-update.apk"),
        )
        val vm = buildViewModel(settingsRepo, otaRepo)
        advanceUntilIdle()

        assertEquals(0, otaRepo.checkCalls)
        assertEquals(OtaStatus.ReadyToInstall("/cache/updates/py-nb-update.apk"), vm.state.value.otaStatus)
    }

    private fun buildViewModel(
        settingsRepo: FakeSettingsRepository,
        otaRepo: FakeOtaRepository,
    ) = UpdatePromptViewModel(
        observeSettings = ObserveSettingsUseCase(settingsRepo),
        updateSettings = UpdateSettingsUseCase(settingsRepo),
        observeOtaStatus = ObserveOtaStatusUseCase(otaRepo),
        getInstalledVersion = GetInstalledVersionUseCase(otaRepo),
        checkForOtaUpdate = CheckForOtaUpdateUseCase(otaRepo),
        downloadOtaApk = DownloadOtaApkUseCase(otaRepo),
        syncOtaSchedule = SyncOtaScheduleUseCase(otaRepo),
        canPostOtaNotifications = CanPostOtaNotificationsUseCase(otaRepo),
        notifyOtaUpdate = NotifyOtaUpdateUseCase(otaRepo),
        cancelOtaNotification = CancelOtaNotificationUseCase(otaRepo),
    )
}

private class FakeSettingsRepository(initial: AppSettings) : SettingsRepository {
    private val _settings = MutableStateFlow(initial)
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()
    override fun updateSettings(transform: (AppSettings) -> AppSettings) {
        _settings.update(transform)
    }
}

private class FakeOtaRepository(
    private val nextCheckStatus: OtaStatus,
    private val notificationsAllowed: Boolean,
    private val downloadApkPath: String = "/cache/updates/update.apk",
    initialStatus: OtaStatus = OtaStatus.Idle,
) : OtaUpdateRepository {
    private val _status = MutableStateFlow<OtaStatus>(initialStatus)
    override val status: StateFlow<OtaStatus> = _status.asStateFlow()

    val notifiedReleases = mutableListOf<OtaReleaseInfo>()
    val scheduleCalls = mutableListOf<Boolean>()
    var checkCalls = 0
    var downloadCalls = 0
    var cancelCount = 0

    override fun getInstalledVersionName(): String = "1.1.0"

    override suspend fun checkForUpdate(repoSlugOrManifestUrl: String): OtaStatus {
        checkCalls += 1
        _status.update { nextCheckStatus }
        return nextCheckStatus
    }

    override fun downloadUpdate(release: OtaReleaseInfo): Flow<OtaStatus> = flow {
        downloadCalls += 1
        val downloading = OtaStatus.Downloading(0.5f, 36_000_000L, 72_000_000L)
        _status.update { downloading }
        emit(downloading)
        val ready = OtaStatus.ReadyToInstall(downloadApkPath)
        _status.update { ready }
        emit(ready)
    }

    override fun syncBackgroundSchedule(enabled: Boolean) {
        scheduleCalls.add(enabled)
    }

    override fun canPostNotifications(): Boolean = notificationsAllowed

    override fun notifyUpdateAvailable(release: OtaReleaseInfo): Boolean {
        if (!notificationsAllowed) return false
        notifiedReleases.add(release)
        return true
    }

    override fun cancelUpdateNotification() {
        cancelCount += 1
    }
}
