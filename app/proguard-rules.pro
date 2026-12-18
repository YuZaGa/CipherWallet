# SQLCipher exposes classes to its native layer; keep the library intact.
-keep class net.zetetic.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
-dontwarn net.zetetic.**
