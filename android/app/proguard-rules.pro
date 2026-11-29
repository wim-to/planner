# API responses are read as kotlinx.serialization JsonElements and mapped by hand, and the stored
# settings and sync payload use @Serializable classes whose generated serializers ship their own
# keep rules. Library consumer rules (AndroidX, Compose, OkHttp, kotlinx.serialization, Firebase
# Cloud Messaging with its component registrars) apply automatically; the release build was checked
# with Firebase added (docs/decisions.md, 2026-11-29).

# Tink (used by security-crypto) refers to Error Prone's compile-time annotations, which are not
# on the runtime classpath now that nothing else brings them in.
-dontwarn com.google.errorprone.annotations.**

# Glance brings WorkManager 2.7 with Room 2.2, which creates its database class (WorkDatabase_Impl)
# by name. R8 full mode removed that constructor, so the release build crashed at start-up.
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# WorkManager 2.7 (also from Glance) creates its input mergers by name with a no-argument
# constructor. R8 full mode removed it, so the widgets' update job never ran and every widget
# stayed on its loading spinner.
-keep class * extends androidx.work.InputMerger { <init>(); }
