# Aturan tambahan R8 (isMinifyEnabled = true). Pustaka (Compose, Media3, Coil, ML Kit, Credentials)
# membawa aturan consumer sendiri; di sini hanya peredam peringatan untuk kelas opsional.
-dontwarn javax.annotation.**
-dontwarn org.checkerframework.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn kotlin.Unit
# jejak berkas/baris untuk laporan crash yang bisa dibaca
-keepattributes SourceFile,LineNumberTable

# ONNX Runtime memakai JNI yang mencari kelas/metode lewat nama
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**
