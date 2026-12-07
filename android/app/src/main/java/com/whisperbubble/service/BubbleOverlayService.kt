package com.whisperbubble.service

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
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.whisperbubble.MainActivity
import com.whisperbubble.WhisperBubbleApp
import com.whisperbubble.audio.AudioRecorder
import com.whisperbubble.data.DictationRecord
import com.whisperbubble.data.SttProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class BubbleOverlayService : Service() {

    companion object {
        const val ACTION_START = "com.whisperbubble.ACTION_START"
        const val ACTION_STOP = "com.whisperbubble.ACTION_STOP"
        private const val CHANNEL_ID = "whisper_bubble_overlay"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, BubbleOverlayService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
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
    private var visibilityJob: Job? = null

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

        startForeground(NOTIFICATION_ID, buildNotification())
        if (rootContainer == null) {
            attachBubbleOverlay()
            observeBubbleVisibility()
            preloadLocalModelInBackground()
        }
        BubbleStateHolder.update { it.copy(serviceRunning = true, lastError = null) }
        return START_STICKY
    }

    private fun observeBubbleVisibility() {
        visibilityJob?.cancel()
        visibilityJob = serviceScope.launch {
            combine(BubbleStateHolder.state, app.settingsRepository.settingsFlow) { state, settings ->
                val shouldShow = !settings.onlyShowInTextFields ||
                    !DictationAccessibilityService.isConnected ||
                    state.isTextFieldFocused ||
                    state.phase != BubblePhase.IDLE
                shouldShow
            }.collect { visible ->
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
        serviceScope.cancel()
        removeBubbleOverlay()
        BubbleStateHolder.update {
            it.copy(serviceRunning = false, phase = BubblePhase.IDLE, amplitude = 0f)
        }
        super.onDestroy()
    }

    private fun attachBubbleOverlay() {
        val density = resources.displayMetrics.density
        val screenWidth = resources.displayMetrics.widthPixels

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenWidth - (80 * density).toInt()
            y = (resources.displayMetrics.heightPixels * 0.45f).toInt()
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val cancelBadge = CancelBadgeView(this, (36 * density).toInt()).apply {
            visibility = View.GONE
            setOnClickListener { cancelRecording() }
        }

        val bubble = BubbleCanvasView(this, (60 * density).toInt())
        setupBubbleTouch(bubble)

        container.addView(cancelBadge)
        container.addView(bubble)

        rootContainer = container
        cancelView = cancelBadge
        bubbleView = bubble

        windowManager.addView(container, layoutParams)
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
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        moved = true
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
        val margin = (8 * resources.displayMetrics.density).toInt()
        val centerX = layoutParams.x + viewWidth / 2
        layoutParams.x = if (centerX < screenWidth / 2) margin else (screenWidth - viewWidth - margin)
        rootContainer?.let { windowManager.updateViewLayout(it, layoutParams) }
    }

    private fun onBubbleTapped() {
        when (BubbleStateHolder.state.value.phase) {
            BubblePhase.IDLE -> startRecording()
            BubblePhase.RECORDING -> stopAndProcess()
            BubblePhase.TRANSCRIBING, BubblePhase.POST_PROCESSING -> {
                // Busy processing
            }
        }
    }

    private fun startRecording() {
        val started = recorder.start(serviceScope)
        if (!started) {
            showToast("Нет доступа к микрофону")
            return
        }

        vibrate(25)
        cancelView?.visibility = View.VISIBLE
        bubbleView?.setPhase(BubblePhase.RECORDING)
        BubbleStateHolder.update { it.copy(phase = BubblePhase.RECORDING, lastError = null) }

        amplitudeJob?.cancel()
        amplitudeJob = serviceScope.launch {
            recorder.amplitude.collect { amp ->
                bubbleView?.setAmplitude(amp)
                BubbleStateHolder.update { it.copy(amplitude = amp) }
            }
        }
    }

    private fun cancelRecording() {
        amplitudeJob?.cancel()
        cancelView?.visibility = View.GONE
        serviceScope.launch {
            recorder.cancel()
            vibrate(15)
            bubbleView?.setPhase(BubblePhase.IDLE)
            BubbleStateHolder.update { it.copy(phase = BubblePhase.IDLE, amplitude = 0f) }
        }
    }

    private fun stopAndProcess() {
        amplitudeJob?.cancel()
        cancelView?.visibility = View.GONE
        vibrate(20)

        serviceScope.launch {
            bubbleView?.setPhase(BubblePhase.TRANSCRIBING)
            BubbleStateHolder.update { it.copy(phase = BubblePhase.TRANSCRIBING, amplitude = 0f) }

            val audio = recorder.stop()
            if (audio.samples.size < 3200) {
                bubbleView?.setPhase(BubblePhase.IDLE)
                BubbleStateHolder.update { it.copy(phase = BubblePhase.IDLE) }
                return@launch
            }

            try {
                val settings = app.settingsRepository.settingsFlow.first()
                val sttStart = System.currentTimeMillis()
                val sttResult = app.transcriber.transcribe(audio.samples, settings)
                val sttElapsedMs = System.currentTimeMillis() - sttStart
                val rawText = sttResult.text.trim()

                if (rawText.isEmpty()) {
                    showToast("Речь не распознана")
                    bubbleView?.setPhase(BubblePhase.IDLE)
                    BubbleStateHolder.update { it.copy(phase = BubblePhase.IDLE) }
                    return@launch
                }

                bubbleView?.setPhase(BubblePhase.POST_PROCESSING)
                BubbleStateHolder.update { it.copy(phase = BubblePhase.POST_PROCESSING) }

                val finalText = app.postProcessor.process(rawText, settings)

                app.historyStore.add(
                    DictationRecord(
                        rawText = rawText,
                        finalText = finalText,
                        sttEngine = sttResult.engineLabel,
                        postProcessLevel = settings.postProcessLevel.label,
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
                    showToast("Скопировано в буфер обмена")
                    vibrate(35)
                } else {
                    showToast("Поле ввода не выбрано")
                }

                BubbleStateHolder.update {
                    it.copy(phase = BubblePhase.IDLE, lastMessage = finalText, lastError = null)
                }
            } catch (e: Exception) {
                val err = e.message ?: "Ошибка распознавания"
                showToast(err)
                BubbleStateHolder.update {
                    it.copy(phase = BubblePhase.IDLE, lastError = err)
                }
            } finally {
                bubbleView?.setPhase(BubblePhase.IDLE)
            }
        }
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
                "WhisperBubble Overlay",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Плавающий бабл для голосовой диктовки"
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
            .setContentTitle("WhisperBubble активен")
            .setContentText("Нажми на бабл, чтобы надиктовать текст")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Скрыть", stopIntent)
            .setOngoing(true)
            .build()
    }
}

private class BubbleCanvasView(context: Context, private val sizePx: Int) : View(context) {
    private var phase: BubblePhase = BubblePhase.IDLE
    private var amplitude: Float = 0f
    private var spinAngle: Float = 0f

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = sizePx * 0.08f
        strokeCap = Paint.Cap.ROUND
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
        strokeWidth = sizePx * 0.06f
        strokeCap = Paint.Cap.ROUND
    }
    private val arcRect = RectF()

    private val spinner = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 950L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            spinAngle = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val padded = (sizePx * 1.25f).toInt()
        setMeasuredDimension(padded, padded)
    }

    fun setPhase(newPhase: BubblePhase) {
        phase = newPhase
        if (newPhase == BubblePhase.TRANSCRIBING || newPhase == BubblePhase.POST_PROCESSING) {
            if (!spinner.isRunning) spinner.start()
        } else {
            if (spinner.isRunning) spinner.cancel()
        }
        invalidate()
    }

    fun setAmplitude(amp: Float) {
        amplitude = amp
        invalidate()
    }

    fun stopAnim() {
        spinner.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val baseRadius = sizePx * 0.44f

        when (phase) {
            BubblePhase.IDLE -> {
                bgPaint.color = Color.parseColor("#E6161B26")
                canvas.drawCircle(cx, cy, baseRadius, bgPaint)
                ringPaint.color = Color.parseColor("#806366F1")
                ringPaint.strokeWidth = sizePx * 0.045f
                canvas.drawCircle(cx, cy, baseRadius, ringPaint)
                drawMicIcon(canvas, cx, cy, baseRadius * 0.42f)
            }
            BubblePhase.RECORDING -> {
                // Live pulse ring
                bgPaint.color = Color.parseColor("#44EF4444")
                val pulseR = baseRadius * (1.05f + amplitude * 0.30f)
                canvas.drawCircle(cx, cy, pulseR, bgPaint)

                bgPaint.color = Color.parseColor("#FFEF4444")
                canvas.drawCircle(cx, cy, baseRadius, bgPaint)

                // Stop square icon
                val half = baseRadius * 0.30f
                arcRect.set(cx - half, cy - half, cx + half, cy + half)
                canvas.drawRoundRect(arcRect, half * 0.35f, half * 0.35f, iconPaint)
            }
            BubblePhase.TRANSCRIBING, BubblePhase.POST_PROCESSING -> {
                bgPaint.color = if (phase == BubblePhase.TRANSCRIBING) {
                    Color.parseColor("#FF4F46E5")
                } else {
                    Color.parseColor("#FF7C3AED")
                }
                canvas.drawCircle(cx, cy, baseRadius, bgPaint)

                ringPaint.color = Color.WHITE
                ringPaint.strokeWidth = sizePx * 0.07f
                val r = baseRadius * 0.48f
                arcRect.set(cx - r, cy - r, cx + r, cy + r)
                canvas.drawArc(arcRect, spinAngle, 250f, false, ringPaint)
            }
        }
    }

    private fun drawMicIcon(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        // Capsule
        iconPaint.style = Paint.Style.FILL
        arcRect.set(cx - r * 0.42f, cy - r * 0.95f, cx + r * 0.42f, cy + r * 0.25f)
        canvas.drawRoundRect(arcRect, r * 0.42f, r * 0.42f, iconPaint)

        // U-arc
        iconPaint.style = Paint.Style.STROKE
        arcRect.set(cx - r * 0.72f, cy - r * 0.25f, cx + r * 0.72f, cy + r * 0.65f)
        canvas.drawArc(arcRect, 0f, 180f, false, iconPaint)

        // Stem
        canvas.drawLine(cx, cy + r * 0.65f, cx, cy + r * 1.0f, iconPaint)
        canvas.drawLine(cx - r * 0.38f, cy + r * 1.0f, cx + r * 0.38f, cy + r * 1.0f, iconPaint)
        iconPaint.style = Paint.Style.FILL
    }
}

private class CancelBadgeView(context: Context, private val sizePx: Int) : View(context) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CC1F2937")
        style = Paint.Style.FILL
    }
    private val xPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeWidth = sizePx * 0.09f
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
        val d = r * 0.36f
        canvas.drawLine(cx - d, cy - d, cx + d, cy + d, xPaint)
        canvas.drawLine(cx + d, cy - d, cx - d, cy + d, xPaint)
    }
}
