package com.lambda.teguinjector.xposed.hook.systemui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.text.style.RelativeSizeSpan
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.TextView
import com.lambda.teguinjector.Target
import com.lambda.teguinjector.prefs.Prefs
import com.lambda.teguinjector.util.detail
import com.lambda.teguinjector.util.findFieldUpward
import com.lambda.teguinjector.util.member
import com.lambda.teguinjector.util.optionalMethod
import com.lambda.teguinjector.util.orNullIfMissing
import com.lambda.teguinjector.util.reason
import com.lambda.teguinjector.util.requiredField
import com.lambda.teguinjector.util.requiredMethod
import com.lambda.teguinjector.util.resolving
import com.lambda.teguinjector.util.signature
import com.lambda.teguinjector.xposed.Logger
import com.lambda.teguinjector.xposed.Switch
import com.lambda.teguinjector.xposed.Tweak
import com.lambda.teguinjector.xposed.Value
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private const val TWEAK = "ModularGlance"

// Exact lockscreen indication targets used by PixelInjector's ChargingDetails hook
private const val GOOGLE_CONTROLLER =
    "com.google.android.systemui.statusbar.KeyguardIndicationControllerGoogle"
private const val CONTROLLER =
    "com.android.systemui.statusbar.KeyguardIndicationController"
private const val ROTATE_CONTROLLER =
    "com.android.systemui.keyguard.KeyguardIndicationRotateTextViewController"
private const val INDICATION =
    "com.android.systemui.keyguard.KeyguardIndication"
private const val INDICATION_BUILDER =
    "com.android.systemui.keyguard.KeyguardIndication\$Builder"

private const val INDICATION_TYPE_BATTERY = 3
private const val INDICATION_TYPE_MODULAR_GLANCE = 90
private const val TEARDOWN_SECONDS = 3L
private const val ICON_SIZE_DP = 16
private const val SWIPE_TRIGGER_DP = 36
private const val SECONDARY_SCALE = 0.88f
private const val DOTS_SCALE = 0.65f
private const val SECONDARY_ALPHA = 210
private const val DOT_IDLE_ALPHA = 105
private const val MIN_VISIBILITY_MS = 2_600L

private const val STATE_MAX_LINES = "maxLines"
private const val STATE_ROTATE_CONTROLLERS = "rotateControllers"
private const val STATE_CONTROLLERS = "controllers"

private val main by lazy { Handler(Looper.getMainLooper()) }
private val closing = CopyOnWriteArrayList<GlanceMediaWatcher>()
private val indicationMaxLines = WeakHashMap<TextView, Int>()
private val updatingSelf = ThreadLocal<Boolean>()

@Volatile private var activeRuntime: IndicationGlanceRuntime? = null

@Volatile private var retired = false

private val enabledPref = Switch(Prefs.MODULAR_GLANCE) { activeRuntime?.onPrefsChanged() }
private val mediaPref = Switch(Prefs.MODULAR_GLANCE_MEDIA) { activeRuntime?.onPrefsChanged() }
private val statusPref = Switch(Prefs.MODULAR_GLANCE_STATUS) { activeRuntime?.onPrefsChanged() }
private val customEnabledPref = Switch(Prefs.MODULAR_GLANCE_CUSTOM_ENABLED) { activeRuntime?.onPrefsChanged() }
private val customTextPref = Value(Prefs.MODULAR_GLANCE_CUSTOM_TEXT, onLoad = { activeRuntime?.onPrefsChanged() }) { it }

internal val modularGlance =
    Tweak(
        key = TWEAK,
        targets = setOf(Target.SYSTEMUI),
        prefs = listOf(enabledPref, mediaPref, statusPref, customEnabledPref, customTextPref),
        install = XposedModule::installModularGlance,
        saveState = ::saveModularGlanceState,
        onReloadRejected = {
            main.post {
                retired = false
                activeRuntime?.onReloadRejected()
            }
        },
        restoreState = ::restoreModularGlanceState,
    )

