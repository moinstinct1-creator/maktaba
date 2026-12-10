# Room generates implementations reflectively referenced by name.
-keep class app.maktaba.reader.data.** { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase { <init>(); }
-dontwarn androidx.room.paging.**
# The reader bridge is called from JavaScript by name.
-keepclassmembers class app.maktaba.reader.reader.ReaderBridge {
    public *;
}
-keepattributes JavascriptInterface
-keepattributes *Annotation*
