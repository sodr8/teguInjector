package com.lambda.teguinjector.xposed.hook.systemui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs

private const val PRIMARY_TEXT_SP = 15f
private const val SECONDARY_TEXT_SP = 12.5f
private const val ICON_SIZE_DP = 18
private const val ICON_GAP_DP = 8
private const val DOT_SIZE_DP = 4
private const val DOT_GAP_DP = 4
private const val DOTS_TOP_DP = 4
private const val SWIPE_TRIGGER_DP = 36
private const val SLIDE_ANIM_DP = 18
private const val ANIM_DURATION_MS = 180L
private const val SECONDARY_ALPHA = 210
private const val DOT_SELECTED_ALPHA = 230
private const val DOT_IDLE_ALPHA = 90
private const val SHADOW_COLOR = 0x52000000
private const val SHADOW_RADIUS_DP = 1.5f
private const val SHADOW_DY_DP = 0.75f
private const val LUMINANCE_THRESHOLD = 0.5f

internal class ModularGlanceSurface(
    context: Context,
    private val onSwipeNext: () -> Unit,
    private val onSwipePrevious: () -> Unit,
) : LinearLayout(context) {
    private val contentRow: LinearLayout
    private val iconView: ImageView
    private val textColumn: LinearLayout
    private val primaryText: TextView
    private val secondaryText: TextView
    private val dotsRow: LinearLayout

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val swipeTriggerPx = context.glanceDp(SWIPE_TRIGGER_DP).toFloat()
    private val slideOffsetPx = context.glanceDp(SLIDE_ANIM_DP).toFloat()
    private val iconSizePx = context.glanceDp(ICON_SIZE_DP)

    private var downX = 0f
    private var downY = 0f
    private var draggingHorizontally = false

    private var currentInk = Color.WHITE
    private var isDozing = false
    private var currentAlignEnd = false
    private var lastCategory: GlanceCategory? = null
    private var lastPrimary: String? = null
    private var lastSecondary: String? = null
    private var lastPackage: String? = null
    private var cachedIconPkg: String? = null
    private var cachedIconInk = 0
    private var cachedMediaDrawable: Drawable? = null

    private val glancePrimaryTypeface: Typeface =
        Typeface.create("google-sans-medium", Typeface.NORMAL).let {
            if (it == Typeface.DEFAULT) Typeface.create("sans-serif-medium", Typeface.NORMAL) else it
        }
    private val glanceSecondaryTypeface: Typeface =
        Typeface.create("google-sans", Typeface.NORMAL).let {
            if (it == Typeface.DEFAULT) Typeface.SANS_SERIF else it
        }

    init {
        orientation = VERTICAL
        gravity = Gravity.START
        clipChildren = false
        clipToPadding = false
        isClickable = true
        isFocusable = false

        contentRow =
            LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

        iconView =
            ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }
        contentRow.addView(
            iconView,
            LayoutParams(iconSizePx, iconSizePx).apply {
                marginEnd = context.glanceDp(ICON_GAP_DP)
            },
        )

        textColumn =
            LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.START
            }

        primaryText =
            TextView(context).apply {
                textSize = PRIMARY_TEXT_SP
                typeface = glancePrimaryTypeface
                includeFontPadding = false
                setSingleLine()
                ellipsize = TextUtils.TruncateAt.END
                maxWidth = Int.MAX_VALUE
            }
        secondaryText =
            TextView(context).apply {
                textSize = SECONDARY_TEXT_SP
                typeface = glanceSecondaryTypeface
                includeFontPadding = false
                setSingleLine()
                ellipsize = TextUtils.TruncateAt.END
                maxWidth = Int.MAX_VALUE
            }
        textColumn.addView(
            primaryText,
            LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        textColumn.addView(
            secondaryText,
            LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        contentRow.addView(
            textColumn,
            LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        addView(
            contentRow,
            LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        dotsRow =
            LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                visibility = GONE
            }
        addView(
            dotsRow,
            LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.glanceDp(DOTS_TOP_DP)
            },
        )

        applyInkStyling()
    }

    fun updateStyle(
        inkColor: Int,
        dozing: Boolean,
        alignEnd: Boolean,
    ) {
        val inkChanged = currentInk != inkColor || isDozing != dozing
        currentInk = inkColor
        isDozing = dozing
        if (currentAlignEnd != alignEnd) {
            currentAlignEnd = alignEnd
            val childGravity = if (alignEnd) Gravity.END else Gravity.START
            gravity = childGravity
            (dotsRow.layoutParams as? LayoutParams)?.gravity = childGravity
        }
        if (inkChanged) {
            cachedIconInk = 0
            applyInkStyling()
            refreshCategoryDrawable(lastCategory, lastPackage)
        }
    }

    fun applyMaxContentWidth(maxWidthPx: Int) {
        val textMax = (maxWidthPx - iconSizePx - context.glanceDp(ICON_GAP_DP)).coerceAtLeast(1)
        if (primaryText.maxWidth != textMax) primaryText.maxWidth = textMax
        if (secondaryText.maxWidth != textMax) secondaryText.maxWidth = textMax
    }

    fun bind(
        state: GlanceRenderState,
        animateDirection: Int = 0,
    ) {
        val category = state.selectedCategory
        if (category == null) {
            visibility = GONE
            lastCategory = null
            return
        }

        val (primary, secondary) = resolveText(category, state)
        val pkg = state.media?.packageName
        val contentChanged =
            category != lastCategory ||
                primary != lastPrimary ||
                secondary != lastSecondary ||
                pkg != lastPackage

        if (contentChanged) {
            if (animateDirection != 0 && lastCategory != null) {
                animateTransition(animateDirection) {
                    applyBoundContent(category, primary, secondary, pkg)
                }
            } else {
                applyBoundContent(category, primary, secondary, pkg)
            }
            lastCategory = category
            lastPrimary = primary
            lastSecondary = secondary
            lastPackage = pkg
        }

        updateDots(state.activeCategories.size, state.selectedIndex)
    }

    private fun applyBoundContent(
        category: GlanceCategory,
        primary: String,
        secondary: String?,
        mediaPackage: String?,
    ) {
        primaryText.text = primary
        if (secondary.isNullOrBlank()) {
            secondaryText.visibility = GONE
            secondaryText.text = ""
        } else {
            secondaryText.visibility = VISIBLE
            secondaryText.text = secondary
        }
        refreshCategoryDrawable(category, mediaPackage)
        contentDescription = listOfNotNull(primary, secondary).joinToString(", ")
    }

    private fun refreshCategoryDrawable(
        category: GlanceCategory?,
        mediaPackage: String?,
    ) {
        val drawable =
            when (category) {
                GlanceCategory.MEDIA -> resolveMediaIcon(mediaPackage)
                GlanceCategory.STATUS -> StatusGlyphDrawable(currentInk, iconSizePx)
                GlanceCategory.CUSTOM_TEXT -> CustomNoteGlyphDrawable(currentInk, iconSizePx)
                null -> null
            }
        iconView.setImageDrawable(drawable)
    }

    private fun resolveMediaIcon(packageName: String?): Drawable {
        if (packageName == null) return MediaNoteGlyphDrawable(currentInk, iconSizePx)
        if (cachedIconPkg == packageName && cachedIconInk == currentInk && cachedMediaDrawable != null) {
            return cachedMediaDrawable!!
        }
        val built =
            extractSimplifiedAppIcon(context, packageName, currentInk, iconSizePx)
                ?: MediaNoteGlyphDrawable(currentInk, iconSizePx)
        cachedIconPkg = packageName
        cachedIconInk = currentInk
        cachedMediaDrawable = built
        return built
    }

    private fun resolveText(
        category: GlanceCategory,
        state: GlanceRenderState,
    ): Pair<String, String?> =
        when (category) {
            GlanceCategory.MEDIA -> {
                val media = state.media
                val title = media?.title.orEmpty()
                val artist = media?.artist?.takeIf { it.isNotBlank() } ?: media?.packageName?.let(::appLabel)
                title to artist
            }

            GlanceCategory.STATUS -> {
                val isGerman =
                    (context.resources.configuration.locales[0] ?: Locale.getDefault()).language == "de"
                val title = if (isGerman) "teguInjector aktiv" else "teguInjector active"
                val subtitle = "Pixel 9a • API 102"
                title to subtitle
            }

            GlanceCategory.CUSTOM_TEXT -> {
                state.customText to null
            }
        }

    private fun appLabel(packageName: String): String? =
        try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString().takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }

    private fun updateDots(
        count: Int,
        selectedIndex: Int,
    ) {
        if (count <= 1) {
            dotsRow.visibility = GONE
            return
        }
        dotsRow.visibility = VISIBLE
        val dotSize = context.glanceDp(DOT_SIZE_DP)
        val dotGap = context.glanceDp(DOT_GAP_DP)
        if (dotsRow.childCount != count) {
            dotsRow.removeAllViews()
            repeat(count) { index ->
                val dot =
                    View(context).apply {
                        background = GradientDrawable().apply { shape = GradientDrawable.OVAL }
                    }
                dotsRow.addView(
                    dot,
                    LayoutParams(dotSize, dotSize).apply {
                        if (index < count - 1) marginEnd = dotGap
                    },
                )
            }
        }
        for (i in 0 until count) {
            val dot = dotsRow.getChildAt(i)
            val alpha = if (i == selectedIndex) DOT_SELECTED_ALPHA else DOT_IDLE_ALPHA
            (dot.background as? GradientDrawable)?.setColor(withAlpha(currentInk, alpha))
        }
    }

    private fun applyInkStyling() {
        val secondaryColor = withAlpha(currentInk, SECONDARY_ALPHA)
        primaryText.setTextColor(currentInk)
        secondaryText.setTextColor(secondaryColor)

        val drawShadow = !isDozing && Color.luminance(currentInk) > LUMINANCE_THRESHOLD
        val radius = if (drawShadow) context.glanceDpFloat(SHADOW_RADIUS_DP) else 0f
        val dy = if (drawShadow) context.glanceDpFloat(SHADOW_DY_DP) else 0f
        val shadow = if (drawShadow) SHADOW_COLOR else Color.TRANSPARENT
        primaryText.setShadowLayer(radius, 0f, dy, shadow)
        secondaryText.setShadowLayer(radius, 0f, dy, shadow)

        updateDots(dotsRow.childCount, dotsRow.childCount.takeIf { it > 0 }?.let { findSelectedDotIndex() } ?: 0)
    }

    private fun findSelectedDotIndex(): Int {
        for (i in 0 until dotsRow.childCount) {
            val bg = dotsRow.getChildAt(i).background as? GradientDrawable ?: continue
            if (bg.color?.defaultColor == withAlpha(currentInk, DOT_SELECTED_ALPHA)) return i
        }
        return 0
    }

    private fun animateTransition(
        direction: Int,
        swapContent: () -> Unit,
    ) {
        contentRow.animate().cancel()
        val shift = if (direction > 0) -slideOffsetPx else slideOffsetPx
        contentRow
            .animate()
            .translationX(shift)
            .alpha(0f)
            .setDuration(ANIM_DURATION_MS / 2)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                swapContent()
                contentRow.translationX = -shift
                contentRow
                    .animate()
                    .translationX(0f)
                    .alpha(1f)
                    .setDuration(ANIM_DURATION_MS)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            }.start()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                draggingHorizontally = false
                return dotsRow.visibility == VISIBLE
            }

            MotionEvent.ACTION_MOVE -> {
                if (dotsRow.visibility != VISIBLE) return false
                val dx = event.x - downX
                val dy = event.y - downY
                if (!draggingHorizontally && abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.2f) {
                    draggingHorizontally = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (draggingHorizontally) {
                    contentRow.translationX = (dx * 0.35f).coerceIn(-slideOffsetPx, slideOffsetPx)
                    return true
                }
            }

            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                val wasDragging = draggingHorizontally
                draggingHorizontally = false
                parent?.requestDisallowInterceptTouchEvent(false)
                contentRow.animate().translationX(0f).setDuration(ANIM_DURATION_MS).start()
                if (wasDragging && abs(dx) >= swipeTriggerPx) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    if (dx < 0f) onSwipeNext() else onSwipePrevious()
                    return true
                }
                return wasDragging
            }

            MotionEvent.ACTION_CANCEL -> {
                draggingHorizontally = false
                parent?.requestDisallowInterceptTouchEvent(false)
                contentRow.animate().translationX(0f).setDuration(ANIM_DURATION_MS).start()
                return false
            }
        }
        return super.onTouchEvent(event)
    }
}

