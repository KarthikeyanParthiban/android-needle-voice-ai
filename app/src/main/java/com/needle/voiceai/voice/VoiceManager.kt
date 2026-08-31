package com.needle.voiceai.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.needle.voiceai.engine.AppLanguage
import java.util.Locale

class VoiceManager(
    private val context: Context,
    private val onCommandReceived: (String) -> Unit,
    private val onPartialText: (String) -> Unit,
    private val onStateChanged: (ListeningState) -> Unit
) : TextToSpeech.OnInitListener {

    enum class ListeningState {
        IDLE,
        WAKE_WORD_WAITING,
        COMMAND_LISTENING,
        PROCESSING,
        SPEAKING
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager by lazy { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var isTtsReady = false

    var currentLanguage: AppLanguage = AppLanguage.ENGLISH
        private set

    var currentLocale: Locale = Locale("en", "IN")
    var speechRate: Float = 1.0f
    var speechPitch: Float = 1.0f

    var isWakeWordEnabled: Boolean = false
        set(value) {
            field = value
            if (value && currentState == ListeningState.IDLE) {
                startWakeWordListening()
            } else if (!value && currentState == ListeningState.WAKE_WORD_WAITING) {
                stopListening()
                setState(ListeningState.IDLE)
            }
        }

    var currentState: ListeningState = ListeningState.IDLE
        private set

    private val WAKE_PHRASES = listOf(
        "hey needle", "needle", "hey siri", "siri", "ok needle", "hello needle",
        "வணக்கம் needle", "வணக்கம் siri", "vanakkam needle", "vanakkam siri", "வணக்கம்", "vanakkam"
    )

    init {
        mainHandler.post {
            initSpeechRecognizer()
            textToSpeech = TextToSpeech(context, this)
        }
    }

    fun setLanguage(language: AppLanguage) {
        currentLanguage = language
        currentLocale = if (language == AppLanguage.TAMIL) {
            Locale("ta", "IN")
        } else {
            Locale("en", "IN")
        }

        if (isTtsReady) {
            val res = textToSpeech?.setLanguage(currentLocale)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                if (language == AppLanguage.TAMIL) {
                    textToSpeech?.language = Locale("ta")
                } else {
                    textToSpeech?.language = Locale.ENGLISH
                }
            }
        }
        Log.i("VoiceManager", "Switched voice language: $language ($currentLocale)")
    }

    private fun setState(state: ListeningState) {
        currentState = state
        mainHandler.post {
            onStateChanged(state)
        }
    }

    private fun initSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Log.w("VoiceManager", "Speech recognition unavailable on device")
            return
        }

        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}

                    override fun onError(error: Int) {
                        Log.d("VoiceManager", "SpeechRecognizer error: $error in state: $currentState")
                        handleRecognizerError(error)
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull()?.trim() ?: ""
                        handleSpeechResult(text)
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val partial = matches?.firstOrNull()?.trim() ?: ""
                        if (partial.isNotEmpty()) {
                            onPartialText(partial)

                            if (currentState == ListeningState.WAKE_WORD_WAITING) {
                                checkWakeWord(partial)
                            }
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
        } catch (e: Exception) {
            Log.e("VoiceManager", "Failed to init SpeechRecognizer: ${e.message}")
        }
    }

    private fun handleRecognizerError(errorCode: Int) {
        when (errorCode) {
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                if (isWakeWordEnabled && currentState == ListeningState.WAKE_WORD_WAITING) {
                    restartWakeWordWithDelay(250)
                } else if (currentState == ListeningState.COMMAND_LISTENING) {
                    setState(ListeningState.IDLE)
                }
            }
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
            SpeechRecognizer.ERROR_CLIENT -> {
                if (isWakeWordEnabled && currentState != ListeningState.SPEAKING) {
                    mainHandler.postDelayed({
                        initSpeechRecognizer()
                        if (isWakeWordEnabled && currentState != ListeningState.SPEAKING) {
                            startWakeWordListening()
                        }
                    }, 500)
                } else if (currentState != ListeningState.SPEAKING) {
                    setState(ListeningState.IDLE)
                }
            }
            else -> {
                if (isWakeWordEnabled && currentState != ListeningState.SPEAKING) {
                    restartWakeWordWithDelay(500)
                } else if (currentState != ListeningState.SPEAKING) {
                    setState(ListeningState.IDLE)
                }
            }
        }
    }

    private fun createRecognizerIntent(): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, currentLocale.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 5000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
        }
    }

    private fun routeToBottomSpeaker() {
        audioManager?.let { am ->
            try {
                am.mode = AudioManager.MODE_NORMAL

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val speaker = am.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    if (speaker != null) {
                        am.setCommunicationDevice(speaker)
                    } else {
                        am.clearCommunicationDevice()
                    }
                }

                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = true

                val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val currVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (currVol == 0 && maxVol > 0) {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, (maxVol * 0.75).toInt(), 0)
                }
                Unit
            } catch (e: Exception) {
                Log.e("VoiceManager", "Failed to route to bottom speaker: ${e.message}")
            }
        }
    }

    fun startCommandListening() {
        mainHandler.post {
            try {
                if (speechRecognizer == null) initSpeechRecognizer()
                speechRecognizer?.cancel()
                setState(ListeningState.COMMAND_LISTENING)
                speechRecognizer?.startListening(createRecognizerIntent())
            } catch (e: Exception) {
                Log.e("VoiceManager", "Error starting command listening: ${e.message}")
                setState(ListeningState.IDLE)
            }
        }
    }

    fun startWakeWordListening() {
        if (!isWakeWordEnabled || currentState == ListeningState.SPEAKING) return

        mainHandler.post {
            try {
                if (speechRecognizer == null) initSpeechRecognizer()
                speechRecognizer?.cancel()
                setState(ListeningState.WAKE_WORD_WAITING)
                speechRecognizer?.startListening(createRecognizerIntent())
            } catch (e: Exception) {
                Log.e("VoiceManager", "Error starting wake word listening: ${e.message}")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
            } catch (e: Exception) {
                Log.e("VoiceManager", "Error stopping: ${e.message}")
            }
        }
    }

    /**
     * Stop active TTS playback on manual interrupt
     */
    fun stopSpeaking() {
        mainHandler.post {
            textToSpeech?.stop()
            if (isWakeWordEnabled) {
                restartWakeWordWithDelay(300)
            } else {
                setState(ListeningState.IDLE)
            }
        }
    }

    private fun checkWakeWord(text: String): Boolean {
        val lower = text.lowercase()
        for (phrase in WAKE_PHRASES) {
            if (lower.contains(phrase)) {
                Log.i("VoiceManager", "Wake word matched: '$phrase'")
                val commandAfterWake = lower.substringAfter(phrase).trim()
                if (commandAfterWake.length > 2) {
                    onCommandReceived(commandAfterWake)
                } else {
                    startCommandListening()
                }
                return true
            }
        }
        return false
    }

    private fun handleSpeechResult(text: String) {
        if (text.isEmpty()) {
            if (isWakeWordEnabled && currentState == ListeningState.WAKE_WORD_WAITING) {
                restartWakeWordWithDelay(250)
            } else if (currentState == ListeningState.COMMAND_LISTENING) {
                setState(ListeningState.IDLE)
            }
            return
        }

        when (currentState) {
            ListeningState.WAKE_WORD_WAITING -> {
                if (!checkWakeWord(text)) {
                    restartWakeWordWithDelay(250)
                }
            }
            ListeningState.COMMAND_LISTENING -> {
                var cleanCommand = text
                for (phrase in WAKE_PHRASES) {
                    if (cleanCommand.lowercase().startsWith(phrase)) {
                        cleanCommand = cleanCommand.substring(phrase.length).trim()
                    }
                }
                if (cleanCommand.isEmpty()) cleanCommand = text

                setState(ListeningState.PROCESSING)
                onCommandReceived(cleanCommand)
            }
            else -> {
                if (isWakeWordEnabled) restartWakeWordWithDelay(250) else setState(ListeningState.IDLE)
            }
        }
    }

    private fun restartWakeWordWithDelay(delayMs: Long) {
        mainHandler.postDelayed({
            if (isWakeWordEnabled && currentState != ListeningState.SPEAKING && currentState != ListeningState.COMMAND_LISTENING && currentState != ListeningState.PROCESSING) {
                startWakeWordListening()
            }
        }, delayMs)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = textToSpeech?.setLanguage(currentLocale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                textToSpeech?.language = Locale.ENGLISH
            }

            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .setFlags(AudioAttributes.FLAG_AUDIBILITY_ENFORCED)
                .build()
            textToSpeech?.setAudioAttributes(audioAttributes)

            isTtsReady = true
        }
    }

    /**
     * Speak response without self-interruption or audio overlap
     */
    fun speak(text: String, onComplete: (() -> Unit)? = null) {
        if (!isTtsReady || textToSpeech == null) {
            onComplete?.invoke()
            if (isWakeWordEnabled) restartWakeWordWithDelay(400)
            return
        }

        // Cancel previous speech recognizer before speaking to prevent resource contention
        stopListening()
        setState(ListeningState.SPEAKING)
        routeToBottomSpeaker()

        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }

        textToSpeech?.apply {
            setSpeechRate(speechRate)
            setPitch(speechPitch)
            language = currentLocale
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    routeToBottomSpeaker()
                }
                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        onComplete?.invoke()
                        // Allow brief acoustic decay before resuming wake word listener
                        if (isWakeWordEnabled) {
                            restartWakeWordWithDelay(400)
                        } else {
                            setState(ListeningState.IDLE)
                        }
                    }
                }
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        onComplete?.invoke()
                        if (isWakeWordEnabled) {
                            restartWakeWordWithDelay(400)
                        } else {
                            setState(ListeningState.IDLE)
                        }
                    }
                }
            })
            speak(text, TextToSpeech.QUEUE_FLUSH, params, "NeedleTTS_${System.currentTimeMillis()}")
        }
    }

    fun destroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioManager?.clearCommunicationDevice()
        }
        speechRecognizer?.destroy()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
    }
}
