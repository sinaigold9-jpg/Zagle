-keep class com.zajel.app.** { *; }

# WebRTC يستخدم JNI وأسماء الأصناف مهمة في الإصدار النهائي.
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**