private fun withAlpha(
    color: Int,
    alpha: Int,
): Int = (color and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)

internal fun Context.glanceDp(value: Int): Int = (value * resources.displayMetrics.density).toInt().coerceAtLeast(1)

private fun Context.glanceDpFloat(value: Float): Float = value * resources.displayMetrics.density

internal fun extractSimplifiedAppIcon(
    context: Context,
    packageName: String,
    inkColor: Int,
    sizePx: Int,
): Drawable? =
    try {
        val rawIcon = context.packageManager.getApplicationIcon(packageName)
        val monochrome = (rawIcon as? AdaptiveIconDrawable)?.monochrome?.mutate()
        if (monochrome != null) {
            monochrome.colorFilter = PorterDuffColorFilter(inkColor, PorterDuff.Mode.SRC_IN)
            monochrome
        } else {
            val source = (rawIcon as? AdaptiveIconDrawable)?.foreground ?: rawIcon
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val clipPath = Path().apply { addRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), sizePx * 0.28f, sizePx * 0.28f, Path.Direction.CW) }
            canvas.clipPath(clipPath)
            val gray = ColorMatrix().apply { setSaturation(0f) }
            source.mutate().apply {
                colorFilter = ColorMatrixColorFilter(gray)
                setBounds(0, 0, sizePx, sizePx)
                draw(canvas)
            }
            BitmapDrawable(context.resources, bitmap)
        }
    } catch (_: Exception) {
        null
    }

