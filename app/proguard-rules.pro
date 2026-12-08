# SafeCircle release rules.
#
# Minification is intentionally disabled in release builds so that anyone can inspect
# the shipped APK's bytecode and verify the privacy claims without reverse engineering
# obfuscated code. If a fork enables R8, keep these rules for the privacy-critical paths.

# Never strip security / privacy classes.
-keep class com.safecircle.security.** { *; }
-keep class com.safecircle.data.** { *; }
-keep class com.safecircle.circle.** { *; }

# ZXing
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**
