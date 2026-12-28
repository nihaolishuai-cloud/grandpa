package com.grandpa.stockvoice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.KeyEvent
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var webView: WebView
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeakText: String? = null
    private var pendingSpeakRate: Float = 0.88f

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private var volumeLongPressTriggered = false
    private val volumeLongPressRunnable = Runnable {
        volumeLongPressTriggered = true
        vibrateDouble()
        startNativeVoiceRecognition()
    }

    companion object {
        private const val REQ_AUDIO_PERMISSION = 1001
        private const val VOLUME_LONG_PRESS_MS = 450L
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 初始化原生中文语音朗读（国内手机零依赖，打开即可自动播报早报）
        tts = TextToSpeech(this, this)

        webView = WebView(this)
        setContentView(webView)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
        }

        webView.webViewClient = WebViewClient()
        webView.webChromeClient = WebChromeClient()
        webView.addJavascriptInterface(AndroidBridge(), "AndroidBridge")

        // 加载内置在 App 里的本地网页（行情直连国内腾讯财经，无需任何海外服务器）
        webView.loadUrl("file:///android_asset/index.html")

        // 首次启动提前申请录音权限，方便爷爷随时长按音量键说话
        ensureAudioPermission(requestNow = true)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale.SIMPLIFIED_CHINESE)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale.CHINESE)
            }
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    runJs("window.onNativeSpeakStart && window.onNativeSpeakStart()")
                }

                override fun onDone(utteranceId: String?) {
                    runJs("window.onNativeSpeakDone && window.onNativeSpeakDone()")
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    runJs("window.onNativeSpeakDone && window.onNativeSpeakDone()")
                }
            })
            ttsReady = true
            pendingSpeakText?.let { text ->
                val rate = pendingSpeakRate
                pendingSpeakText = null
                speakNative(text, rate)
            }
        }
    }

    // ========================
    // 物理音量下键：长按说话，松开播报；短按正常减音量
    // ========================
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event != null && event.repeatCount == 0) {
                volumeLongPressTriggered = false
                mainHandler.removeCallbacks(volumeLongPressRunnable)
                mainHandler.postDelayed(volumeLongPressRunnable, VOLUME_LONG_PRESS_MS)
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            mainHandler.removeCallbacks(volumeLongPressRunnable)
            if (!volumeLongPressTriggered) {
                // 短按：正常调低媒体音量
                val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_LOWER,
                    AudioManager.FLAG_SHOW_UI
                )
            } else {
                // 长按松开：结束录音，立即识别并播报（对讲机手感）
                if (isListening) {
                    vibrateSingle(40)
                    speechRecognizer?.stopListening()
                }
            }
            volumeLongPressTriggered = false
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    // ========================
    // 原生中文语音识别（优先调用手机内置国内语音服务）
    // ========================
    private fun ensureAudioPermission(requestNow: Boolean): Boolean {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted && requestNow) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.RECORD_AUDIO),
                REQ_AUDIO_PERMISSION
            )
        }
        return granted
    }

    private fun startNativeVoiceRecognition() {
        mainHandler.post {
            stopSpeakNative()

            if (!ensureAudioPermission(requestNow = true)) {
                speakNative("请先允许麦克风权限，然后再长按音量下键说话。", 0.88f)
                return@post
            }

            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                runJs("window.handleNativeVoiceError && window.handleNativeVoiceError('no_service')")
                return@post
            }

            try {
                speechRecognizer?.destroy()
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            isListening = true
                            runJs("window.onNativeListenState && window.onNativeListenState(true)")
                        }

                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}

                        override fun onEndOfSpeech() {
                            isListening = false
                            runJs("window.onNativeListenState && window.onNativeListenState(false)")
                        }

                        override fun onError(error: Int) {
                            isListening = false
                            runJs("window.onNativeListenState && window.onNativeListenState(false)")
                            val reason = when (error) {
                                SpeechRecognizer.ERROR_NO_MATCH,
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "no_speech"
                                SpeechRecognizer.ERROR_NETWORK,
                                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "network"
                                else -> "other"
                            }
                            runJs("window.handleNativeVoiceError && window.handleNativeVoiceError(${JSONObject.quote(reason)})")
                        }

                        override fun onResults(results: Bundle?) {
                            isListening = false
                            runJs("window.onNativeListenState && window.onNativeListenState(false)")
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val text = matches?.firstOrNull()?.trim().orEmpty()
                            if (text.isNotEmpty()) {
                                vibrateSingle(60)
                                runJs("window.handleNativeVoiceResult && window.handleNativeVoiceResult(${JSONObject.quote(text)})")
                            } else {
                                runJs("window.handleNativeVoiceError && window.handleNativeVoiceError('no_speech')")
                            }
                        }

                        override fun onPartialResults(partialResults: Bundle?) {}
                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "zh-CN")
                    putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                isListening = false
                runJs("window.handleNativeVoiceError && window.handleNativeVoiceError('other')")
            }
        }
    }

    // ========================
    // 原生语音朗读 & 震动反馈
    // ========================
    private fun speakNative(text: String, rate: Float) {
        mainHandler.post {
            if (!ttsReady) {
                pendingSpeakText = text
                pendingSpeakRate = rate
                return@post
            }
            tts?.setSpeechRate(rate.coerceIn(0.5f, 1.8f))
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "utter_${System.currentTimeMillis()}")
        }
    }

    private fun stopSpeakNative() {
        mainHandler.post {
            tts?.stop()
        }
    }

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun vibrateSingle(ms: Long) {
        try {
            val v = getVibrator() ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        } catch (_: Exception) {}
    }

    private fun vibrateDouble() {
        try {
            val v = getVibrator() ?: return
            val pattern = longArrayOf(0, 55, 45, 55)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(pattern, -1)
            }
        } catch (_: Exception) {}
    }

    private fun runJs(script: String) {
        mainHandler.post {
            webView.evaluateJavascript(script, null)
        }
    }

    inner class AndroidBridge {
        @JavascriptInterface
        fun isAndroidApp(): Boolean = true

        @JavascriptInterface
        fun speak(text: String, rate: Float) {
            speakNative(text, rate)
        }

        @JavascriptInterface
        fun stopSpeak() {
            stopSpeakNative()
        }

        @JavascriptInterface
        fun startNativeVoice() {
            startNativeVoiceRecognition()
        }

        @JavascriptInterface
        fun vibrate(ms: Long) {
            vibrateSingle(ms)
        }

        @JavascriptInterface
        fun vibrateDouble() {
            this@MainActivity.vibrateDouble()
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        speechRecognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
