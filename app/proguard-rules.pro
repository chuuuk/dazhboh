# ==============================================================================
# Dazhboh (Дажбог) Release ProGuard / R8 Rules
# ==============================================================================

# Keep Kotlin metadata and coroutines
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class kotlin.Metadata { *; }

# Kotlinx Serialization
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class ua.dazhboh.widget.data.**$$serializer { *; }
-keepclassmembers class ua.dazhboh.widget.data.** {
    *** Companion;
}
-keepclasseswithmembers class ua.dazhboh.widget.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class ua.dazhboh.widget.data.model.** { *; }
-keep class ua.dazhboh.widget.data.prefs.** { *; }

# Jetpack Glance AppWidgets, Receivers & ActionCallbacks
-keep class * extends androidx.glance.appwidget.GlanceAppWidget { *; }
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver { *; }
-keep class * implements androidx.glance.appwidget.action.ActionCallback { *; }
-keep class ua.dazhboh.widget.widget.** { *; }

# WorkManager Workers & BroadcastReceivers
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends android.content.BroadcastReceiver { *; }
-keep class ua.dazhboh.widget.work.** { *; }
-keep class ua.dazhboh.widget.receivers.** { *; }

# Coil & GIF Decoders (ImageDecoderDecoder / GifDecoder)
-keep class coil.** { *; }
-keep class * implements coil.decode.Decoder { *; }
-keep class * implements coil.decode.Decoder$Factory { *; }

# OkHttp / Okio optional runtime platforms
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn kotlin.reflect.**
