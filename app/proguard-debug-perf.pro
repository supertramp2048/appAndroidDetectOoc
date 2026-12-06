# Keep symbols readable for Layout Inspector 3D, Profiler, and Logcat
# while retaining R8 code shrinking, inlining, optimization, and DEX compaction.
-dontobfuscate

# Keep OkHttp intact so Android Studio App Inspection (Network Inspector) can instrument HTTP calls.
-keep class okhttp3.** { *; }
-dontwarn okhttp3.**
