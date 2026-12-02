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

## antispoof.tflite (opcional)

- Clasificador de rostro real contra foto/pantalla con salida softmax.
- La app lee el tamaño de entrada del propio modelo y toma la clase `AntiSpoof.indiceReal` (1 por omisión)
  como "real". Ajusta ese índice al modelo que uses.
- Sin este archivo, las checadas no pasan por esa revisión (la foto de evidencia se sigue guardando).
