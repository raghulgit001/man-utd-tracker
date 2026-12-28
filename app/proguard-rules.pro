# Keep data models and widget providers safe if minifyEnabled is turned on later
-keep class com.manutd.tracker.data.** { *; }
-keep class com.manutd.tracker.widget.** { *; }
-keepattributes *Annotation*
