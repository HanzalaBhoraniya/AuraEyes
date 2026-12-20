# AuraEyes ProGuard / R8 Rules
-keep class com.auraeyes.model.** { *; }
-keep class com.auraeyes.vision.VisionDiagnostics { *; }

# MediaPipe Tasks Vision JNI & reflective builders
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**

# CameraX optional hints
-dontwarn androidx.camera.**
