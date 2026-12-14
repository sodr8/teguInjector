package com.lambda.teguinjector.ui.support

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Balance
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.lambda.teguinjector.support.ReleaseCheck
import com.lambda.teguinjector.support.ReportConfig
import com.lambda.teguinjector.support.ReportStatus
import com.lambda.teguinjector.ui.component.COOKIE_SPIN_MS
import com.lambda.teguinjector.ui.component.DetailScaffold
import com.lambda.teguinjector.ui.component.FULL_TURN
import com.lambda.teguinjector.ui.component.PolygonRing
import com.lambda.teguinjector.ui.component.SectionGap
import com.lambda.teguinjector.ui.component.SectionHeader
import com.lambda.teguinjector.ui.component.Tile
import com.lambda.teguinjector.ui.component.TileGap
import com.lambda.teguinjector.ui.component.TileLeading
import com.lambda.teguinjector.ui.component.TileSwitch
import com.lambda.teguinjector.ui.component.TileText
import com.lambda.teguinjector.ui.component.readableGutter
import com.lambda.teguinjector.ui.component.tileShape
import com.lambda.teguinjector.ui.theme.AppText
import com.lambda.teguinjector.ui.util.DateStyle
import com.lambda.teguinjector.ui.util.LocalDateStyle
import com.lambda.teguinjector.ui.util.fadeResize
import java.time.LocalDate

private val ChevronSlot = 40.dp
private val CookieSize = 88.dp
private val EmblemSize = 56.dp
private val ConnectedButtonHeight = 52.dp
private val REPO_URL = "https://github.com/${ReportConfig.repo}"
private const val LICENSE = "GPL-3.0"

class SettingsActions(
    val onCheck: () -> Unit,
    val onUpdate: () -> Unit,
    val onSendReport: () -> Unit,
    val onReports: () -> Unit,
    val onAutoCheckUpdates: (Boolean) -> Unit,
    val onUpdateNotifications: (Boolean) -> Unit,
    val onOpenNotificationSettings: () -> Unit,
    val onHideUnavailable: (Boolean) -> Unit,
    val onShowPackages: (Boolean) -> Unit,
    val onReloadOnToggle: (Boolean) -> Unit,
    val onModuleLog: () -> Unit,
    val onUseSystemFont: (Boolean) -> Unit,
    val onDateFormat: () -> Unit,
    val onAbout: () -> Unit,
)

