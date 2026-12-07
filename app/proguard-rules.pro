# release 开启 R8（isMinifyEnabled / isShrinkResources 在 app/build.gradle.kts 的 release 块里）。
# 没开 minify 时这个文件不起作用；开了之后这就是"哪些东西不许裁"的清单。
#
# 说明：
# - AGP 默认的 proguard-android-optimize.txt 已保留 InnerClasses、Signature、EnclosingMethod、
#   RuntimeVisibleAnnotations 等属性；
# - kotlinx-serialization-core-jvm AAR/JAR 自带 consumer rules（精确按注解保留实际用到的 $$serializer）；
# - wechat-sdk-android AAR 自带 proguard.txt 保留 com.tencent.mm.opensdk.** / com.tencent.wxop.**；
# 因此这里不再重复宽泛的手写 -keep 规则，避免阻碍 R8 裁剪未使用的序列化器与属性。
-dontnote kotlinx.serialization.**
-dontwarn com.tencent.mm.opensdk.**

# ⚠️ 上游这里还有两条针对 androidx.security:security-crypto / Tink 的 keep 规则。
# 当前凭据/会话使用自有 Keystore + AtomicFile 格式，不依赖 Tink；该依赖已从构建脚本移除，
# 留着只会让 R8 去保留一个根本不存在的包。