internal abstract class BaseGlyphDrawable(
    protected val color: Int,
    private val sizePx: Int,
) : Drawable() {
    protected val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = this@BaseGlyphDrawable.color
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

    override fun getIntrinsicWidth(): Int = sizePx

    override fun getIntrinsicHeight(): Int = sizePx

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

internal class StatusGlyphDrawable(
    color: Int,
    sizePx: Int,
) : BaseGlyphDrawable(color, sizePx) {
    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat().coerceAtLeast(1f)
        val h = bounds.height().toFloat().coerceAtLeast(1f)
        paint.strokeWidth = w * 0.11f
        paint.style = Paint.Style.STROKE
        val path =
            Path().apply {
                moveTo(bounds.left + w * 0.56f, bounds.top + h * 0.14f)
                lineTo(bounds.left + w * 0.25f, bounds.top + h * 0.54f)
                lineTo(bounds.left + w * 0.50f, bounds.top + h * 0.54f)
                lineTo(bounds.left + w * 0.44f, bounds.top + h * 0.86f)
                lineTo(bounds.left + w * 0.75f, bounds.top + h * 0.46f)
                lineTo(bounds.left + w * 0.50f, bounds.top + h * 0.46f)
                close()
            }
        canvas.drawPath(path, paint)
    }
}

