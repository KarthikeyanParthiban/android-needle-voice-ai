package com.needle.voiceai

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.view.inputmethod.EditorInfo
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.needle.voiceai.databinding.ActivityMainBinding
import com.needle.voiceai.engine.AppLanguage
import com.needle.voiceai.engine.NeedleEngine
import com.needle.voiceai.hardware.HardwareBridge
import com.needle.voiceai.knowledge.SmsKnowledgeBase
import com.needle.voiceai.voice.VoiceManager

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var hardwareBridge: HardwareBridge
    private lateinit var smsKnowledgeBase: SmsKnowledgeBase
    private lateinit var needleEngine: NeedleEngine
    private lateinit var voiceManager: VoiceManager

    private var haloAnimation: Animation? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val recordAudioGranted = permissions[Manifest.permission.RECORD_AUDIO] ?: false
        val smsGranted = permissions[Manifest.permission.READ_SMS] ?: false

        if (recordAudioGranted) {
            Toast.makeText(this, "Microphone enabled", Toast.LENGTH_SHORT).show()
        }
        if (smsGranted) {
            refreshSmsKnowledgeBase()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.mainCoordinatorRoot) { view, insets ->
            val statusBar = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            val navBar = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            view.setPadding(0, statusBar.top, 0, navBar.bottom)
            insets
        }

        hardwareBridge = HardwareBridge(this)
        smsKnowledgeBase = SmsKnowledgeBase(this)
        needleEngine = NeedleEngine(hardwareBridge, smsKnowledgeBase)

        initVoiceManager()
        initUI()
        checkPermissions()
        refreshSmsKnowledgeBase()
    }

    private fun checkPermissions() {
        val neededPermissions = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            neededPermissions.add(Manifest.permission.RECORD_AUDIO)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            neededPermissions.add(Manifest.permission.CAMERA)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            neededPermissions.add(Manifest.permission.READ_SMS)
        }
        if (neededPermissions.isNotEmpty()) {
            permissionLauncher.launch(neededPermissions.toTypedArray())
        }
    }

    private fun refreshSmsKnowledgeBase() {
        val count = smsKnowledgeBase.loadLast50Sms().size
        binding.tvSmsCountBadge.text = "$count Indexed"
    }

    private fun initVoiceManager() {
        voiceManager = VoiceManager(
            context = this,
            onCommandReceived = { recognizedText ->
                binding.tvTranscript.text = "\"$recognizedText\""
                processCommand(recognizedText)
            },
            onPartialText = { partialText ->
                binding.tvTranscript.text = "\"$partialText...\""
            },
            onStateChanged = { state ->
                when (state) {
                    VoiceManager.ListeningState.WAKE_WORD_WAITING -> {
                        binding.tvSiriStatus.text = if (needleEngine.currentLanguage == AppLanguage.TAMIL) {
                            "சொல்லுங்கள்: \"வணக்கம் Needle\" அல்லது \"Hey Siri\"..."
                        } else {
                            "Waiting for \"Hey Needle\" / \"Hey Siri\"..."
                        }
                        binding.tvIslandTitle.text = "Needle 2 • 100% Offline"
                        stopHaloPulse()
                        binding.btnSiriOrb.alpha = 0.85f
                        binding.btnSiriOrb.scaleX = 1.0f
                        binding.btnSiriOrb.scaleY = 1.0f
                    }
                    VoiceManager.ListeningState.COMMAND_LISTENING -> {
                        binding.tvSiriStatus.text = if (needleEngine.currentLanguage == AppLanguage.TAMIL) {
                            "✨ கேட்டுக்கொண்டிருக்கிறது..."
                        } else {
                            "✨ Listening to your command..."
                        }
                        binding.tvIslandTitle.text = "Siri Active • Listening"
                        startHaloPulse()
                        binding.btnSiriOrb.alpha = 1.0f
                        binding.btnSiriOrb.scaleX = 1.1f
                        binding.btnSiriOrb.scaleY = 1.1f
                        hardwareBridge.vibrate(40)
                    }
                    VoiceManager.ListeningState.PROCESSING -> {
                        binding.tvSiriStatus.text = "Needle 2 Reasoning..."
                        binding.tvIslandTitle.text = "Needle 2 • Processing"
                        stopHaloPulse()
                        binding.btnSiriOrb.scaleX = 1.0f
                        binding.btnSiriOrb.scaleY = 1.0f
                    }
                    VoiceManager.ListeningState.SPEAKING -> {
                        binding.tvSiriStatus.text = "Siri Speaking..."
                        binding.tvIslandTitle.text = "Siri • Speaking"
                        startHaloPulse()
                    }
                    VoiceManager.ListeningState.IDLE -> {
                        binding.tvSiriStatus.text = "Tap Siri or type a command"
                        binding.tvIslandTitle.text = "Needle 2 • 100% Offline"
                        stopHaloPulse()
                        binding.btnSiriOrb.alpha = 0.85f
                        binding.btnSiriOrb.scaleX = 1.0f
                        binding.btnSiriOrb.scaleY = 1.0f
                    }
                }
            }
        )
    }

    private fun startHaloPulse() {
        if (haloAnimation == null) {
            haloAnimation = AlphaAnimation(0.2f, 0.8f).apply {
                duration = 750
                repeatMode = Animation.REVERSE
                repeatCount = Animation.INFINITE
            }
        }
        binding.siriHaloGlow.startAnimation(haloAnimation)
    }

    private fun stopHaloPulse() {
        binding.siriHaloGlow.clearAnimation()
        binding.siriHaloGlow.alpha = 0.3f
    }

    private fun initUI() {
        // Siri Orb Click
        binding.btnSiriOrb.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                checkPermissions()
                return@setOnClickListener
            }

            if (voiceManager.currentState == VoiceManager.ListeningState.SPEAKING) {
                voiceManager.stopSpeaking()
            } else if (voiceManager.currentState == VoiceManager.ListeningState.COMMAND_LISTENING) {
                voiceManager.stopListening()
            } else {
                voiceManager.startCommandListening()
            }
        }

        // Wake Word Switch
        binding.switchWakeWord.isChecked = false
        binding.switchWakeWord.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked && ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                checkPermissions()
                binding.switchWakeWord.isChecked = false
                return@setOnCheckedChangeListener
            }
            voiceManager.isWakeWordEnabled = isChecked
            if (isChecked) {
                binding.tvWakeWordHint.text = if (needleEngine.currentLanguage == AppLanguage.TAMIL) "சொல்லுங்கள்: \"வணக்கம் Needle\"" else "Say \"Hey Needle\" or \"Hey Siri\" anytime"
                Toast.makeText(this, "Wake word active", Toast.LENGTH_SHORT).show()
            } else {
                binding.tvWakeWordHint.text = "Wake word disabled (Tap Siri to speak)"
            }
        }

        // Spotlight Prompt Submit
        binding.btnSendPrompt.setOnClickListener {
            val query = binding.etPromptInput.text.toString().trim()
            if (query.isNotEmpty()) {
                binding.etPromptInput.setText("")
                processCommand(query)
            }
        }

        binding.etPromptInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                binding.btnSendPrompt.performClick()
                true
            } else false
        }

        // Language Switcher (English vs Tamil)
        binding.btnLangEnglish.setOnClickListener {
            switchAppLanguage(AppLanguage.ENGLISH)
        }

        binding.btnLangTamil.setOnClickListener {
            switchAppLanguage(AppLanguage.TAMIL)
        }

        // Quick Suggestion Chips
        binding.chipTorch.setOnClickListener { 
            val cmd = if (needleEngine.currentLanguage == AppLanguage.TAMIL) "ஃபிளாஷ்லைட் ஆன் செய்" else "Toggle flashlight"
            processCommand(cmd) 
        }
        binding.chipVol80.setOnClickListener { 
            val cmd = if (needleEngine.currentLanguage == AppLanguage.TAMIL) "ஒலி அளவு 80 சதவீதம் வை" else "Set volume to 80 percent"
            processCommand(cmd) 
        }
        binding.chipTimer5m.setOnClickListener { 
            val cmd = if (needleEngine.currentLanguage == AppLanguage.TAMIL) "5 நிமிடங்களுக்கு டைமர் வை" else "Set a timer for 5 minutes"
            processCommand(cmd) 
        }
        binding.chipDnd.setOnClickListener { 
            val cmd = if (needleEngine.currentLanguage == AppLanguage.TAMIL) "தொந்தரவு செய்யாதே பயன்முறை" else "Toggle Do Not Disturb"
            processCommand(cmd) 
        }
        binding.chipBattery.setOnClickListener { 
            val cmd = if (needleEngine.currentLanguage == AppLanguage.TAMIL) "பேட்டரி அளவு என்ன?" else "What is my battery level?"
            processCommand(cmd) 
        }

        // SMS Knowledge Base Chips
        binding.chipSmsOtp.setOnClickListener {
            val cmd = if (needleEngine.currentLanguage == AppLanguage.TAMIL) "எனது சமீபத்திய OTP என்ன?" else "What is my latest OTP?"
            processCommand(cmd)
        }
        binding.chipSmsBank.setOnClickListener {
            val cmd = if (needleEngine.currentLanguage == AppLanguage.TAMIL) "சமீபத்திய வங்கி பரிவர்த்தனை என்ன?" else "What was my recent bank debit?"
            processCommand(cmd)
        }
        binding.chipSmsRecent.setOnClickListener {
            val cmd = if (needleEngine.currentLanguage == AppLanguage.TAMIL) "கடைசி மெசேஜ்களை படி" else "Read my last 3 messages"
            processCommand(cmd)
        }

        // Hardware Controls: Torch Switch
        binding.switchTorch.setOnCheckedChangeListener { _, isChecked ->
            hardwareBridge.setFlashlight(isChecked)
        }

        // Hardware Controls: DND Switch
        binding.switchDND.setOnCheckedChangeListener { _, isChecked ->
            hardwareBridge.setDoNotDisturb(isChecked)
        }

        // Hardware Controls: Volume Slider
        val currentVol = hardwareBridge.getVolume()
        binding.seekVolume.progress = currentVol
        binding.tvVolumeVal.text = "$currentVol%"
        binding.seekVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    hardwareBridge.setVolume(progress)
                    binding.tvVolumeVal.text = "$progress%"
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // Hardware Controls: Brightness Slider
        binding.seekBrightness.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    hardwareBridge.setBrightness(progress)
                    binding.tvBrightnessVal.text = "$progress%"
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }

    private fun switchAppLanguage(language: AppLanguage) {
        needleEngine.currentLanguage = language
        voiceManager.setLanguage(language)

        if (language == AppLanguage.TAMIL) {
            binding.btnLangTamil.setBackgroundResource(R.drawable.bg_pill_button)
            binding.btnLangTamil.setTextColor(ContextCompat.getColor(this, android.R.color.white))
            binding.btnLangEnglish.setBackgroundResource(0)
            binding.btnLangEnglish.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))

            binding.tvTranscript.text = "\"எனது OTP என்ன?\", \"ஃபிளாஷ்லைட் ஆன் செய்\", \"ஒலி 80% வை\""
            binding.tvWakeWordHint.text = "சொல்லுங்கள்: \"வணக்கம் Needle\" அல்லது \"Hey Siri\""
            binding.chipTorch.text = "ஃபிளாஷ்லைட்"
            binding.chipVol80.text = "ஒலி 80%"
            binding.chipTimer5m.text = "5 நிமிடம்"
            binding.chipDnd.text = "தொந்தரவு செய்யாதே"
            binding.chipBattery.text = "பேட்டரி"
            binding.chipSmsOtp.text = "சமீபத்திய OTP"
            binding.chipSmsBank.text = "வங்கி விவரம்"
            binding.chipSmsRecent.text = "மெசேஜ் படி"
            Toast.makeText(this, "Language: Tamil", Toast.LENGTH_SHORT).show()
        } else {
            binding.btnLangEnglish.setBackgroundResource(R.drawable.bg_pill_button)
            binding.btnLangEnglish.setTextColor(ContextCompat.getColor(this, android.R.color.white))
            binding.btnLangTamil.setBackgroundResource(0)
            binding.btnLangTamil.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))

            binding.tvTranscript.text = "\"What is my latest OTP?\", \"Turn on flashlight\", \"Volume 80%\""
            binding.tvWakeWordHint.text = "Say \"Hey Needle\" or \"Hey Siri\" anytime"
            binding.chipTorch.text = "Flashlight"
            binding.chipVol80.text = "Volume 80%"
            binding.chipTimer5m.text = "5m Timer"
            binding.chipDnd.text = "Toggle DND"
            binding.chipBattery.text = "Battery Status"
            binding.chipSmsOtp.text = "Latest OTP"
            binding.chipSmsBank.text = "Bank Debits"
            binding.chipSmsRecent.text = "Read Top 3"
            Toast.makeText(this, "Language: English", Toast.LENGTH_SHORT).show()
        }
    }

    private fun processCommand(query: String) {
        val result = needleEngine.complete(query)

        binding.tvTranscript.text = "\"${result.query}\"\n${result.speechResponse}"

        // Update UI hardware states
        binding.switchTorch.isChecked = hardwareBridge.isTorchOn
        val updatedVol = hardwareBridge.getVolume()
        binding.seekVolume.progress = updatedVol
        binding.tvVolumeVal.text = "$updatedVol%"

        // Update Telemetry
        binding.tvTelemetry.text = "Engine: 45M Simple Attention Network\nConfidence: ${Math.round(result.confidence * 100)}%\nLatency: ${result.latencyMs}ms (ARM64 Offline)\nTools Executed: ${result.functionCalls.size}"

        // Speak through loud bottom speaker
        voiceManager.speak(result.speechResponse)
    }

    override fun onDestroy() {
        super.onDestroy()
        voiceManager.destroy()
    }
}
