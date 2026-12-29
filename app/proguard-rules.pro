# TDLib обращается к этим классам из нативного кода по именам
-keep class org.drinkless.tdlib.** { *; }
-dontwarn org.drinkless.tdlib.**
-keepattributes SourceFile,LineNumberTable

# Плагины перехватывают функции и обращаются к классам по именам. Поэтому имена не прячутся нигде,
# а собственный код приложения R8 ещё и не встраивает и не выбрасывает: иначе перехватывать было бы нечего
-dontobfuscate
-keep class icu.xperia.music.** { *; }
