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
                val response = conn.inputStream.bufferedReader().readText()
                val reply = JSONObject(response).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                speak(reply.replace("*", ""))
            } catch (e: Exception) {
                speak("Internetdan javob olishda xatolik yuz berdi.")
            }
        }.start()
    }
}
