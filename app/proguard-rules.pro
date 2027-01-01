# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Keep line numbers so that scripts/retrace.sh can restore release stack traces. Do not add
# -renamesourcefileattribute: it would replace R8's own `r8-map-id-<id>`, which is what ties a trace
# to its mapping (docs/debugging.md).
-keepattributes SourceFile,LineNumberTable

# WorkManager: keep InputMerger subclasses and their no-arg constructors
# R8 strips constructors used only via reflection; this prevents that
-keep class * extends androidx.work.InputMerger { *; }
-keepclassmembers class * extends androidx.work.InputMerger {
    <init>();
}

# Glance AppWidget: keep ActionCallback subclasses used for widget buttons.
# Glance instantiates these reflectively (Class.getDeclaredConstructor), so the no-arg
# constructor has to be kept as well: keeping only the class name lets R8 strip it, and
# every transport then dies at tap time with
#   NoSuchMethodException: ...SkipNextCallback.<init> []
# while the widget still renders and updates normally, so nothing looks wrong until you
# press a button on a MINIFIED build. Debug is unaffected, which is how this shipped in
# v1.1.0-1. Same shape as the InputMerger rule above.
-keep class * extends androidx.glance.appwidget.action.ActionCallback {
    <init>();
}

# gRPC OkHttp transport references OkHttp 2.x classes that aren't on the classpath;
# these are optional and not needed at runtime
-dontwarn com.squareup.okhttp.**

# Credential Manager: keep Play Services provider and Google ID library used via reflection
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Firebase Firestore: keep model classes and gRPC internals used via reflection
-keep class com.google.firebase.firestore.** { *; }
-keep class com.google.firestore.** { *; }
-keep class io.grpc.** { *; }
-keepattributes Signature
-keepattributes *Annotation*

# Google Sign-In / Credential Manager: keep classes loaded via reflection
-keep class com.google.android.gms.auth.** { *; }
-keep class com.google.android.gms.common.api.** { *; }

# Firebase Auth: keep GoogleAuthProvider and credential classes
-keep class com.google.firebase.auth.** { *; }
-keep class com.google.android.libraries.identity.googleid.GoogleIdTokenCredential { *; }
-keepclassmembers class com.google.android.libraries.identity.googleid.GoogleIdTokenCredential {
    public static ** createFrom(android.os.Bundle);
}

# The app's own Firestore documents are bound by reflection on field names, so R8 must not
# rename them or strip the synthesised no-arg constructor. See #127.
-keep class com.jpishimwe.syncplayer.data.sync.Firestore** { *; }
-keepclassmembers class com.jpishimwe.syncplayer.data.sync.Firestore** {
    <init>();
}