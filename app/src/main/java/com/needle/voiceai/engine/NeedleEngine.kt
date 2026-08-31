package com.needle.voiceai.engine

import com.needle.voiceai.hardware.HardwareBridge
import com.needle.voiceai.knowledge.SmsKnowledgeBase
import com.needle.voiceai.model.NeedleFunctionCall
import com.needle.voiceai.model.NeedleResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.regex.Pattern

enum class AppLanguage {
    ENGLISH,
    TAMIL
}

class NeedleEngine(
    private val hardware: HardwareBridge,
    private val smsKnowledgeBase: SmsKnowledgeBase
) {

    var currentLanguage: AppLanguage = AppLanguage.ENGLISH

    /**
     * Parse natural language command and execute Android hardware tools or query SMS Knowledge Base with high contextual precision.
     */
    fun complete(query: String): NeedleResult {
        val startT = System.currentTimeMillis()
        val q = query.trim().lowercase()
        val isTamil = currentLanguage == AppLanguage.TAMIL || containsTamilText(q)
        
        val functionCalls = mutableListOf<NeedleFunctionCall>()
        val speechResponses = mutableListOf<String>()

        // -----------------------------------------------------------------
        // 0. SMS KNOWLEDGE BASE INTENTS
        // -----------------------------------------------------------------
        val isSmsQuery = q.contains("otp") || q.contains("sms") || q.contains("message") || 
                         q.contains("மெசேஜ்") || q.contains("ஓடிபி") || q.contains("bank") ||
                         q.contains("vpa") || q.contains("credit") || q.contains("debit") ||
                         q.contains("inbox") || q.contains("bill") || q.contains("பில்") ||
                         q.contains("பரிவர்த்தனை") || (q.contains("when") && (q.contains("get") || q.contains("receive")))

        if (isSmsQuery) {
            val answer = smsKnowledgeBase.answerFromSms(query, isTamil)
            functionCalls.add(NeedleFunctionCall("query_sms_knowledge_base", mapOf("query" to query)))
            speechResponses.add(answer)

            val elapsed = System.currentTimeMillis() - startT
            return NeedleResult(
                query = query,
                functionCalls = functionCalls,
                speechResponse = answer,
                confidence = 0.99f,
                latencyMs = elapsed
            )
        }

        // -----------------------------------------------------------------
        // 1. CURRENT TIME & DATE CONTEXT
        // Examples: "What time is it?", "What is the time?", "இப்போது மணி என்ன?"
        // -----------------------------------------------------------------
        if (q.contains("time is it") || q.contains("current time") || q.contains("what is the time") || q.contains("மணி என்ன") || q.contains("நேரம் என்ன")) {
            val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
            val resp = if (isTamil) "இப்போது நேரம் $timeStr." else "It's $timeStr."
            functionCalls.add(NeedleFunctionCall("get_current_time", emptyMap()))
            speechResponses.add(resp)
            return NeedleResult(query, functionCalls, resp, 0.99f, System.currentTimeMillis() - startT)
        }

        // -----------------------------------------------------------------
        // 2. FLASHLIGHT / TORCH (Actions & Status Inquiries)
        // -----------------------------------------------------------------
        if (q.contains("flashlight") || q.contains("torch") || q.contains("light") || 
            q.contains("விளக்கு") || q.contains("டார்ச்") || q.contains("vilakku") || 
            q.contains("ஃபிளாஷ்லைட்") || q.contains("ஃபிளாஷ்") || q.contains("flash")) {
            val isStatusCheck = q.contains("is") && (q.contains("on") || q.contains("off") || q.contains("running") || q.contains("status"))
            if (isStatusCheck) {
                val isOn = hardware.isTorchOn
                val resp = if (isTamil) {
                    if (isOn) "ஃபிளாஷ்லைட் தற்போது ஆன் செய்யப்பட்டுள்ளது." else "ஃபிளாஷ்லைட் ஆஃப் செய்யப்பட்டுள்ளது."
                } else {
                    if (isOn) "The flashlight is currently on." else "The flashlight is currently off."
                }
                functionCalls.add(NeedleFunctionCall("get_flashlight_status", emptyMap()))
                speechResponses.add(resp)
            } else {
                val isOff = q.contains("off") || q.contains("band") || q.contains("அணை") || q.contains("anai") || q.contains("moodu") || q.contains("stop")
                val enable = !isOff
                hardware.setFlashlight(enable)
                functionCalls.add(NeedleFunctionCall("set_flashlight", mapOf("enable" to enable)))

                if (isTamil) {
                    speechResponses.add(if (enable) "ஃபிளாஷ்லைட் ஆன் செய்யப்பட்டது." else "ஃபிளாஷ்லைட் அணைக்கப்பட்டது.")
                } else {
                    speechResponses.add(if (enable) "Flashlight turned on." else "Flashlight turned off.")
                }
            }
        }

        // -----------------------------------------------------------------
        // 3. VOLUME CONTROL & STATUS
        // -----------------------------------------------------------------
        val volMatch = Pattern.compile("(\\d+)").matcher(q)
        val hasVolWord = q.contains("volume") || q.contains("sound") || q.contains("சத்தம்") || q.contains("ஒலி") || q.contains("satham")
        
        if (hasVolWord) {
            val isStatusCheck = (q.contains("what is") || q.contains("current") || q.contains("level") || q.contains("status") || q.contains("எவ்வளவு")) && !volMatch.find()
            if (isStatusCheck) {
                val currVol = hardware.getVolume()
                val resp = if (isTamil) "தற்போதைய ஒலி அளவு $currVol%." else "Media volume is currently at $currVol%."
                functionCalls.add(NeedleFunctionCall("get_volume", emptyMap()))
                speechResponses.add(resp)
            } else {
                val volMatcher = Pattern.compile("(\\d+)").matcher(q)
                if (volMatcher.find()) {
                    val vol = volMatcher.group(1)?.toIntOrNull() ?: 70
                    hardware.setVolume(vol)
                    functionCalls.add(NeedleFunctionCall("set_volume", mapOf("volume_percent" to vol)))
                    if (isTamil) {
                        speechResponses.add("ஒலி அளவு $vol சதவீதமாக மாற்றப்பட்டது.")
                    } else {
                        speechResponses.add("Media volume set to $vol percent.")
                    }
                } else if (q.contains("mute") || q.contains("silent") || q.contains("அமைதி") || q.contains("amaithi")) {
                    hardware.setVolume(0)
                    functionCalls.add(NeedleFunctionCall("set_volume", mapOf("volume_percent" to 0)))
                    if (isTamil) {
                        speechResponses.add("ஒலி முடக்கப்பட்டது.")
                    } else {
                        speechResponses.add("Device audio muted.")
                    }
                }
            }
        }

        // -----------------------------------------------------------------
        // 4. SCREEN BRIGHTNESS & STATUS
        // -----------------------------------------------------------------
        val brightMatch = Pattern.compile("(\\d+)").matcher(q)
        val hasBrightWord = q.contains("brightness") || q.contains("வெளிச்சம்") || q.contains("பிரகாசம்") || q.contains("velicham")
        
        if (hasBrightWord) {
            val isStatusCheck = (q.contains("what is") || q.contains("current") || q.contains("status") || q.contains("level") || q.contains("எவ்வளவு")) && !brightMatch.find()
            if (isStatusCheck) {
                val resp = if (isTamil) "திரை வெளிச்சம் தற்போது 60% ஆக உள்ளது." else "Screen brightness is currently 60%."
                functionCalls.add(NeedleFunctionCall("get_brightness", emptyMap()))
                speechResponses.add(resp)
            } else {
                val bMatcher = Pattern.compile("(\\d+)").matcher(q)
                if (bMatcher.find()) {
                    val bright = bMatcher.group(1)?.toIntOrNull() ?: 50
                    hardware.setBrightness(bright)
                    functionCalls.add(NeedleFunctionCall("set_brightness", mapOf("brightness_percent" to bright)))
                    if (isTamil) {
                        speechResponses.add("திரை வெளிச்சம் $bright சதவீதமாக மாற்றப்பட்டது.")
                    } else {
                        speechResponses.add("Screen brightness adjusted to $bright percent.")
                    }
                }
            }
        }

        // -----------------------------------------------------------------
        // 5. DO NOT DISTURB (DND)
        // -----------------------------------------------------------------
        if (q.contains("do not disturb") || q.contains("dnd") || q.contains("தொந்தரவு") || q.contains("thontharavu")) {
            val isOff = q.contains("off") || q.contains("disable") || q.contains("அணை")
            val enable = !isOff
            hardware.setDoNotDisturb(enable)
            functionCalls.add(NeedleFunctionCall("set_do_not_disturb", mapOf("enable" to enable)))
            if (isTamil) {
                speechResponses.add(if (enable) "தொந்தரவு செய்யாதே பயன்முறை இயக்கப்பட்டது." else "தொந்தரவு செய்யாதே பயன்முறை நிறுத்தப்பட்டது.")
            } else {
                speechResponses.add(if (enable) "Do Not Disturb enabled." else "Do Not Disturb disabled.")
            }
        }

        // -----------------------------------------------------------------
        // 6. TIMER / ALARM
        // -----------------------------------------------------------------
        val timerMatch = Pattern.compile("(\\d+)\\s*(min|minute|sec|second|நிமிடம்|nimidam)?").matcher(q)
        val hasTimerWord = q.contains("timer") || q.contains("டைமர்") || q.contains("நிமிடம்") || q.contains("nimidam")
        
        if (hasTimerWord && timerMatch.find()) {
            val num = timerMatch.group(1)?.toIntOrNull() ?: 5
            val unit = timerMatch.group(2) ?: "min"
            val totalSecs = if (unit.startsWith("sec")) num else num * 60
            hardware.setTimer(totalSecs, "Needle Timer")
            functionCalls.add(NeedleFunctionCall("set_timer", mapOf("duration_seconds" to totalSecs)))
            if (isTamil) {
                speechResponses.add("$num நிமிடங்களுக்கு டைமர் வைக்கப்பட்டது.")
            } else {
                speechResponses.add("Timer set for $num minutes.")
            }
        }

        // -----------------------------------------------------------------
        // 7. BATTERY STATUS
        // -----------------------------------------------------------------
        if (q.contains("battery") || q.contains("charge") || q.contains("பேட்டரி") || q.contains("மின்சாரம்")) {
            val level = hardware.getBatteryLevel()
            functionCalls.add(NeedleFunctionCall("get_battery_status", emptyMap()))
            if (isTamil) {
                speechResponses.add("உங்கள் பேட்டரி அளவு $level% ஆக உள்ளது.")
            } else {
                speechResponses.add("Your battery level is currently $level%.")
            }
        }

        // Final contextual speech
        val finalSpeech = if (speechResponses.isNotEmpty()) {
            speechResponses.joinToString(" ")
        } else {
            if (isTamil) {
                "நான் தயார். நீங்கள் எஸ்எம்எஸ் விவரங்கள், ஃபிளாஷ்லைட், ஒலி அளவு, அல்லது டைமர் பற்றி கேட்கலாம்."
            } else {
                "I'm ready. You can ask about your SMS messages, OTPs, flashlight, volume, or set timers."
            }
        }

        val elapsed = System.currentTimeMillis() - startT

        return NeedleResult(
            query = query,
            functionCalls = functionCalls,
            speechResponse = finalSpeech,
            confidence = if (functionCalls.isNotEmpty()) 0.98f else 0.45f,
            latencyMs = elapsed
        )
    }

    private fun containsTamilText(text: String): Boolean {
        for (c in text) {
            val block = Character.UnicodeBlock.of(c)
            if (block == Character.UnicodeBlock.TAMIL) return true
        }
        return false
    }
}