private fun saveModularGlanceState(): HashMap<String, Any?> {
    val runtime = activeRuntime
    val done = CountDownLatch(1)
    main.post {
        retired = true
        runtime?.retire()
        done.countDown()
    }
    val timedOut = !done.await(TEARDOWN_SECONDS, TimeUnit.SECONDS)
    if (timedOut) {
        retired = true
        runtime?.retire()
    }
    closing.forEach(GlanceMediaWatcher::awaitStopped)
    check(!timedOut) { "$TWEAK teardown timed out" }
    val savedMaxLines = synchronized(indicationMaxLines) { HashMap(indicationMaxLines) }
    return hashMapOf(
        STATE_MAX_LINES to savedMaxLines,
        STATE_ROTATE_CONTROLLERS to runtime?.snapshotRotateControllers().orEmpty(),
        STATE_CONTROLLERS to runtime?.snapshotControllers().orEmpty(),
    )
}

private fun restoreModularGlanceState(saved: Any?) {
    val map = saved as? Map<*, *> ?: return
    synchronized(indicationMaxLines) {
        (map[STATE_MAX_LINES] as? Map<*, *>)?.forEach { (view, maxLines) ->
            if (view is TextView && maxLines is Int) indicationMaxLines[view] = maxLines
        }
    }
    val rotates = (map[STATE_ROTATE_CONTROLLERS] as? List<*>).orEmpty().filterNotNull()
    val controllers = (map[STATE_CONTROLLERS] as? List<*>).orEmpty().filterNotNull()
    main.post {
        retired = false
        val runtime = activeRuntime ?: return@post
        controllers.forEach(runtime::registerController)
        rotates.forEach(runtime::registerRotateController)
        runtime.onPrefsChanged()
    }
}

private fun Class<*>.findMethodUpward(
    name: String,
    argCount: Int? = null,
): Method? =
    generateSequence(this) { it.superclass }
        .firstNotNullOfOrNull { cls ->
            cls.optionalMethod(name, argCount)?.takeUnless { Modifier.isAbstract(it.modifiers) }
        }

private class IndicationBuilderBindings(
    val constructor: Constructor<*>,
    val setMessage: Method,
    val setTextColor: Method,
    val setIcon: Method?,
    val setMinVisibilityMillis: Method?,
    val build: Method,
) {
    fun buildIndication(
        message: CharSequence,
        textColor: ColorStateList,
        icon: Drawable?,
    ): Any? {
        val builder = constructor.newInstance()
        setMessage.invoke(builder, message)
        setTextColor.invoke(builder, textColor)
        if (icon != null && setIcon != null) {
            setIcon.invoke(builder, icon)
        }
        setMinVisibilityMillis?.invoke(builder, MIN_VISIBILITY_MS)
        return build.invoke(builder)
    }

    companion object {
        fun resolve(cl: ClassLoader): IndicationBuilderBindings? =
            resolving {
                val builderClass = cl.loadClass(INDICATION_BUILDER)
                val ctor = builderClass.getDeclaredConstructor().apply { isAccessible = true }
                val setMessage = builderClass.requiredMethod("setMessage", CharSequence::class.java)
                val setTextColor = builderClass.requiredMethod("setTextColor", ColorStateList::class.java)
                val setIcon = orNullIfMissing { builderClass.requiredMethod("setIcon", Drawable::class.java) }
                val setMinVis =
                    orNullIfMissing {
                        builderClass.requiredMethod("setMinVisibilityMillis", Long::class.javaPrimitiveType)
                    }
                val build = builderClass.requiredMethod("build")
                IndicationBuilderBindings(ctor, setMessage, setTextColor, setIcon, setMinVis, build)
            }.getOrNull()
    }
}

private class RotateBindings(
    val rotateClass: Class<*>,
    val updateIndication: Method,
    val hideIndication: Method?,
    val viewField: Field?,
    val initialTextColorField: Field?,
    val messageField: Field?,
    val builder: IndicationBuilderBindings?,
) {
    companion object {
        fun resolve(cl: ClassLoader): RotateBindings? =
            resolving {
                val rotate = cl.loadClass(ROTATE_CONTROLLER)
                val indication = cl.loadClass(INDICATION)
                val update =
                    rotate.requiredMethod(
                        "updateIndication",
                        Int::class.javaPrimitiveType,
                        indication,
                        Boolean::class.javaPrimitiveType,
                    )
                val hide =
                    orNullIfMissing {
                        rotate.requiredMethod("hideIndication", Int::class.javaPrimitiveType)
                    }
                RotateBindings(
                    rotateClass = rotate,
                    updateIndication = update,
                    hideIndication = hide,
                    viewField = rotate.findFieldUpward("mView"),
                    initialTextColorField = rotate.findFieldUpward("mInitialTextColorState"),
                    messageField = orNullIfMissing { indication.requiredField("mMessage") },
                    builder = IndicationBuilderBindings.resolve(cl),
                )
            }.getOrNull()
    }
}

