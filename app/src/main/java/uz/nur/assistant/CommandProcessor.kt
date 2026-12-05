package uz.nur.assistant

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class CommandProcessor(
    private val context: Context,
    private val speak: (String) -> Unit
) {
    private var pendingAction: (() -> Unit)? = null
    private val geminiApiKey = ""

    fun process(rawText: String) {
        val text = rawText.lowercase().trim()

        if (pendingAction != null) {
            if (text.contains("ha") || text.contains("tasdiqlayman") || text.contains("mayli") || text.contains("bajar")) {
                val action = pendingAction
                pendingAction = null
                action?.invoke()
            } else {
                pendingAction = null
                speak("Yaxshi, bekor qilindi.")
            }
            return
        }

        if (listOf("click", "payme", "uzum bank", "karta", "bank", "hisobim").any { text.contains(it) }) {
            speak("Xavfsizlik qoidalariga ko‘ra, men bank ilovalari va moliyaviy ma’lumotlarga kirmayman.")
            return
        }

        when {
            text.contains("chiroqni yoq") || text.contains("fonarni yoq") -> toggleFlashlight(true)
            text.contains("chiroqni o'chir") || text.contains("fonarni o'chir") -> toggleFlashlight(false)

            text.contains("smsni o'qi") || text.contains("xabarni o'qi") || text.contains("oxirgi sms") -> {
                if (SmsReceiver.lastMessage.isNotEmpty()) {
                    speak("${SmsReceiver.lastSender} dan kelgan xabar: ${SmsReceiver.lastMessage}")
                } else {
                    speak("Hozircha o‘qish uchun yangi xavfsiz xabar yo‘q.")
                }
            }

            text.contains("sms yoz") || text.contains("sms yubor") -> {
                val content = text.substringAfter("matni").takeIf { it != text } ?: ""
                speak("SMS oynasini ochyapman. Yuborishdan oldin o‘zingiz tasdiqlang.")
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("sms:")).apply {
                    putExtra("sms_body", content.trim())
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }

            text.contains("qo'ng'iroq qil") || text.contains("telefon qil") -> {
                val name = text.replace("ga qo'ng'iroq qil", "")
                    .replace("qo'ng'iroq qil", "")
                    .replace("ga telefon qil", "")
                    .replace("telefon qil", "").trim()
                if (name.isNotEmpty()) findAndConfirmCall(name) else speak("Kimga qo‘ng‘iroq qilishni aytmadingiz.")
            }

            text.contains("rasmga ol") || text.contains("suratga ol") || text.contains("kamerani och") -> {
                speak("Kamerani ochyapman.")
                val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(intent)
            }
            text.contains("video ol") || text.contains("videoga ol") -> {
                speak("Video kamerani ochyapman.")
                val intent = Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(intent)
            }

            text.contains("telegram") -> openApp("org.telegram.messenger", "Telegram")
            text.contains("youtube") -> openApp("com.google.android.youtube", "YouTube")
            text.contains("chrome") || text.contains("brauzer") -> openApp("com.android.chrome", "Chrome")
            text.contains("galereya") -> {
                speak("Galereyani ochyapman.")
                val intent = Intent(Intent.ACTION_VIEW, MediaStore.Images.Media.EXTERNAL_CONTENT_URI).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(intent)
            }

            text.contains("wi-fi") || text.contains("vayfay") -> {
                speak("Wi-Fi boshqaruv panelini ochyapman.")
                val panelIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_WIFI) else Intent(Settings.ACTION_WIFI_SETTINGS)
                panelIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(panelIntent)
            }
            text.contains("bluetooth") || text.contains("blutuz") -> {
                speak("Bluetooth sozlamalarini ochyapman.")
                val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(intent)
            }
            text.contains("sozlamalar") -> {
                speak("Telefon sozlamalarini ochyapman.")
                val intent = Intent(Settings.ACTION_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(intent)
            }

            text.contains("budilnik") -> {
                val numbers = Regex("\\d+").findAll(text).map { it.value.toInt() }.toList()
                if (numbers.isNotEmpty()) {
                    val hour = numbers[0].coerceIn(0, 23)
                    val minute = if (numbers.size > 1) numbers[1].coerceIn(0, 59) else 0
                    val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                        putExtra(AlarmClock.EXTRA_HOUR, hour)
                        putExtra(AlarmClock.EXTRA_MINUTES, minute)
                        putExtra(AlarmClock.EXTRA_MESSAGE, "NUR Budilnik")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    speak("Budilnik soat $hour dan $minute daqiqa o‘tganga o‘rnatildi.")
                } else {
                    speak("Budilnikni nechaga qo‘yishni ayting.")
                }
            }

            text.contains("salom") || text.contains("assalomu alaykum") -> speak("Vaalaykum assalom! Men NUR, sizga qanday yordam bera olaman?")
            text.contains("isming nima") || text.contains("kimsan") -> speak("Mening ismim NUR. Men sizning shaxsiy ovozli yordamchingizman.")
            text.contains("qalaysan") || text.contains("yaxshimisan") -> speak("Rahmat, men doim xizmatingizga tayyorman! O‘zingiz yaxshimisiz?")

            else -> {
                if (isInternetAvailable()) askOnlineAI(rawText)
                else speak("Hozir internet yo‘q. Men faqat telefon buyruqlarini bajara olaman.")
            }
        }
    }

    private fun toggleFlashlight(turnOn: Boolean) {
        try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            cameraManager.setTorchMode(cameraManager.cameraIdList[0], turnOn)
            speak(if (turnOn) "Chiroq yoqildi." else "Chiroq o‘chirildi.")
        } catch (e: Exception) {
            speak("Chiroqni boshqarishda xatolik yuz berdi.")
        }
    }

    private fun openApp(packageName: String, appName: String) {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent != null) {
            speak("$appName ilovasini ochyapman.")
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
        } else {
            speak("Telefoningizda $appName ilovasi topilmadi.")
        }
    }

    @SuppressLint("Range")
    private fun findAndConfirmCall(contactName: String) {
        try {
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$contactName%"),
                null
            )
            if (cursor != null && cursor.moveToFirst()) {
                val fullName = cursor.getString(cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME))
                val number = cursor.getString(cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER))
                cursor.close()

                pendingAction = {
                    speak("$fullName ga qo‘ng‘iroq qilinmoqda.")
                    val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$number")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    context.startActivity(callIntent)
                }
                speak("$fullName ga qo‘ng‘iroq qilaymi? Tasdiqlash uchun Ha deng.")
            } else {
                cursor?.close()
                speak("Kontaktlar orasidan $contactName topilmadi.")
            }
        } catch (e: SecurityException) {
            speak("Kontaktlarga kirish ruxsati berilmagan.")
        }
    }

    private fun isInternetAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun askOnlineAI(prompt: String) {
        if (geminiApiKey.isEmpty()) {
            speak("Internet bor, lekin AI suhbat uchun kodga Gemini API kalitini kiritish kerak.")
            return
        }
        Thread {

### 2. `BubbleService.kt` faylini yozish (Copy tugmasini bosing va Enter bosing):
```powershell
Set-Content -Path "app\src\main\java\uz\nur\assistant\BubbleService.kt" -Value @'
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
