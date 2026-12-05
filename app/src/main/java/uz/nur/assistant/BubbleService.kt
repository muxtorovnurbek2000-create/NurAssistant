package uz.nur.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import java.util.Locale

class BubbleService : Service(), TextToSpeech.OnInitListener {

    private lateinit var windowManager: WindowManager
    private lateinit var bubbleView: TextView
    private lateinit var tts: TextToSpeech
    private lateinit var commandProcessor: CommandProcessor
    private var speechRecognizer: SpeechRecognizer? = null
    private var isAwake = false
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        startForegroundService()
        tts = TextToSpeech(this, this)
        commandProcessor = CommandProcessor(this) { text -> speakOut(text) }

        SmsReceiver.onSmsReceived = { sender, _ ->
            speakOut("$sender dan yangi SMS keldi. O‘qishimni xohlasangiz, SMSni o‘qi deng.")
        }
        setupFloatingBubble()
        startContinuousListening()
    }

    private fun startForegroundService() {
        val channelId = "nur_assistant_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "NUR Ovozli Yordamchi", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("NUR faol")
            .setContentText("«NUR» deb chaqiring yoki ekrandagi tugmani bosing")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .build()
        startForeground(101, notification)
    }

    private fun setupFloatingBubble() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        bubbleView = TextView(this).apply {
            text = "NUR"
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#0088CC"))
                setStroke(4, Color.parseColor("#66D9FF"))
            }
        }

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(150, 150, layoutFlag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 50
            y = 300
        }

        bubbleView.setOnTouchListener(object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f
            private var isClick = false

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x; initialY = params.y
                        initialTouchX = event.rawX; initialTouchY = event.rawY
                        isClick = true; return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - initialTouchX).toInt()
                        val dy = (event.rawY - initialTouchY).toInt()
                        if (Math.abs(dx) > 10 || Math.abs(dy) > 10) isClick = false
                        params.x = initialX + dx; params.y = initialY + dy
                        windowManager.updateViewLayout(bubbleView, params); return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (isClick) wakeUpNur()
                        return true
                    }
                }
                return false
            }
        })
        windowManager.addView(bubbleView, params)
    }

    private fun wakeUpNur() {
        isAwake = true
        updateBubbleColor("#00C853")
        speakOut("Labbay, eshitaman?")
    }

    private fun updateBubbleColor(hex: String) {
        mainHandler.post { (bubbleView.background as? GradientDrawable)?.setColor(Color.parseColor(hex)) }
    }

    private fun startContinuousListening() {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) return@post
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "uz-UZ")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            }

            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) { mainHandler.postDelayed({ startContinuousListening() }, 800) }
                override fun onResults(results: Bundle?) {
                    val spokenText = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.lowercase() ?: ""
                    if (spokenText.isNotEmpty()) {
                        if (isAwake) {
                            isAwake = false
                            updateBubbleColor("#FF9800")
                            commandProcessor.process(spokenText)
                        } else if (spokenText.contains("nur")) {
                            val cmd = spokenText.substringAfter("nur").trim()
                            if (cmd.length > 2) commandProcessor.process(cmd) else wakeUpNur()
                        }
                    }
                    mainHandler.postDelayed({ startContinuousListening() }, 500)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            try { speechRecognizer?.startListening(intent) } catch (e: Exception) { mainHandler.postDelayed({ startContinuousListening() }, 1000) }
        }
    }

    private fun speakOut(text: String) {
        updateBubbleColor("#7C4DFF")
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "NUR_TTS")
        mainHandler.postDelayed({ updateBubbleColor("#0088CC") }, 3000)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts.setLanguage(Locale("uz", "UZ"))
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) tts.setLanguage(Locale("ru", "RU"))
            tts.setPitch(1.15f)
            tts.setSpeechRate(1.0f)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        speechRecognizer?.destroy()
        tts.shutdown()
        if (::bubbleView.isInitialized) windowManager.removeView(bubbleView)
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
