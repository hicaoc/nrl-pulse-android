-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keep class com.nrlptt.pttapp.codec.** { *; }
-keep class org.osmdroid.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn android.dsp.proxy.**
-keep class com.nrlptt.pttapp.platform.push.HyteraDspKeyBridge { *; }
-keep class com.nrlptt.pttapp.platform.push.HyteraDspCommonKeyListener { *; }
