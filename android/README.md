# AuraEyes — Native Android Phase 1

Single-activity, single-module **Kotlin + Jetpack Compose + Material 3** virtual pet companion with zero external image or audio assets.

## Open & Run in Android Studio
1. Open the `android/` directory in Android Studio (Ladybug / 2024.2+ recommended).
2. Let Gradle sync (dependencies are strictly AndroidX, Compose BOM, Material 3, and Kotlin Coroutines).
3. Run on an Android device or emulator (`minSdk = 26`, `targetSdk = 35`).

## Phase 2 & 3 Integration Point
Implement `com.auraeyes.model.VisionSensorProvider` using CameraX (`ImageAnalysis` luminance + lens cover) and MediaPipe (face & hand tracking), then pass it directly to:

```kotlin
PetScreen(sensorProvider = myCameraMediaPipeProvider)
```
