package com.lambda.teguinjector.ui.navigation

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.example.R
import com.lambda.teguinjector.prefs.Prefs
import com.lambda.teguinjector.support.ReportConfig
import com.lambda.teguinjector.support.UPDATE_NOTIFICATION_CHANNEL
import com.lambda.teguinjector.support.UpdateNotificationAccess
import com.lambda.teguinjector.support.UpdateWatch
import com.lambda.teguinjector.ui.dashboard.DashboardActions
import com.lambda.teguinjector.ui.dashboard.DashboardEntry
import com.lambda.teguinjector.ui.dashboard.DashboardMotion
import com.lambda.teguinjector.ui.dashboard.DashboardScreen
import com.lambda.teguinjector.ui.dashboard.TweakAppPending
import com.lambda.teguinjector.ui.dashboard.TweakAppScreen
import com.lambda.teguinjector.ui.dashboard.dashboardModel
import com.lambda.teguinjector.ui.editor.ModularGlanceSheet
import com.lambda.teguinjector.ui.log.ModuleLogScreen
import com.lambda.teguinjector.ui.reload.ProgressSheet
import com.lambda.teguinjector.ui.reload.TargetsSheet
import com.lambda.teguinjector.ui.support.AboutActions
import com.lambda.teguinjector.ui.support.AboutScreen
import com.lambda.teguinjector.ui.support.ChangelogScreen
import com.lambda.teguinjector.ui.support.DateFormatSheet
import com.lambda.teguinjector.ui.support.LicensesScreen
import com.lambda.teguinjector.ui.support.ReportPhase
import com.lambda.teguinjector.ui.support.ReportSheet
import com.lambda.teguinjector.ui.support.ReportsSheet
import com.lambda.teguinjector.ui.support.SettingsActions
import com.lambda.teguinjector.ui.support.SettingsScreen
import com.lambda.teguinjector.ui.support.UpdateSheet
import com.lambda.teguinjector.ui.support.WhatsNewSheet
import com.lambda.teguinjector.ui.util.LocalReducedMotion
import com.lambda.teguinjector.ui.viewmodel.MainViewModel
import kotlinx.coroutines.flow.filterNotNull

private val SlideDistance = 30.dp
private const val ENTERING_SCREEN_ABOVE = 1f
private const val LEAVING_SCREEN_BELOW = -1f
private const val PREDICTIVE_INITIAL_SCALE = 0.95f
private const val PREDICTIVE_EXIT_SCALE = 0.9f
private val StaticTransition = EnterTransition.None togetherWith ExitTransition.None

