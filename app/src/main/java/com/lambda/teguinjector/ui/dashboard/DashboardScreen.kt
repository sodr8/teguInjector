package com.lambda.teguinjector.ui.dashboard

import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.lambda.teguinjector.ui.component.SectionGap
import com.lambda.teguinjector.ui.component.sectionHeader
import com.lambda.teguinjector.ui.component.versionLabel
import com.lambda.teguinjector.ui.navigation.Destination
import com.lambda.teguinjector.ui.support.SupportState
import com.lambda.teguinjector.ui.support.UpdateCard
import com.lambda.teguinjector.ui.theme.AppText
import com.lambda.teguinjector.ui.util.LocalReducedMotion
import com.lambda.teguinjector.ui.viewmodel.UpdateNotice
import com.lambda.teguinjector.ui.viewmodel.UpdateNoticeTarget
import kotlinx.coroutines.launch

@Composable
private fun updateNoticeText(targets: List<UpdateNoticeTarget>): String {
    if (targets.isEmpty()) return stringResource(R.string.updated_version, BuildConfig.VERSION_NAME)
    val olderVersion = targets.map { it.olderVersionCode }.distinct().singleOrNull()
    val labels =
        targets.map { target ->
            val version = target.olderVersionCode
            if (olderVersion == null && version != null) {
                stringResource(R.string.updated_target_version, target.label, versionLabel(version))
            } else {
                target.label
            }
        }
    val targetList = ListFormatter.getInstance(LocalConfiguration.current.locales[0]).format(labels)
    return if (olderVersion == null) {
        pluralStringResource(R.plurals.updated_needs_reload, targets.size, BuildConfig.VERSION_NAME, targetList)
    } else {
        pluralStringResource(
            R.plurals.updated_older_version,
            targets.size,
            BuildConfig.VERSION_NAME,
            targetList,
            versionLabel(olderVersion),
        )
    }
}

@Composable
internal fun DashboardScreen(
    state: DashboardState,
    support: SupportState,
    updatedNotice: UpdateNotice?,
    targetsOpen: Boolean,
    model: DashboardModel,
    actions: DashboardActions,
    modifier: Modifier = Modifier,
    reloading: Boolean = false,
    active: Boolean = true,
) {
    val snackbar = remember { SnackbarHostState() }
    val reloadLabel = stringResource(R.string.reload)
    val updatedText = updatedNotice?.let { updateNoticeText(it.retryTargets) }
    val noticeScope = rememberCoroutineScope()
    LaunchedEffect(updatedNotice) {
        val notice = updatedNotice ?: return@LaunchedEffect
        val text = updatedText ?: return@LaunchedEffect
        val action = reloadLabel.takeIf { notice.retryTargets.isNotEmpty() }
        if (!actions.onConsumeUpdateNotice()) return@LaunchedEffect
        noticeScope.launch {
            val result =
                snackbar.showSnackbar(
                    text,
                    action,
                    duration = if (action != null) SnackbarDuration.Long else SnackbarDuration.Short,
                )
            if (result == SnackbarResult.ActionPerformed) actions.onRetryUpdateReload(notice)
        }
    }
    val systemTitle = stringResource(R.string.dashboard_system)
    val appsTitle = stringResource(R.string.dashboard_apps)
    val listState = rememberLazyListState()
    var query by rememberSaveable { mutableStateOf("") }
    val hits = rememberTweakHits(query, model.sections)
    val clearSearch = rememberClearSearch(query, { query = it }, active)
    ScrollToTopOnSearch(query, listState)
    val updateCardShown = support.available != null && support.showUpdateCard
    val reducedMotion = LocalReducedMotion.current
    LaunchedEffect(updateCardShown) {
        if (updateCardShown && listState.firstVisibleItemIndex <= 1) {
            if (reducedMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0)
        }
    }

    DashboardScaffold(
        state,
        support,
        targetsOpen,
        reloading,
        actions,
        listState,
        title = { expanded ->
            Text(
                stringResource(R.string.app_name),
                style = if (expanded) AppText.appBarTitle else MaterialTheme.typography.titleLarge,
            )
        },
        modifier = modifier,
        snackbar = snackbar,
    ) {
        item(key = "status", contentType = "status") {
            Spacer(Modifier.height(StatusTopGap))
            StatusCard(
                state.moduleStatus(support.framework, model.failing),
                actions.onRestart,
                actions.onRefresh,
                onModuleLog = { actions.onOpen(Destination.ModuleLog) },
            )
            Spacer(Modifier.height(SectionGap))
        }
        val release = support.available
        if (release != null && support.showUpdateCard) {
            item(key = "update", contentType = "update") {
                UpdateCard(
                    release,
                    support.fixesByLine,
                    onLater = { actions.onLater(release.versionCode) },
                    onUpdate = actions.onUpdate,
                )
                Spacer(Modifier.height(SectionGap))
            }
        }
        stickyHeader(key = SEARCH_HEADER_KEY, contentType = SEARCH_HEADER_KEY) {
            DashboardSearchField(query, { query = it }, R.string.dashboard_search_home, clearSearch, listState)
        }
        val hasTweaks = model.sections.any { it.rows.isNotEmpty() }
        if (query.isBlank()) {
            if (hasTweaks) {
                appRows(model, actions, systemTitle, appsTitle)
            } else {
                item(key = "empty-tweaks", contentType = "empty-tweaks") {
                    EmptyTweaksCard()
                }
            }
        } else {
            val byApp = hits.groupBy { it.entry.sectionKey }
            if (byApp.isEmpty()) item(key = "no-matches", contentType = "no-matches") { NoTweakMatches(clearSearch) }
            model.sections.forEach { section ->
                val matches = byApp[section.key] ?: return@forEach
                sectionHeader(section.title, emptyList(), section.key)
                tweakRows(section, model.errors, actions, matches)
                item(key = "search-gap:${section.key}", contentType = "gap") { Spacer(Modifier.height(SectionGap)) }
            }
        }
    }
}

@Composable
private fun EmptyTweaksCard() {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.largeIncreased,
        color = colors.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("empty_tweaks_card"),
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                Icons.Outlined.Tune,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(28.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(R.string.dashboard_empty_title),
                    style = AppText.tileTitle,
                    color = colors.onSurface,
                )
                Text(
                    stringResource(R.string.dashboard_empty_body),
                    style = AppText.tileSupporting,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}