private class ModularGlanceBindings(
    val controllerClass: Class<*>?,
    val computePower: Method?,
    val updateDeviceEntry: Method?,
    val setVisible: Method?,
    val contextField: Field?,
    val indicationViewField: Field?,
    val rotateControllerField: Field?,
    val rotate: RotateBindings?,
) {
    val allMembers: String
        get() =
            listOfNotNull(
                computePower,
                updateDeviceEntry,
                setVisible,
                rotate?.updateIndication,
            ).joinToString(",") { it.signature() }

    companion object {
        fun resolve(cl: ClassLoader): ModularGlanceBindings {
            val controller =
                resolving { cl.loadClass(GOOGLE_CONTROLLER) }.getOrNull()
                    ?: resolving { cl.loadClass(CONTROLLER) }.getOrNull()
            val computePower = controller?.findMethodUpward("computePowerIndication", 0)
            val updateDeviceEntry = controller?.findMethodUpward("updateDeviceEntryIndication", 1)
            val setVisible = controller?.findMethodUpward("setVisible", 1)
            val contextField = controller?.findFieldUpward("mContext")
            val indicationViewField =
                controller?.findFieldUpward("mLockScreenIndicationView")
                    ?: controller?.findFieldUpward("mTopIndicationView")
            val rotateControllerField = controller?.findFieldUpward("mRotateTextViewController")
            val rotate = RotateBindings.resolve(cl)

            if (computePower == null && rotate == null && updateDeviceEntry == null) {
                throw NoSuchMethodException(
                    "KeyguardIndicationControllerGoogle.computePowerIndication and " +
                        "KeyguardIndicationRotateTextViewController.updateIndication",
                )
            }
            return ModularGlanceBindings(
                controllerClass = controller,
                computePower = computePower,
                updateDeviceEntry = updateDeviceEntry,
                setVisible = setVisible,
                contextField = contextField,
                indicationViewField = indicationViewField,
                rotateControllerField = rotateControllerField,
                rotate = rotate,
            )
        }
    }
}

private class FixedSizeIconDrawable(
    delegate: Drawable,
    private val sizePx: Int,
) : DrawableWrapper(delegate) {
    init {
        setBounds(0, 0, sizePx, sizePx)
    }

    override fun getIntrinsicWidth(): Int = sizePx

    override fun getIntrinsicHeight(): Int = sizePx
}

