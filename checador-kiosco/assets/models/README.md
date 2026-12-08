# Modelos de rostro

## sface.tflite (obligatorio para reconocimiento facial)

SFace de OpenCV Zoo (`face_recognition_sface_2021dec.onnx`, licencia **Apache-2.0**, uso comercial
permitido), convertido a TFLite con `onnx2tf` y verificado contra OpenCV: el vector sale idéntico
(similitud 1.00000 con el original en todas las fotos de prueba).

- Entrada: `[1, 112, 112, 3]` float32, **RGB de 0 a 255 sin normalizar**, rostro alineado con 5 puntos
  (ojos, nariz, comisuras) a la posición estándar de 112x112.
- Salida: `[1, 128]` float32 (la app la normaliza a norma 1).
- El backend espera el modelo `sface-128` y dimensión 128 (`checador.biometria.*`).
- Incluye el aviso de licencia Apache-2.0 de OpenCV Zoo en la pantalla "Acerca de" o en la documentación
  que entregues al cliente.

Si cambias de modelo, cambia también `Config.modelo` y `checador.biometria.*`, y todos los empleados deben
volver a registrar su rostro: las plantillas de un modelo no sirven con otro.

## antispoof_v2.tflite y antispoof_v1se.tflite (anti-foto)

MiniFASNetV2 y MiniFASNetV1SE del proyecto Silent-Face-Anti-Spoofing de Minivision (licencia **Apache-2.0**,
uso comercial permitido; aviso en `LICENSE-MiniFASNet.txt`). Convertidos de PyTorch a TFLite (float32) con
`onnx2tf` y verificados contra el original: misma probabilidad con 4 decimales en las fotos de ejemplo
(dos fotos falsas: 0.07 y 0.18 de "real"; una real: 0.99).

- Entrada: `[1, 80, 80, 3]` float32, **BGR de 0 a 255 sin normalizar**. Con RGB las fotos salen como reales.
- Recorte: un cuadro de 2.7 (V2) y 4.0 (V1SE) veces el recuadro de la cara, centrado y recorrido para no salirse
  de la imagen (`AntiSpoof._recorte`, igual al `CropImage` original). El tamaño del recuadro tolera ±20 %.
- Salida: `[1, 3]` logits; softmax y la clase 1 es "real". Se promedian los dos modelos.
- Sin estos archivos la app sigue funcionando: en modo "Solo si algo se ve raro" pide el gesto siempre.

La versión float16 que genera onnx2tf no corre en el intérprete estándar: usa la float32.
