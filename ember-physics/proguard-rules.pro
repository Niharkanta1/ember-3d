# R8 rules for games that use ember-physics; gradle/ember-android-app.gradle adds them (F3-060).
# xJolt's natives call Java by name (listeners, filters) and find classes by name (spike S3-02).
-keep class jolt.** { *; }
-keep class com.github.xpenatan.** { *; }
