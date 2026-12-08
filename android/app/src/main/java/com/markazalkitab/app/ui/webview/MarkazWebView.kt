package com.markazalkitab.app.ui.webview

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.DownloadListener
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import com.markazalkitab.app.data.AppLanguage
import com.markazalkitab.app.BuildConfig
import com.markazalkitab.app.data.AppPreferences
import com.markazalkitab.app.data.ThemeMode

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MarkazWebView(
    modifier: Modifier = Modifier,
    prefs: AppPreferences,
    language: AppLanguage,
    themeMode: ThemeMode,
    pendingPushNav: String? = null,
    onPushNavConsumed: () -> Unit = {},
    onWebViewCreated: (WebView) -> Unit,
    onOpenFileChooser: (ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean,
    onRequestMediaPermissions: (PermissionRequest) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenNativeSettings: () -> Unit
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            val assetLoader = WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
                .build()

            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )

                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    allowFileAccess = false
                    allowContentAccess = true
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    builtInZoomControls = false
                    displayZoomControls = false
                    cacheMode = WebSettings.LOAD_DEFAULT
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                }

                addJavascriptInterface(
                    AndroidBridge(
                        context = context,
                        prefs = prefs,
                        webView = this,
                        onRequestNotificationPermission = onRequestNotificationPermission,
                        onOpenNativeSettings = onOpenNativeSettings
                    ),
                    "AndroidBridge"
                )

                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest
                    ): WebResourceResponse? {
                        return assetLoader.shouldInterceptRequest(request.url)
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest
                    ): Boolean {
                        val uri = request.url
                        val host = uri.host ?: ""
                        if (host == "appassets.androidplatform.net") {
                            return false
                        }
                        return try {
                            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                            true
                        } catch (_: Exception) {
                            true
                        }
                    }

                    override fun onPageFinished(view: WebView, url: String?) {
                        super.onPageFinished(view, url)
                        val dir = if (language.isRtl) "rtl" else "ltr"
                        val lang = language.code
                        val themeScript = when (themeMode) {
                            ThemeMode.DARK -> "document.documentElement.classList.add('dark');"
                            ThemeMode.LIGHT -> "document.documentElement.classList.remove('dark');"
                            ThemeMode.SYSTEM -> ""
                        }
                        val js = """
                            (function(){
                              if (!document.getElementById('markaz-android-bridge-script')) {
                                var s = document.createElement('script');
                                s.id = 'markaz-android-bridge-script';
                                s.src = 'https://appassets.androidplatform.net/assets/web/android-bridge.js';
                                document.head.appendChild(s);
                              }
                              document.documentElement.setAttribute('dir', '$dir');
                              document.documentElement.setAttribute('lang', '$lang');
                              $themeScript
                            })();
                        """.trimIndent()
                        view.evaluateJavascript(js, null)
                        if (!pendingPushNav.isNullOrBlank()) {
                            val navJson = pendingPushNav
                            view.postDelayed({
                                view.evaluateJavascript("if(window._onPushOpen){window._onPushOpen(\$navJson);}", null)
                            }, 350L)
                            onPushNavConsumed()
                        }
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onShowFileChooser(
                        webView: WebView?,
                        filePathCallback: ValueCallback<Array<Uri>>?,
                        fileChooserParams: FileChooserParams?
                    ): Boolean {
                        if (filePathCallback == null || fileChooserParams == null) return false
                        return onOpenFileChooser(filePathCallback, fileChooserParams)
                    }

                    override fun onPermissionRequest(request: PermissionRequest?) {
                        request?.let { onRequestMediaPermissions(it) }
                    }
                }

                setDownloadListener(DownloadListener { url, _, contentDisposition, mimeType, _ ->
                    if (url.startsWith("blob:")) {
                        val fileName = contentDisposition
                            ?.substringAfter("filename=", "")
                            ?.replace("\"", "")
                            ?.trim()
                            ?.ifBlank { "markaz_export_${System.currentTimeMillis()}" }
                            ?: "markaz_export_${System.currentTimeMillis()}"
                        val js = """
                            fetch('$url').then(r => r.blob()).then(b => {
                              var r = new FileReader();
                              r.onloadend = function() {
                                if (window.AndroidBridge) {
                                  window.AndroidBridge.saveAndShareBase64(r.result, '$fileName', b.type || '$mimeType', false);
                                }
                              };
                              r.readAsDataURL(b);
                            });
                        """.trimIndent()
                        evaluateJavascript(js, null)
                    } else if (url.startsWith("data:")) {
                        val fileName = "markaz_export_${System.currentTimeMillis()}"
                        evaluateJavascript(
                            "if(window.AndroidBridge){window.AndroidBridge.saveAndShareBase64('$url','$fileName','$mimeType',false);}",
                            null
                        )
                    } else {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        } catch (_: Exception) {}
                    }
                })

                val sp = context.getSharedPreferences("markaz_alkitab_prefs", android.content.Context.MODE_PRIVATE)
                if (sp.getInt("last_web_ver", 0) != BuildConfig.VERSION_CODE) {
                    clearCache(true)
                    sp.edit().putInt("last_web_ver", BuildConfig.VERSION_CODE).apply()
                }
                loadUrl("https://appassets.androidplatform.net/assets/web/index.html")
                onWebViewCreated(this)
            }
        },
        update = { webView ->
            val dir = if (language.isRtl) "rtl" else "ltr"
            val lang = language.code
            val themeScript = when (themeMode) {
                ThemeMode.DARK -> "document.documentElement.classList.add('dark');"
                ThemeMode.LIGHT -> "document.documentElement.classList.remove('dark');"
                ThemeMode.SYSTEM -> ""
            }
            webView.evaluateJavascript(
                "document.documentElement.setAttribute('dir','$dir');document.documentElement.setAttribute('lang','$lang');$themeScript",
                null
            )
        }
    )
}