class AboutActions(
    val onWhatsNew: () -> Unit,
    val onChangelog: () -> Unit,
    val onLicenses: () -> Unit,
    val onOpenUrl: (String) -> Unit,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    state: SupportState,
    updateNotifications: Boolean,
    updateNotificationScheduleFailed: Boolean,
    updateNotificationChannelBlocked: Boolean,
    showAppNotificationSettings: Boolean,
    hideUnavailable: Boolean,
    showPackages: Boolean,
    reloadOnToggle: Boolean,
    dateStyle: DateStyle,
    useSystemFont: Boolean,
    actions: SettingsActions,
    onBack: () -> Unit,
) {
    DetailScaffold(
        title = stringResource(R.string.settings),
        onBack = onBack,
        contentPadding = PaddingValues(horizontal = readableGutter(), vertical = 16.dp),
    ) { padding ->
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)),
        ) {
            Group(stringResource(R.string.settings_updates), if (showAppNotificationSettings) 4 else 3) { index, shape ->
                when (index) {
                    0 -> {
                        VersionTile(state, shape, actions)
                    }

                    1 -> {
                        SwitchTile(
                            shape,
                            Icons.Outlined.Autorenew,
                            stringResource(R.string.auto_check_updates),
                            null,
                            state.autoCheckUpdates,
                            actions.onAutoCheckUpdates,
                        )
                    }

                    2 -> {
                        if (!updateNotificationChannelBlocked) {
                            SwitchTile(
                                shape,
                                Icons.Outlined.Notifications,
                                stringResource(R.string.update_notifications),
                                stringResource(
                                    if (updateNotificationScheduleFailed) {
                                        R.string.update_notifications_schedule_failed
                                    } else {
                                        R.string.update_notifications_summary
                                    },
                                ),
                                updateNotifications,
                                actions.onUpdateNotifications,
                            )
                        } else {
                            NotificationSettingsTile(shape, true, actions.onOpenNotificationSettings)
                        }
                    }

                    else -> {
                        NotificationSettingsTile(shape, updateNotificationChannelBlocked, actions.onOpenNotificationSettings)
                    }
                }
            }
            Spacer(Modifier.height(SectionGap))
            Group(stringResource(R.string.settings_display), 5) { index, shape ->
                when (index) {
                    0 -> {
                        SwitchTile(
                            shape,
                            Icons.Outlined.VisibilityOff,
                            stringResource(R.string.hide_unavailable),
                            stringResource(R.string.hide_unavailable_summary),
                            hideUnavailable,
                            actions.onHideUnavailable,
                        )
                    }

                    1 -> {
                        SwitchTile(
                            shape,
                            Icons.Outlined.Code,
                            stringResource(R.string.show_packages),
                            stringResource(R.string.show_packages_summary),
                            showPackages,
                            actions.onShowPackages,
                        )
                    }

                    2 -> {
                        SwitchTile(
                            shape,
                            Icons.Outlined.Refresh,
                            stringResource(R.string.reload_on_toggle),
                            stringResource(R.string.reload_on_toggle_summary),
                            reloadOnToggle,
                            actions.onReloadOnToggle,
                        )
                    }

                    3 -> {
                        SwitchTile(
                            shape,
                            Icons.Outlined.FontDownload,
                            stringResource(R.string.use_system_font),
                            null,
                            useSystemFont,
                            actions.onUseSystemFont,
                        )
                    }

                    else -> {
                        Tile(
                            shape = shape,
                            onClick = actions.onDateFormat,
                            modifier = Modifier.testTag("date_format_tile"),
                        ) {
                            TileLeading(Icons.Outlined.CalendarMonth)
                            TileText(stringResource(R.string.date_format), dateStyle.format(LocalDate.now()))
                            Chevron()
                        }
                    }
                }
            }
            Spacer(Modifier.height(SectionGap))
            Group(stringResource(R.string.settings_support), 3) { index, shape ->
                when (index) {
                    0 -> {
                        Tile(
                            shape = shape,
                            onClick = actions.onSendReport,
                            modifier = Modifier.testTag("send_report_tile"),
                        ) {
                            TileLeading(Icons.Outlined.BugReport)
                            TileText(stringResource(R.string.send_report), stringResource(R.string.send_report_summary))
                            Chevron()
                        }
                    }

                    1 -> {
                        ReportsTile(state, shape, actions.onReports)
                    }

                    else -> {
                        Tile(
                            shape = shape,
                            onClick = actions.onModuleLog,
                            modifier = Modifier.testTag("module_log_tile"),
                        ) {
                            TileLeading(Icons.AutoMirrored.Outlined.Notes)
                            TileText(stringResource(R.string.module_log))
                            Chevron()
                        }
                    }
                }
            }
            Spacer(Modifier.height(SectionGap))
            Group(stringResource(R.string.settings_about), 1) { _, shape ->
                LinkTile(
                    shape = shape,
                    icon = Icons.Outlined.Info,
                    title = stringResource(R.string.app_name),
                    summary = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    onClick = actions.onAbout,
                    supportingStyle = AppText.meta,
                    modifier = Modifier.testTag("about_tile"),
                )
            }
        }
    }
}

@Composable
private fun NotificationSettingsTile(
    shape: RoundedCornerShape,
    channelBlocked: Boolean,
    onClick: () -> Unit,
) {
    Tile(shape = shape, onClick = onClick) {
        TileLeading(Icons.Outlined.Notifications)
        TileText(
            stringResource(R.string.update_notifications_open_settings),
            if (channelBlocked) {
                stringResource(R.string.update_notifications_channel_blocked)
            } else {
                null
            },
        )
        Chevron()
    }
}

