# Release shrinking rules.
# Socket.IO and engine.io use reflection-free APIs; keep their public classes to be safe.
-keep class io.socket.** { *; }
-dontwarn io.socket.**
-dontwarn okhttp3.**
-dontwarn okio.**
