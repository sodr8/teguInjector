package com.lambda.teguinjector.xposed.hook.systemui

internal enum class GlanceCategory {
    MEDIA,
    CUSTOM_TEXT,
    STATUS,
}

internal data class GlanceMediaState(
    val packageName: String?,
    val title: String,
    val artist: String?,
    val isPlaying: Boolean,
) {
    val isEligible: Boolean
        get() = isPlaying && title.isNotBlank()
}

internal data class GlanceConfig(
    val enabled: Boolean = false,
    val mediaEnabled: Boolean = true,
    val statusEnabled: Boolean = true,
    val customEnabled: Boolean = false,
    val customText: String = "",
)

internal data class GlanceRenderState(
    val activeCategories: List<GlanceCategory>,
    val selectedCategory: GlanceCategory?,
    val selectedIndex: Int,
    val media: GlanceMediaState?,
    val customText: String,
)

internal class ModularGlanceEngine {
    private val lock = Any()
    private var config = GlanceConfig()
    private var media: GlanceMediaState? = null
    private var pinnedCategory: GlanceCategory? = null
    private var lastMediaEligible = false

    fun updateConfig(next: GlanceConfig): GlanceRenderState =
        synchronized(lock) {
            config = next
            snapshotLocked()
        }

    fun updateMedia(next: GlanceMediaState?): GlanceRenderState =
        synchronized(lock) {
            media = next
            val mediaEligible = config.enabled && config.mediaEnabled && next?.isEligible == true
            if (mediaEligible && !lastMediaEligible) {
                // Situational auto-switch when active playback begins.
                pinnedCategory = GlanceCategory.MEDIA
            } else if (!mediaEligible && pinnedCategory == GlanceCategory.MEDIA) {
                pinnedCategory = null
            }
            lastMediaEligible = mediaEligible
            snapshotLocked()
        }

    fun swipeNext(): GlanceRenderState =
        synchronized(lock) {
            val active = activeCategoriesLocked()
            if (active.size > 1) {
                val current = resolveSelectedLocked(active)
                val currentIdx = active.indexOf(current).coerceAtLeast(0)
                val nextIdx = (currentIdx + 1) % active.size
                pinnedCategory = active[nextIdx]
            }
            snapshotLocked()
        }

    fun swipePrevious(): GlanceRenderState =
        synchronized(lock) {
            val active = activeCategoriesLocked()
            if (active.size > 1) {
                val current = resolveSelectedLocked(active)
                val currentIdx = active.indexOf(current).coerceAtLeast(0)
                val prevIdx = (currentIdx - 1 + active.size) % active.size
                pinnedCategory = active[prevIdx]
            }
            snapshotLocked()
        }

    fun onKeyguardLockedChanged(locked: Boolean): GlanceRenderState =
        synchronized(lock) {
            if (!locked) {
                pinnedCategory = null
            }
            snapshotLocked()
        }

    fun snapshot(): GlanceRenderState = synchronized(lock) { snapshotLocked() }

    private fun activeCategoriesLocked(): List<GlanceCategory> {
        if (!config.enabled) return emptyList()
        return buildList {
            if (config.mediaEnabled && media?.isEligible == true) {
                add(GlanceCategory.MEDIA)
            }
            if (config.customEnabled && config.customText.isNotBlank()) {
                add(GlanceCategory.CUSTOM_TEXT)
            }
            if (config.statusEnabled) {
                add(GlanceCategory.STATUS)
            }
        }
    }

    private fun resolveSelectedLocked(active: List<GlanceCategory>): GlanceCategory? {
        if (active.isEmpty()) {
            pinnedCategory = null
            return null
        }
        val pinned = pinnedCategory
        if (pinned != null && pinned in active) {
            return pinned
        }
        pinnedCategory = null
        return active.first()
    }

    private fun snapshotLocked(): GlanceRenderState {
        val active = activeCategoriesLocked()
        val selected = resolveSelectedLocked(active)
        val selectedIndex = if (selected != null) active.indexOf(selected).coerceAtLeast(0) else -1
        return GlanceRenderState(
            activeCategories = active,
            selectedCategory = selected,
            selectedIndex = selectedIndex,
            media = media?.takeIf { it.isEligible },
            customText = config.customText.trim(),
        )
    }
}

internal data class RectBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)

    fun overlapsVertically(
        otherTop: Int,
        otherBottom: Int,
    ): Boolean = bottom > otherTop && top < otherBottom
}

internal data class GlancePlacement(
    val visible: Boolean,
    val x: Int,
    val y: Int,
    val maxWidth: Int,
    val maxHeight: Int,
    val alignEnd: Boolean,
) {
    companion object {
        val HIDDEN = GlancePlacement(visible = false, x = 0, y = 0, maxWidth = 0, maxHeight = 0, alignEnd = false)
    }
}

internal object GlancePlacementSolver {
    private data class Span(
        val start: Int,
        val end: Int,
    ) {
        val width: Int get() = (end - start).coerceAtLeast(0)
    }

