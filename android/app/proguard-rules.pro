-keepclassmembers class com.markazalkitab.app.ui.webview.AndroidBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.markazalkitab.app.notifications.NotificationSyncWorker { *; }
-keep class com.markazalkitab.app.MarkazApp { *; }
-dontwarn org.bouncycastle.**
-dontwarn javax.annotation.**
