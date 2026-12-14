package com.lambda.teguinjector.xposed.hook.system

import android.app.KeyguardManager
import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.input.InputManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.view.InputEvent
import android.view.KeyEvent
import com.lambda.teguinjector.Target
import com.lambda.teguinjector.prefs.Prefs
import com.lambda.teguinjector.util.detail
import com.lambda.teguinjector.util.findFieldUpward
import com.lambda.teguinjector.util.member
import com.lambda.teguinjector.util.optionalField
import com.lambda.teguinjector.util.reason
import com.lambda.teguinjector.util.requiredField
import com.lambda.teguinjector.util.requiredMethod
import com.lambda.teguinjector.util.resolving
import com.lambda.teguinjector.util.signature
import com.lambda.teguinjector.xposed.Logger
import com.lambda.teguinjector.xposed.Switch
import com.lambda.teguinjector.xposed.Tweak
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private const val TWEAK = "VolumeTorch"
private const val PHONE_WINDOW_MANAGER = "com.android.server.policy.PhoneWindowManager"
private const val FLAG_INJECTED = 0x01000000
private const val INJECT_INPUT_EVENT_MODE_ASYNC = 0
private const val DOUBLE_PRESS_WINDOW_MS = 300L
private const val WAKE_LOCK_TIMEOUT_MS = 500L
private const val WAKE_LOCK_TAG = "teguInjector:VolumeTorch"

private val switch = Switch(Prefs.VOLUME_TORCH)
private val hapticSwitch = Switch(Prefs.VOLUME_TORCH_HAPTIC)

internal data class KeySnapshot(
    val downTime: Long,
    val eventTime: Long,
    val action: Int,
    val keyCode: Int,
    val repeatCount: Int,
    val metaState: Int,
    val deviceId: Int,
    val scanCode: Int,
    val flags: Int,
    val source: Int,
) {
    fun toKeyEvent(): KeyEvent =
        KeyEvent(
            downTime,
            eventTime,
            action,
            keyCode,
            repeatCount,
            metaState,
            deviceId,
            scanCode,
            flags,
            source,
        )

    companion object {
        fun from(event: KeyEvent): KeySnapshot =
            KeySnapshot(
                downTime = event.downTime,
                eventTime = event.eventTime,
                action = event.action,
                keyCode = event.keyCode,
                repeatCount = event.repeatCount,
                metaState = event.metaState,
                deviceId = event.deviceId,
                scanCode = event.scanCode,
                flags = event.flags,
                source = event.source,
            )
    }
}

internal sealed interface KeyDecision {
    data object PassThrough : KeyDecision

    data class ConsumeAndWait(
        val delayMs: Long,
    ) : KeyDecision

    data object ConsumeSwallowedUp : KeyDecision

    data object ToggleTorch : KeyDecision

    data class FlushAndPass(
        val down: KeySnapshot,
        val up: KeySnapshot?,
    ) : KeyDecision
}

internal data class TimeoutFlush(
    val down: KeySnapshot,
    val up: KeySnapshot?,
)

