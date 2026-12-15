# Readium uses reflection for its JS bridge and serialisation.
-keep class org.readium.** { *; }
-dontwarn org.readium.**
# kotlinx.serialization
-keepclassmembers class **$$serializer { *; }
-keepclasseswithmembers class * { kotlinx.serialization.KSerializer serializer(...); }
# Codex model classes are serialised.
-keep class io.github.nitesh000.codex.model.** { *; }
-dontwarn org.jsoup.**
-dontwarn com.google.re2j.**
