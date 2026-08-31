package com.needle.voiceai.knowledge

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Telephony
import android.text.format.DateUtils
import android.util.Log
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.regex.Pattern

data class SmsItem(
    val id: Long,
    val sender: String,
    val body: String,
    val timestamp: Long
)

class SmsKnowledgeBase(private val context: Context) {

    private val cachedSms = mutableListOf<SmsItem>()
    private var lastLoadTime: Long = 0

    fun loadLast50Sms(): List<SmsItem> {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            Log.w("SmsKnowledgeBase", "READ_SMS permission not granted")
            return emptyList()
        }

        if (cachedSms.isNotEmpty() && (System.currentTimeMillis() - lastLoadTime) < 10000) {
            return cachedSms
        }

        val items = mutableListOf<SmsItem>()
        try {
            val cursor = context.contentResolver.query(
                Uri.parse("content://sms/inbox"),
                arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                null,
                null,
                "${Telephony.Sms.DATE} DESC LIMIT 50"
            )

            cursor?.use {
                val idIdx = it.getColumnIndex(Telephony.Sms._ID)
                val addrIdx = it.getColumnIndex(Telephony.Sms.ADDRESS)
                val bodyIdx = it.getColumnIndex(Telephony.Sms.BODY)
                val dateIdx = it.getColumnIndex(Telephony.Sms.DATE)

                while (it.moveToNext()) {
                    val id = if (idIdx != -1) it.getLong(idIdx) else 0L
                    val sender = if (addrIdx != -1) it.getString(addrIdx) ?: "Unknown" else "Unknown"
                    val body = if (bodyIdx != -1) it.getString(bodyIdx) ?: "" else ""
                    val date = if (dateIdx != -1) it.getLong(dateIdx) else System.currentTimeMillis()

                    items.add(SmsItem(id, sender, body, date))
                }
            }

            cachedSms.clear()
            cachedSms.addAll(items)
            lastLoadTime = System.currentTimeMillis()
        } catch (e: Exception) {
            Log.e("SmsKnowledgeBase", "Failed to load SMS inbox: ${e.message}")
        }
        return items
    }

    /**
     * Highly Contextual SMS Question Answering Engine (English & Tamil).
     * Extracts ONLY what the user asked for (Time, Sender, OTP code, Amount, Confirmation, or Body).
     */
    fun answerFromSms(query: String, isTamil: Boolean): String {
        val messages = loadLast50Sms()
        if (messages.isEmpty()) {
            return if (isTamil) {
                "எஸ்எம்எஸ் படிக்க அனுமதி வழங்கப்படவில்லை அல்லது மெசேஜ்கள் இல்லை."
            } else {
                "No SMS messages found or SMS permission is not granted."
            }
        }

        val q = query.lowercase().trim()
        val latest = messages.first()

        // Helper timestamp formatting
        fun formatExactTime(ts: Long): String {
            val sdf = SimpleDateFormat("h:mm a", Locale.getDefault())
            return sdf.format(Date(ts))
        }

        fun formatRelativeTime(ts: Long): String {
            return DateUtils.getRelativeTimeSpanString(ts, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
        }

        // -------------------------------------------------------------
        // 1. SPECIFIC INTENT: TIME / TIMESTAMP ONLY
        // Examples: "When did I get my last SMS?", "At what time did I receive my message?", "எப்போது மெசேஜ் வந்தது?", "எந்த நேரத்தில்"
        // -------------------------------------------------------------
        val isTimeQuery = q.contains("when") || q.contains("what time") || q.contains("time did") ||
                          q.contains("how long ago") || q.contains("which time") ||
                          q.contains("எப்போது") || q.contains("எந்த நேரம்") || q.contains("நேரத்தில்")

        if (isTimeQuery) {
            // Check if user is asking about a specific sender's message time (e.g. "When did Amazon send message?")
            val matchingMsg = findSenderMatch(messages, q) ?: latest
            val timeStr = formatExactTime(matchingMsg.timestamp)
            val relStr = formatRelativeTime(matchingMsg.timestamp)

            return if (isTamil) {
                "${matchingMsg.sender} இடமிருந்து கடைசி மெசேஜ் $timeStr ($relStr) மணிக்கு வந்தது."
            } else {
                "You received your last SMS from ${matchingMsg.sender} at $timeStr ($relStr)."
            }
        }

        // -------------------------------------------------------------
        // 2. SPECIFIC INTENT: SENDER ONLY
        // Examples: "Who sent the last message?", "Who was the sender?", "யார் மெசேஜ் அனுப்பியது?"
        // -------------------------------------------------------------
        val isSenderQuery = q.contains("who sent") || q.contains("who was the sender") ||
                            q.contains("from whom") || q.contains("who is the message from") ||
                            q.contains("யார் அனுப்பியது") || q.contains("யாரிடமிருந்து")

        if (isSenderQuery) {
            val relStr = formatRelativeTime(latest.timestamp)
            return if (isTamil) {
                "கடைசி மெசேஜ் ${latest.sender} இடமிருந்து ($relStr) வந்தது."
            } else {
                "Your last SMS was from ${latest.sender}, received $relStr."
            }
        }

        // -------------------------------------------------------------
        // 3. SPECIFIC INTENT: OTP / VERIFICATION CODE ONLY
        // Examples: "What is my latest OTP?", "Tell me my OTP code", "ஓடிபி என்ன?"
        // -------------------------------------------------------------
        val isOtpQuery = q.contains("otp") || q.contains("verification code") || q.contains("passcode") ||
                         q.contains("pass key") || q.contains("ஓடிபி")

        if (isOtpQuery) {
            val otpMsg = messages.firstOrNull { msg ->
                val b = msg.body.lowercase()
                b.contains("otp") || b.contains("verification") || b.contains("one time password") || b.contains("code")
            }

            if (otpMsg != null) {
                val otpPattern = Pattern.compile("\\b(\\d{4,8})\\b")
                val matcher = otpPattern.matcher(otpMsg.body)
                val otpCode = if (matcher.find()) matcher.group(1) else null
                val relStr = formatRelativeTime(otpMsg.timestamp)

                return if (otpCode != null) {
                    if (isTamil) {
                        "${otpMsg.sender} வங்கியின் OTP $otpCode ($relStr)."
                    } else {
                        "Your latest OTP from ${otpMsg.sender} is $otpCode ($relStr)."
                    }
                } else {
                    if (isTamil) {
                        "${otpMsg.sender} லிருந்து வந்த பாதுகாப்பு மெசேஜ்: \"${cleanBodySnippet(otpMsg.body, 90)}\""
                    } else {
                        "Latest security message from ${otpMsg.sender}: \"${cleanBodySnippet(otpMsg.body, 90)}\""
                    }
                }
            } else {
                return if (isTamil) "சமீபத்திய OTP எதுவும் வரவில்லை." else "No recent OTP found in your messages."
            }
        }

        // -------------------------------------------------------------
        // 4. SPECIFIC INTENT: FINANCIAL TRANSACTION / AMOUNT / DEBIT / CREDIT
        // Examples: "How much was debited?", "What was my last spent amount?", "கடைசி செலவு எவ்வளவு?"
        // -------------------------------------------------------------
        val isFinancialQuery = q.contains("how much") || q.contains("spent") || q.contains("debit") ||
                               q.contains("credit") || q.contains("amount") || q.contains("transaction") ||
                               q.contains("பரிவர்த்தனை") || q.contains("எவ்வளவு பணம்") || q.contains("எவ்வளவு ரூபாய்")

        if (isFinancialQuery) {
            val txMsg = messages.firstOrNull { msg ->
                val b = msg.body.lowercase()
                b.contains("debited") || b.contains("credited") || b.contains("rs.") || b.contains("inr") || b.contains("vpa") || b.contains("spent")
            }

            if (txMsg != null) {
                // Extract currency amount
                val amtPattern = Pattern.compile("(?:rs\\.?|inr|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)", Pattern.CASE_INSENSITIVE)
                val matcher = amtPattern.matcher(txMsg.body)
                val amount = if (matcher.find()) matcher.group(0) else null
                val relStr = formatRelativeTime(txMsg.timestamp)

                return if (amount != null) {
                    val isDebit = txMsg.body.lowercase().contains("debit") || txMsg.body.lowercase().contains("spent")
                    val action = if (isDebit) "debited" else "transacted"
                    if (isTamil) {
                        "${txMsg.sender} கணக்கிலிருந்து $amount பரிவர்த்தனை செய்யப்பட்டது ($relStr)."
                    } else {
                        "$amount was $action via ${txMsg.sender} ($relStr)."
                    }
                } else {
                    if (isTamil) {
                        "${txMsg.sender} வங்கி மெசேஜ் ($relStr): \"${cleanBodySnippet(txMsg.body, 100)}\""
                    } else {
                        "Financial message from ${txMsg.sender} ($relStr): \"${cleanBodySnippet(txMsg.body, 100)}\""
                    }
                }
            } else {
                return if (isTamil) "சமீபத்திய வங்கி பரிவர்த்தனை எதுவும் இல்லை." else "No recent bank transactions found."
            }
        }

        // -------------------------------------------------------------
        // 5. SPECIFIC INTENT: SENDER EXISTENCE CHECK
        // Examples: "Did I get a message from Amazon?", "Did Swiggy send any SMS?", "Amazon லிருந்து மெசேஜ் வந்ததா?"
        // -------------------------------------------------------------
        val senderMatch = findSenderMatch(messages, q)
        if (senderMatch != null) {
            val timeStr = formatExactTime(senderMatch.timestamp)
            val relStr = formatRelativeTime(senderMatch.timestamp)

            // If user explicitly asks "What did Amazon say?" or "Read Amazon message"
            val isAskingForContent = q.contains("what did") || q.contains("read") || q.contains("body") || q.contains("say") || q.contains("படி") || q.contains("என்ன சொல்லியிருக்கிறது")
            return if (isAskingForContent) {
                if (isTamil) {
                    "${senderMatch.sender} ($timeStr):\n\"${cleanBodySnippet(senderMatch.body, 120)}\""
                } else {
                    "Message from ${senderMatch.sender} ($timeStr):\n\"${cleanBodySnippet(senderMatch.body, 120)}\""
                }
            } else {
                if (isTamil) {
                    "ஆம், ${senderMatch.sender} இடமிருந்து $timeStr ($relStr) மணிக்கு மெசேஜ் வந்தது."
                } else {
                    "Yes, you received a message from ${senderMatch.sender} at $timeStr ($relStr)."
                }
            }
        }

        // -------------------------------------------------------------
        // 6. SPECIFIC INTENT: EXPLICIT READ / SUMMARY
        // Examples: "Read my last message", "What does it say?", "மெசேஜை படி"
        // -------------------------------------------------------------
        val isReadQuery = q.contains("read") || q.contains("what does it say") || q.contains("body") ||
                          q.contains("full message") || q.contains("show message") || q.contains("படி") || q.contains("மெசேஜ் என்ன")

        if (isReadQuery) {
            val timeStr = formatExactTime(latest.timestamp)
            return if (isTamil) {
                "${latest.sender} ($timeStr):\n\"${cleanBodySnippet(latest.body, 140)}\""
            } else {
                "Latest SMS from ${latest.sender} ($timeStr):\n\"${cleanBodySnippet(latest.body, 140)}\""
            }
        }

        // -------------------------------------------------------------
        // 7. DEFAULT CONTEXTUAL ANSWER
        // Concise summary of latest message (Sender + Time + Snippet)
        // -------------------------------------------------------------
        val timeStr = formatExactTime(latest.timestamp)
        val relStr = formatRelativeTime(latest.timestamp)
        return if (isTamil) {
            "கடைசி மெசேஜ் ${latest.sender} இடமிருந்து $timeStr ($relStr) மணிக்கு வந்தது."
        } else {
            "Your latest SMS is from ${latest.sender} at $timeStr ($relStr)."
        }
    }

    private fun findSenderMatch(messages: List<SmsItem>, query: String): SmsItem? {
        val q = query.lowercase()
        val filterWords = listOf("when", "what", "time", "did", "i", "get", "my", "last", "sms", "message", "from", "any", "receive", "who", "sent", "மெசேஜ்", "வந்ததா", "எப்போது", "எந்த")
        val keywords = q.split(Regex("[^a-zA-Z0-9]+")).filter { it.length > 2 && it !in filterWords }

        for (kw in keywords) {
            val match = messages.firstOrNull { it.sender.lowercase().contains(kw) }
            if (match != null) return match
        }
        return null
    }

    private fun cleanBodySnippet(body: String, maxLen: Int): String {
        // Strip long tracking URLs from spoken output for better speech clarity
        val clean = body.replace(Regex("https?://\\S+"), "[link]")
        return if (clean.length > maxLen) clean.take(maxLen).trim() + "..." else clean
    }
}
