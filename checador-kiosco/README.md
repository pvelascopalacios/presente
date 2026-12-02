# checador-kiosco · app **Presente**

App Presente, el checador de asistencia (Flutter, Android 8.0+ / API 26). Una sola app con tres modos; el modo lo decide el
código con que se vincula el equipo:

- **Tablet** (código de *Tablets* en el panel): queda en una sucursal, reconoce a cualquier empleado,
  cae a PIN con foto, guarda las checadas sin conexión y se mantiene fija en pantalla.
- **Cuadrilla** (código de *Tablets* registrado como "Celular de cuadrilla"): un celular que va con un
  equipo de trabajo. Checan todos los de su sucursal (rostro o PIN, uno tras otro) y cada checada lleva
  la ubicación del momento. No se fija en pantalla ni arranca sola.
- **Personal** (código de la ficha del empleado → *Checada móvil*): el celular queda a nombre de una
  persona. Solo ella checa ahí (su rostro se compara 1 a 1 con el suyo, o PIN), y cada checada lleva la
  ubicación del momento. No se fija en pantalla, no arranca sola y no rastrea en segundo plano.

## 1. Crear el proyecto (una sola vez)

Este repositorio trae `lib/`, `assets/`, `pubspec.yaml` y los archivos de Android que cambian. La carpeta
`android/` completa la genera Flutter:

```powershell
flutter create --org mx.com.checador --project-name checador_kiosco --platforms android .
```

Después copia encima lo de `android-overrides/`:

```powershell
Copy-Item -Recurse -Force android-overrides\app\* android\app\
```

Eso también pone el nombre **Presente** y su ícono (`res/mipmap-*`, ícono adaptativo en
`mipmap-anydpi-v26` y su glifo en `drawable/ic_launcher_foreground.xml`), encima de los de Flutter.
El paquete interno sigue siendo `mx.com.checador.kiosco`: no lo cambies, o las tablets ya instaladas
dejarían de actualizarse y habría que volver a hacerlas dueñas del dispositivo.

En `android/app/build.gradle.kts` (o `build.gradle`) sube la versión mínima:

```kotlin
defaultConfig {
    minSdk = 26
}
```

Borra el `MainActivity.kt` que generó Flutter si quedó en otra carpeta distinta a
`android/app/src/main/kotlin/mx/com/checador/kiosco/`.

## 2. Modelos de rostro

Coloca `assets/models/mobilefacenet.tflite` (y opcionalmente `antispoof.tflite`). Detalles en
`assets/models/README.md`. Sin el modelo la app funciona solo con PIN.

## 3. Correr contra tu backend

La tablet y tu PC deben estar en la misma red. Usa la IP de tu PC (no `localhost`):

```powershell
flutter pub get
flutter run --dart-define=API_URL=http://192.168.1.50:8082
```

En el emulador de Android la PC es `10.0.2.2` (valor por omisión).

Primer arranque: en Postman corre **6. Registrar tablet**, toma el `codigoVinculacion` y tecléalo en la tablet.

## 4. Modo kiosco

- **Sin configuración extra:** la app fija la pantalla (Android pide confirmarlo una vez). Un usuario
  que sepa la combinación de botones podría salir.
- **Bloqueo total (recomendado para el cliente):** con la tablet recién restablecida de fábrica, sin
  cuentas de Google, y la depuración USB activada:

  ```powershell
  adb shell dpm set-device-owner mx.com.checador.kiosco/.AdminReceiver
  ```

  Desde ese momento la app arranca sola al encender y no se puede salir de ella. Para quitarlo hay
  que restablecer de fábrica.

## 5. Generar e instalar versiones nuevas

```powershell
flutter build apk --release --dart-define=API_URL=https://api.tu-dominio.mx
```

Sube el APK a un lugar accesible por HTTPS y configura en el backend:

```
KIOSCO_VERSION_CODE=2          # el número después del + en pubspec.yaml (version: 1.0.1+2)
KIOSCO_VERSION_NAME=1.0.1
KIOSCO_APK_URL=https://.../checador-kiosco-2.apk
KIOSCO_APK_SHA256=<sha256 del apk>
```

La tablet revisa cada 6 horas (y al arrancar), descarga y pide instalar.

Antes de entregar al cliente quita `android:usesCleartextTraffic="true"` del `AndroidManifest.xml`.

## Cómo funciona

| Pieza | Archivo |
| --- | --- |
| Arranque, vinculación o cámara | `lib/app.dart`, `lib/ui/vincular_screen.dart` |
| Reconocimiento: detección rápida en el stream, foto, recorte, vector y comparación | `lib/ui/home_screen.dart`, `lib/face/*` |
| PIN con foto | `lib/ui/pin_screen.dart` |
| Firma del acuerdo | `lib/ui/acuerdo_screen.dart` |
| Alta de rostro con código de RH y 5 ángulos | `lib/ui/enrolamiento_screen.dart` |
| Cola sin conexión (SQLite) y plantillas cifradas en disco (AES-GCM, llave en Keystore) | `lib/data/*` |
| Reporte de estado, plantillas cada 5 min, envío de la cola, actualizaciones | `lib/services/sync_service.dart`, `lib/services/updater.dart` |
| Fijación de pantalla y arranque al encender (solo tablet) | `android-overrides/.../MainActivity.kt`, `BootReceiver.kt` |
| Modo personal: pantalla principal, captura 1 a 1 | `lib/ui/personal/*` |
| Ubicación solo al checar (y dirección con el geocodificador del propio celular) | `lib/services/ubicacion_service.dart` |

Umbrales (similitud y suplantación) los manda el servidor en `GET /api/kiosco/configuracion`: se ajustan
en el `application.yml` del backend sin recompilar la app.


## 6. Publicar en Google Play (celulares de los empleados)

Las tablets pueden seguir con el APK y la autoactualización. Para la tienda:

1. Antes de compilar, copia también el manifiesto de tienda (quita la autoactualización, la categoría
   HOME y el bloqueo total, que Play no permite o que estorban en un celular personal):

   ```powershell
   Copy-Item -Force android-overrides-tienda\app\src\main\AndroidManifest.xml android\app\src\main\
   ```

2. Compila el paquete para Play:

   ```powershell
   flutter build appbundle --release --dart-define=API_URL=https://api.tu-dominio.mx --dart-define=TIENDA=true
   ```

3. Para volver a generar el APK de tablets, copia de nuevo el manifiesto de `android-overrides`.

En la ficha de Play declara que la app usa **cámara** (foto y rostro al checar) y **ubicación en primer
plano** (solo al checar, para la checada móvil). La política de privacidad puede ser la del aviso de
cada empresa (`/aviso` en el panel) más una general del Checador.

## 7. iPhone (pendiente)

El código del modo personal ya es multiplataforma (ubicación, mapa, almacenamiento), pero el
reconocimiento de rostro procesa la imagen de la cámara en formato NV21, que es de Android. Para
iPhone falta:

- convertir los cuadros BGRA de la cámara de iOS en `lib/face/face_analyzer.dart` (y pedir
  `ImageFormatGroup.bgra8888` en `lib/services/camara.dart` cuando `Platform.isIOS`);
- generar la carpeta `ios/` (`flutter create --platforms ios .`) y agregar a `ios/Runner/Info.plist`:
  `NSCameraUsageDescription` y `NSLocationWhenInUseUsageDescription` (texto: "Se usa solo al
  checar, para registrar dónde checaste");
- compilar en una Mac o en un servicio en la nube (Codemagic) y subir a App Store Connect como app no
  listada.