internal class DoublePressDetector(
    private val windowMs: Long = DOUBLE_PRESS_WINDOW_MS,
) {
    private enum class Phase {
        IDLE,
        PENDING_FIRST_UP,
        PENDING_SECOND_DOWN,
        SWALLOW_SECOND_UP,
        REPLAYING_HOLD,
    }

    private val lock = Any()
    private var phase = Phase.IDLE
    private var firstDown: KeySnapshot? = null
    private var firstUp: KeySnapshot? = null
    private var holdDownTime: Long = -1L
    private val replayedDownTimes = LinkedHashSet<Long>()

    fun onKeyEvent(
        snapshot: KeySnapshot,
        enabled: Boolean,
        locked: Boolean,
        injected: Boolean,
    ): KeyDecision =
        synchronized(lock) {
            if (snapshot.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) {
                return KeyDecision.PassThrough
            }

            if (injected) {
                return KeyDecision.PassThrough
            }

            if (phase == Phase.REPLAYING_HOLD &&
                snapshot.action == KeyEvent.ACTION_UP &&
                snapshot.downTime == holdDownTime
            ) {
                holdDownTime = -1L
                phase = Phase.IDLE
                replayedDownTimes.remove(snapshot.downTime)
                return KeyDecision.PassThrough
            }

            if (isTrackedReplay(snapshot)) {
                return KeyDecision.PassThrough
            }

            if (!enabled) {
                return flushIfPendingOrPass()
            }

            return when (phase) {
                Phase.IDLE -> {
                    if (locked && snapshot.action == KeyEvent.ACTION_DOWN && snapshot.repeatCount == 0) {
                        firstDown = snapshot
                        firstUp = null
                        phase = Phase.PENDING_FIRST_UP
                        KeyDecision.ConsumeAndWait(windowMs)
                    } else {
                        KeyDecision.PassThrough
                    }
                }

                Phase.PENDING_FIRST_UP -> {
                    when {
                        snapshot.action == KeyEvent.ACTION_UP -> {
                            firstUp = snapshot
                            phase = Phase.PENDING_SECOND_DOWN
                            KeyDecision.ConsumeSwallowedUp
                        }

                        snapshot.action == KeyEvent.ACTION_DOWN && snapshot.repeatCount > 0 -> {
                            val bufferedDown = firstDown
                            reset()
                            if (bufferedDown != null) {
                                holdDownTime = bufferedDown.downTime
                                phase = Phase.REPLAYING_HOLD
                                markReplayed(bufferedDown.downTime)
                                KeyDecision.FlushAndPass(bufferedDown, null)
                            } else {
                                KeyDecision.PassThrough
                            }
                        }

                        snapshot.action == KeyEvent.ACTION_DOWN -> {
                            val bufferedDown = firstDown
                            reset()
                            if (locked) {
                                phase = Phase.SWALLOW_SECOND_UP
                                KeyDecision.ToggleTorch
                            } else if (bufferedDown != null) {
                                markReplayed(bufferedDown.downTime)
                                KeyDecision.FlushAndPass(bufferedDown, null)
                            } else {
                                KeyDecision.PassThrough
                            }
                        }

                        else -> KeyDecision.PassThrough
                    }
                }

                Phase.PENDING_SECOND_DOWN -> {
                    if (snapshot.action == KeyEvent.ACTION_DOWN) {
                        val bufferedDown = firstDown
                        val bufferedUp = firstUp
                        val withinWindow = bufferedDown != null && (snapshot.eventTime - bufferedDown.downTime) <= windowMs
                        reset()
                        if (locked && withinWindow) {
                            phase = Phase.SWALLOW_SECOND_UP
                            KeyDecision.ToggleTorch
                        } else if (bufferedDown != null) {
                            markReplayed(bufferedDown.downTime)
                            KeyDecision.FlushAndPass(bufferedDown, bufferedUp)
                        } else {
                            KeyDecision.PassThrough
                        }
                    } else {
                        KeyDecision.PassThrough
                    }
                }

                Phase.SWALLOW_SECOND_UP -> {
                    if (snapshot.action == KeyEvent.ACTION_UP) {
                        phase = Phase.IDLE
                        KeyDecision.ConsumeSwallowedUp
                    } else if (snapshot.action == KeyEvent.ACTION_DOWN && snapshot.repeatCount == 0 && locked) {
                        firstDown = snapshot
                        firstUp = null
                        phase = Phase.PENDING_FIRST_UP
                        KeyDecision.ConsumeAndWait(windowMs)
                    } else {
                        phase = Phase.IDLE
                        KeyDecision.PassThrough
                    }
                }

                Phase.REPLAYING_HOLD -> {
                    if (snapshot.action == KeyEvent.ACTION_UP && snapshot.downTime == holdDownTime) {
                        holdDownTime = -1L
                        phase = Phase.IDLE
                    }
                    KeyDecision.PassThrough
                }
            }
        }

    fun onTimeout(): TimeoutFlush? =
        synchronized(lock) {
            when (phase) {
                Phase.PENDING_FIRST_UP -> {
                    val down = firstDown ?: return null.also { reset() }
                    reset()
                    holdDownTime = down.downTime
                    phase = Phase.REPLAYING_HOLD
                    markReplayed(down.downTime)
                    TimeoutFlush(down, null)
                }

                Phase.PENDING_SECOND_DOWN -> {
                    val down = firstDown ?: return null.also { reset() }
                    val up = firstUp
                    reset()
                    markReplayed(down.downTime)
                    TimeoutFlush(down, up)
                }

                else -> null
            }
        }

    fun resetAll() {
        synchronized(lock) {
            reset()
            holdDownTime = -1L
            replayedDownTimes.clear()
        }
    }

    private fun flushIfPendingOrPass(): KeyDecision {
        val down = firstDown
        val up = firstUp
        reset()
        holdDownTime = -1L
        return if (down != null) {
            markReplayed(down.downTime)
            KeyDecision.FlushAndPass(down, up)
        } else {
            KeyDecision.PassThrough
        }
    }

    private fun isTrackedReplay(snapshot: KeySnapshot): Boolean {
        if (snapshot.downTime !in replayedDownTimes) return false
        if (snapshot.action == KeyEvent.ACTION_UP) {
            replayedDownTimes.remove(snapshot.downTime)
        }
        return true
    }

    private fun markReplayed(downTime: Long) {
        if (replayedDownTimes.size >= 8) {
            replayedDownTimes.iterator().let { iterator ->
                if (iterator.hasNext()) {
                    iterator.next()
                    iterator.remove()
                }
            }
        }
        replayedDownTimes.add(downTime)
    }

    private fun reset() {
        phase = Phase.IDLE
        firstDown = null
        firstUp = null
    }
}