internal class CustomNoteGlyphDrawable(
    color: Int,
    sizePx: Int,
) : BaseGlyphDrawable(color, sizePx) {
    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat().coerceAtLeast(1f)
        val h = bounds.height().toFloat().coerceAtLeast(1f)
        paint.strokeWidth = w * 0.105f
        paint.style = Paint.Style.STROKE
        val l = bounds.left.toFloat()
        val t = bounds.top.toFloat()
        canvas.drawRoundRect(
            RectF(l + w * 0.16f, t + h * 0.20f, l + w * 0.84f, t + h * 0.80f),
            w * 0.16f,
            h * 0.16f,
            paint,
        )
        canvas.drawLine(l + w * 0.30f, t + h * 0.42f, l + w * 0.70f, t + h * 0.42f, paint)
        canvas.drawLine(l + w * 0.30f, t + h * 0.60f, l + w * 0.58f, t + h * 0.60f, paint)
    }
}

internal class MediaNoteGlyphDrawable(
    color: Int,
    sizePx: Int,
) : BaseGlyphDrawable(color, sizePx) {
    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat().coerceAtLeast(1f)
        val h = bounds.height().toFloat().coerceAtLeast(1f)
        val l = bounds.left.toFloat()
        val t = bounds.top.toFloat()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = w * 0.11f
        val path =
            Path().apply {
                moveTo(l + w * 0.42f, t + h * 0.70f)
                lineTo(l + w * 0.42f, t + h * 0.24f)
                lineTo(l + w * 0.78f, t + h * 0.18f)
                lineTo(l + w * 0.78f, t + h * 0.62f)
            }
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(l + w * 0.33f, t + h * 0.72f, w * 0.12f, paint)
        canvas.drawCircle(l + w * 0.69f, t + h * 0.64f, w * 0.12f, paint)
    }
}
