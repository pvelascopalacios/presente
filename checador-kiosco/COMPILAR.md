# Compilar la app Presente

La app tiene **dos variantes** con el mismo código y el mismo paquete (`mx.com.checador.kiosco`):

| Variante | Para | Se instala | Se actualiza |
|---|---|---|---|
| `tablet` | Tablets de sucursal (kiosco) | APK directo | Sola, desde el servidor |
| `tienda` | Celulares de empleados | Google Play | Por Google Play |

`tienda` no lleva: arranque al encender, propietario del dispositivo, pantalla de inicio ni permiso de
instalar APK. Google Play rechaza apps con esos permisos si no son de administración de dispositivos.

## Desarrollo (igual que antes)

```
flutter run
```

Usa la variante `tablet` y la API de tu computadora (`http://10.0.2.2:8082`).
Si tu versión de Flutter no reconoce `default-flavor`, usa `flutter run --flavor tablet`.

Para probar la variante de la tienda: `flutter run --flavor tienda`.

## 1. Llave de firma (una sola vez)

**Es la llave con la que Google reconoce que las actualizaciones son tuyas.
Si se pierde, no podrás actualizar la app. Respáldala en dos lugares (USB y gestor de contraseñas).**

En PowerShell (keytool viene con Android Studio):

```
mkdir D:\Llaves
& "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" -genkey -v `
  -keystore D:\Llaves\presente-upload.jks -keyalg RSA -keysize 2048 -validity 10000 -alias presente
```

Te pide una contraseña (dos veces) y tus datos (nombre, organización, ciudad, estado, país `MX`).
Guarda la contraseña en tu gestor de contraseñas como "Presente llave de firma".

Crea el archivo `checador-kiosco/android/key.properties` (no se sube a GitHub):

```
storePassword=LA-CONTRASEÑA
keyPassword=LA-CONTRASEÑA
keyAlias=presente
storeFile=D:/Llaves/presente-upload.jks
```

Usa `/` en la ruta, no `\`.

## 2. Versión para Google Play

Antes de cada versión nueva, sube el número en `pubspec.yaml` (`version: 1.0.1+2`: el número después
del `+` debe crecer siempre).

```
flutter build appbundle --release --flavor tienda --dart-define=API_URL=https://api.presentechecador.mx
```

Archivo para subir a Play Console:
`build/app/outputs/bundle/tiendaRelease/app-tienda-release.aab`

## 3. Versión para tablets

```
flutter build apk --release --flavor tablet --dart-define=API_URL=https://api.presentechecador.mx
```

Archivo: `build/app/outputs/flutter-apk/app-tablet-release.apk`

## Comprobar que se firmó con tu llave

```
& "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" -printcert -jarfile build\app\outputs\flutter-apk\app-tablet-release.apk
```

Debe mostrar tus datos (no "Android Debug").

## Nota sobre las firmas

Google Play vuelve a firmar la versión de la tienda con su propia llave ("Firma de apps de Google Play").
Por eso un celular con la app de la tienda **no** puede actualizarse con el APK de tablet, ni al revés.
No es problema: cada equipo usa siempre la misma variante.