@Composable
fun AboutScreen(
    actions: AboutActions,
    onBack: () -> Unit,
) {
    DetailScaffold(
        title = stringResource(R.string.settings_about),
        onBack = onBack,
        contentPadding = PaddingValues(horizontal = readableGutter(), vertical = 16.dp),
    ) { padding ->
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)),
        ) {
            IdentityCard(tileShape(1, 0), actions.onOpenUrl)
            Spacer(Modifier.height(SectionGap))
            Group(null, 5) { index, shape ->
                when (index) {
                    0 -> {
                        LinkTile(
                            shape = shape,
                            icon = Icons.Outlined.NewReleases,
                            title = stringResource(R.string.whats_new),
                            summary = stringResource(R.string.whats_new_summary, BuildConfig.VERSION_NAME),
                            onClick = actions.onWhatsNew,
                            modifier = Modifier.testTag("whats_new_tile"),
                        )
                    }

                    1 -> {
                        LinkTile(
                            shape = shape,
                            icon = Icons.Outlined.History,
                            title = stringResource(R.string.changelog),
                            summary = stringResource(R.string.changelog_summary),
                            onClick = actions.onChangelog,
                            modifier = Modifier.testTag("changelog_tile"),
                        )
                    }

                    2 -> {
                        LinkTile(
                            shape = shape,
                            icon = ImageVector.vectorResource(R.drawable.ic_github_inset),
                            title = stringResource(R.string.source_code),
                            summary = ReportConfig.repo,
                            onClick = { actions.onOpenUrl(REPO_URL) },
                            external = true,
                            supportingStyle = AppText.meta,
                        )
                    }

                    3 -> {
                        LinkTile(
                            shape = shape,
                            icon = Icons.Outlined.Lightbulb,
                            title = stringResource(R.string.open_issue),
                            summary = stringResource(R.string.open_issue_summary),
                            onClick = { actions.onOpenUrl("$REPO_URL/issues/new/choose") },
                            external = true,
                        )
                    }

                    else -> {
                        LinkTile(
                            shape = shape,
                            icon = Icons.Outlined.Description,
                            title = stringResource(R.string.licenses),
                            summary = stringResource(R.string.licenses_summary),
                            onClick = actions.onLicenses,
                            modifier = Modifier.testTag("licenses_tile"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Group(
    title: String?,
    count: Int,
    content: @Composable (Int, RoundedCornerShape) -> Unit,
) {
    if (title != null) SectionHeader(title)
    Column(verticalArrangement = Arrangement.spacedBy(TileGap)) {
        repeat(count) { content(it, tileShape(count, it)) }
    }
}

@Composable
private fun SwitchTile(
    shape: RoundedCornerShape,
    icon: ImageVector,
    title: String,
    summary: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Tile(
        shape = shape,
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = Modifier.semantics { role = Role.Switch },
    ) {
        TileLeading(icon)
        TileText(title, summary)
        TileSwitch(checked)
    }
}

@Composable
private fun Chevron() {
    Box(Modifier.width(ChevronSlot), contentAlignment = Alignment.Center) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private enum class VersionAction { Update, Checking, Check, Retry }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VersionTile(
    state: SupportState,
    shape: RoundedCornerShape,
    actions: SettingsActions,
) {
    val release = state.release
    val available = state.available
    val haptic = LocalHapticFeedback.current
    var checkRequested by remember { mutableStateOf(false) }
    LaunchedEffect(release) {
        if (checkRequested && release !is ReleaseCheck.Checking) {
            checkRequested = false
            haptic.performHapticFeedback(if (release is ReleaseCheck.Failed) HapticFeedbackType.Reject else HapticFeedbackType.Confirm)
        }
    }
    val onCheck = {
        checkRequested = true
        actions.onCheck()
    }
    val hasUpdate = available != null
    val onClick = if (hasUpdate) actions.onUpdate else onCheck
    Tile(shape = shape, onClick = onClick) {
        TileLeading(if (hasUpdate) Icons.Outlined.NewReleases else Icons.Outlined.Verified)
        val supporting =
            when {
                available != null -> {
                    stringResource(R.string.update_available_short, available.versionName)
                }

                release is ReleaseCheck.Checking -> {
                    stringResource(R.string.update_checking)
                }

                release is ReleaseCheck.Failed -> {
                    release.lastCheckedAt?.let { stringResource(R.string.update_check_failed, LocalDateStyle.current.formatDateTime(it)) }
                        ?: stringResource(R.string.update_check_failed_never)
                }

                release is ReleaseCheck.Done -> {
                    stringResource(R.string.update_up_to_date, LocalDateStyle.current.formatDateTime(release.checkedAt))
                }

                else -> {
                    stringResource(R.string.update_never_checked)
                }
            }
        val failed = release is ReleaseCheck.Failed && !hasUpdate
        TileText(
            stringResource(R.string.settings_update_status),
            supporting,
            supportingColor =
                when {
                    failed -> MaterialTheme.colorScheme.error
                    hasUpdate -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
        )
        val action =
            when {
                hasUpdate -> VersionAction.Update
                release is ReleaseCheck.Checking -> VersionAction.Checking
                failed -> VersionAction.Retry
                else -> VersionAction.Check
            }
        val actionResize = fadeResize()
        AnimatedContent(
            targetState = action,
            transitionSpec = { actionResize },
            contentAlignment = Alignment.CenterEnd,
            label = "version-action",
        ) { target ->
            when (target) {
                VersionAction.Update -> {
                    FilledTonalButton(
                        onClick = actions.onUpdate,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.clearAndSetSemantics { },
                    ) {
                        Icon(
                            Icons.Outlined.Download,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.update))
                    }
                }

                VersionAction.Checking -> {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(32.dp)) }
                }

                VersionAction.Check, VersionAction.Retry -> {
                    IconButton(onClick = onCheck, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            if (target == VersionAction.Retry) Icons.Outlined.ErrorOutline else Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.update_check),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportsTile(
    state: SupportState,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
) {
    Tile(shape = shape, onClick = onClick, modifier = Modifier.testTag("reports_tile")) {
        TileLeading(Icons.Outlined.Inbox)
        val count =
            if (state.conversations.isEmpty()) {
                stringResource(R.string.reports_none)
            } else {
                pluralStringResource(R.plurals.reports_count, state.conversations.size, state.conversations.size)
            }
        val waiting = state.conversations.count { it.status == ReportStatus.NEED_INFO && !it.noteSeen }
        val reply = if (waiting > 0) pluralStringResource(R.plurals.reports_need_reply, waiting, waiting) else null
        val tertiary = MaterialTheme.colorScheme.tertiary
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.your_reports), style = AppText.tileTitle)
            Text(
                buildAnnotatedString {
                    append(count)
                    reply?.let {
                        append("  ")
                        withStyle(SpanStyle(color = tertiary, fontWeight = FontWeight.Medium)) { append(it) }
                    }
                },
                style = AppText.tileSupporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Chevron()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val CookiePolygons =
    listOf(
        MaterialShapes.Cookie9Sided,
        MaterialShapes.Cookie12Sided,
        MaterialShapes.Sunny,
        MaterialShapes.Cookie7Sided,
        MaterialShapes.Cookie6Sided,
    )

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun IdentityCard(
    shape: RoundedCornerShape,
    onOpenUrl: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = shape, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val rotation by rememberInfiniteTransition(label = "cookie").animateFloat(
                initialValue = 0f,
                targetValue = FULL_TURN,
                animationSpec = infiniteRepeatable(tween(COOKIE_SPIN_MS, easing = LinearEasing)),
                label = "rotation",
            )
            val haptic = LocalHapticFeedback.current
            val ring = remember { PolygonRing(CookiePolygons) }
            var cookieStep by rememberSaveable { mutableIntStateOf(0) }
            val cookieMorph by animateFloatAsState(
                targetValue = cookieStep.toFloat(),
                animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(),
                label = "cookieMorph",
            )
            val cookieColor = scheme.primary
            Box(
                Modifier.size(CookieSize).pointerInput(Unit) {
                    detectTapGestures {
                        cookieStep += 1
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationZ = rotation }
                        .drawBehind { ring.draw(this, cookieMorph, cookieColor) },
                )
                Image(
                    painterResource(R.drawable.ic_tegu_emblem),
                    contentDescription = null,
                    modifier = Modifier.size(EmblemSize),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmallEmphasized)
                Text(
                    stringResource(R.string.about_tagline),
                    style = AppText.tileSupporting,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(R.string.by_lambda),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(
                    onClick = { onOpenUrl("$REPO_URL/releases/tag/v${BuildConfig.VERSION_NAME}") },
                    label = { Text("v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = AppText.meta) },
                    leadingIcon = {
                        Icon(
                            Icons.Outlined.Sell,
                            contentDescription = null,
                            modifier = Modifier.size(AssistChipDefaults.IconSize),
                        )
                    },
                )
                AssistChip(
                    onClick = { onOpenUrl("$REPO_URL/blob/main/LICENSE") },
                    label = { Text(LICENSE, style = AppText.meta) },
                    leadingIcon = {
                        Icon(
                            Icons.Outlined.Balance,
                            contentDescription = null,
                            modifier = Modifier.size(AssistChipDefaults.IconSize),
                        )
                    },
                )
            }
            Button(
                onClick = { onOpenUrl(REPO_URL) },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = ConnectedButtonHeight).testTag("github_button"),
            ) {
                Icon(Icons.Outlined.StarOutline, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.star_on_github), style = AppText.button)
            }
        }
    }
}

@Composable
private fun LinkTile(
    shape: RoundedCornerShape,
    icon: ImageVector,
    title: String,
    summary: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    external: Boolean = false,
    supportingStyle: TextStyle = AppText.tileSupporting,
) {
    Tile(shape = shape, onClick = onClick, modifier = modifier) {
        TileLeading(icon)
        TileText(title, summary, supportingStyle = supportingStyle)
        if (external) {
            Box(Modifier.width(ChevronSlot), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Chevron()
        }
    }
}