@Composable
fun AppNavHost(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier,
) {
    DashboardMotion { AppNavigation(viewModel, modifier) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AppNavigation(
    viewModel: MainViewModel,
    modifier: Modifier,
) {
    val backStack = rememberNavBackStack(Destination.Dashboard)
    val sheetStrategy = remember { BottomSheetSceneStrategy<NavKey>() }
    val dashboard by viewModel.dashboard.collectAsStateWithLifecycle()
    val hideUnavailable by viewModel.hideUnavailable.collectAsStateWithLifecycle()
    val showPackages by viewModel.showPackages.collectAsStateWithLifecycle()
    val dashboardModel = dashboardModel(dashboard, hideUnavailable, showPackages)
    val useSystemFont by viewModel.useSystemFont.collectAsStateWithLifecycle()
    val dateStyle by viewModel.dateStyle.collectAsStateWithLifecycle()
    val targets by viewModel.reloadTargets.collectAsStateWithLifecycle()
    val run by viewModel.reload.collectAsStateWithLifecycle()
    val reloadOnToggle by viewModel.reloadOnToggle.collectAsStateWithLifecycle()
    val moduleLog by viewModel.moduleLog.collectAsStateWithLifecycle()
    val support by viewModel.supportState.collectAsStateWithLifecycle()
    val reportPreview by viewModel.reportPreview.collectAsStateWithLifecycle()
    val reportPhase by viewModel.reportPhase.collectAsStateWithLifecycle()
    val reportDrafts by viewModel.reportDrafts.collectAsStateWithLifecycle()
    val updatedNotice by viewModel.updatedNotice.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val install by viewModel.support.install.collectAsStateWithLifecycle()
    var handoffAttempt by rememberSaveable { mutableStateOf<Long?>(null) }
    val installHandoff =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            handoffAttempt?.let(viewModel.support::finishInstallHandoff)
            handoffAttempt = null
        }
    val activity = LocalActivity.current
    DisposableEffect(activity) {
        onDispose {
            if (activity?.isFinishing == true) {
                handoffAttempt?.let(viewModel.support::abandonInstallHandoff)
            }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.support.installHandoff.filterNotNull().collect {
                if (handoffAttempt != null) return@collect
                val handoff = viewModel.support.takeInstallHandoff() ?: return@collect
                handoffAttempt = handoff.attempt
                try {
                    installHandoff.launch(handoff.intent)
                } catch (e: ActivityNotFoundException) {
                    handoffAttempt = null
                    viewModel.support.installHandoffUnavailable(handoff.attempt, e.message)
                }
            }
        }
    }

    fun push(destination: NavKey) {
        if (backStack.lastOrNull() != destination) backStack.add(destination)
    }

    val updateRequested by viewModel.updateRequested.collectAsStateWithLifecycle()
    LaunchedEffect(updateRequested) {
        if (!updateRequested) return@LaunchedEffect
        viewModel.consumeUpdateRequest()
        push(Destination.Update)
    }

    fun openReport(destination: Destination.Report) {
        if (backStack.lastOrNull() is Destination.Report) return
        viewModel.openReport()
        backStack.add(destination)
    }
    val targetsOpen = backStack.lastOrNull() is Destination.Targets
    val actions =
        remember(viewModel, backStack) {
            DashboardActions(
                onToggle = viewModel::save,
                onSlide = viewModel::save,
                onRestart = viewModel::restart,
                onRefresh = {
                    viewModel.refreshPackages()
                    viewModel.refreshTargets()
                    viewModel.refreshModuleLog()
                },
                onOpen = { push(it) },
                onOpenApp = { push(Destination.TweakApp(it)) },
                onHotReload = {
                    when {
                        viewModel.reloadOnToggle.value -> viewModel.hotReloadAll()
                        viewModel.reloadCount.value > 0 -> viewModel.hotReloadPending()
                        else -> backStack.add(Destination.Targets)
                    }
                },
                onRetryUpdateReload = viewModel::retryUpdateReload,
                onToggleTargets = {
                    if (backStack.lastOrNull() is Destination.Targets) backStack.removeLastOrNull() else backStack.add(Destination.Targets)
                },
                onOpenSettings = { push(Destination.Settings) },
                onReport = { openReport(Destination.Report(tweak = it)) },
                onUpdate = { push(Destination.Update) },
                onLater = { viewModel.support.postponeUpdate(it) },
                onConsumeUpdateNotice = viewModel::consumeUpdatedNotice,
            )
        }
    var resumedBefore by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(viewModel) {
        if (resumedBefore) actions.onRefresh() else resumedBefore = true
        viewModel.onResumeSupport()
        onPauseOrDispose {}
    }
    val reducedMotion = LocalReducedMotion.current
    val slideDistance = with(LocalDensity.current) { SlideDistance.roundToPx() }
    val spatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>()
    val scaleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    val enterFromEnd = slideInHorizontally(spatialSpec) { slideDistance } + fadeIn(effectsSpec)
    val exitToStart = slideOutHorizontally(spatialSpec) { -slideDistance } + fadeOut(effectsSpec)
    val enterFromStart = slideInHorizontally(spatialSpec) { -slideDistance }
    val exitToEnd = slideOutHorizontally(spatialSpec) { slideDistance } + fadeOut(effectsSpec)
    val forward = (enterFromEnd togetherWith exitToStart).apply { targetContentZIndex = ENTERING_SCREEN_ABOVE }
    val back = (enterFromStart togetherWith exitToEnd).apply { targetContentZIndex = LEAVING_SCREEN_BELOW }
    val predictiveBack =
        (
            (enterFromStart + scaleIn(scaleSpec, PREDICTIVE_INITIAL_SCALE)) togetherWith
                (exitToEnd + scaleOut(scaleSpec, PREDICTIVE_EXIT_SCALE))
        ).apply { targetContentZIndex = LEAVING_SCREEN_BELOW }

    NavDisplay(
        modifier = modifier,
        backStack = backStack,
        onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
        sceneStrategies = listOf(sheetStrategy),
        transitionSpec = { if (reducedMotion) StaticTransition else forward },
        popTransitionSpec = { if (reducedMotion) StaticTransition else back },
        predictivePopTransitionSpec = { if (reducedMotion) StaticTransition else predictiveBack },
        entryProvider =
            entryProvider<NavKey> {
                entry<Destination.Dashboard> {
                    DashboardEntry {
                        DashboardScreen(
                            state = dashboard,
                            support = support,
                            updatedNotice = updatedNotice,
                            targetsOpen = targetsOpen,
                            model = dashboardModel,
                            actions = actions,
                            reloading = run?.done == false,
                            active = backStack.lastOrNull() == Destination.Dashboard,
                        )
                    }
                }
                entry<Destination.TweakApp> { destination ->
                    val section = dashboardModel.sections.firstOrNull { it.key == destination.key }
                    val onBack = { if (backStack.lastOrNull() == destination) backStack.removeLastOrNull() }
                    if (section != null) {
                        DashboardEntry {
                            TweakAppScreen(
                                section = section,
                                errors = dashboardModel.errors,
                                failing = dashboardModel.failing,
                                state = dashboard,
                                support = support,
                                targetsOpen = targetsOpen,
                                reloading = run?.done == false,
                                actions = actions,
                                onBack = onBack,
                                active = backStack.lastOrNull() == destination,
                            )
                        }
                    } else {
                        TweakAppPending(
                            state = dashboard,
                            support = support,
                            targetsOpen = targetsOpen,
                            reloading = run?.done == false,
                            actions = actions,
                            onBack = onBack,
                        )
                    }
                }
                entry<Destination.Targets>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
                    TargetsSheet(
                        targets = targets,
                        onDismiss = { backStack.removeLastOrNull() },
                        onHotReload = {
                            backStack.removeLastOrNull()
                            viewModel.hotReload(it)
                        },
                    )
                }
                entry<Destination.ModularGlanceEditor>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
                    val prefs = dashboard.prefs
                    ModularGlanceSheet(
                        mediaEnabled = prefs[Prefs.MODULAR_GLANCE_MEDIA],
                        statusEnabled = prefs[Prefs.MODULAR_GLANCE_STATUS],
                        customEnabled = prefs[Prefs.MODULAR_GLANCE_CUSTOM_ENABLED],
                        customText = prefs[Prefs.MODULAR_GLANCE_CUSTOM_TEXT],
                        onMediaChange = { viewModel.save(Prefs.MODULAR_GLANCE_MEDIA, it) },
                        onStatusChange = { viewModel.save(Prefs.MODULAR_GLANCE_STATUS, it) },
                        onCustomEnabledChange = { viewModel.save(Prefs.MODULAR_GLANCE_CUSTOM_ENABLED, it) },
                        onCustomTextChange = { viewModel.save(Prefs.MODULAR_GLANCE_CUSTOM_TEXT, it) },
                        onResetToDefault = { viewModel.resetToDefault(Prefs.MODULAR_GLANCE_LAYOUT) },
                    )
                }
                entry<Destination.Settings> {
                    val updateNotifications by viewModel.support.updateNotifications.collectAsStateWithLifecycle()
                    val updateNotificationScheduleFailed by
                        viewModel.support.updateNotificationScheduleFailed.collectAsStateWithLifecycle()
                    var notificationAccess by remember(context) { mutableStateOf(UpdateWatch.notificationAccess(context)) }
                    var notificationRequestUnsuccessful by rememberSaveable { mutableStateOf(false) }
                    LifecycleResumeEffect(context) {
                        notificationAccess = UpdateWatch.notificationAccess(context)
                        onPauseOrDispose { }
                    }
                    val notificationSettings =
                        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                            notificationAccess = UpdateWatch.notificationAccess(context)
                            if (notificationAccess == UpdateNotificationAccess.Allowed) {
                                notificationRequestUnsuccessful = false
                                viewModel.support.setUpdateNotifications(true)
                            }
                        }
                    val notificationPermission =
                        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                            notificationAccess = UpdateWatch.notificationAccess(context)
                            notificationRequestUnsuccessful = !granted
                            if (granted && notificationAccess == UpdateNotificationAccess.Allowed) {
                                viewModel.support.setUpdateNotifications(true)
                            }
                        }
                    val channelBlocked = notificationAccess == UpdateNotificationAccess.ChannelBlocked
                    SettingsScreen(
                        state = support,
                        updateNotifications = updateNotifications && notificationAccess == UpdateNotificationAccess.Allowed,
                        updateNotificationScheduleFailed = updateNotificationScheduleFailed,
                        updateNotificationChannelBlocked = channelBlocked,
                        showAppNotificationSettings =
                            notificationRequestUnsuccessful && notificationAccess == UpdateNotificationAccess.AppBlocked,
                        hideUnavailable = hideUnavailable,
                        showPackages = showPackages,
                        reloadOnToggle = reloadOnToggle,
                        dateStyle = dateStyle,
                        useSystemFont = useSystemFont,
                        actions =
                            SettingsActions(
                                onCheck = { viewModel.support.checkRelease(force = true) },
                                onUpdate = { push(Destination.Update) },
                                onSendReport = { openReport(Destination.Report()) },
                                onReports = { push(Destination.Reports) },
                                onAutoCheckUpdates = viewModel.support::setAutoCheckUpdates,
                                onUpdateNotifications = { enabled ->
                                    notificationAccess = UpdateWatch.notificationAccess(context)
                                    if (!enabled || notificationAccess == UpdateNotificationAccess.Allowed) {
                                        viewModel.support.setUpdateNotifications(enabled)
                                    } else if (notificationAccess == UpdateNotificationAccess.AppBlocked) {
                                        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                                            PackageManager.PERMISSION_GRANTED
                                        ) {
                                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            notificationRequestUnsuccessful = true
                                        }
                                    }
                                },
                                onOpenNotificationSettings = {
                                    if (channelBlocked) {
                                        context.startActivity(
                                            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                                .putExtra(Settings.EXTRA_CHANNEL_ID, UPDATE_NOTIFICATION_CHANNEL),
                                        )
                                    } else {
                                        notificationSettings.launch(
                                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                                        )
                                    }
                                },
                                onHideUnavailable = viewModel::setHideUnavailable,
                                onShowPackages = viewModel::setShowPackages,
                                onReloadOnToggle = viewModel::setReloadOnToggle,
                                onModuleLog = { push(Destination.ModuleLog) },
                                onUseSystemFont = viewModel::setUseSystemFont,
                                onDateFormat = { push(Destination.DateFormat) },
                                onAbout = { push(Destination.About) },
                            ),
                        onBack = { if (backStack.lastOrNull() == Destination.Settings) backStack.removeLastOrNull() },
                    )
                }
                entry<Destination.About> {
                    AboutScreen(
                        actions =
                            AboutActions(
                                onWhatsNew = { push(Destination.WhatsNew) },
                                onChangelog = { push(Destination.Changelog) },
                                onLicenses = { push(Destination.Licenses) },
                                onOpenUrl = uriHandler::openUri,
                            ),
                        onBack = { if (backStack.lastOrNull() == Destination.About) backStack.removeLastOrNull() },
                    )
                }
                entry<Destination.Report>(metadata = BottomSheetSceneStrategy.bottomSheet()) { destination ->
                    LaunchedEffect(destination) { if (reportPreview == null) viewModel.openReport() }
                    ReportSheet(
                        initialTweak = destination.tweak,
                        replyTo = destination.replyTo,
                        preview = reportPreview,
                        homeAppLabel = dashboard.homeApp?.takeIf { it.supported }?.label ?: stringResource(R.string.scope_launcher),
                        phase = reportPhase,
                        message = reportDrafts[destination.replyTo.orEmpty()].orEmpty(),
                        onMessageChange = { viewModel.saveReportDraft(destination.replyTo, it) },
                        onSend = { message, tweak -> viewModel.sendReport(message, tweak, destination.replyTo) },
                        onTryNow = { (reportPhase as? ReportPhase.Waiting)?.report?.let(viewModel::retryReport) },
                        onRequestRoot = viewModel::openReport,
                        onViewReports = {
                            backStack.remove(destination)
                            push(Destination.Reports)
                        },
                        onClose = { backStack.remove(destination) },
                    )
                }
                entry<Destination.Reports>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
                    ReportsSheet(
                        reports = support.reports,
                        onOpened = {
                            viewModel.support.refreshStatuses()
                            viewModel.support.markNotesSeen()
                        },
                        onReply = {
                            backStack.remove(Destination.Reports)
                            openReport(Destination.Report(tweak = it.tweak, replyTo = it.id))
                        },
                        onTryNow = { viewModel.support.retryWaiting() },
                        onOpenIssue = { uriHandler.openUri("https://github.com/${ReportConfig.repo}/issues/$it") },
                        onDelete = viewModel.support::delete,
                        onUndo = viewModel.support::restore,
                    )
                }
                entry<Destination.Update>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
                    val release = if (install.step.busy) install.release else support.available
                    if (release == null && !install.step.busy) {
                        LaunchedEffect(Unit) { backStack.remove(Destination.Update) }
                    } else {
                        UpdateSheet(
                            release = release,
                            fixes = support.fixesByLine,
                            install = install.step,
                            onInstall = { release?.let(viewModel.support::startInstall) },
                            onOpenRelease = {
                                val available = release ?: return@UpdateSheet
                                try {
                                    uriHandler.openUri(available.url)
                                } catch (_: IllegalArgumentException) {
                                    context
                                        .getSystemService(ClipboardManager::class.java)
                                        .setPrimaryClip(ClipData.newPlainText(available.versionName, available.url))
                                }
                            },
                        )
                    }
                }
                entry<Destination.WhatsNew>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
                    WhatsNewSheet(
                        onFullChangelog = {
                            backStack.remove(Destination.WhatsNew)
                            push(Destination.Changelog)
                        },
                        onClose = { backStack.remove(Destination.WhatsNew) },
                    )
                }
                entry<Destination.Changelog> {
                    ChangelogScreen(onBack = { if (backStack.size > 1) backStack.removeLastOrNull() })
                }
                entry<Destination.Licenses> {
                    LicensesScreen(onBack = { if (backStack.size > 1) backStack.removeLastOrNull() })
                }
                entry<Destination.DateFormat>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
                    DateFormatSheet(selected = dateStyle, onSelect = viewModel::setDateStyle)
                }
                entry<Destination.ModuleLog> {
                    ModuleLogScreen(
                        state = moduleLog,
                        onRefresh = viewModel::refreshModuleLog,
                        onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
                    )
                }
            },
    )
    run?.let { current ->
        val top = backStack.lastOrNull()
        val host = top is Destination.Dashboard || top is Destination.TweakApp || top is Destination.Targets
        if (current.quiet && current.succeeded) {
            LaunchedEffect(current) { viewModel.dismissHotReload() }
        } else if (host && (!current.quiet || current.done)) {
            ProgressSheet(current, onCancel = viewModel::cancelHotReload, onClose = viewModel::dismissHotReload)
        }
    }
}
