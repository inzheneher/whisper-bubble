package com.whisperbubble.service

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.whisperbubble.MainActivity
import com.whisperbubble.R
import com.whisperbubble.WhisperBubbleApp
import com.whisperbubble.audio.AudioRecorder
import com.whisperbubble.data.BubbleAnimationStyle
import com.whisperbubble.data.DictationRecord
import com.whisperbubble.data.SttProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import com.whisperbubble.util.userMessage
import kotlinx.coroutines.CancellationException

class BubbleOverlayService : Service() {

    companion object {
        const val ACTION_START = "com.whisperbubble.ACTION_START"
        const val ACTION_STOP = "com.whisperbubble.ACTION_STOP"
        private const val CHANNEL_ID = "whisper_bubble_overlay"
        private const val NOTIFICATION_ID = 1001

        /** Silence longer than this greys out the visualizer and gives one haptic tick. */
        private const val SILENCE_HINT_MS = 8_000L

        /** Elapsed time is shown in the pill only after this point. */
        private const val TIMER_VISIBLE_AFTER_MS = 60_000L

        /** Recordings with less voiced audio than this are not sent to STT. */
        private const val MIN_VOICED_MS = 250L

        private const val EDGE_MARGIN_DP = 8

        fun start(context: Context) {
            val intent = Intent(context, BubbleOverlayService::class.java).apply {
                action = ACTION_START
            }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, BubbleOverlayService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val recorder = AudioRecorder()

    private lateinit var windowManager: WindowManager
    private lateinit var layoutParams: WindowManager.LayoutParams
    private var rootContainer: LinearLayout? = null
    private var bubbleView: BubbleCanvasView? = null
    private var cancelView: CancelBadgeView? = null
    private var amplitudeJob: Job? = null
    private var statusJob: Job? = null
    private var visibilityJob: Job? = null
    private var dockedRight: Boolean = true

    private val app: WhisperBubbleApp
        get() = application as WhisperBubbleApp

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (rootContainer == null) {
            attachBubbleOverlay()
            observeBubbleSettingsAndVisibility()
            preloadLocalModelInBackground()
        }
        BubbleStateHolder.update { it.copy(serviceRunning = true, lastError = null) }
        return START_STICKY
    }

    private fun observeBubbleSettingsAndVisibility() {
        visibilityJob?.cancel()
        visibilityJob = serviceScope.launch {
            combine(BubbleStateHolder.state, app.settingsRepository.settingsFlow) { state, settings ->
                Pair(
                    !settings.onlyShowInTextFields ||
                        !DictationAccessibilityService.isConnected ||
                        state.isKeyboardVisible ||
                        state.phase != BubblePhase.IDLE,
                    settings.bubbleAnimationStyle
                )
            }.collect { (visible, style) ->
                bubbleView?.setAnimationStyle(style)
                rootContainer?.visibility = if (visible) View.VISIBLE else View.GONE
            }
        }
    }

    private fun preloadLocalModelInBackground() {
        serviceScope.launch(Dispatchers.IO) {
            runCatching {
                val settings = app.settingsRepository.settingsFlow.first()
                if (settings.sttProvider == SttProvider.LOCAL_WHISPER) {
                    val model = app.modelCatalog.findById(settings.selectedModelId)
                    if (model != null && app.modelCatalog.isDownloaded(model)) {
                        app.localWhisperEngine.preload(app.modelCatalog.modelFile(model))
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        visibilityJob?.cancel()
        amplitudeJob?.cancel()
        statusJob?.cancel()
        serviceScope.cancel()
        removeBubbleOverlay()
        BubbleStateHolder.update {
            it.copy(serviceRunning = false, phase = BubblePhase.IDLE, amplitude = 0f)
        }
        super.onDestroy()
    }

    private fun attachBubbleOverlay() {
        val density = resources.displayMetrics.density

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            // Anchored to the docked edge: when the content grows (bubble -> pill),
            // the window grows away from the edge in a single layout pass.
            gravity = Gravity.TOP or Gravity.RIGHT
            x = (EDGE_MARGIN_DP * density).toInt()
            y = (resources.displayMetrics.heightPixels * 0.45f).toInt()
        }

        disableWindowMoveAnimation(layoutParams)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // Absolute left/right layout: child order below is chosen per docked side.
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }

        val cancelBadge = CancelBadgeView(this, (36 * density).toInt()).apply {
            visibility = View.GONE
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = (6 * density).toInt()
            }
            layoutParams = lp
            setOnClickListener { cancelRecording() }
        }

        val bubble = BubbleCanvasView(this, density)
        setupBubbleTouch(bubble)

        rootContainer = container
        cancelView = cancelBadge
        bubbleView = bubble
        arrangeForDockSide()

        windowManager.addView(container, layoutParams)
    }

    /**
     * WindowManager animates position changes of overlay windows. A right-anchored window
     * that shrinks moves its left edge, so the system slides the orb from left to right.
     * The opt-out flag is hidden API; set it via reflection and ignore failures.
     */
    private fun disableWindowMoveAnimation(lp: WindowManager.LayoutParams) {
        runCatching {
            val cls = WindowManager.LayoutParams::class.java
            val flag = runCatching { cls.getField("PRIVATE_FLAG_NO_MOVE_ANIMATION").getInt(null) }
                .getOrDefault(0x00000040)
            val field = cls.getField("privateFlags")
            field.setInt(lp, field.getInt(lp) or flag)
        }
    }

    private fun setupBubbleTouch(view: View) {
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        val touchSlop = (10 * resources.displayMetrics.density)

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = layoutParams.x
                    initialY = layoutParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchX
                    val dy = event.rawY - touchY
                    if (!moved && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        moved = true
                        // Switch to absolute left-based coordinates for free dragging.
                        if (layoutParams.gravity == (Gravity.TOP or Gravity.RIGHT)) {
                            val w = rootContainer?.width ?: 0
                            layoutParams.gravity = Gravity.TOP or Gravity.LEFT
                            layoutParams.x = resources.displayMetrics.widthPixels - w - layoutParams.x
                        }
                        initialX = layoutParams.x
                        initialY = layoutParams.y
                        touchX = event.rawX
                        touchY = event.rawY
                    }
                    if (moved) {
                        layoutParams.x = (initialX + dx).toInt()
                        layoutParams.y = (initialY + dy).toInt()
                        rootContainer?.let { windowManager.updateViewLayout(it, layoutParams) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        onBubbleTapped()
                    } else {
                        snapToEdge()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun snapToEdge() {
        val screenWidth = resources.displayMetrics.widthPixels
        val viewWidth = rootContainer?.width ?: 0
        val centerX = layoutParams.x + viewWidth / 2
        dockedRight = centerX >= screenWidth / 2
        layoutParams.gravity = Gravity.TOP or (if (dockedRight) Gravity.RIGHT else Gravity.LEFT)
        layoutParams.x = (EDGE_MARGIN_DP * resources.displayMetrics.density).toInt()
        arrangeForDockSide()
        rootContainer?.let { windowManager.updateViewLayout(it, layoutParams) }
    }

    /**
     * Puts the cancel badge on the screen-center side and aligns the bubble body to the
     * docked edge, so expanding into a pill never moves the edge the user sees.
     */
    private fun arrangeForDockSide() {
        val container = rootContainer ?: return
        val badge = cancelView ?: return
        val bubble = bubbleView ?: return
        container.removeAllViews()
        val badgeLp = badge.layoutParams as LinearLayout.LayoutParams
        val gap = (6 * resources.displayMetrics.density).toInt()
        if (dockedRight) {
            badgeLp.marginStart = 0
            badgeLp.marginEnd = gap
            container.addView(badge)
            container.addView(bubble)
        } else {
            badgeLp.marginEnd = 0
            badgeLp.marginStart = gap
            container.addView(bubble)
            container.addView(badge)
        }
        badge.layoutParams = badgeLp
        bubble.setAlignRight(dockedRight)
    }

    private fun onBubbleTapped() {
        when (BubbleStateHolder.state.value.phase) {
            BubblePhase.IDLE -> startRecording()
            BubblePhase.RECORDING -> stopAndProcess()
            BubblePhase.TRANSCRIBING, BubblePhase.POST_PROCESSING -> Unit
        }
    }

    private fun startRecording() {
        runCatching { startForeground(NOTIFICATION_ID, buildNotification()) }
        val started = recorder.start(serviceScope)
        if (!started) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            showToast(getString(R.string.toast_no_mic))
            return
        }

        vibrate(25)
        cancelView?.apply {
            animate().cancel()
            alpha = 0f
            visibility = View.VISIBLE
            animate().alpha(1f).setStartDelay(120L).setDuration(160L).start()
        }
        bubbleView?.setPhase(BubblePhase.RECORDING)
        startStatusTicker()
        BubbleStateHolder.update { it.copy(phase = BubblePhase.RECORDING, lastError = null) }

        amplitudeJob?.cancel()
        amplitudeJob = serviceScope.launch {
            recorder.amplitude.collect { amp ->
                bubbleView?.pushAmplitude(amp)
                BubbleStateHolder.update { it.copy(amplitude = amp) }
            }
        }
    }

    private fun startStatusTicker() {
        statusJob?.cancel()
        statusJob = serviceScope.launch {
            var wasSilent = false
            while (true) {
                val elapsed = recorder.elapsedMs()
                val silent = recorder.silenceMs() >= SILENCE_HINT_MS
                if (silent && !wasSilent) vibrate(12)
                wasSilent = silent
                val timerSec = if (elapsed >= TIMER_VISIBLE_AFTER_MS) (elapsed / 1000L).toInt() else -1
                bubbleView?.setRecordingStatus(silent, timerSec)
                delay(250L)
            }
        }
    }

    private fun stopStatusTicker() {
        statusJob?.cancel()
        statusJob = null
        bubbleView?.setRecordingStatus(silent = false, timerSec = -1)
    }

    private fun hideCancelBadge() {
        cancelView?.apply {
            animate().cancel()
            visibility = View.GONE
        }
    }

    private fun cancelRecording() {
        amplitudeJob?.cancel()
        stopStatusTicker()
        hideCancelBadge()
        serviceScope.launch {
            recorder.cancel()
            vibrate(15)
            stopForeground(STOP_FOREGROUND_REMOVE)
            bubbleView?.setPhase(BubblePhase.IDLE)
            BubbleStateHolder.update { it.copy(phase = BubblePhase.IDLE, amplitude = 0f) }
        }
    }

    private fun stopAndProcess() {
        amplitudeJob?.cancel()
        stopStatusTicker()
        hideCancelBadge()
        vibrate(20)

        serviceScope.launch {
            bubbleView?.setPhase(BubblePhase.TRANSCRIBING)
            BubbleStateHolder.update { it.copy(phase = BubblePhase.TRANSCRIBING, amplitude = 0f) }

            val audio = recorder.stop()
            if (audio.samples.size < 3200 || audio.voicedMs < MIN_VOICED_MS) {
                // Too short or no voice: skip STT (avoids Whisper hallucinating on silence
                // and wasted cloud requests).
                if (audio.samples.size >= 3200) showToast(getString(R.string.toast_no_speech))
                stopForeground(STOP_FOREGROUND_REMOVE)
                bubbleView?.setPhase(BubblePhase.IDLE)
                BubbleStateHolder.update { it.copy(phase = BubblePhase.IDLE) }
                return@launch
            }

            try {
                val settings = app.settingsRepository.settingsFlow.first()
                val sttStart = System.currentTimeMillis()
                val sttResult = app.transcriber.transcribe(audio.samples, settings)
                val sttElapsedMs = System.currentTimeMillis() - sttStart
                val rawText = capitalizeFirstLetter(sttResult.text.trim())

                if (rawText.isEmpty()) {
                    showToast(getString(R.string.toast_no_speech))
                    bubbleView?.setPhase(BubblePhase.IDLE)
                    BubbleStateHolder.update { it.copy(phase = BubblePhase.IDLE) }
                    return@launch
                }

                bubbleView?.setPhase(BubblePhase.POST_PROCESSING)
                BubbleStateHolder.update { it.copy(phase = BubblePhase.POST_PROCESSING) }

                val ppResult = app.postProcessor.processDetailed(rawText, settings)
                val finalText = ppResult.text
                if (ppResult.error != null) {
                    showToast(getString(R.string.toast_pp_error, ppResult.error.take(80)))
                }

                app.historyStore.add(
                    DictationRecord(
                        rawText = rawText,
                        finalText = finalText,
                        sttEngine = sttResult.engineLabel,
                        postProcessLevel = if (ppResult.applied) {
                            "${getString(settings.postProcessLevel.labelRes)} (${getString(settings.postProcessProvider.labelRes)})"
                        } else if (ppResult.error != null) {
                            getString(R.string.history_llm_error)
                        } else {
                            getString(R.string.history_no_cleanup)
                        },
                        durationMs = audio.durationMs,
                        sttMs = sttElapsedMs
                    )
                )

                val inserted = withContext(Dispatchers.Main) {
                    DictationAccessibilityService.instance?.insertText(finalText) == true
                }

                if (inserted) {
                    vibrate(35)
                } else if (settings.copyToClipboardFallback) {
                    copyToClipboard(finalText)
                    showToast(getString(R.string.toast_copied_clipboard))
                    vibrate(35)
                } else {
                    showToast(getString(R.string.toast_no_field))
                }

                BubbleStateHolder.update {
                    it.copy(phase = BubblePhase.IDLE, lastMessage = finalText, lastError = null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val err = e.userMessage(this@BubbleOverlayService) ?: getString(R.string.toast_stt_error)
                showToast(err)
                BubbleStateHolder.update {
                    it.copy(phase = BubblePhase.IDLE, lastError = err)
                }
            } finally {
                stopForeground(STOP_FOREGROUND_REMOVE)
                bubbleView?.setPhase(BubblePhase.IDLE)
            }
        }
    }

    private fun capitalizeFirstLetter(text: String): String {
        val idx = text.indexOfFirst { it.isLetter() }
        if (idx < 0) return text
        return text.substring(0, idx) + text[idx].uppercaseChar() + text.substring(idx + 1)
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("WhisperBubble", text))
    }

    private fun showToast(message: String) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
    }

    private fun vibrate(ms: Long) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    private fun removeBubbleOverlay() {
        bubbleView?.stopAnim()
        rootContainer?.let {
            runCatching { windowManager.removeView(it) }
        }
        rootContainer = null
        bubbleView = null
        cancelView = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_bubble_channel),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = getString(R.string.notif_bubble_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, BubbleOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_bubble_title))
            .setContentText(getString(R.string.notif_bubble_text))
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .setShowWhen(false)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.notif_action_hide), stopIntent)
            .setOngoing(true)
            .build()
    }
}

