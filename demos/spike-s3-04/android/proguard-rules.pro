# R8 rules for the demo's release build (F3-022; Ember2D F-010 and spike S-04).
# Component keep rules are generated into build/generated/ember-keep-rules.pro (task emberKeepRules).

# libGDX (adapted from the gdx-liftoff template): the Android backend and classes reached by reflection.
-dontwarn android.support.**
-dontwarn com.badlogic.gdx.backends.android.AndroidFragmentApplication
-keep public class com.badlogic.gdx.scenes.scene2d.** { *; }
-keep public class com.badlogic.gdx.graphics.g2d.BitmapFont { *; }
-keep public class com.badlogic.gdx.graphics.Color { *; }

# Readable stack traces.
-keepattributes LineNumberTable,SourceFile
-renamesourcefileattribute SourceFile

# recast4j (spike S3-04): no reflection is used; keep nothing extra.
-dontwarn net.jpountz.lz4.**   # the tile cache's LZ4 compressor, unused: it runs with FastLZ (C compatibility)
