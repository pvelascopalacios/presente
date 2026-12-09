# Reglas para R8 (el optimizador que reduce el tamaño de la app en release).

# TensorFlow Lite (tflite_flutter): el delegado de GPU es opcional y no viene incluido.
# Sin esta línea, R8 detiene la compilación con "Missing class ...GpuDelegateFactory$Options".
-dontwarn org.tensorflow.lite.gpu.**
# Se conservan las clases de TensorFlow Lite: se llaman desde código nativo.
-keep class org.tensorflow.lite.** { *; }

# ML Kit (rostro y QR): se conservan por la misma razón.
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
