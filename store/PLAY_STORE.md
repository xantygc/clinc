# Publicar en Google Play

Lista de lo necesario para subir la app. Lo marcado como **(tú)** requiere la cuenta de Play Console.

## 1. Clave de subida (una sola vez, no se pierde ni se sube a git)

```sh
keytool -genkeypair -v -keystore clinc-upload.jks -alias upload \
  -keyalg RSA -keysize 4096 -validity 10000
```

Guarda el `.jks` y sus contraseñas en un gestor de contraseñas, con copia de seguridad. Crea `keystore.properties` en la raíz (está en `.gitignore`):

```properties
storeFile=clinc-upload.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

Al subir la primera vez, activa **Play App Signing** **(tú)**: Google guarda la clave definitiva y tú solo la de subida, que se puede restablecer si la pierdes.

## 2. Generar el paquete

```sh
./gradlew bundleRelease   # app/build/outputs/bundle/release/app-release.aab
```

Sin `keystore.properties` sale sin firmar y Play lo rechaza. Sube `versionCode` en `app/build.gradle.kts` en cada subida.

## 3. Gráficos de la ficha (`store/assets/`)

| Archivo | Uso | Requisito de Play |
| --- | --- | --- |
| `play-icon-512.png` | Icono de la tienda | 512×512 px, PNG |
| `feature-graphic-1024x500.png` | Gráfico de funciones | 1024×500 px |

Son **provisionales** (generados con `node store/make-assets.js` a partir de `icon.svg`). El icono de la app es el adaptable de `app/src/main/res`. Faltan las capturas de pantalla (mínimo 2 de teléfono), que se harán cuando haya pantallas reales.

## 4. Pendiente en Play Console **(tú)**

- Prueba cerrada: 12 probadores durante 14 días seguidos antes de pedir producción (cuenta personal nueva).
- Política de privacidad con enlace público y formulario de seguridad de los datos.
- Declaración de funciones financieras, clasificación de contenido y público objetivo (14 años o más).
- Borrado de la cuenta desde la app (sin hacer) y página de borrado accesible sin ella.
- Huella SHA-1 de la clave de Play App Signing añadida en Firebase: sin ella, entrar con Google falla en la versión de la tienda.
- El nombre «Clinc!» y el `applicationId` (`gradle.properties`) deben estar decididos antes de la primera subida: el `applicationId` no se puede cambiar después.
