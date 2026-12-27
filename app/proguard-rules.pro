# TDLib обращается к этим классам из нативного кода по именам
-keep class org.drinkless.tdlib.** { *; }
-dontwarn org.drinkless.tdlib.**
-keepattributes SourceFile,LineNumberTable

# Плагины на Python обращаются сюда по именам
-keep class icu.xperia.music.plugins.PluginBridge { *; }
