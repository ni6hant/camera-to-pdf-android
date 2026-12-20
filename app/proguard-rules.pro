# Keep ML Kit text recognition classes and their bundled model.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_text** { *; }

# Room generated implementations are referenced statically, but keep entities
# safe from reflective instantiation issues during optimized builds.
-keep class com.ni6hant.camera_to_pdf.data.db.** { *; }