    fun solve(
        rootWidth: Int,
        rootHeight: Int,
        horizontalMargin: Int,
        topMargin: Int,
        bottomMargin: Int,
        gap: Int,
        minWidth: Int,
        desiredHeight: Int,
        smartspaceRect: RectBounds?,
        clockRect: RectBounds?,
        obstructions: List<RectBounds>,
    ): GlancePlacement {
        if (rootWidth <= 0 || rootHeight <= 0 || desiredHeight <= 0 || minWidth <= 0) {
            return GlancePlacement.HIDDEN
        }
        val safeLeft = horizontalMargin.coerceIn(0, rootWidth)
        val safeRight = (rootWidth - horizontalMargin).coerceIn(safeLeft, rootWidth)
        val safeTop = topMargin.coerceIn(0, rootHeight)
        val safeBottom = (rootHeight - bottomMargin).coerceIn(safeTop, rootHeight)
        if (safeRight - safeLeft < minWidth || safeBottom - safeTop < desiredHeight) {
            return GlancePlacement.HIDDEN
        }

        val allObstructions =
            buildList {
                if (smartspaceRect != null) add(smartspaceRect)
                if (clockRect != null) add(clockRect)
                addAll(obstructions)
            }

        if (smartspaceRect != null) {
            val centeredY = smartspaceRect.top + (smartspaceRect.height - desiredHeight) / 2
            val alignedTop = centeredY.coerceIn(safeTop, (safeBottom - desiredHeight).coerceAtLeast(safeTop))
            val alignedBottom = alignedTop + desiredHeight

            // 1. Primary slot: same vertical height, right/end side of At A Glance.
            val rightStart = (smartspaceRect.right + gap).coerceAtLeast(safeLeft)
            if (safeRight - rightStart >= minWidth) {
                bestSpan(rightStart, safeRight, alignedTop, alignedBottom, allObstructions, minWidth)?.let { span ->
                    return GlancePlacement(
                        visible = true,
                        x = span.start,
                        y = alignedTop,
                        maxWidth = span.width,
                        maxHeight = desiredHeight,
                        alignEnd = true,
                    )
                }
            }

            // 2. Alternate same-height slot: left/start side of At A Glance (e.g., centered/right Smartspace).
            val leftEnd = (smartspaceRect.left - gap).coerceAtMost(safeRight)
            if (leftEnd - safeLeft >= minWidth) {
                bestSpan(safeLeft, leftEnd, alignedTop, alignedBottom, allObstructions, minWidth)?.let { span ->
                    return GlancePlacement(
                        visible = true,
                        x = span.start,
                        y = alignedTop,
                        maxWidth = span.width,
                        maxHeight = desiredHeight,
                        alignEnd = false,
                    )
                }
            }

            // 3. Fallback directly below At A Glance when side space is too narrow, avoiding obstructions.
            val belowTop = smartspaceRect.bottom + (gap / 2)
            val belowBottom = belowTop + desiredHeight
            if (belowTop >= safeTop && belowBottom <= safeBottom) {
                bestSpan(safeLeft, safeRight, belowTop, belowBottom, allObstructions, minWidth)?.let { span ->
                    return GlancePlacement(
                        visible = true,
                        x = span.start,
                        y = belowTop,
                        maxWidth = span.width,
                        maxHeight = desiredHeight,
                        alignEnd = false,
                    )
                }
            }

            return GlancePlacement.HIDDEN
        }

        // Fallback when At A Glance itself is hidden: anchor below clock or at top margin.
        val anchorTop =
            if (clockRect != null) {
                (clockRect.bottom + gap).coerceAtLeast(safeTop)
            } else {
                safeTop
            }
        val anchorBottom = anchorTop + desiredHeight
        if (anchorBottom <= safeBottom) {
            bestSpan(safeLeft, safeRight, anchorTop, anchorBottom, allObstructions, minWidth)?.let { span ->
                return GlancePlacement(
                    visible = true,
                    x = span.start,
                    y = anchorTop,
                    maxWidth = span.width,
                    maxHeight = desiredHeight,
                    alignEnd = false,
                )
            }
        }
        return GlancePlacement.HIDDEN
    }

    private fun bestSpan(
        start: Int,
        end: Int,
        bandTop: Int,
        bandBottom: Int,
        obstructions: List<RectBounds>,
        minWidth: Int,
    ): Span? {
        if (end - start < minWidth) return null
        val blocked =
            obstructions
                .asSequence()
                .filter { it.width > 0 && it.height > 0 && it.overlapsVertically(bandTop, bandBottom) }
                .mapNotNull { obs ->
                    val bLeft = obs.left.coerceIn(start, end)
                    val bRight = obs.right.coerceIn(start, end)
                    if (bRight > bLeft) Span(bLeft, bRight) else null
                }.sortedBy { it.start }
                .toList()

        val candidates = mutableListOf<Span>()
        var cursor = start
        for (block in blocked) {
            if (block.start > cursor) {
                candidates += Span(cursor, block.start)
            }
            if (block.end > cursor) {
                cursor = block.end
            }
        }
        if (end > cursor) {
            candidates += Span(cursor, end)
        }
        return candidates.filter { it.width >= minWidth }.maxByOrNull { it.width }
    }
}
