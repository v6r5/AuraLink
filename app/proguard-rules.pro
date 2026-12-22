# v0.11 起 release 开启 R8（isMinifyEnabled = true / isShrinkResources = true）。
#
# 本项目目前没有反射、动态类名或 JNI，主要依赖只有 Compose / coroutines / OkHttp，
# 因此不需要 -keep dev.auralink.** （那会让混淆形同虚设）。
# 下面只补 OkHttp 在无 Conscrypt / BouncyCastle / OpenJSSE 时的可选平台告警。

-keepattributes Signature,*Annotation*,EnclosingMethod,InnerClasses

-dontwarn okhttp3.internal.platform.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# 枚举在少数路径上会被反射式取用（valueOf/values 由 R8 保留语义），显式兜底。
-keepclassmembers enum dev.auralink.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
