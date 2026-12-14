package com.lambda.teguinjector.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.BuildConfig
import com.example.R
import com.lambda.teguinjector.App
import com.lambda.teguinjector.ModuleConstants
import com.lambda.teguinjector.ModuleConstants.LAUNCHER_PACKAGES
import com.lambda.teguinjector.Target
import com.lambda.teguinjector.prefs.AppPrefs
import com.lambda.teguinjector.prefs.PrefSpec
import com.lambda.teguinjector.support.ACTION_INSTALL_UPDATE
import com.lambda.teguinjector.support.EXTRA_OPEN_UPDATE
import com.lambda.teguinjector.support.EXTRA_UPDATE_VERSION
import com.lambda.teguinjector.support.Framework
import com.lambda.teguinjector.support.LogArchive
import com.lambda.teguinjector.support.MissingTarget
import com.lambda.teguinjector.support.ReportBuilder
import com.lambda.teguinjector.support.ReportFacts
import com.lambda.teguinjector.support.ReportPreview
import com.lambda.teguinjector.support.RomCode
import com.lambda.teguinjector.support.SendResult
import com.lambda.teguinjector.support.SentReport
import com.lambda.teguinjector.ui.dashboard.DashboardState
import com.lambda.teguinjector.ui.dashboard.HookedPackages
import com.lambda.teguinjector.ui.dashboard.TweakGroup
import com.lambda.teguinjector.ui.dashboard.reloadTargetsOf
import com.lambda.teguinjector.ui.dashboard.restartOnChange
import com.lambda.teguinjector.ui.dashboard.tweakUis
import com.lambda.teguinjector.ui.log.InstallError
import com.lambda.teguinjector.ui.log.ModuleLogState
import com.lambda.teguinjector.ui.log.deriveErrorLines
import com.lambda.teguinjector.ui.log.deriveErrors
import com.lambda.teguinjector.ui.log.installFailureBodies
import com.lambda.teguinjector.ui.log.isReportableMissingTarget
import com.lambda.teguinjector.ui.log.isRootSleepFailure
import com.lambda.teguinjector.ui.log.parseModuleLog
import com.lambda.teguinjector.ui.log.skippedInstalls
import com.lambda.teguinjector.ui.reload.HotReloadRunner
import com.lambda.teguinjector.ui.reload.ReloadRun
import com.lambda.teguinjector.ui.support.ReportPhase
import com.lambda.teguinjector.ui.support.SupportState
import com.lambda.teguinjector.ui.util.DateStyle
import com.lambda.teguinjector.ui.util.Root
import com.lambda.teguinjector.util.detail
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val AUTO_RELOAD_DELAY_MS = 1_000L
private const val PREFS_SUBSCRIPTION_TIMEOUT_MS = 5_000L
private const val RESTART_POLLS = 10
private const val RESTART_POLL_MS = 500L
private const val UPDATE_TARGET_POLL_MS = 500L
private const val UPDATE_TARGET_TIMEOUT_MS = 8_000L

data class HomeApp(
    val packageName: String,
    val label: String,
    val supported: Boolean,
    val loaded: Boolean,
)

class UpdateNotice(
    val retryTargets: List<UpdateNoticeTarget>,
    internal val service: XposedService,
)

class UpdateNoticeTarget(
    val label: String,
    val olderVersionCode: Long?,
    internal val target: HookedTarget,
)

private data class TargetProcess(
    val pid: Int,
    val uid: Int,
    val name: String,
)

private val HookedTarget.process: TargetProcess get() = TargetProcess(pid, uid, processName)

private val HookedTarget.olderVersionCode: Long?
    get() = loadedVersionCode.takeIf { it in 1 until BuildConfig.VERSION_CODE.toLong() }

private val HookedTarget.needsUpdateReload: Boolean
    get() = state != HookedTarget.State.RELOADING && (olderVersionCode != null || state == HookedTarget.State.FAILED)

private val HookedTarget.hasUpdateReloadResult: Boolean
    get() = loadedVersionCode == BuildConfig.VERSION_CODE.toLong() || state == HookedTarget.State.FAILED

