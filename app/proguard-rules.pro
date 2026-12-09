# Saved drills, settings and y1_presets.json are read by class and enum names, so the app's own code stays as written.
# R8 still shrinks and optimises the libraries, which is where Compose gains most.
-keep class y1.advanced.app.** { *; }

# Readable stack traces in logcat.
-dontobfuscate
