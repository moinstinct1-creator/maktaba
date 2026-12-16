# Room generates implementations reflectively referenced by name.
-keep class app.maktaba.reader.data.** { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase { <init>(); }
-dontwarn androidx.room.paging.**
# ONNX Runtime is reached from Kotlin by name and carries its own JNI.
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**
# The reader bridge is called from JavaScript by name.
-keepclassmembers class app.maktaba.reader.reader.ReaderBridge {
    public *;
}
-keepattributes JavascriptInterface
-keepattributes *Annotation*
