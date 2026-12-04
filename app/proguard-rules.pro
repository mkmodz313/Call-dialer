# Safety rules so R8 never fails the build on optional classes.
-ignorewarnings
-dontwarn org.checkerframework.**
-dontwarn javax.annotation.**
-dontwarn org.jspecify.**
-keep class com.mkmodz.ultradialer.call.** { *; }