private class TorchController(
    private val context: Context,
    private val handler: Handler,
) {
    private val cameraManager: CameraManager? = context.getSystemService(CameraManager::class.java)
    private val torchEnabled = AtomicBoolean(false)
    private val cameraIdRef = AtomicReference<String?>(null)
    private val registered = AtomicBoolean(false)

    private val callback =
        object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(
                cameraId: String,
                enabled: Boolean,
            ) {
                val trackedId = ensureCameraId() ?: return
                if (cameraId == trackedId) {
                    torchEnabled.set(enabled)
                }
            }

            override fun onTorchModeUnavailable(cameraId: String) {
                val trackedId = cameraIdRef.get() ?: return
                if (cameraId == trackedId) {
                    torchEnabled.set(false)
                }
            }
        }

    fun register() {
        val cm = cameraManager ?: return
        ensureCameraId()
        if (registered.compareAndSet(false, true)) {
            try {
                cm.registerTorchCallback(callback, handler)
            } catch (e: Exception) {
                registered.set(false)
                Logger.warn("torch callback register failed tweak=$TWEAK reason=${e.detail()}", e)
            }
        }
    }

    fun unregister() {
        val cm = cameraManager ?: return
        if (registered.compareAndSet(true, false)) {
            try {
                cm.unregisterTorchCallback(callback)
            } catch (e: Exception) {
                Logger.warn("torch callback unregister failed tweak=$TWEAK reason=${e.detail()}", e)
            }
        }
    }

    fun toggle(): Boolean {
        val cm = cameraManager ?: return false
        val cameraId = ensureCameraId() ?: return false
        val targetState = !torchEnabled.get()
        return try {
            cm.setTorchMode(cameraId, targetState)
            torchEnabled.set(targetState)
            Logger.debug { "torch toggled cameraId=$cameraId enabled=$targetState" }
            true
        } catch (e: CameraAccessException) {
            Logger.warn("torch toggle failed tweak=$TWEAK cameraId=$cameraId reason=${e.detail()}", e)
            false
        } catch (e: Exception) {
            Logger.warn("torch toggle failed tweak=$TWEAK cameraId=$cameraId reason=${e.detail()}", e)
            false
        }
    }

    private fun ensureCameraId(): String? {
        cameraIdRef.get()?.let { return it }
        val cm = cameraManager ?: return null
        val found = resolveFlashCameraId(cm) ?: return null
        cameraIdRef.compareAndSet(null, found)
        return cameraIdRef.get()
    }

    private fun resolveFlashCameraId(cm: CameraManager): String? =
        try {
            var fallback: String? = null
            var backFlash: String? = null
            for (id in cm.cameraIdList) {
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (!hasFlash) continue
                if (fallback == null) fallback = id
                if (chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK) {
                    backFlash = id
                    break
                }
            }
            backFlash ?: fallback
        } catch (e: Exception) {
            Logger.warn("flash camera lookup failed tweak=$TWEAK reason=${e.detail()}", e)
            null
        }
}

