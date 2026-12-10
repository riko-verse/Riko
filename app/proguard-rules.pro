# Room
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keep,includedescriptorclasses class com.rikodev.business.book.android.**$$serializer { *; }
-keepclassmembers class com.rikodev.business.book.android.** {
    *** Companion;
}
-keepclasseswithmembers class com.rikodev.business.book.android.** {
    kotlinx.serialization.KSerializer serializer(...);
}
