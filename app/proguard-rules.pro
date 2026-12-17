# Keep serialized data, enum names, and Bundle-saved session state intact.
-keep @kotlinx.serialization.Serializable class y1.advanced.app.** { *; }
-keep enum y1.advanced.app.** { *; }
-keep class y1.advanced.app.** implements java.io.Serializable { *; }

-dontobfuscate
