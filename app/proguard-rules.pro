# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# ──────────────────────────────────────────────────────────────────────────────
# Stack-trace readability (keep line numbers; rename source attribute to prevent
# reverse-engineering of original file names in production crash reports).
# ──────────────────────────────────────────────────────────────────────────────
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ──────────────────────────────────────────────────────────────────────────────
# Google Play Services — Location (FusedLocationProviderClient, etc.)
# Required because GMS classes are accessed via reflection at runtime.
# ──────────────────────────────────────────────────────────────────────────────
-keep class com.google.android.gms.location.** { *; }
-keep class com.google.android.gms.common.** { *; }
-dontwarn com.google.android.gms.**

# ──────────────────────────────────────────────────────────────────────────────
# Kotlin coroutines — keep coroutine metadata so that stack traces remain
# readable and coroutine-internal reflection works correctly.
# ──────────────────────────────────────────────────────────────────────────────
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembernames class kotlinx.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.**

# ──────────────────────────────────────────────────────────────────────────────
# AndroidX ViewModel / Lifecycle
# ──────────────────────────────────────────────────────────────────────────────
-keep class androidx.lifecycle.ViewModel { *; }
-keep class * extends androidx.lifecycle.ViewModel { <init>(...); }
-keep class androidx.lifecycle.ViewModelProvider$Factory { *; }
-keep class * implements androidx.lifecycle.ViewModelProvider$Factory { *; }

# ──────────────────────────────────────────────────────────────────────────────
# Application model classes — prevent obfuscation of data classes used in
# StateFlow so field names remain stable in tests and debugging.
# ──────────────────────────────────────────────────────────────────────────────
-keep class com.dursunkatar.kibleyon.model.** { *; }