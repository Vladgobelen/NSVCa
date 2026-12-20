package com.example.nsvca

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.util.Log
import android.webkit.*
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessaging
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    private val LOCAL_URL = "https://192.168.0.12:38593"
    private val EXTERNAL_URL = "https://90.188.9.152:38593"

    private var wakeLock: PowerManager.WakeLock? = null
    private val networkExecutor = Executors.newSingleThreadExecutor()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.entries.all { it.value }
        if (!allGranted) {
            Toast.makeText(this, "Для работы чата необходимы разрешения", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()

        webView = WebView(this)
        setContentView(webView)

        checkPermissions()
        setupWebView()
        resolveAndLoadUrl()

        // Аудио-настройки для WebRTC
        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        audioManager.isSpeakerphoneOn = true
        audioManager.requestAudioFocus(
            { _ -> },
            AudioManager.STREAM_VOICE_CALL,
            AudioManager.AUDIOFOCUS_GAIN
        )

        // WakeLock для работы при заблокированном экране
        try {
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "NSVCa::VoiceChatLock"
            )
            wakeLock?.acquire(10 * 60 * 1000L) // 10 минут
        } catch (e: Exception) {
            // Игнорируем ошибку
        }

        // Обработка данных из уведомления (если приложение открыто)
        val intentData = intent
        val title = intentData?.getStringExtra("fcm_title")
        val body = intentData?.getStringExtra("fcm_body")
        val roomId = intentData?.getStringExtra("fcm_roomId")

        if (!title.isNullOrEmpty() && !body.isNullOrEmpty()) {
            webView.evaluateJavascript(
                "window.handleNativeNotification('$title', '$body', '$roomId');",
                null
            )
        }

        // Принудительный запуск FCM сервиса
        try {
            Log.d("MainActivity", "Starting MyFirebaseMessagingService manually...")
            val serviceIntent = Intent(this, MyFirebaseMessagingService::class.java)
            startService(serviceIntent)
            Log.d("MainActivity", "MyFirebaseMessagingService started")
        } catch (e: Exception) {
            Log.e("MainActivity", "Failed to start service", e)
        }

        // Принудительный запрос FCM токена
        try {
            Log.d("MainActivity", "Requesting FCM token...")
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val token = task.result
                    Log.d("MainActivity", "FCM Token: $token")
                    MyFirebaseMessagingService.cachedToken = token
                } else {
                    Log.e("MainActivity", "Failed to get FCM token", task.exception)
                }
            }
        } catch (e: Exception) {
            Log.e("MainActivity", "FCM registration error", e)
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        val title = intent?.getStringExtra("fcm_title")
        val body = intent?.getStringExtra("fcm_body")
        val roomId = intent?.getStringExtra("fcm_roomId")

        if (!title.isNullOrEmpty() && !body.isNullOrEmpty()) {
            webView.evaluateJavascript(
                "window.handleNativeNotification('$title', '$body', '$roomId');",
                null
            )
        }
    }

    private fun checkPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CAMERA,
            Manifest.permission.MODIFY_AUDIO_SETTINGS
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.READ_MEDIA_IMAGES)
        } else {
            permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

        val neededPermissions = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()

        if (neededPermissions.isNotEmpty()) {
            permissionLauncher.launch(neededPermissions)
        }
    }

    private fun setupWebView() {
        WebView.setWebContentsDebuggingEnabled(true)

        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.allowFileAccess = true
        settings.allowContentAccess = true
        settings.setSupportZoom(false)
        settings.userAgentString = settings.userAgentString + " NSVCa/1.0"

        webView.isFocusable = true
        webView.isFocusableInTouchMode = true

        webView.addJavascriptInterface(WebAppInterface(), "AndroidBridge")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                return false
            }

            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                val url = error?.url ?: ""
                if (url.startsWith(LOCAL_URL) || url.startsWith(EXTERNAL_URL)) {
                    handler?.proceed()
                } else {
                    handler?.cancel()
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    Log.e("MainActivity", "WebView load error: ${error?.description} (${error?.errorCode})")
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread {
                    request.grant(request.resources)
                }
            }

            override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                Log.d(
                    "WebViewJS",
                    "[${consoleMessage.messageLevel()}] ${consoleMessage.message()} (${consoleMessage.sourceId()}:${consoleMessage.lineNumber()})"
                )
                return true
            }

            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams
            ): Boolean {
                if (this@MainActivity.filePathCallback != null) {
                    this@MainActivity.filePathCallback?.onReceiveValue(null)
                }
                this@MainActivity.filePathCallback = filePathCallback

                val intent = fileChooserParams.createIntent()
                try {
                    fileLauncher.launch(intent)
                } catch (e: Exception) {
                    this@MainActivity.filePathCallback = null
                    Toast.makeText(this@MainActivity, "Не удалось открыть выбор файлов", Toast.LENGTH_SHORT).show()
                    return false
                }
                return true
            }
        }
    }

    private val fileLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val resultIntent = result.data
        if (filePathCallback != null) {
            val results = if (result.resultCode == RESULT_OK && resultIntent != null) {
                val dataString = resultIntent.dataString
                val clipData = resultIntent.clipData

                if (dataString != null) {
                    arrayOf(Uri.parse(dataString))
                } else if (clipData != null) {
                    val uriList = mutableListOf<Uri>()
                    for (i in 0 until clipData.itemCount) {
                        uriList.add(clipData.getItemAt(i).uri)
                    }
                    uriList.toTypedArray()
                } else {
                    null
                }
            } else {
                null
            }
            filePathCallback?.onReceiveValue(results)
            filePathCallback = null
        }
    }

    private fun resolveAndLoadUrl() {
        networkExecutor.execute {
            val targetUrl = if (isServerReachable(LOCAL_URL, timeoutMs = 700)) {
                Log.d("MainActivity", "Локальный сервер доступен: $LOCAL_URL")
                LOCAL_URL
            } else {
                Log.d("MainActivity", "Локальный сервер недоступен, используем внешний: $EXTERNAL_URL")
                EXTERNAL_URL
            }

            runOnUiThread {
                webView.loadUrl(targetUrl)
            }
        }
    }

    private fun isServerReachable(urlString: String, timeoutMs: Int): Boolean {
        return try {
            val uri = URI(urlString)
            val host = uri.host ?: return false
            val port = if (uri.port != -1) {
                uri.port
            } else if (uri.scheme.equals("https", ignoreCase = true)) {
                443
            } else {
                80
            }

            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onStop() {
        super.onStop()
        releaseWakeLock()
    }

    override fun onDestroy() {
        super.onDestroy()
        releaseWakeLock()
        networkExecutor.shutdownNow()
        webView.destroy()
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let {
                if (it.isHeld) {
                    it.release()
                }
            }
        } catch (e: Exception) {
            // Игнорируем ошибку
        }
        wakeLock = null
    }

    inner class WebAppInterface {
        @JavascriptInterface
        fun showNotification(title: String, body: String, roomId: String) {
            runOnUiThread {
                webView.evaluateJavascript(
                    "window.handleNativeNotification('$title', '$body', '$roomId');",
                    null
                )
            }
        }
    }
}
