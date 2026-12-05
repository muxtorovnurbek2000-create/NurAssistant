package uz.nur.assistant

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var nurOrb: TextView

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { checkOverlayAndStart() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0D1117"))
            setPadding(48, 48, 48, 48)
        }

        val titleText = TextView(this).apply {
            text = "NUR"
            textSize = 36f
            setTextColor(Color.parseColor("#58A6FF"))
            gravity = Gravity.CENTER
        }

        nurOrb = TextView(this).apply {
            text = "🎙️"
            textSize = 48f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#1F6FEB"))
                setStroke(8, Color.parseColor("#58A6FF"))
            }
            layoutParams = LinearLayout.LayoutParams(320, 320).apply {
                topMargin = 60; bottomMargin = 60
            }
        }

        ObjectAnimator.ofPropertyValuesHolder(
            nurOrb,
            PropertyValuesHolder.ofFloat("scaleX", 1.0f, 1.08f),
            PropertyValuesHolder.ofFloat("scaleY", 1.0f, 1.08f)
        ).apply {
            duration = 1500
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
            start()
        }

        statusText = TextView(this).apply {
            text = "Shaxsiy ovozli yordamchingiz tayyor"
            textSize = 16f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
        }

        val startBtn = Button(this).apply {
            text = "NUR YORDAMCHISINI YOQISH"
            setBackgroundColor(Color.parseColor("#238636"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 60 }
            setOnClickListener { requestAllPermissions() }
        }

        rootLayout.addView(titleText)
        rootLayout.addView(nurOrb)
        rootLayout.addView(statusText)
        rootLayout.addView(startBtn)
        setContentView(rootLayout)
    }

    private fun requestAllPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.SEND_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_SMS,
            Manifest.permission.CAMERA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(permissions.toTypedArray())
    }

    private fun checkOverlayAndStart() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Iltimos, NUR uchun boshqa ilovalar ustidan ko‘rsatish ruxsatini yoqing", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } else {
            startBubbleService()
        }
    }

    private fun startBubbleService() {
        ContextCompat.startForegroundService(this, Intent(this, BubbleService::class.java))
        statusText.text = "NUR faol! Endi «NUR» deb chaqiring yoki suzuvchi tugmani bosing."
        Toast.makeText(this, "NUR ishga tushdi!", Toast.LENGTH_SHORT).show()
    }
}
