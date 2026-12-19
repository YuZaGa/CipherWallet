# SQLCipher exposes classes to its native layer; keep the library intact.
-keep class net.zetetic.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
-dontwarn net.zetetic.**
# Argon2id comes from BouncyCastle; unused provider classes reference optional JDK APIs.
-dontwarn org.bouncycastle.**
