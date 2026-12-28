# libmpv calls back into MPVLib from native code; NanoHTTPD and media3's FFmpeg
# decoder are reached through JNI/reflection.
-keep class dev.jdtech.mpv.** { *; }
-keep class fi.iki.elonen.** { *; }
-keep class androidx.media3.decoder.av1.** { *; }
# libgav1JNI resolves fields and methods on this shared Media3 class by name.
-keep class androidx.media3.decoder.VideoDecoderOutputBuffer { *; }
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-dontwarn fi.iki.elonen.**