private class VolumeTorchBindings(
    val interceptKeyBeforeQueueing: Method,
    val contextField: Field,
    val handlerField: Field?,
) {
    companion object {
        fun resolve(cl: ClassLoader): VolumeTorchBindings {
            val pwm = cl.loadClass(PHONE_WINDOW_MANAGER)
            val intercept =
                pwm.requiredMethod(
                    "interceptKeyBeforeQueueing",
                    KeyEvent::class.java,
                    Int::class.javaPrimitiveType,
                )
            val contextField = pwm.findFieldUpward("mContext") ?: pwm.requiredField("mContext")
            val handlerField = pwm.optionalField("mHandler")
            return VolumeTorchBindings(intercept, contextField, handlerField)
        }
    }
}

private class VolumeTorchRuntime(
    private val context: Context,
    private val handler: Handler,
) {
    val detector = DoublePressDetector()
    private val torch = TorchController(context, handler)
    private val powerManager: PowerManager? = context.getSystemService(PowerManager::class.java)
    private val keyguardManager: KeyguardManager? = context.getSystemService(KeyguardManager::class.java)
    private val inputManager: InputManager? = context.getSystemService(InputManager::class.java)
    private val audioManager: AudioManager? = context.getSystemService(AudioManager::class.java)
    private val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    private val injectMethod: Method? =
        runCatching {
            InputManager::class.java
                .getDeclaredMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
                .apply { isAccessible = true }
        }.getOrNull()

    private val wakeLock: PowerManager.WakeLock? =
        runCatching {
            powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)?.apply {
                setReferenceCounted(false)
            }
        }.getOrNull()

    private val timeoutRunnable =
        Runnable {
            releaseWakeLock()
            val flush = detector.onTimeout() ?: return@Runnable
            replayKeySequence(flush.down, flush.up)
        }

    fun start() {
        torch.register()
    }

    fun stop() {
        handler.removeCallbacks(timeoutRunnable)
        releaseWakeLock()
        detector.resetAll()
        torch.unregister()
    }

    fun isDeviceLocked(): Boolean {
        val screenOff = powerManager?.isInteractive == false
        val keyguardLocked = keyguardManager?.isKeyguardLocked == true
        return screenOff || keyguardLocked
    }

    fun scheduleTimeout(delayMs: Long) {
        handler.removeCallbacks(timeoutRunnable)
        acquireWakeLock()
        handler.postDelayed(timeoutRunnable, delayMs)
    }

    fun cancelTimeout() {
        handler.removeCallbacks(timeoutRunnable)
        releaseWakeLock()
    }

    fun toggleTorchAndVibrate() {
        cancelTimeout()
        if (torch.toggle() && hapticSwitch.enabled) {
            vibrateFeedback()
        }
    }

    fun replayKeySequence(
        down: KeySnapshot,
        up: KeySnapshot?,
    ) {
        val im = inputManager
        val method = injectMethod
        if (im != null && method != null) {
            try {
                method.invoke(im, down.toKeyEvent(), INJECT_INPUT_EVENT_MODE_ASYNC)
                if (up != null) {
                    method.invoke(im, up.toKeyEvent(), INJECT_INPUT_EVENT_MODE_ASYNC)
                }
                return
            } catch (e: Exception) {
                Logger.warn("injectInputEvent failed tweak=$TWEAK reason=${e.detail()}", e)
            }
        }
        try {
            audioManager?.adjustSuggestedStreamVolume(
                AudioManager.ADJUST_LOWER,
                AudioManager.USE_DEFAULT_STREAM_TYPE,
                AudioManager.FLAG_SHOW_UI,
            )
        } catch (e: Exception) {
            Logger.warn("fallback volume adjust failed tweak=$TWEAK reason=${e.detail()}", e)
        }
    }

    private fun vibrateFeedback() {
        val v = vibrator ?: return
        try {
            val effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            val attrs =
                VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK)
                    .build()
            v.vibrate(effect, attrs)
        } catch (e: Exception) {
            Logger.warn("haptic vibrate failed tweak=$TWEAK reason=${e.detail()}", e)
        }
    }

    private fun acquireWakeLock() {
        try {
            wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MS)
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock.release()
            }
        } catch (_: Exception) {
        }
    }
}

