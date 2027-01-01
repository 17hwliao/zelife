# Keep broadcast receivers & models
-keep class com.zelife.android.reminder.** { *; }
-keep class com.zelife.android.data.model.** { *; }
-keep class com.zelife.android.voice.** { *; }
-keep class com.zelife.android.finance.** { *; }
-keep class com.zelife.android.analytics.** { *; }
# Keep Sherpa-ONNX JNI classes & native method signatures
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn com.k2fsa.sherpa.onnx.**
-dontwarn org.json.**
