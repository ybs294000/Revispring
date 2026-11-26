# Kotlinx Serialization supplies consumer rules for generated serializers.

# JNI resolves stream fields (srcPos/dstPos) and classes by their original names.
# Keep the Java/native boundary intact in minified Anki import/export builds.
-keep class com.github.luben.zstd.** { *; }
