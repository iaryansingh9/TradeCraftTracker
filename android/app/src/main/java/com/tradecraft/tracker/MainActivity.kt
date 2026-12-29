package com.tradecraft.tracker

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.URLDecoder

class MainActivity : AppCompatActivity() {

    private lateinit var rootContainer: FrameLayout
    private lateinit var webView: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private val stateLock = Any()

    private data class PendingSave(
        val fileName: String,
        val mimeType: String,
        val bytes: ByteArray
    )

    private var pendingSave: PendingSave? = null

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = filePathCallback
        filePathCallback = null
        if (callback == null) return@registerForActivityResult

        val uris: Array<Uri>? = if (result.resultCode == Activity.RESULT_OK) {
            result.data?.let { data ->
                data.data?.let { arrayOf(it) } ?: data.clipData?.let { clip ->
                    Array(clip.itemCount) { index -> clip.getItemAt(index).uri }
                }
            }
        } else {
            null
        }
        callback.onReceiveValue(uris)
    }

    private val createDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val pending = pendingSave
        pendingSave = null
        if (pending == null) return@registerForActivityResult

        val uri = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
        if (uri == null) {
            showWebToast("Save cancelled")
            return@registerForActivityResult
        }

        try {
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(pending.bytes)
                out.flush()
            } ?: throw IOException("Could not open destination file")
            showWebToast("Saved: ${pending.fileName}")
        } catch (e: Exception) {
            showWebToast("Save failed: ${e.localizedMessage ?: "unknown error"}")
        }
    }

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingSave
        if (pending == null) return@registerForActivityResult

        if (granted) {
            pendingSave = null
            try {
                val savedName = saveLegacyDownload(pending.fileName, pending.mimeType, pending.bytes)
                showWebToast("Saved to Downloads: $savedName")
            } catch (e: Exception) {
                launchSafCreateDocument(pending)
            }
        } else {
            launchSafCreateDocument(pending)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        applyNativeTheme("dark")
        super.onCreate(savedInstanceState)

        val darkBg = Color.parseColor("#020617")
        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(darkBg)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars()
                    or WindowInsetsCompat.Type.displayCutout()
                    or WindowInsetsCompat.Type.ime()
            )
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }

        webView = WebView(this).apply {
            setBackgroundColor(darkBg)
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        configureWebView(webView)
        rootContainer.addView(webView)
        setContentView(rootContainer)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript(
                    "(function(){ if (window.closeOpenModal && window.closeOpenModal()) return 'closed'; return 'none'; })()"
                ) { result ->
                    if (result == "\"closed\"") {
                        return@evaluateJavascript
                    }
                    if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        finish()
                    }
                }
            }
        })

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            webView.loadUrl("https://$ASSET_HOST/assets/index.html")
        }
    }

    private fun applyNativeTheme(mode: String) {
        val isLight = mode == "light"
        val bg = Color.parseColor(if (isLight) "#f1f5f9" else "#020617")
        if (isLight) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.light(bg, bg),
                navigationBarStyle = SystemBarStyle.light(bg, bg)
            )
        } else {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(bg),
                navigationBarStyle = SystemBarStyle.dark(bg)
            )
        }
        if (::rootContainer.isInitialized) rootContainer.setBackgroundColor(bg)
        if (::webView.isInitialized) webView.setBackgroundColor(bg)
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) {
            webView.onResume()
            webView.evaluateJavascript("if (window.onAppResume) window.onAppResume();", null)
        }
    }

    override fun onPause() {
        if (::webView.isInitialized) {
            webView.onPause()
        }
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::webView.isInitialized) {
            webView.saveState(outState)
        }
    }

    override fun onDestroy() {
        filePathCallback?.onReceiveValue(null)
        filePathCallback = null
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface("AndroidBridge")
            webView.destroy()
        }
        super.onDestroy()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(view: WebView) {
        val assetLoader = WebViewAssetLoader.Builder()
            .setDomain(ASSET_HOST)
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }

        view.addJavascriptInterface(AndroidBridge(), "AndroidBridge")

        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val url = request?.url ?: return emptyResponse()
                return if (url.host == ASSET_HOST) {
                    assetLoader.shouldInterceptRequest(url) ?: emptyResponse()
                } else {
                    emptyResponse()
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val url = request?.url ?: return true
                if (url.host == ASSET_HOST) return false
                if (url.scheme == "https") {
                    openUrlInExternalBrowser(url.toString())
                }
                return true
            }

            private fun emptyResponse(): WebResourceResponse =
                WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
        }

        view.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback

                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    type = "*/*"
                }
                return try {
                    fileChooserLauncher.launch(intent)
                    true
                } catch (e: ActivityNotFoundException) {
                    this@MainActivity.filePathCallback?.onReceiveValue(null)
                    this@MainActivity.filePathCallback = null
                    showWebToast("No file picker available")
                    false
                }
            }

            override fun onJsAlert(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean {
                if (!message.isNullOrBlank()) showWebToast(message)
                result?.confirm()
                return true
            }
        }

        view.setDownloadListener(DownloadListener { url, _, contentDisposition, mimeType, _ ->
            handleWebViewDownload(url, contentDisposition, mimeType)
        })
    }

    private fun handleWebViewDownload(
        url: String?,
        contentDisposition: String?,
        mimeType: String?
    ) {
        if (url.isNullOrBlank()) return
        val cleanMime = mimeType?.substringBefore(';')?.trim().orEmpty()
            .ifEmpty { "application/octet-stream" }
        val guessedName = URLUtil.guessFileName(url, contentDisposition, cleanMime)

        when {
            url.startsWith("data:", ignoreCase = true) -> {
                try {
                    val commaIdx = url.indexOf(',')
                    if (commaIdx <= 5) return
                    val meta = url.substring(5, commaIdx)
                    val payload = url.substring(commaIdx + 1)
                    val detectedMime = meta.substringBefore(';').ifBlank { cleanMime }
                    val bytes = if (meta.contains(";base64", ignoreCase = true)) {
                        Base64.decode(payload, Base64.DEFAULT)
                    } else {
                        URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
                    }
                    val res = saveBytesToDownloadsInternal(guessedName, detectedMime, bytes)
                    if (res.optBoolean("ok")) {
                        showWebToast("Saved to Downloads: ${res.optString("fileName", guessedName)}")
                    }
                } catch (e: Exception) {
                    showWebToast("Download failed")
                }
            }

            url.startsWith("blob:", ignoreCase = true) -> {
                val safeUrlJson = JSONObject.quote(url)
                val safeNameJson = JSONObject.quote(guessedName)
                val safeMimeJson = JSONObject.quote(cleanMime)
                val js = """
                    (function(){
                        fetch($safeUrlJson)
                            .then(function(r){ return r.arrayBuffer(); })
                            .then(function(buf){
                                var bytes = new Uint8Array(buf);
                                var bin = '';
                                for (var i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
                                var b64 = btoa(bin);
                                if (window.AndroidBridge && window.AndroidBridge.saveBinaryToDownloads) {
                                    var out = JSON.parse(window.AndroidBridge.saveBinaryToDownloads($safeNameJson, $safeMimeJson, b64));
                                    if (out && out.ok && window.showToast) {
                                        window.showToast('Saved to Downloads: ' + (out.fileName || $safeNameJson));
                                    }
                                }
                            })
                            .catch(function(){
                                if (window.showToast) window.showToast('Could not save download');
                            });
                    })();
                """.trimIndent()
                webView.evaluateJavascript(js, null)
            }
        }
    }

    private fun saveBytesToDownloadsInternal(
        rawFileName: String,
        rawMimeType: String,
        bytes: ByteArray
    ): JSONObject {
        val safeName = sanitizeFileName(rawFileName)
        val cleanMime = rawMimeType.substringBefore(';').trim().ifEmpty { "application/octet-stream" }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val savedName = saveMediaStoreDownload(safeName, cleanMime, bytes)
            JSONObject().apply {
                put("ok", true)
                put("fileName", savedName)
            }
        } else {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED

            if (granted) {
                val savedName = saveLegacyDownload(safeName, cleanMime, bytes)
                JSONObject().apply {
                    put("ok", true)
                    put("fileName", savedName)
                }
            } else {
                val pending = PendingSave(safeName, cleanMime, bytes)
                runOnUiThread {
                    pendingSave = pending
                    storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
                JSONObject().apply {
                    put("ok", false)
                    put("pendingSaf", true)
                }
            }
        }
    }

    private fun saveMediaStoreDownload(
        safeName: String,
        cleanMime: String,
        bytes: ByteArray
    ): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            throw IOException("MediaStore.Downloads requires API 29+")
        }
        val resolver = applicationContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, safeName)
            put(MediaStore.Downloads.MIME_TYPE, cleanMime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Unable to create file in Downloads")

        try {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: throw IOException("Unable to open Downloads output stream")

            val finalize = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, finalize, null, null)

            var actualName = safeName
            resolver.query(
                uri,
                arrayOf(MediaStore.Downloads.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(MediaStore.Downloads.DISPLAY_NAME)
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        actualName = cursor.getString(idx)
                    }
                }
            }
            return actualName
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    @Suppress("DEPRECATION")
    private fun saveLegacyDownload(
        safeName: String,
        cleanMime: String,
        bytes: ByteArray
    ): String {
        val downloadsDir = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS
        )
        if (!downloadsDir.exists() && !downloadsDir.mkdirs()) {
            throw IOException("Downloads directory unavailable")
        }

        val target = resolveUniqueFile(downloadsDir, safeName)
        target.writeBytes(bytes)
        MediaScannerConnection.scanFile(
            applicationContext,
            arrayOf(target.absolutePath),
            arrayOf(cleanMime),
            null
        )
        return target.name
    }

    private fun resolveUniqueFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate

        val dot = fileName.lastIndexOf('.')
        val base = if (dot > 0) fileName.substring(0, dot) else fileName
        val ext = if (dot > 0) fileName.substring(dot) else ""

        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($index)$ext")
            index++
        }
        return candidate
    }

    private fun launchSafCreateDocument(pending: PendingSave) {
        pendingSave = pending
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = pending.mimeType
            putExtra(Intent.EXTRA_TITLE, pending.fileName)
        }
        try {
            createDocumentLauncher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            pendingSave = null
            showWebToast("No file manager available to save file")
        }
    }

    private fun sanitizeFileName(raw: String): String {
        val base = File(raw).name.trim()
        val cleaned = base.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return cleaned.ifEmpty { "tradecraft_export.dat" }
    }

    private fun showWebToast(message: String) {
        runOnUiThread {
            if (::webView.isInitialized) {
                val quoted = JSONObject.quote(message)
                webView.evaluateJavascript("if (window.showToast) window.showToast($quoted);", null)
            }
        }
    }

    inner class AndroidBridge {

        private val stateFile: File
            get() = File(applicationContext.filesDir, STATE_FILE_NAME)

        @JavascriptInterface
        fun loadStateJson(): String {
            synchronized(stateLock) {
                return try {
                    if (stateFile.exists()) {
                        stateFile.readText(Charsets.UTF_8)
                    } else {
                        ""
                    }
                } catch (_: Exception) {
                    ""
                }
            }
        }

        @JavascriptInterface
        fun saveStateJson(json: String): Boolean {
            synchronized(stateLock) {
                return try {
                    val tmp = File(applicationContext.filesDir, "$STATE_FILE_NAME.tmp")
                    tmp.writeText(json, Charsets.UTF_8)
                    if (!tmp.renameTo(stateFile)) {
                        stateFile.writeText(json, Charsets.UTF_8)
                        tmp.delete()
                    }
                    true
                } catch (_: Exception) {
                    false
                }
            }
        }

        @JavascriptInterface
        fun setTheme(mode: String) {
            runOnUiThread {
                applyNativeTheme(mode)
            }
        }

        @JavascriptInterface
        fun saveToDownloads(fileName: String, mimeType: String, content: String): String {
            return try {
                saveBytesToDownloadsInternal(
                    fileName,
                    mimeType,
                    content.toByteArray(Charsets.UTF_8)
                ).toString()
            } catch (e: Exception) {
                JSONObject().apply {
                    put("ok", false)
                    put("error", e.localizedMessage ?: "Failed to save file")
                }.toString()
            }
        }

        @JavascriptInterface
        fun saveBinaryToDownloads(fileName: String, mimeType: String, base64Content: String): String {
            return try {
                val decoded = Base64.decode(base64Content, Base64.DEFAULT)
                saveBytesToDownloadsInternal(fileName, mimeType, decoded).toString()
            } catch (e: Exception) {
                JSONObject().apply {
                    put("ok", false)
                    put("error", e.localizedMessage ?: "Failed to save file")
                }.toString()
            }
        }

        @JavascriptInterface
        fun openExternalUrl(url: String): Boolean {
            if (!url.startsWith("https://")) return false
            openUrlInExternalBrowser(url)
            return true
        }
    }

    private fun openUrlInExternalBrowser(url: String) {
        runOnUiThread {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            } catch (_: Exception) {
                showWebToast("No browser app found to open link")
            }
        }
    }

    companion object {
        private const val ASSET_HOST = "appassets.androidplatform.net"
        private const val STATE_FILE_NAME = "tradecraft_tracker_state.json"
    }
}
