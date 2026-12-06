package com.markazalkitab.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.markazalkitab.app.data.AppLanguage
import com.markazalkitab.app.data.AppPreferences
import com.markazalkitab.app.data.ThemeMode
import com.markazalkitab.app.notifications.NotificationSyncWorker
import com.markazalkitab.app.ui.onboarding.OnboardingScreen
import com.markazalkitab.app.ui.settings.SettingsSheet
import com.markazalkitab.app.ui.theme.MarkazAlKitabTheme
import com.markazalkitab.app.ui.webview.MarkazWebView
import com.markazalkitab.app.utils.PermissionHelper

class MainActivity : AppCompatActivity() {

    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private var pendingWebPermissionRequest: PermissionRequest? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val prefs = AppPreferences(this)
        applyLocale(prefs.language)

        setContent {
            var showOnboarding by remember { mutableStateOf(!prefs.onboardingCompleted) }
            var language by remember { mutableStateOf(prefs.language) }
            var themeMode by remember { mutableStateOf(prefs.themeMode) }
            var notificationsEnabled by remember { mutableStateOf(prefs.notificationsEnabled) }
            var showSettings by remember { mutableStateOf(false) }
            var webViewRef by remember { mutableStateOf<WebView?>(null) }
            var lastBackPressMs by remember { mutableLongStateOf(0L) }

            val runtimePermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { _ ->
                // Permissions handled gracefully whether granted or denied
            }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { _ -> }

            val webMediaPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { results ->
                val req = pendingWebPermissionRequest
                pendingWebPermissionRequest = null
                if (req != null) {
                    val granted = results.values.any { it }
                    if (granted) req.grant(req.resources) else req.deny()
                }
            }

            val fileChooserLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                val callback = fileChooserCallback
                fileChooserCallback = null
                if (callback == null) return@rememberLauncherForActivityResult

                val uris = WebChromeClient.FileChooserParams.parseResult(
                    result.resultCode,
                    result.data
                ) ?: run {
                    val clipData = result.data?.clipData
                    if (result.resultCode == Activity.RESULT_OK && clipData != null) {
                        Array(clipData.itemCount) { i -> clipData.getItemAt(i).uri }
                    } else null
                }
                callback.onReceiveValue(uris)
            }

            val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                MarkazAlKitabTheme(themeMode = themeMode) {
                    if (showOnboarding) {
                        OnboardingScreen(
                            isArabic = language == AppLanguage.ARABIC,
                            onFinish = {
                                prefs.onboardingCompleted = true
                                showOnboarding = false
                                runtimePermissionLauncher.launch(
                                    PermissionHelper.requiredRuntimePermissions()
                                )
                            }
                        )
                    } else {
                        BackHandler {
                            val wv = webViewRef
                            if (wv != null && wv.canGoBack()) {
                                wv.goBack()
                            } else {
                                val now = System.currentTimeMillis()
                                if (now - lastBackPressMs < 2000L) {
                                    finish()
                                } else {
                                    lastBackPressMs = now
                                    Toast.makeText(
                                        this@MainActivity,
                                        getString(R.string.press_back_again),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                        ) {
                            MarkazWebView(
                                modifier = Modifier.fillMaxSize(),
                                prefs = prefs,
                                language = language,
                                themeMode = themeMode,
                                onWebViewCreated = { webViewRef = it },
                                onOpenFileChooser = { callback, params ->
                                    fileChooserCallback?.onReceiveValue(null)
                                    fileChooserCallback = callback
                                    val intent = try {
                                        params.createIntent().apply {
                                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                                        }
                                    } catch (_: Exception) {
                                        Intent(Intent.ACTION_GET_CONTENT).apply {
                                            addCategory(Intent.CATEGORY_OPENABLE)
                                            type = "*/*"
                                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                                        }
                                    }
                                    fileChooserLauncher.launch(intent)
                                    true
                                },
                                onRequestMediaPermissions = { request ->
                                    val needed = mutableListOf<String>()
                                    if (request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE) &&
                                        !PermissionHelper.hasPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO)
                                    ) {
                                        needed.add(Manifest.permission.RECORD_AUDIO)
                                    }
                                    if (request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE) &&
                                        !PermissionHelper.hasPermission(this@MainActivity, Manifest.permission.CAMERA)
                                    ) {
                                        needed.add(Manifest.permission.CAMERA)
                                    }
                                    if (needed.isEmpty()) {
                                        request.grant(request.resources)
                                    } else {
                                        pendingWebPermissionRequest = request
                                        webMediaPermissionLauncher.launch(needed.toTypedArray())
                                    }
                                },
                                onRequestNotificationPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }
                            )

                            // Subtle settings button for native RTL/LTR, Theme & Notification controls
                            SmallFloatingActionButton(
                                onClick = { showSettings = true },
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 12.dp, bottom = 76.dp),
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = getString(R.string.settings_title)
                                )
                            }
                        }

                        if (showSettings) {
                            SettingsSheet(
                                language = language,
                                themeMode = themeMode,
                                notificationsEnabled = notificationsEnabled,
                                onLanguageChange = { newLang ->
                                    prefs.language = newLang
                                    language = newLang
                                    applyLocale(newLang)
                                },
                                onThemeChange = { newTheme ->
                                    prefs.themeMode = newTheme
                                    themeMode = newTheme
                                },
                                onNotificationsToggle = { enabled ->
                                    prefs.notificationsEnabled = enabled
                                    notificationsEnabled = enabled
                                    if (enabled) {
                                        NotificationSyncWorker.schedule(this@MainActivity)
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            !PermissionHelper.hasNotificationPermission(this@MainActivity)
                                        ) {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    } else {
                                        NotificationSyncWorker.cancel(this@MainActivity)
                                    }
                                },
                                onReloadWebView = { webViewRef?.reload() },
                                onDismiss = { showSettings = false }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun applyLocale(language: AppLanguage) {
        AppCompatDelegate.setApplicationLocales(
            LocaleListCompat.forLanguageTags(language.code)
        )
    }
}
