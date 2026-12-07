# Shizuku: newProcess is invoked through reflection
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.server.** { *; }
-keepclassmembers class rikka.shizuku.Shizuku { *** newProcess(...); }
-dontwarn rikka.**
-dontwarn moe.shizuku.**

# Keep line numbers for crash reports, hide file names
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
