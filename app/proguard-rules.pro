# SMBJ / BouncyCastle / mbassador 存在反射与 ServiceLoader 使用，Release 下保守保留
-keep class com.hierynomus.** { *; }
-keep class net.engio.mbassy.** { *; }
-keep class org.bouncycastle.** { *; }
-keep class org.slf4j.** { *; }

-dontwarn org.slf4j.**
-dontwarn org.bouncycastle.**
-dontwarn com.hierynomus.**
-dontwarn javax.el.**
