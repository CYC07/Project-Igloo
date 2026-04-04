# app/proguard-rules.pro
# Add project specific ProGuard rules here.

# Keep model classes used with SharedPreferences JSON serialization
-keepclassmembers class com.igloo.focusapp.data.** { *; }

# Keep Accessibility Service
-keep class com.igloo.focusapp.service.AppBlockerService { *; }

# Keep Timer Service
-keep class com.igloo.focusapp.service.TimerService { *; }