class MainViewModel(
    application: Application,
    @Suppress("unused") private val savedState: SavedStateHandle,
) : AndroidViewModel(application) {
    private val app = App.from(application)
    private val reloadRunner = HotReloadRunner(viewModelScope, application.filesDir)
    val support = app.support
    private val logArchive = LogArchive(application.filesDir)
    private val logLock = Mutex()

    @Volatile private var rawLog: List<String>? = null

    @Volatile private var installFailures: Map<String, Map<String, String>> = emptyMap()

    val prefs: StateFlow<AppPrefs> =
        app.prefs.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(PREFS_SUBSCRIPTION_TIMEOUT_MS), app.prefs.snapshot())

    val bound: StateFlow<Boolean> =
        app.service.map { it != null }.stateIn(viewModelScope, SharingStarted.Eagerly, app.service.value != null)

    val everBound: StateFlow<Boolean> = app.everBound
    val hideUnavailable: StateFlow<Boolean> = app.hideUnavailable

    fun setHideUnavailable(hide: Boolean) = app.setHideUnavailable(hide)

    val showPackages: StateFlow<Boolean> = app.showPackages

    fun setShowPackages(show: Boolean) = app.setShowPackages(show)

    val reloadOnToggle: StateFlow<Boolean> = app.reloadOnToggle

    fun setReloadOnToggle(enabled: Boolean) = app.setReloadOnToggle(enabled)

    val useSystemFont: StateFlow<Boolean> = app.useSystemFont

    fun setUseSystemFont(enabled: Boolean) = app.setUseSystemFont(enabled)

    val dateStyle: StateFlow<DateStyle> = app.dateStyle

    fun setDateStyle(style: DateStyle) = app.setDateStyle(style)

    private val targets = MutableStateFlow<List<HookedTarget>>(emptyList())
    private val scopedPackages = MutableStateFlow<Set<String>?>(null)

    private fun targetRank(target: HookedTarget): Int =
        when {
            target.processName == SYSTEM_PROCESS -> 0
            target.processName.startsWith(ModuleConstants.SYSTEMUI_PACKAGE) -> 1
            else -> 2
        }

    private fun HookedTarget.target(): Target? =
        Target.of(processName, systemServer = uid == Process.SYSTEM_UID && processName == SYSTEM_PROCESS)

    private fun HookedTarget.hasTarget(): Boolean = target() != null

    private fun List<HookedTarget>.inReloadOrder(): List<HookedTarget> = sortedWith(compareBy(::targetRank, HookedTarget::getProcessName))

    val reloadTargets: StateFlow<List<HookedTarget>> =
        targets
            .map { it.inReloadOrder() }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val pendingTargets = MutableStateFlow<Set<Target>>(emptySet())

    private fun List<HookedTarget>.needingReload(pending: Set<Target>): List<HookedTarget> =
        filter { it.state == HookedTarget.State.STALE || it.target() in pending }

    val reloadCount: StateFlow<Int> =
        combine(reloadTargets, pendingTargets) { list, pending -> list.needingReload(pending).size }
            .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    private var autoReloadJob: Job? = null

    val reload: StateFlow<ReloadRun?> = reloadRunner.state

    val homeApp: StateFlow<HomeApp?> =
        targets
            .map(::resolveHomeApp)
            .flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.Eagerly, resolveHomeApp(emptyList()))

    private val packageRefresh = MutableStateFlow(0)

    private val hookedPackages: StateFlow<Map<TweakGroup, HookedPackages>> =
        combine(scopedPackages, targets, homeApp, packageRefresh) { scope, targets, home, _ ->
            resolveHookedPackages(scope, targets.mapTo(mutableSetOf()) { it.processName.substringBefore(':') }, home)
        }.flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.Eagerly, fixedPackages)

    private fun resolveHomeApp(targets: List<HookedTarget>): HomeApp? {
        val pm = getApplication<Application>().packageManager
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved =
            runCatching { pm.resolveActivity(home, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())) }
                .getOrNull() ?: return null
        val packageName = resolved.activityInfo?.packageName ?: return null
        return HomeApp(
            packageName = packageName,
            label = resolved.loadLabel(pm).toString().ifBlank { label(packageName).ifBlank { packageName } },
            supported = packageName in LAUNCHER_PACKAGES,
            loaded = targets.any { it.processName == packageName },
        )
    }

    private val _updateRequested = MutableStateFlow(false)
    val updateRequested: StateFlow<Boolean> = _updateRequested.asStateFlow()

    fun handleUpdateIntent(intent: Intent) {
        if (!intent.getBooleanExtra(EXTRA_OPEN_UPDATE, false)) return
        val versionCode = intent.getIntExtra(EXTRA_UPDATE_VERSION, 0)
        app.support.clearUpdateNotification(versionCode)
        _updateRequested.value = true
        if (intent.action == ACTION_INSTALL_UPDATE) {
            app.support.release.value.known
                ?.takeIf { it.newer && it.versionCode == versionCode }
                ?.let(app.support::startInstall)
        }
    }

    fun consumeUpdateRequest() {
        _updateRequested.value = false
    }

    private val _moduleLog = MutableStateFlow(ModuleLogState())
    val moduleLog: StateFlow<ModuleLogState> = _moduleLog.asStateFlow()

    private val _errors = MutableStateFlow<Map<String, InstallError>>(emptyMap())
    val errors: StateFlow<Map<String, InstallError>> = _errors.asStateFlow()
    private val errorLines = MutableStateFlow<Map<String, String>>(emptyMap())

    val dashboard: StateFlow<DashboardState> =
        combine(
            combine(prefs, bound, everBound) { prefs, bound, everBound -> Triple(prefs, bound, everBound) },
            reloadCount,
            combine(errors, errorLines) { errors, lines -> errors to lines },
            combine(homeApp, hookedPackages) { home, packages -> home to packages },
            moduleLog,
        ) { (prefs, bound, everBound), reloadCount, (errors, errorLines), (homeApp, packages), log ->
            DashboardState(prefs, bound, everBound, reloadCount, errors, errorLines, homeApp, packages, log.denied)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(PREFS_SUBSCRIPTION_TIMEOUT_MS),
            DashboardState(
                prefs.value,
                bound.value,
                everBound.value,
                reloadCount.value,
                errors.value,
                errorLines.value,
                homeApp.value,
                hookedPackages.value,
                false,
            ),
        )

    private fun frameworkLabel(): String? =
        app.service.value?.let { service ->
            val version = Regex("""^\S+(?: \(\d+\))?""").find(service.frameworkVersion)?.value ?: service.frameworkVersion
            "${service.frameworkName} $version\nAPI ${service.apiVersion}"
        }

    val supportState: StateFlow<SupportState> =
        combine(
            support.release,
            support.reports,
            support.autoCheckUpdates,
            support.postponedVersion,
            bound,
        ) { release, reports, autoCheck, postponed, _ ->
            SupportState(release, reports, autoCheck, postponed, frameworkLabel())
        }.stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            SupportState(
                support.release.value,
                support.reports.value,
                support.autoCheckUpdates.value,
                support.postponedVersion.value,
                null,
            ),
        )

    private val _updatedNotice = MutableStateFlow<UpdateNotice?>(null)
    val updatedNotice: StateFlow<UpdateNotice?> = _updatedNotice.asStateFlow()

    fun consumeUpdatedNotice(): Boolean {
        _updatedNotice.value = null
        return support.consumeUpdateNotice()
    }

    private suspend fun announceUpdate(service: XposedService) {
        _updatedNotice.update { notice -> notice?.takeIf { it.service === service } }
        if (_updatedNotice.value != null || !support.updateNoticePending) return
        val settledTargets = awaitUpdateTargets(service)
        val retryTargets =
            withContext(Dispatchers.IO) {
                settledTargets.filter { it.needsUpdateReload }.map { target ->
                    val name =
                        if (target.processName == SYSTEM_PROCESS) {
                            app.getString(R.string.scope_system)
                        } else {
                            label(target.processName.substringBefore(':'))
                        }
                    UpdateNoticeTarget(name, target.olderVersionCode, target)
                }
            }
        if (app.service.value !== service || !support.updateNoticePending) return
        targets.value = settledTargets
        _updatedNotice.value = UpdateNotice(retryTargets, service)
    }

    private suspend fun awaitUpdateTargets(service: XposedService): List<HookedTarget> {
        val deadline = SystemClock.elapsedRealtime() + UPDATE_TARGET_TIMEOUT_MS
        while (true) {
            val runningTargets = withContext(Dispatchers.IO) { readTargets(service) }
            val remaining = deadline - SystemClock.elapsedRealtime()
            if (runningTargets != null && runningTargets.none { it.state == HookedTarget.State.RELOADING } &&
                (remaining <= 0 || runningTargets.all { it.hasUpdateReloadResult })
            ) {
                return runningTargets
            }
            delay(if (remaining > 0) minOf(UPDATE_TARGET_POLL_MS, remaining) else UPDATE_TARGET_POLL_MS)
        }
    }

    fun reportFacts(): ReportFacts {
        val service = app.service.value
        val log = _moduleLog.value
        val failures = installFailures
        val errors = deriveErrors(failures)
        val prefsNow = prefs.value
        val skipped = skippedInstalls(failures)
        val missesByProcess =
            failures.mapValues { (_, outcomes) ->
                outcomes.filterValues(::isReportableMissingTarget)
            }
        val missing =
            missesByProcess.values
                .flatMap { procFailures ->
                    procFailures.map { (tweak, body) ->
                        MissingTarget(
                            tweak,
                            logField(body, "member")?.trim('"')?.substringAfterLast('.')?.substringAfterLast(' '),
                            logField(body, "reason"),
                        )
                    }
                }.distinctBy { it.tweak }
        val (romCodes, unreadableRomCodes) =
            romCodes(missesByProcess.mapValues { (_, misses) -> misses.keys })
        val installDiagnosticLines =
            failures.flatMap { (process, procFailures) ->
                procFailures.values.map { "install diagnostic proc=$process version=${BuildConfig.VERSION_CODE} $it" }
            }
        return ReportFacts(
            framework = service?.let { Framework(it.frameworkName, it.frameworkVersion, it.apiVersion) },
            rootDenied = log.denied,
            rootSleepFailed = errorLines.value.filterValues(::isRootSleepFailure).keys,
            logLines = rawLog?.plus(installDiagnosticLines),
            tweaks =
                tweakUis.associate {
                    it.key to
                        when {
                            it.prefs.none { pref -> prefsNow[pref] } -> "off"
                            it.key in errors && it.key !in skipped -> "miss"
                            it.key in errorLines.value -> "error"
                            it.key in skipped -> "skip"
                            else -> "ok"
                        }
                },
            missing = missing,
            packages =
                targets.value
                    .map {
                        it.processName.substringBefore(':')
                    }.toSet() + ModuleConstants.SYSTEMUI_PACKAGE - SYSTEM_PROCESS,
            romCodes = romCodes,
            unreadableRomCodes = unreadableRomCodes,
        )
    }

    private fun romCodes(missesByProcess: Map<String, Set<String>>): Pair<Map<String, RomCode>, Map<String, String>> {
        if (!RomCode.wanted) return emptyMap<String, RomCode>() to emptyMap()
        val detectedKinds = mutableMapOf<String, MutableSet<String>>()
        for ((process, tweaks) in missesByProcess) {
            val kind =
                when (process.substringBefore(':')) {
                    ModuleConstants.SYSTEMUI_PACKAGE -> RomCode.SYSTEMUI
                    SYSTEM_PROCESS -> RomCode.SERVICES
                    else -> continue
                }
            tweaks.forEach { detectedKinds.getOrPut(it, ::mutableSetOf).add(kind) }
        }
        val kindsByTweak =
            tweakUis
                .mapNotNull { tweak ->
                    val groupKind =
                        when (tweak.group) {
                            TweakGroup.SYSTEM_UI -> RomCode.SYSTEMUI
                            TweakGroup.SYSTEM -> RomCode.SERVICES
                            else -> null
                        }
                    val detected = detectedKinds[tweak.key].orEmpty()
                    val kind = groupKind?.takeIf(detected::contains) ?: detected.firstOrNull() ?: groupKind
                    kind?.let { tweak.key to it }
                }.toMap()
        val codeByKind =
            kindsByTweak.values.toSet().associateWith { kind ->
                runCatching { RomCode.find(getApplication(), kind) }
                    .onFailure { Log.w(ModuleConstants.LOG_TAG, "rom code unreadable kind=$kind reason=${it.detail()}") }
                    .getOrNull()
            }
        val codes = mutableMapOf<String, RomCode>()
        val unreadable = mutableMapOf<String, String>()
        for ((tweak, kind) in kindsByTweak) {
            val code = codeByKind[kind]
            if (code == null) unreadable[tweak] = kind else codes[tweak] = code
        }
        return codes to unreadable
    }

    private fun logField(
        body: String,
        key: String,
    ): String? = Regex("""\b$key=("[^"]*"|\S+)""").find(body)?.groupValues?.get(1)

    private val _reportPreview = MutableStateFlow<ReportPreview?>(null)
    val reportPreview: StateFlow<ReportPreview?> = _reportPreview.asStateFlow()

    private val _reportPhase = MutableStateFlow<ReportPhase>(ReportPhase.Compose)
    val reportPhase: StateFlow<ReportPhase> = _reportPhase.asStateFlow()

    private var reportJob: Job? = null

    private val _reportDrafts = MutableStateFlow<Map<String, String>>(emptyMap())
    val reportDrafts: StateFlow<Map<String, String>> = _reportDrafts.asStateFlow()

    fun saveReportDraft(
        replyTo: String?,
        message: String,
    ) {
        _reportDrafts.update { it + (replyTo.orEmpty() to message) }
    }

    fun openReport() {
        reportJob?.cancel()
        _reportPhase.value = ReportPhase.Compose
        _reportPreview.value = null
        reportJob =
            viewModelScope.launch(Dispatchers.IO) {
                val facts =
                    logLock.withLock {
                        loadModuleLog()
                        reportFacts()
                    }
                _reportPreview.value = ReportBuilder.preview(facts)
            }
    }

    fun retryReport(report: SentReport) {
        reportJob?.cancel()
        _reportPhase.value = ReportPhase.Sending
        reportJob = viewModelScope.launch(Dispatchers.IO) { showSendResult(support.resend(report)) }
    }

    private fun CoroutineScope.showSendResult(result: SendResult) {
        if (!isActive) return
        _reportPhase.value =
            when (result) {
                is SendResult.Sent -> ReportPhase.Sent(result.report)
                is SendResult.Waiting -> ReportPhase.Waiting(result.report)
                is SendResult.Rejected -> ReportPhase.Rejected(result.reason)
            }
    }

    fun sendReport(
        message: String,
        tweak: String?,
        replyTo: String?,
    ) {
        val preview = _reportPreview.value ?: return
        _reportPhase.value = ReportPhase.Sending
        reportJob =
            viewModelScope.launch(Dispatchers.IO) {
                val result =
                    runCatching {
                        support.send(
                            ReportBuilder.encrypt(getApplication(), preview, message, tweak, replyTo, support.noteKeyFor(replyTo)),
                            message,
                            tweak,
                            replyTo,
                        )
                    }.onFailure { Log.e(ModuleConstants.LOG_TAG, "report failed reason=${it.detail()}", it) }
                        .getOrElse { SendResult.Rejected(it.message ?: it.javaClass.simpleName) }
                if (result !is SendResult.Rejected) _reportDrafts.update { it - replyTo.orEmpty() }
                showSendResult(result)
            }
    }

    fun onResumeSupport() {
        support.checkRelease(force = false)
        support.refreshStatuses()
        support.retryWaiting()
    }

    init {
        refreshModuleLog()
        viewModelScope.launch {
            app.service.collectLatest { service ->
                if (service == null) {
                    scopedPackages.value = null
                    targets.value = emptyList()
                    _updatedNotice.value = null
                    reloadRunner.onServiceDied()
                } else {
                    refreshTargets()
                    announceUpdate(service)
                }
            }
        }
    }

    fun refreshPackages() {
        packageRefresh.update { it + 1 }
    }

    fun refreshTargets() {
        val service = app.service.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val read = readTargets(service)
            targets.value = read.orEmpty()
            scopedPackages.value =
                read?.let {
                    runCatching { service.scope.toSet() }
                        .onFailure { Log.w(ModuleConstants.LOG_TAG, "getScope failed reason=${it.detail()}", it) }
                        .getOrNull()
                }
        }
    }

    private fun readTargets(service: XposedService): List<HookedTarget>? =
        runCatching { service.runningTargets.filter { it.hasTarget() } }
            .onFailure { Log.w(ModuleConstants.LOG_TAG, "getRunningTargets failed reason=${it.detail()}", it) }
            .getOrNull()

    fun refreshModuleLog() {
        viewModelScope.launch(Dispatchers.IO) { logLock.withLock { loadModuleLog() } }
    }

    private fun loadModuleLog() {
        _moduleLog.update { it.copy(loading = true) }
        when (val read = runCatching { Root.readModuleLog() }.getOrElse { Root.LogRead.Denied }) {
            Root.LogRead.Denied -> {
                rawLog = null
                _moduleLog.value = ModuleLogState(loading = false, denied = true)
                installFailures = emptyMap()
                _errors.value = emptyMap()
                errorLines.value = emptyMap()
            }

            is Root.LogRead.Lines -> {
                val lines = logArchive.merge(read.lines)
                rawLog = lines
                val entries = parseModuleLog(lines, read.processes)
                _moduleLog.value = ModuleLogState(loading = false, entries = entries)
                val current = parseModuleLog(read.lines, read.processes)
                installFailures = installFailureBodies(entries, read.installDiagnostics)
                _errors.value = deriveErrors(installFailures)
                errorLines.value = deriveErrorLines(current, read.processes.keys)
            }
        }
    }

    fun hotReload(selected: List<HookedTarget>) {
        val service = app.service.value ?: return
        if (reloadRunner.start(service, selected)) pendingTargets.update { it - selected.mapNotNull { target -> target.target() }.toSet() }
    }

    fun hotReloadPending() {
        autoReloadJob?.cancel()
        viewModelScope.launch { startPendingReload(quiet = false) }
    }

    fun hotReloadAll() = hotReload(reloadTargets.value)

    private suspend fun startPendingReload(quiet: Boolean) {
        val service = app.service.value ?: return
        val running = withContext(Dispatchers.IO) { readTargets(service) } ?: return
        targets.value = running
        val queue = running.inReloadOrder().needingReload(pendingTargets.value)
        if (queue.isEmpty() || reloadRunner.start(service, queue, quiet)) pendingTargets.value = emptySet()
    }

    private fun markPending(changed: Set<Target>) {
        if (changed.isEmpty()) return
        pendingTargets.update { it + changed }
        if (!reloadOnToggle.value) return
        autoReloadJob?.cancel()
        autoReloadJob =
            viewModelScope.launch {
                delay(AUTO_RELOAD_DELAY_MS)
                reloadRunner.state.first { it == null || it.done }
                startPendingReload(quiet = true)
            }
    }

    fun retryUpdateReload(notice: UpdateNotice) {
        val service = notice.service
        viewModelScope.launch {
            if (app.service.value !== service) return@launch
            val runningTargets = withContext(Dispatchers.IO) { readTargets(service) } ?: return@launch
            val retryProcesses = runningTargets.filter { it.needsUpdateReload }.mapTo(mutableSetOf()) { it.process }
            val retryTargets = notice.retryTargets.map { it.target }.filter { it.process in retryProcesses }
            if (app.service.value === service && retryTargets.isNotEmpty()) reloadRunner.start(service, retryTargets)
        }
    }

    fun cancelHotReload() = reloadRunner.cancel()

    fun dismissHotReload() {
        reloadRunner.dismiss()
        refreshTargets()
        refreshModuleLog()
    }

    fun <T : Any> save(
        pref: PrefSpec<T>,
        value: T,
    ) {
        commit(pref, value)
    }

    fun resetToDefault(prefs: List<PrefSpec<*>>) {
        prefs.forEach { commitDefault(it) }
    }

    private fun <T : Any> commitDefault(pref: PrefSpec<T>) = commit(pref, pref.default)

    private fun <T : Any> commit(
        pref: PrefSpec<T>,
        value: T,
    ) {
        app.prefs.save(pref, value)
        val restart = restartOnChange[pref]
        if (restart != null) restartApps(restart) else markPending(reloadTargetsOf(pref))
    }

    fun restartApps(packages: Set<String>) {
        viewModelScope.launch {
            val stopped = withContext(Dispatchers.IO) { runCatching { Root.forceStop(packages) }.getOrNull() }
            announceForceStop(stopped)
            repeat(RESTART_POLLS) {
                delay(RESTART_POLL_MS)
                refreshTargets()
                if (stopped.isNullOrEmpty() || targets.value.any { it.processName.substringBefore(':') in stopped }) return@launch
            }
        }
    }

    private fun announceForceStop(stopped: List<String>?) {
        val context = getApplication<Application>()
        val text =
            when {
                stopped == null -> {
                    refreshModuleLog()
                    context.getString(R.string.root_denied)
                }

                stopped.isEmpty() -> {
                    return
                }

                else -> {
                    context.getString(R.string.force_stopped, stopped.joinToString(" and ", transform = ::label))
                }
            }
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    private fun label(packageName: String): String {
        val pm = getApplication<Application>().packageManager
        return runCatching { pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString() }
            .getOrDefault(packageName)
    }

    fun restart() = Process.killProcess(Process.myPid())

    companion object {
        val Factory: ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val savedStateExtras = MutableCreationExtras(this).apply { this[DEFAULT_ARGS_KEY] = Bundle.EMPTY }
                    MainViewModel(
                        this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!,
                        savedStateExtras.createSavedStateHandle(),
                    )
                }
            }
    }
}
