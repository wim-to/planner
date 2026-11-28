# API responses are read as kotlinx.serialization JsonElements and mapped by hand, and the stored
# settings and sync payload use @Serializable classes whose generated serializers ship their own
# keep rules. Library consumer rules (AndroidX, Compose, OkHttp, kotlinx.serialization) apply
# automatically.

# Tink (used by security-crypto) refers to Error Prone's compile-time annotations, which are not
# on the runtime classpath now that nothing else brings them in.
-dontwarn com.google.errorprone.annotations.**

# Glance brings WorkManager 2.7 with Room 2.2, which creates its database class (WorkDatabase_Impl)
# by name. R8 full mode removed that constructor, so the release build crashed at start-up.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
