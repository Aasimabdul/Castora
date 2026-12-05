# Keep Google Cast discovery/session callbacks that are referenced reflectively.
-keep class com.google.android.gms.cast.framework.** { *; }
-keep class com.google.android.gms.cast.** { *; }
-keepattributes *Annotation*
