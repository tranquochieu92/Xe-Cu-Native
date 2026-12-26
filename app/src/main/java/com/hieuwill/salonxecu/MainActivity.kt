package com.hieuwill.salonxecu

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.hieuwill.salonxecu.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var webView: WebView
    // Màu nền theo giao diện sáng/tối của app (tránh chớp trắng/đen khi mở app)
    private var themeBg: Int = 0xFFF6F7FB.toInt()
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraPhotoUri: Uri? = null
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var topSafeInsetPx: Int = 0

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cb = filePathCallback
        filePathCallback = null
        if (cb == null) return@registerForActivityResult

        val results: Array<Uri>? = when {
            result.resultCode == RESULT_OK -> {
                val clipData = result.data?.clipData
                val singleUri = result.data?.data
                when {
                    clipData != null && clipData.itemCount > 0 -> {
                        Array(clipData.itemCount) { idx -> clipData.getItemAt(idx).uri }
                    }
                    singleUri != null -> arrayOf(singleUri)
                    cameraPhotoUri != null -> arrayOf(cameraPhotoUri!!)
                    else -> null
                }
            }
            else -> null
        }
        cb.onReceiveValue(results)
    }

    private val cameraCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val cb = filePathCallback
        val uri = cameraPhotoUri
        filePathCallback = null
        cameraPhotoUri = null
        if (cb != null) {
            cb.onReceiveValue(if (success && uri != null) arrayOf(uri) else null)
        }
    }

    private val runtimePermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val savedDark = getSharedPreferences("salon_ui", Context.MODE_PRIVATE).getBoolean("theme_dark", false)
        themeBg = if (savedDark) 0xFF0B0F19.toInt() else 0xFFF6F7FB.toInt()
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(themeBg))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !savedDark
            isAppearanceLightNavigationBars = !savedDark
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        binding.root.setBackgroundColor(themeBg)
        setContentView(binding.root)

        setupSystemInsets()
        requestInitialRuntimePermissions()
        setupOfflineBanner()
        setupWebView()
        setupBackNavigation()

        handleLaunchIntent(intent, 700L)
    }

    // Web báo cỡ chữ (%), kể cả tự tăng khi cắm màn hình rời
    fun onTextZoomFromWeb(percent: Int) {
        val p = percent.coerceIn(70, 220)
        getSharedPreferences("salon_ui", Context.MODE_PRIVATE).edit().putInt("text_zoom", p).apply()
        runOnUiThread {
            if (::webView.isInitialized && webView.settings.textZoom != p) webView.settings.textZoom = p
        }
    }

    // Web báo giao diện sáng/tối đã đổi: lưu lại để lần mở sau đúng màu ngay từ đầu
    fun onThemeChangedFromWeb(isDark: Boolean) {
        val prefs = getSharedPreferences("salon_ui", Context.MODE_PRIVATE)
        if (prefs.contains("theme_dark") && prefs.getBoolean("theme_dark", false) == isDark) return
        prefs.edit().putBoolean("theme_dark", isDark).apply()
        runOnUiThread { applyThemeColors(isDark) }
    }

    private fun applyThemeColors(isDark: Boolean) {
        themeBg = if (isDark) 0xFF0B0F19.toInt() else 0xFFF6F7FB.toInt()
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(themeBg))
        if (::binding.isInitialized) {
            binding.root.setBackgroundColor(themeBg)
            binding.webContainer.setBackgroundColor(themeBg)
        }
        if (::webView.isInitialized) webView.setBackgroundColor(themeBg)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isDark
            isAppearanceLightNavigationBars = !isDark
        }
    }

    // Khi app đang chạy mà người dùng bấm vào thông báo nhắc lịch
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent, 150L)
    }

    // Bấm thông báo: mở đúng tab, hoặc đúng thông tin khách nếu có customer_id
    private fun handleLaunchIntent(launchIntent: Intent?, delayMs: Long) {
        if (launchIntent == null || !::webView.isInitialized) return
        val customerId = launchIntent.getStringExtra("customer_id")
        val tab = launchIntent.getStringExtra("open_tab")
        if (customerId.isNullOrBlank() && tab.isNullOrBlank()) return

        // Xóa dữ liệu đã dùng để không mở lại lần nữa khi quay lại app
        launchIntent.removeExtra("customer_id")
        launchIntent.removeExtra("open_tab")

        val js = if (!customerId.isNullOrBlank()) {
            val quoted = org.json.JSONObject.quote(customerId)
            "window.__pendingCustomerId = $quoted; " +
                "if (window.openCustomerFromNative) { window.openCustomerFromNative($quoted); window.__pendingCustomerId = null; }"
        } else {
            "if (window.switchTab) { window.switchTab('${tab ?: ""}'); }"
        }
        webView.postDelayed({ webView.evaluateJavascript(js, null) }, delayMs)
    }

    private fun setupSystemInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val measuredTop = maxOf(statusBars.top, cutout.top, navBars.top)
            val fallbackTopPx = (28f * resources.displayMetrics.density).toInt()
            topSafeInsetPx = if (measuredTop > 0) measuredTop else fallbackTopPx
            pushSafeInsetToWeb()
            insets
        }
        binding.root.post {
            if (topSafeInsetPx <= 0) {
                topSafeInsetPx = (28f * resources.displayMetrics.density).toInt()
                pushSafeInsetToWeb()
            }
        }
    }

    private fun pushSafeInsetToWeb() {
        if (!::webView.isInitialized) return
        val density = resources.displayMetrics.density.takeIf { it > 0f } ?: 1f
        val topDp = kotlin.math.ceil(topSafeInsetPx / density).toInt()
        webView.post {
            webView.evaluateJavascript(
                """
                (function() {
                  window.__NATIVE_TOP_INSET_PX__ = $topSafeInsetPx;
                  window.__NATIVE_TOP_INSET_DP__ = $topDp;
                  document.documentElement.style.setProperty('--native-top-inset', '${topDp}px');
                  if (window.onNativeTopInsetChange) {
                    window.onNativeTopInsetChange($topDp, $topSafeInsetPx);
                  }
                })();
                """.trimIndent(),
                null
            )
        }
    }

    private fun requestInitialRuntimePermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.READ_MEDIA_IMAGES)
            }
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.CAMERA)
        }
        if (needed.isNotEmpty()) {
            runtimePermissionsLauncher.launch(needed.toTypedArray())
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (!alarmManager.canScheduleExactAlarms()) {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                } catch (_: Exception) {}
            }
        }
    }

    fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                runtimePermissionsLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
        }
    }

    fun isCurrentlyImmersive(): Boolean {
        return try {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            !controller.systemBarsBehavior.toString().isEmpty() &&
                window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0
        } catch (_: Exception) {
            false
        }
    }

    fun setImmersiveFullscreen(enable: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (enable) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            controller.hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            controller.show(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
        }
    }

    private fun setupOfflineBanner() {
        binding.btnDismissOfflineBanner.setOnClickListener {
            binding.offlineBanner.visibility = View.GONE
        }
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        connectivityManager = cm

        fun refreshConnectivityUi() {
            val active = cm.activeNetwork
            val caps = if (active != null) cm.getNetworkCapabilities(active) else null
            val hasNet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            runOnUiThread {
                binding.offlineBanner.visibility = if (hasNet) View.GONE else View.VISIBLE
            }
        }

        refreshConnectivityUi()

        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                refreshConnectivityUi()
            }

            override fun onLost(network: Network) {
                refreshConnectivityUi()
            }
        }
        networkCallback = cb
        try {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(req, cb)
        } catch (_: Exception) {}
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView = WebView(this).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(themeBg)
            alpha = 0f
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER

            settings.apply {
                // Cỡ chữ đã lưu (phóng chữ của WebView, bố cục không bị vỡ)
                textZoom = getSharedPreferences("salon_ui", Context.MODE_PRIVATE).getInt("text_zoom", 100)
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                allowFileAccess = true
                allowContentAccess = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                cacheMode = WebSettings.LOAD_DEFAULT
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(false)
                builtInZoomControls = false
                displayZoomControls = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    safeBrowsingEnabled = false
                }
            }

            addJavascriptInterface(NativeAndroidBridge(this@MainActivity), "AndroidBridge")
            addJavascriptInterface(ShareBridge(this@MainActivity), "ShareBridge")

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return false
                    val scheme = uri.scheme?.lowercase() ?: ""
                    if (scheme == "http" || scheme == "https") {
                        if (uri.host?.contains("supabase.co") == true || uri.scheme == "file") {
                            return false
                        }
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, uri))
                            return true
                        } catch (_: Exception) {
                            return false
                        }
                    }
                    if (scheme == "tel" || scheme == "mailto") {
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, uri))
                            return true
                        } catch (_: Exception) {
                            return true
                        }
                    }
                    return false
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    pushSafeInsetToWeb()
                    view?.evaluateJavascript(
                        """
                        (function() {
                          window.__IS_NATIVE_ANDROID__ = true;
                          document.documentElement.classList.add('is-native-android');
                          window.dispatchEvent(new CustomEvent('nativeAndroidReady'));
                        })();
                        """.trimIndent(),
                        null
                    )
                    view?.animate()?.alpha(1f)?.setDuration(140)?.start()
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    return true
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    request?.grant(request.resources)
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    this@MainActivity.filePathCallback?.onReceiveValue(null)
                    this@MainActivity.filePathCallback = filePathCallback

                    val acceptTypes = fileChooserParams?.acceptTypes ?: emptyArray()
                    val allowMultiple = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE

                    val pickIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = if (acceptTypes.any { it.contains("image") }) "image/*" else "*/*"
                        if (allowMultiple) {
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                        }
                    }

                    val chooser = Intent.createChooser(pickIntent, "Chọn tệp / hình ảnh")
                    try {
                        fileChooserLauncher.launch(chooser)
                    } catch (_: Exception) {
                        this@MainActivity.filePathCallback = null
                        return false
                    }
                    return true
                }
            }
        }

        binding.webContainer.setBackgroundColor(themeBg)
        binding.webContainer.removeAllViews()
        binding.webContainer.addView(webView)
        webView.loadUrl(OtaUpdateManager.getWebEntryUrl(this))
    }

    fun reloadWebViewFromCurrentSource() {
        if (::webView.isInitialized) {
            runOnUiThread {
                webView.alpha = 0f
                webView.loadUrl(OtaUpdateManager.getWebEntryUrl(this))
            }
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript(
                    """
                    (function() {
                      const lb = document.getElementById('photoLightbox');
                      if (lb && lb.classList.contains('open')) {
                        const btn = document.getElementById('btnCloseLightbox');
                        if (btn) { btn.click(); return 'lightbox_closed'; }
                      }
                      const openModals = Array.from(document.querySelectorAll('.modal-backdrop.open'));
                      if (openModals.length > 0) {
                        const topModal = openModals[openModals.length - 1];
                        const closeBtn = topModal.querySelector('button[id*="Close"], button[id*="Cancel"]');
                        if (closeBtn) { closeBtn.click(); return 'modal_closed'; }
                      }
                      return 'none';
                    })();
                    """.trimIndent()
                ) { result ->
                    if (result == null || result == "null" || result.contains("none")) {
                        finish()
                    }
                }
            }
        })
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::webView.isInitialized) {
            pushSafeInsetToWeb()
            webView.post {
                webView.evaluateJavascript("window.dispatchEvent(new Event('resize'));", null)
            }
        }
    }

    override fun onDestroy() {
        try {
            networkCallback?.let { connectivityManager?.unregisterNetworkCallback(it) }
        } catch (_: Exception) {}
        if (::webView.isInitialized) {
            webView.destroy()
        }
        super.onDestroy()
    }
}
