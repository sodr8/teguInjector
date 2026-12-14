package com.lambda.teguinjector.ui.editor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.lambda.teguinjector.prefs.Prefs
import com.lambda.teguinjector.ui.component.ResetToDefaultButton
import com.lambda.teguinjector.ui.component.SheetHeader
import com.lambda.teguinjector.ui.component.Tile
import com.lambda.teguinjector.ui.component.TileGap
import com.lambda.teguinjector.ui.component.TileSwitch
import com.lambda.teguinjector.ui.component.TileText
import com.lambda.teguinjector.ui.component.tileShape
import com.lambda.teguinjector.ui.theme.AppText
import com.lambda.teguinjector.ui.util.collapseOut
import com.lambda.teguinjector.ui.util.expandIn
import com.lambda.teguinjector.ui.util.fadeResize
import com.lambda.teguinjector.ui.util.verticalScrollbar

private const val SHEET_HEIGHT_FRACTION = 0.8f
private const val DOT_INACTIVE_ALPHA = 0.35f
private val SheetGutter = 16.dp
private val SheetBottom = 20.dp
private val SectionGap = 16.dp
private val PreviewShape = RoundedCornerShape(24.dp)
private val PreviewPaddingHorizontal = 18.dp
private val PreviewPaddingVertical = 14.dp
private val PreviewIconSize = 18.dp
private val PreviewSmallIconSize = 14.dp
private val PreviewIconGap = 8.dp
private val DotSize = 5.dp
private val DotGap = 4.dp
private val TileIconSize = 22.dp

private enum class PreviewCard {
    MEDIA,
    CUSTOM_TEXT,
    STATUS,
}

@Composable
fun ModularGlanceSheet(
    mediaEnabled: Boolean,
    statusEnabled: Boolean,
    customEnabled: Boolean,
    customText: String,
    onMediaChange: (Boolean) -> Unit,
    onStatusChange: (Boolean) -> Unit,
    onCustomEnabledChange: (Boolean) -> Unit,
    onCustomTextChange: (String) -> Unit,
    onResetToDefault: () -> Unit,
) {
    val scroll = rememberScrollState()
    val haptic = LocalHapticFeedback.current
    val input = rememberTextFieldState(customText)

    LaunchedEffect(customText) {
        if (input.text.toString() != customText) {
            input.setTextAndPlaceCursorAtEnd(customText)
        }
    }

    val draftText = input.text.toString().trim()
    val commitText by rememberUpdatedState {
        val cleaned = input.text.toString().trim()
        if (cleaned != customText) {
            onCustomTextChange(cleaned)
        }
    }
    DisposableEffect(Unit) {
        onDispose { commitText() }
    }

    val isDefault =
        mediaEnabled == Prefs.MODULAR_GLANCE_MEDIA.default &&
            statusEnabled == Prefs.MODULAR_GLANCE_STATUS.default &&
            customEnabled == Prefs.MODULAR_GLANCE_CUSTOM_ENABLED.default &&
            customText == Prefs.MODULAR_GLANCE_CUSTOM_TEXT.default

    val previewCards =
        remember(mediaEnabled, statusEnabled, customEnabled, draftText) {
            buildList {
                if (mediaEnabled) add(PreviewCard.MEDIA)
                if (customEnabled && draftText.isNotEmpty()) add(PreviewCard.CUSTOM_TEXT)
                if (statusEnabled) add(PreviewCard.STATUS)
            }
        }
    var previewIndex by remember { mutableIntStateOf(0) }
    val safeIndex = if (previewCards.isEmpty()) 0 else previewIndex % previewCards.size

    Column(
        Modifier
            .fillMaxHeight(SHEET_HEIGHT_FRACTION)
            .imePadding()
            .padding(start = SheetGutter, end = SheetGutter, bottom = SheetBottom)
            .verticalScrollbar(scroll)
            .verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(SectionGap),
    ) {
        SheetHeader(
            title = stringResource(R.string.tweak_modular_glance),
            subtitle = stringResource(R.string.modular_glance_categories_desc),
            action = { ResetToDefaultButton(enabled = !isDefault, onClick = onResetToDefault) },
        )

        GlanceLockscreenPreview(
            cards = previewCards,
            activeIndex = safeIndex,
            customText = draftText,
            onCycle = {
                if (previewCards.size > 1) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    previewIndex = (safeIndex + 1) % previewCards.size
                }
            },
        )

        Column(verticalArrangement = Arrangement.spacedBy(TileGap)) {
            CategorySwitchTile(
                icon = Icons.Outlined.MusicNote,
                title = stringResource(R.string.modular_glance_media),
                supporting = stringResource(R.string.modular_glance_media_desc),
                checked = mediaEnabled,
                shape = tileShape(3, 0),
                tag = "modular_glance_media_switch",
                onCheckedChange = {
                    haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onMediaChange(it)
                },
            )
            CategorySwitchTile(
                icon = Icons.Outlined.Bolt,
                title = stringResource(R.string.modular_glance_status),
                supporting = stringResource(R.string.modular_glance_status_desc),
                checked = statusEnabled,
                shape = tileShape(3, 1),
                tag = "modular_glance_status_switch",
                onCheckedChange = {
                    haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onStatusChange(it)
                },
            )
            CategorySwitchTile(
                icon = Icons.Outlined.EditNote,
                title = stringResource(R.string.modular_glance_custom_text),
                supporting = stringResource(R.string.modular_glance_custom_text_desc),
                checked = customEnabled,
                shape = tileShape(3, 2),
                tag = "modular_glance_custom_switch",
                onCheckedChange = {
                    haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onCustomEnabledChange(it)
                },
            )
        }

        AnimatedVisibility(visible = customEnabled, enter = expandIn(), exit = collapseOut()) {
            OutlinedTextField(
                state = input,
                modifier = Modifier.fillMaxWidth().testTag("modular_glance_custom_input"),
                label = { Text(stringResource(R.string.modular_glance_custom_text_label)) },
                placeholder = { Text(stringResource(R.string.modular_glance_custom_text_hint)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                onKeyboardAction = { commitText() },
                lineLimits = TextFieldLineLimits.SingleLine,
            )
        }
    }
}

@Composable
private fun CategorySwitchTile(
    icon: ImageVector,
    title: String,
    supporting: String,
    checked: Boolean,
    shape: RoundedCornerShape,
    tag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Tile(
        shape = shape,
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = Modifier.testTag(tag).semantics { role = Role.Switch },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(TileIconSize),
        )
        TileText(title = title, supporting = supporting)
        TileSwitch(checked)
    }
}