@Volatile private var activeRuntime: VolumeTorchRuntime? = null

internal val volumeTorch =
    Tweak(
        key = TWEAK,
        targets = setOf(Target.SYSTEM),
        prefs = listOf(switch, hapticSwitch),
        saveState = {
            activeRuntime?.stop()
            null
        },
        onReloadRejected = {
            activeRuntime?.start()
        },
        install = XposedModule::installVolumeTorch,
    )

private fun XposedModule.installVolumeTorch(cl: ClassLoader): Boolean {
    val bindings =
        resolving { VolumeTorchBindings.resolve(cl) }.getOrElse {
            Logger.error(
                "target not found tweak=$TWEAK member=${it.member()} build=${Build.ID} reason=${it.reason()}",
            )
            return false
        }
    Logger.info("resolved tweak=$TWEAK members=${bindings.interceptKeyBeforeQueueing.signature()}")

    hook(bindings.interceptKeyBeforeQueueing).intercept { chain ->
        val event = chain.getArg(0) as? KeyEvent ?: return@intercept chain.proceed()
        val policyFlags = (chain.getArg(1) as? Int) ?: 0

        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) {
            return@intercept chain.proceed()
        }

        val receiver = chain.thisObject ?: return@intercept chain.proceed()
        val runtime = ensureRuntime(receiver, bindings) ?: return@intercept chain.proceed()

        if (!switch.enabled) {
            val decision =
                runtime.detector.onKeyEvent(
                    KeySnapshot.from(event),
                    enabled = false,
                    locked = false,
                    injected = (policyFlags and FLAG_INJECTED) != 0,
                )
            if (decision is KeyDecision.FlushAndPass) {
                runtime.cancelTimeout()
                runtime.replayKeySequence(decision.down, decision.up)
            }
            return@intercept chain.proceed()
        }

        val injected = (policyFlags and FLAG_INJECTED) != 0
        val locked = runtime.isDeviceLocked()
        val decision =
            runtime.detector.onKeyEvent(
                snapshot = KeySnapshot.from(event),
                enabled = true,
                locked = locked,
                injected = injected,
            )

        when (decision) {
            KeyDecision.PassThrough -> chain.proceed()
            is KeyDecision.ConsumeAndWait -> {
                runtime.scheduleTimeout(decision.delayMs)
                0
            }
            KeyDecision.ConsumeSwallowedUp -> 0
            KeyDecision.ToggleTorch -> {
                runtime.toggleTorchAndVibrate()
                0
            }
            is KeyDecision.FlushAndPass -> {
                runtime.cancelTimeout()
                runtime.replayKeySequence(decision.down, decision.up)
                chain.proceed()
            }
        }
    }
    return true
}

private fun ensureRuntime(
    phoneWindowManager: Any,
    bindings: VolumeTorchBindings,
): VolumeTorchRuntime? {
    activeRuntime?.let { return it }
    return synchronized(VolumeTorchRuntime::class.java) {
        activeRuntime?.let { return@synchronized it }
        val context =
            runCatching { bindings.contextField.get(phoneWindowManager) as? Context }
                .onFailure { Logger.error("context lookup failed tweak=$TWEAK reason=${it.detail()}", it) }
                .getOrNull() ?: return@synchronized null
        val handler =
            runCatching { bindings.handlerField?.get(phoneWindowManager) as? Handler }
                .getOrNull() ?: Handler(Looper.getMainLooper())
        VolumeTorchRuntime(context, handler).also {
            it.start()
            activeRuntime = it
        }
    }
}