private class GlanceMediaWatcher(
    private val context: Context,
    private val onMediaChanged: (GlanceMediaState?) -> Unit,
) {
    private val thread = HandlerThread("teguInjector-$TWEAK").apply { start() }
    private val worker = Handler(thread.looper)
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val controllers = linkedMapOf<MediaController, MediaController.Callback>()

    @Volatile private var closed = false

    private val listener =
        MediaSessionManager.OnActiveSessionsChangedListener { active ->
            isolated(TWEAK, "sessions") { replace(active.orEmpty()) }
        }

    fun start() {
        worker.post {
            isolated(TWEAK, "media-start") {
                if (closed || manager == null) return@isolated
                manager.addOnActiveSessionsChangedListener(listener, null, worker)
                replace(manager.getActiveSessions(null))
            }
        }
    }

    fun requestRefresh() {
        worker.post { isolated(TWEAK, "media-refresh") { refresh() } }
    }

    private fun replace(active: List<MediaController>) {
        if (closed) return
        unregisterAll()
        active.forEach { controller ->
            val cb =
                object : MediaController.Callback() {
                    override fun onMetadataChanged(metadata: MediaMetadata?) = requestRefresh()

                    override fun onPlaybackStateChanged(state: PlaybackState?) = requestRefresh()

                    override fun onSessionDestroyed() {
                        isolated(TWEAK, "session-destroyed") {
                            controllers.remove(controller)?.let(controller::unregisterCallback)
                            refresh()
                        }
                    }
                }
            controllers[controller] = cb
            controller.registerCallback(cb, worker)
        }
        refresh()
    }

    private fun unregisterAll() {
        controllers.forEach { (controller, cb) -> controller.unregisterCallback(cb) }
        controllers.clear()
    }

    private fun refresh() {
        if (closed) return
        val selected =
            controllers.keys.firstOrNull { controller ->
                val state = controller.playbackState?.state
                state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
            }
        if (selected == null) {
            onMediaChanged(null)
            return
        }
        val meta = selected.metadata
        val title =
            meta?.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                ?: meta?.getText(MediaMetadata.METADATA_KEY_TITLE)?.toString()?.trim().orEmpty()
        val artist =
            meta?.getText(MediaMetadata.METADATA_KEY_ARTIST)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                ?: meta?.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                ?: meta?.getText(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        onMediaChanged(
            GlanceMediaState(
                packageName = selected.packageName,
                title = title,
                artist = artist,
                isPlaying = true,
            ),
        )
    }

    @Synchronized
    fun close() {
        if (closed) return
        closed = true
        closing.removeAll { !it.thread.isAlive }
        closing.add(this)
        worker.post {
            isolated(TWEAK, "media-close") {
                manager?.removeOnActiveSessionsChangedListener(listener)
            }
            isolated(TWEAK, "media-unregister") { unregisterAll() }
            thread.quitSafely()
        }
    }

    fun awaitStopped() {
        thread.join(TimeUnit.SECONDS.toMillis(TEARDOWN_SECONDS))
        check(!thread.isAlive) { "$TWEAK media worker did not stop" }
    }
}

private class IndicationGlanceRuntime(
    val bindings: ModularGlanceBindings,
) {
    private val engine = ModularGlanceEngine()
    private val controllers = WeakHashMap<Any, Boolean>()
    private val rotateControllers = WeakHashMap<Any, Boolean>()
    private val swipeAttachedViews = WeakHashMap<TextView, Boolean>()

    @Volatile private var appContextRef: WeakReference<Context>? = null

    @Volatile private var watcher: GlanceMediaWatcher? = null

    private var cachedIconPkg: String? = null
    private var cachedIconInk = 0
    private var cachedMediaDrawable: Drawable? = null

    fun snapshotControllers(): List<Any> = synchronized(controllers) { controllers.keys.toList() }

    fun snapshotRotateControllers(): List<Any> = synchronized(rotateControllers) { rotateControllers.keys.toList() }

    fun registerController(controller: Any) {
        val isNew =
            synchronized(controllers) {
                controllers.put(controller, true) == null
            }
        val ctx =
            isolatedResult("context") {
                when (val raw = bindings.contextField?.get(controller)) {
                    is Context -> raw
                    is View -> raw.context
                    else -> null
                }
            }
        if (ctx != null) captureContext(ctx)

        val view =
            isolatedResult("indication-view") {
                bindings.indicationViewField?.get(controller) as? TextView
            }
        if (view != null) {
            captureContext(view.context)
            updateIndicationView(view)
        }

        val rotate =
            isolatedResult("rotate-field") {
                bindings.rotateControllerField?.get(controller)
            }
        if (rotate != null) {
            registerRotateController(rotate)
        } else if (isNew) {
            Logger.info("attached tweak=$TWEAK target=${controller.javaClass.simpleName}")
            syncMediaWatcher()
        }
    }

    fun registerRotateController(rotateController: Any) {
        val isNew =
            synchronized(rotateControllers) {
                rotateControllers.put(rotateController, true) == null
            }
        val view =
            isolatedResult("rotate-view") {
                bindings.rotate?.viewField?.get(rotateController) as? TextView
            }
        if (view != null) {
            captureContext(view.context)
            updateIndicationView(view)
        }
        if (isNew) {
            Logger.info("attached tweak=$TWEAK target=${rotateController.javaClass.simpleName}")
            syncMediaWatcher()
            pushToRotateController(rotateController, showAsap = true)
        }
    }

    fun onVisibilityChanged(visible: Boolean) {
        main.post {
            if (retired) return@post
            engine.onKeyguardLockedChanged(visible)
            if (visible) {
                pushAll(showAsap = true)
            }
        }
    }

    fun onPrefsChanged() {
        main.post {
            if (retired) return@post
            engine.updateConfig(currentConfig())
            syncMediaWatcher()
            updateAllIndicationViews()
            pushAll(showAsap = true)
        }
    }

    fun onReloadRejected() {
        onPrefsChanged()
    }

    fun retire() {
        watcher?.close()
        watcher = null
        detachSwipeListeners()
        clearRotateIndications()
        restoreAllIndicationMaxLines()
    }

    fun formatPowerIndication(
        controller: Any,
        stockText: String,
    ): CharSequence {
        registerController(controller)
        if (!enabledPref.enabled) return stockText
        // If native RotateTextViewController handles our dedicated Modular Glance slot, keep battery text clean.
        if (bindings.rotate?.builder != null && snapshotRotateControllers().isNotEmpty()) {
            pushAll(showAsap = false)
            return stockText
        }
        val ctx =
            appContextRef?.get()
                ?: isolatedResult("ctx") { bindings.contextField?.get(controller) as? Context }
                ?: return stockText
        val view = isolatedResult("view") { bindings.indicationViewField?.get(controller) as? TextView }
        val ink = view?.currentTextColor ?: Color.WHITE
        val glanceText = buildSpannable(ctx, engine.snapshot(), ink, embedIconInline = true) ?: return stockText
        return SpannableStringBuilder(stockText).append('\n').append(glanceText)
    }

    fun formatBatteryFallback(
        rotateController: Any,
        stockMessage: CharSequence,
    ): CharSequence? {
        registerRotateController(rotateController)
        if (!enabledPref.enabled) return null
        if (bindings.rotate?.builder != null) return null
        val view = isolatedResult("view") { bindings.rotate?.viewField?.get(rotateController) as? TextView }
        val ctx = view?.context ?: appContextRef?.get() ?: return null
        val ink = view?.currentTextColor ?: Color.WHITE
        val glanceText = buildSpannable(ctx, engine.snapshot(), ink, embedIconInline = true) ?: return null
        return SpannableStringBuilder(stockMessage).append('\n').append(glanceText)
    }

    private fun captureContext(context: Context) {
        if (appContextRef?.get() == null) {
            appContextRef = WeakReference(context.applicationContext ?: context)
            syncMediaWatcher()
        }
    }

    private fun currentConfig(): GlanceConfig =
        GlanceConfig(
            enabled = enabledPref.enabled,
            mediaEnabled = mediaPref.enabled,
            statusEnabled = statusPref.enabled,
            customEnabled = customEnabledPref.enabled,
            customText = customTextPref.value,
        )

    private fun syncMediaWatcher() {
        main.post {
            if (retired) return@post
            val cfg = currentConfig()
            engine.updateConfig(cfg)
            val watchMedia = cfg.enabled && cfg.mediaEnabled
            val ctx = appContextRef?.get()
            if (watchMedia && watcher == null && ctx != null) {
                watcher =
                    GlanceMediaWatcher(ctx) { media ->
                        main.post {
                            if (retired) return@post
                            engine.updateMedia(media)
                            pushAll(showAsap = true)
                        }
                    }.also { it.start() }
            } else if (!watchMedia && watcher != null) {
                watcher?.close()
                watcher = null
                engine.updateMedia(null)
                pushAll(showAsap = false)
            } else if (watchMedia) {
                watcher?.requestRefresh()
            }
        }
    }

    private fun updateAllIndicationViews() {
        val views = synchronized(indicationMaxLines) { indicationMaxLines.keys.toList() }
        views.forEach(::updateIndicationView)
    }

    private fun restoreAllIndicationMaxLines() {
        val views = synchronized(indicationMaxLines) { indicationMaxLines.entries.toList() }
        for ((view, stockMaxLines) in views) {
            if (view.maxLines != stockMaxLines) {
                runCatching { view.maxLines = stockMaxLines }
            }
        }
    }

    private fun updateIndicationView(view: TextView) {
        val update =
            Runnable {
                isolated(TWEAK, "indication-view") {
                    val stockMaxLines =
                        synchronized(indicationMaxLines) {
                            indicationMaxLines.getOrPut(view) { view.maxLines }
                        }
                    val targetMaxLines = if (!retired && enabledPref.enabled) Int.MAX_VALUE else stockMaxLines
                    if (view.maxLines != targetMaxLines) view.maxLines = targetMaxLines
                    ensureSwipeListener(view)
                }
            }
        if (view.handler?.looper == Looper.myLooper() && Looper.myLooper() != null) {
            update.run()
        } else {
            view.post(update)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureSwipeListener(view: TextView) {
        synchronized(swipeAttachedViews) {
            if (swipeAttachedViews.containsKey(view)) return
            swipeAttachedViews[view] = true
        }
        val touchSlop = ViewConfiguration.get(view.context).scaledTouchSlop
        val triggerPx = view.context.glanceDp(SWIPE_TRIGGER_DP).toFloat()
        var downX = 0f
        var downY = 0f
        var dragging = false

        view.setOnTouchListener { v, event ->
            val snapshot = engine.snapshot()
            val swipeEnabled = !retired && enabledPref.enabled && snapshot.activeCategories.size > 1
            if (!swipeEnabled) {
                dragging = false
                return@setOnTouchListener false
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    dragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (!dragging && abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.2f) {
                        dragging = true
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    dragging
                }

                MotionEvent.ACTION_UP -> {
                    val dx = event.x - downX
                    val wasDragging = dragging
                    dragging = false
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    if (wasDragging && abs(dx) >= triggerPx) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        if (dx < 0f) engine.swipeNext() else engine.swipePrevious()
                        pushAll(showAsap = true)
                        true
                    } else {
                        false
                    }
                }

                MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    false
                }

                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun detachSwipeListeners() {
        val views = synchronized(swipeAttachedViews) { swipeAttachedViews.keys.toList() }
        views.forEach { view -> runCatching { view.setOnTouchListener(null) } }
        synchronized(swipeAttachedViews) { swipeAttachedViews.clear() }
    }

    private fun pushAll(showAsap: Boolean) {
        snapshotRotateControllers().forEach { pushToRotateController(it, showAsap) }
    }

    private fun clearRotateIndications() {
        val rotateBindings = bindings.rotate ?: return
        snapshotRotateControllers().forEach { rc ->
            isolated(TWEAK, "clear-indication") {
                updatingSelf.set(true)
                try {
                    if (rotateBindings.hideIndication != null) {
                        rotateBindings.hideIndication.invoke(rc, INDICATION_TYPE_MODULAR_GLANCE)
                    } else {
                        rotateBindings.updateIndication.invoke(rc, INDICATION_TYPE_MODULAR_GLANCE, null, false)
                    }
                } finally {
                    updatingSelf.remove()
                }
            }
        }
    }

    private fun pushToRotateController(
        rotateController: Any,
        showAsap: Boolean,
    ) {
        val rotateBindings = bindings.rotate ?: return
        val builderBindings = rotateBindings.builder ?: return
        val snapshot = engine.snapshot()
        val shouldShow = !retired && enabledPref.enabled && snapshot.selectedCategory != null

        isolated(TWEAK, "push-indication") {
            updatingSelf.set(true)
            try {
                if (!shouldShow) {
                    if (rotateBindings.hideIndication != null) {
                        rotateBindings.hideIndication.invoke(rotateController, INDICATION_TYPE_MODULAR_GLANCE)
                    } else {
                        rotateBindings.updateIndication.invoke(
                            rotateController,
                            INDICATION_TYPE_MODULAR_GLANCE,
                            null,
                            false,
                        )
                    }
                    return@isolated
                }

                val view = rotateBindings.viewField?.get(rotateController) as? TextView
                view?.let(::updateIndicationView)
                val ctx = view?.context ?: appContextRef?.get() ?: return@isolated
                val colorStateList =
                    (rotateBindings.initialTextColorField?.get(rotateController) as? ColorStateList)
                        ?: view?.textColors
                        ?: ColorStateList.valueOf(Color.WHITE)
                val inkColor = view?.currentTextColor ?: colorStateList.defaultColor

                val useNativeIcon = builderBindings.setIcon != null
                val message =
                    buildSpannable(
                        context = ctx,
                        state = snapshot,
                        inkColor = inkColor,
                        embedIconInline = !useNativeIcon,
                    ) ?: return@isolated
                val icon =
                    if (useNativeIcon) {
                        resolveCategoryIcon(ctx, snapshot, inkColor)
                    } else {
                        null
                    }
                val indication = builderBindings.buildIndication(message, colorStateList, icon) ?: return@isolated
                rotateBindings.updateIndication.invoke(
                    rotateController,
                    INDICATION_TYPE_MODULAR_GLANCE,
                    indication,
                    showAsap,
                )
            } finally {
                updatingSelf.remove()
            }
        }
    }

    private fun buildSpannable(
        context: Context,
        state: GlanceRenderState,
        inkColor: Int,
        embedIconInline: Boolean,
    ): CharSequence? {
        val category = state.selectedCategory ?: return null
        val (primary, secondary) = resolveText(context, category, state)
        if (primary.isBlank()) return null

        val sb = SpannableStringBuilder()
        if (embedIconInline) {
            val icon = resolveCategoryIcon(context, state, inkColor)
            if (icon != null) {
                sb.append("  ")
                sb.setSpan(ImageSpan(icon, ImageSpan.ALIGN_CENTER), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        sb.append(primary)

        if (!secondary.isNullOrBlank()) {
            val start = sb.length + 1
            sb.append('\n').append(secondary)
            val end = sb.length
            sb.setSpan(RelativeSizeSpan(SECONDARY_SCALE), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(
                ForegroundColorSpan(withAlpha(inkColor, SECONDARY_ALPHA)),
                start,
                end,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }

        if (state.activeCategories.size > 1) {
            val dotsStart = sb.length + 1
            sb.append('\n')
            state.activeCategories.indices.forEach { index ->
                if (index > 0) sb.append("  ")
                val dotStart = sb.length
                sb.append("●")
                val alpha = if (index == state.selectedIndex) SECONDARY_ALPHA else DOT_IDLE_ALPHA
                sb.setSpan(
                    ForegroundColorSpan(withAlpha(inkColor, alpha)),
                    dotStart,
                    dotStart + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
            sb.setSpan(RelativeSizeSpan(DOTS_SCALE), dotsStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        return sb
    }

    private fun resolveText(
        context: Context,
        category: GlanceCategory,
        state: GlanceRenderState,
    ): Pair<String, String?> =
        when (category) {
            GlanceCategory.MEDIA -> {
                val media = state.media
                val title = media?.title.orEmpty()
                val artist =
                    media?.artist?.takeIf { it.isNotBlank() }
                        ?: media?.packageName?.let { appLabel(context, it) }
                title to artist
            }

            GlanceCategory.STATUS -> {
                val isGerman =
                    (context.resources.configuration.locales[0] ?: Locale.getDefault()).language == "de"
                val title = if (isGerman) "teguInjector aktiv" else "teguInjector active"
                title to "Pixel 9a • API 102"
            }

            GlanceCategory.CUSTOM_TEXT -> {
                state.customText to null
            }
        }

    private fun resolveCategoryIcon(
        context: Context,
        state: GlanceRenderState,
        inkColor: Int,
    ): Drawable? {
        val sizePx = context.glanceDp(ICON_SIZE_DP)
        val raw =
            when (state.selectedCategory) {
                GlanceCategory.MEDIA -> resolveMediaIcon(context, state.media?.packageName, inkColor, sizePx)
                GlanceCategory.STATUS -> StatusGlyphDrawable(inkColor, sizePx)
                GlanceCategory.CUSTOM_TEXT -> CustomNoteGlyphDrawable(inkColor, sizePx)
                null -> null
            } ?: return null
        return FixedSizeIconDrawable(raw, sizePx)
    }

    private fun resolveMediaIcon(
        context: Context,
        packageName: String?,
        inkColor: Int,
        sizePx: Int,
    ): Drawable {
        if (packageName == null) return MediaNoteGlyphDrawable(inkColor, sizePx)
        if (cachedIconPkg == packageName && cachedIconInk == inkColor && cachedMediaDrawable != null) {
            return cachedMediaDrawable!!
        }
        val built =
            extractSimplifiedAppIcon(context, packageName, inkColor, sizePx)
                ?: MediaNoteGlyphDrawable(inkColor, sizePx)
        cachedIconPkg = packageName
        cachedIconInk = inkColor
        cachedMediaDrawable = built
        return built
    }

    private fun appLabel(
        context: Context,
        packageName: String,
    ): String? =
        try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString().takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
}

private fun withAlpha(
    color: Int,
    alpha: Int,
): Int = (color and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)

private inline fun isolated(
    tweak: String,
    callback: String,
    action: () -> Unit,
) {
    try {
        action()
    } catch (e: Exception) {
        Logger.error("callback failed tweak=$tweak callback=$callback reason=${e.detail()}", e)
    } catch (e: LinkageError) {
        Logger.error("callback failed tweak=$tweak callback=$callback reason=${e.detail()}", e)
    }
}

private inline fun <T> isolatedResult(
    callback: String,
    action: () -> T?,
): T? =
    try {
        action()
    } catch (e: Exception) {
        Logger.error("callback failed tweak=$TWEAK callback=$callback reason=${e.detail()}", e)
        null
    } catch (e: LinkageError) {
        Logger.error("callback failed tweak=$TWEAK callback=$callback reason=${e.detail()}", e)
        null
    }

private fun XposedModule.installModularGlance(cl: ClassLoader): Boolean {
    retired = false
    val bindings =
        resolving { ModularGlanceBindings.resolve(cl) }.getOrElse {
            Logger.error(
                "target not found tweak=$TWEAK member=${it.member()} build=${Build.ID} reason=${it.reason()}",
            )
            return false
        }
    Logger.info("resolved tweak=$TWEAK members=${bindings.allMembers}")

    val runtime = IndicationGlanceRuntime(bindings)
    activeRuntime = runtime
    runtime.onPrefsChanged()

    bindings.computePower?.let { method ->
        hook(method).intercept { chain ->
            val result = chain.proceed()
            if (result !is String) return@intercept result
            isolatedResult("power-indication") {
                runtime.formatPowerIndication(chain.thisObject, result).toString()
            } ?: result
        }
    }

    bindings.updateDeviceEntry?.let { method ->
        hook(method).intercept { chain ->
            val result = chain.proceed()
            isolated(TWEAK, "device-entry") {
                runtime.registerController(chain.thisObject)
            }
            result
        }
    }

    bindings.setVisible?.let { method ->
        hook(method).intercept { chain ->
            val result = chain.proceed()
            isolated(TWEAK, "set-visible") {
                runtime.registerController(chain.thisObject)
                val visible = chain.getArg(0) as? Boolean ?: return@isolated
                runtime.onVisibilityChanged(visible)
            }
            result
        }
    }

    bindings.rotate?.let { rotateBindings ->
        for (ctor in rotateBindings.rotateClass.declaredConstructors) {
            hook(ctor).intercept { chain ->
                val result = chain.proceed()
                isolated(TWEAK, "rotate-ctor") {
                    val rc = chain.thisObject ?: return@isolated
                    main.post { if (!retired) runtime.registerRotateController(rc) }
                }
                result
            }
        }

        hook(rotateBindings.updateIndication).intercept { chain ->
            if (updatingSelf.get() == true) return@intercept chain.proceed()
            isolated(TWEAK, "rotate-update") {
                val rc = chain.thisObject ?: return@isolated
                runtime.registerRotateController(rc)
                val type = chain.getArg(0) as? Int
                val indication = chain.getArg(1)
                if (type == INDICATION_TYPE_BATTERY && indication != null && rotateBindings.messageField != null) {
                    val msg = rotateBindings.messageField.get(indication) as? CharSequence
                    if (msg != null) {
                        runtime.formatBatteryFallback(rc, msg)?.let {
                            rotateBindings.messageField.set(indication, it)
                        }
                    }
                }
            }
            chain.proceed()
        }
    }

    return true
}
