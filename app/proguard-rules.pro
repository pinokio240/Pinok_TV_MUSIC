# Правила ProGuard для Pinok_TV_MUSIC (release-сборка без minify).
-keep class com.pinok.tvmusic.data.model.** { *; }
-keep class com.google.gson.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
