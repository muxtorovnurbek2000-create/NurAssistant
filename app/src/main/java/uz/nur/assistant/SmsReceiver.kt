package uz.nur.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

class SmsReceiver : BroadcastReceiver() {
    companion object {
        var lastSender: String = ""
        var lastMessage: String = ""
        var onSmsReceived: ((String, String) -> Unit)? = null
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION) {
            val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            for (sms in messages) {
                val sender = sms.displayOriginatingAddress ?: "Noma'lum"
                val body = sms.messageBody ?: ""
                val lowerBody = body.lowercase()
                val isSensitive = listOf(
                    "kod", "code", "parol", "password", "uzcard", "humo",
                    "visa", "mastercard", "hisob", "balans", "karta", "payme", "click", "uzum"
                ).any { lowerBody.contains(it) }

                if (!isSensitive) {
                    lastSender = sender
                    lastMessage = body
                    onSmsReceived?.invoke(sender, body)
                }
            }
        }
    }
}

