# 学习测试版，暂无特殊规则
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
# JNA's optional desktop window helpers are unused on Android.
-dontwarn java.awt.Component
-dontwarn java.awt.GraphicsEnvironment
-dontwarn java.awt.HeadlessException
-dontwarn java.awt.Window