@Composable
private fun GlanceLockscreenPreview(
    cards: List<PreviewCard>,
    activeIndex: Int,
    customText: String,
    onCycle: () -> Unit,
) {
    val active = cards.getOrNull(activeIndex)
    val ink = MaterialTheme.colorScheme.onSurface
    val subtleInk = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(PreviewShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable(enabled = cards.size > 1, onClick = onCycle)
                    .padding(horizontal = PreviewPaddingHorizontal, vertical = PreviewPaddingVertical),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.modular_glance_preview_date),
                    style = AppText.tileTitle,
                    color = ink,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        Icons.Outlined.WbSunny,
                        contentDescription = null,
                        tint = ink,
                        modifier = Modifier.size(PreviewSmallIconSize),
                    )
                    Text(
                        stringResource(R.string.modular_glance_preview_weather),
                        style = AppText.tileSupporting,
                        color = subtleInk,
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val transition = fadeResize()
                AnimatedContent(targetState = active, transitionSpec = { transition }, label = "glancePreview") { card ->
                    when (card) {
                        PreviewCard.MEDIA ->
                            PreviewGlanceItem(
                                icon = Icons.Outlined.MusicNote,
                                primary = stringResource(R.string.modular_glance_preview_media_title),
                                secondary = stringResource(R.string.modular_glance_preview_media_artist),
                            )

                        PreviewCard.STATUS ->
                            PreviewGlanceItem(
                                icon = Icons.Outlined.Bolt,
                                primary = stringResource(R.string.modular_glance_preview_status_title),
                                secondary = stringResource(R.string.modular_glance_preview_status_subtitle),
                            )

                        PreviewCard.CUSTOM_TEXT ->
                            PreviewGlanceItem(
                                icon = Icons.Outlined.EditNote,
                                primary = customText,
                                secondary = null,
                            )

                        null ->
                            Text(
                                stringResource(R.string.modular_glance_preview_empty),
                                style = AppText.tileSupporting,
                                color = subtleInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                    }
                }
                if (cards.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(DotGap)) {
                        repeat(cards.size) { idx ->
                            Box(
                                Modifier
                                    .size(DotSize)
                                    .clip(CircleShape)
                                    .background(ink.copy(alpha = if (idx == activeIndex) 0.9f else DOT_INACTIVE_ALPHA)),
                            )
                        }
                    }
                }
            }
        }
        if (cards.size > 1) {
            Text(
                stringResource(R.string.modular_glance_preview_swipe_hint),
                style = AppText.meta,
                color = subtleInk,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun PreviewGlanceItem(
    icon: ImageVector,
    primary: String,
    secondary: String?,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(PreviewIconSize),
        )
        Spacer(Modifier.width(PreviewIconGap))
        Column {
            Text(
                primary,
                style = AppText.tileTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!secondary.isNullOrBlank()) {
                Text(
                    secondary,
                    style = AppText.tileSupporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
