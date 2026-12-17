# Keep our entry points safe if the user enables minification later.
-keep class com.khusus.deviceidreset.** { *; }
-dontwarn android.os.SystemProperties
