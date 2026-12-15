extension {
    name = "extensions/extension.mpe"
}

android {
    namespace = "app.zenith.glass.enhancer.extension"
}

dependencies {
    // Native Android inference runtime for the on-device HT-Demucs vocal separator.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
}