private class BubbleCanvasView(
    context: Context,
    private val density: Float
) : View(context) {

    // macOS Aqua / Traffic-light light-green palette
    private val greenBright = Color.parseColor("#6BF178")
    private val greenCore = Color.parseColor("#28C840")
    private val greenDeep = Color.parseColor("#149E2A")
    private val greenGlow = Color.parseColor("#3832D74B")
    private val darkPillBg = Color.parseColor("#EB0D1410")
    private val greyBright = Color.parseColor("#A3AAA6")
    private val greyCore = Color.parseColor("#6F7773")

    private val circleSizePx = (58 * density).toInt()
    private val pillWidthPx = (142 * density).toInt()
    private val pillHeightPx = (52 * density).toInt()

    private var phase: BubblePhase = BubblePhase.IDLE
    private var style: BubbleAnimationStyle = BubbleAnimationStyle.BARS

    /** Body is aligned to the docked screen edge while morphing circle <-> pill. */
    private var alignRight: Boolean = true

    /** 0 = circle, 1 = pill. Drawn inside a view already sized to the pill, so the overlay
     *  window is resized once per transition instead of on every animation frame. */
    private var expand: Float = 0f
    private var wantExpanded: Boolean = false
    private var pendingExpandStart: Boolean = false
    private val argb = ArgbEvaluator()
    private val morphAnimator = ValueAnimator().apply {
        interpolator = DecelerateInterpolator(1.6f)
        addUpdateListener {
            expand = it.animatedValue as Float
            invalidate()
        }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                // Shrink the window only after the collapse animation has finished.
                if (!wantExpanded && expand <= 0f) requestLayout()
            }
        })
    }

    private var silent: Boolean = false
    private var timerSec: Int = -1
    private val timerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D9FFFFFF")
        textAlign = Paint.Align.CENTER
        textSize = 11f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        fontFeatureSettings = "tnum"
    }

    private var targetAmp: Float = 0f
    private var smoothAmp: Float = 0f
    private var animPhase: Float = 0f
    private val barCount = 7
    private val barHistory = FloatArray(barCount) { 0.12f }
    private val barCurrent = FloatArray(barCount) { 0.12f }
    private val barWeights = floatArrayOf(0.55f, 0.78f, 0.95f, 1.0f, 0.95f, 0.78f, 0.55f)

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val wavePath = Path()
    private val rectF = RectF()

    private val frameTicker = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            animPhase = (animPhase + 0.12f) % (2f * PI.toFloat() * 100f)
            smoothAmp += (targetAmp - smoothAmp) * 0.25f
            for (i in 0 until barCount) {
                val target = (barHistory[i] * barWeights[i]).coerceIn(0.10f, 1f)
                barCurrent[i] += (target - barCurrent[i]) * 0.28f
            }
            invalidate()
        }
    }

    private val isPillSized: Boolean
        get() = wantExpanded || expand > 0f || morphAnimator.isRunning

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Height is constant (circle size) so only the width ever changes.
        setMeasuredDimension(if (isPillSized) pillWidthPx else circleSizePx, circleSizePx)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (pendingExpandStart && w >= pillWidthPx) {
            pendingExpandStart = false
            animateExpand(1f)
        }
    }

    fun setAlignRight(right: Boolean) {
        if (alignRight != right) {
            alignRight = right
            invalidate()
        }
    }

    fun setRecordingStatus(silent: Boolean, timerSec: Int) {
        if (this.silent != silent || this.timerSec != timerSec) {
            this.silent = silent
            this.timerSec = timerSec
            invalidate()
        }
    }

    private fun animateExpand(target: Float) {
        morphAnimator.cancel()
        val distance = abs(target - expand)
        if (distance <= 0f) {
            if (target <= 0f) requestLayout()
            return
        }
        morphAnimator.setFloatValues(expand, target)
        if (target >= 1f) {
            morphAnimator.interpolator = DecelerateInterpolator(1.6f)
            morphAnimator.duration = (220L * distance).toLong().coerceAtLeast(60L)
        } else {
            // Ease-in-out so the collapse does not snap at the end.
            morphAnimator.interpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)
            morphAnimator.duration = (180L * distance).toLong().coerceAtLeast(60L)
        }
        morphAnimator.start()
    }

    fun setAnimationStyle(newStyle: BubbleAnimationStyle) {
        if (style != newStyle) {
            style = newStyle
            invalidate()
        }
    }

    fun setPhase(newPhase: BubblePhase) {
        val shouldExpand = newPhase == BubblePhase.RECORDING
        phase = newPhase
        if (newPhase == BubblePhase.IDLE) {
            targetAmp = 0f
            smoothAmp = 0f
            barHistory.fill(0.12f)
            barCurrent.fill(0.12f)
            if (frameTicker.isRunning) frameTicker.cancel()
        } else {
            if (!frameTicker.isRunning) frameTicker.start()
        }
        if (shouldExpand != wantExpanded) {
            wantExpanded = shouldExpand
            if (shouldExpand) {
                if (width == pillWidthPx) {
                    animateExpand(1f)
                } else {
                    // Resize the window first; start the morph once the new size is laid out.
                    pendingExpandStart = true
                    requestLayout()
                }
            } else {
                pendingExpandStart = false
                animateExpand(0f)
            }
        }
        invalidate()
    }

    fun pushAmplitude(amp: Float) {
        targetAmp = amp.coerceIn(0f, 1f)
        // Shift history left for lively histogram motion
        for (i in 0 until barCount - 1) {
            barHistory[i] = barHistory[i + 1]
        }
        val boosted = (0.14f + targetAmp * 0.86f).coerceIn(0.14f, 1f)
        barHistory[barCount - 1] = boosted
    }

    fun stopAnim() {
        frameTicker.cancel()
        morphAnimator.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (morphAnimator.isRunning || pendingExpandStart || (expand > 0f && expand < 1f)) {
            drawMorph(canvas)
            return
        }
        when (phase) {
            BubblePhase.IDLE -> drawIdleOrb(canvas)
            BubblePhase.RECORDING -> drawRecordingPill(canvas)
            BubblePhase.TRANSCRIBING, BubblePhase.POST_PROCESSING -> drawProcessingOrb(canvas)
        }
    }

    /** Circle <-> pill transition body, aligned to the docked edge. */
    private fun drawMorph(canvas: Canvas) {
        val p = expand.coerceIn(0f, 1f)
        val pad = 3f * density
        val orbD = circleSizePx * 0.84f
        val orbInset = (circleSizePx - orbD) / 2f
        val bodyW = orbD + (pillWidthPx - 2f * pad - orbD) * p
        val bodyH = orbD + (pillHeightPx - 2f * pad - orbD) * p
        val inset = orbInset + (pad - orbInset) * p
        val cy = height / 2f
        if (alignRight) {
            rectF.set(width - inset - bodyW, cy - bodyH / 2f, width - inset, cy + bodyH / 2f)
        } else {
            rectF.set(inset, cy - bodyH / 2f, inset + bodyW, cy + bodyH / 2f)
        }
        val radius = bodyH / 2f
        // Expanding fades from the green orb to the dark pill; collapsing stays dark.
        val expanding = wantExpanded
        val fromColor = if (expanding) greenCore else darkPillBg
        bgPaint.shader = null
        bgPaint.color = argb.evaluate(p, fromColor, darkPillBg) as Int
        canvas.drawRoundRect(rectF, radius, radius, bgPaint)
        strokePaint.color = greenCore
        strokePaint.strokeWidth = 1.8f * density
        canvas.drawRoundRect(rectF, radius, radius, strokePaint)

        // Expanding: the idle orb fades out early. Collapsing to idle: it fades in only
        // once the body is nearly circle-sized, so no green "tail" is visible.
        val orbAlpha = when {
            expanding -> 1f - p * 2.5f
            phase == BubblePhase.IDLE -> 1f - p * 4f
            else -> 0f
        }.coerceIn(0f, 1f)
        if (orbAlpha > 0f) {
            val save = canvas.saveLayerAlpha(
                0f, 0f, width.toFloat(), height.toFloat(), (orbAlpha * 255).toInt()
            )
            drawIdleOrb(canvas)
            canvas.restoreToCount(save)
        }
    }

    /** Orb center: the edge-side circle slot when the view is still pill-wide. */
    private fun orbCx(): Float = when {
        width <= circleSizePx -> width / 2f
        alignRight -> width - circleSizePx / 2f
        else -> circleSizePx / 2f
    }

    private val accentBright: Int get() = if (silent) greyBright else greenBright
    private val accentCore: Int get() = if (silent) greyCore else greenCore

    private val timerWidthPx: Float get() = if (timerSec >= 0) 34f * density else 0f

    private fun timerText(): String = "%d:%02d".format(timerSec / 60, timerSec % 60)

    private fun drawTimer(canvas: Canvas, cx: Float, cy: Float) {
        if (timerSec < 0) return
        val fm = timerPaint.fontMetrics
        canvas.drawText(timerText(), cx, cy - (fm.ascent + fm.descent) / 2f, timerPaint)
    }

    private fun drawGlossyGreenCircle(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        // Outer soft glow
        bgPaint.shader = null
        bgPaint.color = greenGlow
        canvas.drawCircle(cx, cy, r * 1.12f, bgPaint)

        // macOS Aqua green radial gradient
        bgPaint.shader = RadialGradient(
            cx,
            cy - r * 0.35f,
            r * 1.25f,
            intArrayOf(greenBright, greenCore, greenDeep),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, bgPaint)
        bgPaint.shader = null

        // Subtle bright top rim highlight
        strokePaint.color = Color.parseColor("#88A7FFAE")
        strokePaint.strokeWidth = 1.5f * density
        canvas.drawCircle(cx, cy, r - 0.8f * density, strokePaint)
    }

    private fun drawIdleOrb(canvas: Canvas) {
        val cx = orbCx()
        val cy = height / 2f
        val r = circleSizePx * 0.42f
        drawGlossyGreenCircle(canvas, cx, cy, r)
        drawMicIcon(canvas, cx, cy, r * 0.44f)
    }

    private fun drawRecordingPill(canvas: Canvas) {
        val pad = 3f * density
        val radius = (pillHeightPx - pad * 2f) / 2f
        val cy = height / 2f

        // Dark sleek pill body (view is circle-height; pill is vertically centered)
        rectF.set(pad, cy - radius, width - pad, cy + radius)
        bgPaint.shader = null
        bgPaint.color = darkPillBg
        canvas.drawRoundRect(rectF, radius, radius, bgPaint)

        // Glowing macOS green border (grey while no voice is heard)
        strokePaint.color = accentCore
        strokePaint.strokeWidth = (1.8f + smoothAmp * 1.2f) * density
        canvas.drawRoundRect(rectF, radius, radius, strokePaint)

        // Draw chosen visualization
        when (style) {
            BubbleAnimationStyle.BARS -> drawHistogramBars(canvas)
            BubbleAnimationStyle.WAVE -> drawWaveform(canvas)
            BubbleAnimationStyle.PULSE -> drawPulseInsidePill(canvas)
        }
    }

    private fun drawHistogramBars(canvas: Canvas) {
        val leftPad = 18f * density
        val rightArea = 34f * density + timerWidthPx
        val usableW = width - leftPad - rightArea
        val cy = height / 2f
        val maxBarH = pillHeightPx * 0.56f
        val barW = 4.6f * density
        val step = usableW / barCount

        barPaint.shader = LinearGradient(
            0f, cy - maxBarH / 2f, 0f, cy + maxBarH / 2f,
            intArrayOf(accentBright, accentCore),
            null,
            Shader.TileMode.CLAMP
        )

        for (i in 0 until barCount) {
            val idleWave = 0.06f * sin(animPhase * 1.4f + i * 0.8f)
            val norm = (barCurrent[i] + idleWave).coerceIn(0.14f, 1f)
            val h = maxBarH * norm
            val bx = leftPad + step * i + (step - barW) / 2f
            rectF.set(bx, cy - h / 2f, bx + barW, cy + h / 2f)
            canvas.drawRoundRect(rectF, barW / 2f, barW / 2f, barPaint)
        }
        barPaint.shader = null
        drawTimer(canvas, width - 34f * density - timerWidthPx / 2f, cy)

        // Compact glossy green stop button on the right
        val stopCx = width - 20f * density
        drawGlossyGreenCircle(canvas, stopCx, cy, 10.5f * density)
        val sq = 3.6f * density
        rectF.set(stopCx - sq, cy - sq, stopCx + sq, cy + sq)
        iconPaint.style = Paint.Style.FILL
        canvas.drawRoundRect(rectF, 1.2f * density, 1.2f * density, iconPaint)
    }

    private fun drawWaveform(canvas: Canvas) {
        val leftPad = 16f * density
        val rightPad = 34f * density + timerWidthPx
        val usableW = width - leftPad - rightPad
        val cy = height / 2f
        val maxAmpPx = pillHeightPx * 0.30f
        val liveAmp = (0.15f + smoothAmp * 0.85f) * maxAmpPx

        // Secondary translucent glow wave
        drawSineWave(
            canvas = canvas,
            startX = leftPad,
            widthPx = usableW,
            cy = cy,
            ampPx = liveAmp * 0.72f,
            freq = 2.4f,
            phaseShift = animPhase * 1.7f + 1.1f,
            color = if (silent) Color.parseColor("#66A3AAA6") else Color.parseColor("#666BF178"),
            strokePx = 2.0f * density
        )

        // Primary bright macOS green wave
        drawSineWave(
            canvas = canvas,
            startX = leftPad,
            widthPx = usableW,
            cy = cy,
            ampPx = liveAmp,
            freq = 3.0f,
            phaseShift = animPhase * 2.3f,
            color = accentBright,
            strokePx = 2.8f * density
        )
        drawTimer(canvas, width - 34f * density - timerWidthPx / 2f, cy)

        // Compact glossy green stop button on the right
        val stopCx = width - 20f * density
        drawGlossyGreenCircle(canvas, stopCx, cy, 10.5f * density)
        val sq = 3.6f * density
        rectF.set(stopCx - sq, cy - sq, stopCx + sq, cy + sq)
        iconPaint.style = Paint.Style.FILL
        canvas.drawRoundRect(rectF, 1.2f * density, 1.2f * density, iconPaint)
    }

    private fun drawSineWave(
        canvas: Canvas,
        startX: Float,
        widthPx: Float,
        cy: Float,
        ampPx: Float,
        freq: Float,
        phaseShift: Float,
        color: Int,
        strokePx: Float
    ) {
        wavePath.reset()
        val steps = 36
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = startX + t * widthPx
            // Taper smoothly to 0 at both ends (Hanning window)
            val envelope = sin(t * PI).toFloat()
            val y = cy + sin(t * freq * 2f * PI + phaseShift).toFloat() * ampPx * envelope
            if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
        }
        wavePaint.color = color
        wavePaint.strokeWidth = strokePx
        canvas.drawPath(wavePath, wavePaint)
    }

    private fun drawPulseInsidePill(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val baseR = 13f * density

        bgPaint.shader = null
        bgPaint.color = if (silent) Color.parseColor("#44A3AAA6") else Color.parseColor("#446BF178")
        canvas.drawCircle(cx, cy, baseR * (1.25f + smoothAmp * 0.55f), bgPaint)

        bgPaint.color = if (silent) Color.parseColor("#666F7773") else Color.parseColor("#6628C840")
        canvas.drawCircle(cx, cy, baseR * (1.08f + smoothAmp * 0.28f), bgPaint)

        drawGlossyGreenCircle(canvas, cx, cy, baseR)
        val sq = 4.2f * density
        rectF.set(cx - sq, cy - sq, cx + sq, cy + sq)
        iconPaint.style = Paint.Style.FILL
        canvas.drawRoundRect(rectF, 1.4f * density, 1.4f * density, iconPaint)
        drawTimer(canvas, 26f * density, cy)
    }

    private fun drawProcessingOrb(canvas: Canvas) {
        val cx = orbCx()
        val cy = height / 2f
        val r = circleSizePx * 0.42f

        bgPaint.shader = null
        bgPaint.color = darkPillBg
        canvas.drawCircle(cx, cy, r, bgPaint)

        strokePaint.color = Color.parseColor("#4428C840")
        strokePaint.strokeWidth = 2.5f * density
        canvas.drawCircle(cx, cy, r * 0.92f, strokePaint)

        strokePaint.color = if (phase == BubblePhase.TRANSCRIBING) greenBright else greenCore
        strokePaint.strokeWidth = 3.6f * density
        val arcR = r * 0.52f
        rectF.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
        val deg = (animPhase * 48f) % 360f
        canvas.drawArc(rectF, deg, 240f, false, strokePaint)
    }

    private fun drawMicIcon(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        iconPaint.strokeWidth = 2.0f * density
        iconPaint.style = Paint.Style.FILL
        rectF.set(cx - r * 0.42f, cy - r * 0.95f, cx + r * 0.42f, cy + r * 0.25f)
        canvas.drawRoundRect(rectF, r * 0.42f, r * 0.42f, iconPaint)

        iconPaint.style = Paint.Style.STROKE
        rectF.set(cx - r * 0.72f, cy - r * 0.25f, cx + r * 0.72f, cy + r * 0.65f)
        canvas.drawArc(rectF, 0f, 180f, false, iconPaint)

        canvas.drawLine(cx, cy + r * 0.65f, cx, cy + r * 1.0f, iconPaint)
        canvas.drawLine(cx - r * 0.38f, cy + r * 1.0f, cx + r * 0.38f, cy + r * 1.0f, iconPaint)
        iconPaint.style = Paint.Style.FILL
    }
}

private class CancelBadgeView(context: Context, private val sizePx: Int) : View(context) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CC141A16")
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#556BF178")
        style = Paint.Style.STROKE
        strokeWidth = sizePx * 0.04f
    }
    private val xPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeWidth = sizePx * 0.085f
        strokeCap = Paint.Cap.ROUND
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(sizePx, sizePx)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = sizePx * 0.44f
        canvas.drawCircle(cx, cy, r, bgPaint)
        canvas.drawCircle(cx, cy, r, borderPaint)
        val d = r * 0.34f
        canvas.drawLine(cx - d, cy - d, cx + d, cy + d, xPaint)
        canvas.drawLine(cx + d, cy - d, cx - d, cy + d, xPaint)
    }
}
