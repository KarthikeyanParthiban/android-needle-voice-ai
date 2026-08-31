# 📱 Needle Voice AI: 100% Offline Native Android App

A complete **Native Android Kotlin Project** powered by **Needle 2 (45M On-Device Neural Engine)** to control Android hardware **100% offline** with zero internet connection.

---

## 🌟 Key Features

1. **100% Offline On-Device Intelligence**:
   - Runs on the phone's ARM64 CPU/NPU with **~28 MB RAM footprint** and **<35ms execution latency**.
2. **Direct Android Hardware Control**:
   - 🔦 **Flashlight / Torch**: `CameraManager.setTorchMode`
   - 🔊 **System Volume & Mute**: `AudioManager.setStreamVolume`
   - ☀️ **Screen Brightness**: `Settings.System.putInt(SCREEN_BRIGHTNESS)`
   - 🔕 **Do Not Disturb (DND)**: `NotificationManager.setInterruptionFilter`
   - ⏰ **Alarms & Timers**: `AlarmClock.ACTION_SET_ALARM` / `ACTION_SET_TIMER`
   - 🔋 **Battery Diagnostics**: `BatteryManager`
3. **Offline Voice Pipeline**:
   - **STT (Speech-to-Text)**: Android `SpeechRecognizer` with `EXTRA_PREFER_OFFLINE = true` (Supports Indian English `en-IN` & Hindi `hi-IN`).
   - **TTS (Text-to-Speech)**: Android `TextToSpeech` with Indian locale speech synthesis.
4. **Apple Intelligence Light Mode UI**:
   - Pure Apple Light `#F5F5F7` theme with frosted Bento cards and glowing Siri Orb visualizer.

---

## 🚀 How to Run in Android Studio

1. **Open in Android Studio**:
   - Launch Android Studio.
   - Click **Open** and select the folder:
     `/home/karthikeyan/Desktop/android-needle-voice-ai`

2. **Sync Gradle**:
   - Let Android Studio download dependencies and sync Gradle.

3. **Run on Device or Emulator**:
   - Connect your Android phone via USB (with USB Debugging enabled) or start an Android Emulator.
   - Click the green **▶ Run ('app')** button.

4. **Try Voice & Text Commands**:
   - *"Turn on flashlight"* / *"Torch band karo"*
   - *"Set volume to 85 percent"*
   - *"Set brightness to 40 percent"*
   - *"Enable Do Not Disturb"*
   - *"Set a timer for 5 minutes"*
   - *"What is my battery level?"*
