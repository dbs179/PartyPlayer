# Spotify App Remote
-keep class com.spotify.** { *; }
-dontwarn com.spotify.**

# Gson (used by App Remote)
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.google.gson.** { *; }

# kotlinx.serialization
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keep,includedescriptorclasses class com.swinefeld.partyplayer.**$$serializer { *; }
-keepclassmembers class com.swinefeld.partyplayer.** {
    *** Companion;
}
-keepclasseswithmembers class com.swinefeld.partyplayer.** {
    kotlinx.serialization.KSerializer serializer(...);
}
