# Firebase

Todo cabe en el plan gratuito **Spark**, sin tarjeta: solo se usan Authentication y Firestore.

## Crear el proyecto (una sola vez)

En la [consola de Firebase](https://console.firebase.google.com/):

1. Crea un proyecto. Google Analytics no hace falta.
2. **Security > Authentication > Sign-in method**: activa **Google** y **Correo electrónico/contraseña** (sin «vínculo del correo electrónico», que en Spark solo permite 5 envíos al día).
3. **Databases & Storage > Firestore > Create database**: edición **Standard**, ubicación **europe-southwest1 (Madrid)** y **modo producción**. La ubicación no se puede cambiar después.
4. Añade una app **Android** con el paquete `io.github.xantygc.clinc`.
5. **Settings > General > Your apps**: añade la huella SHA-1 de cada clave con la que se firme la app (la de depuración y, más adelante, la de Play App Signing). Sin ella no funciona entrar con Google. Se obtiene con `keytool -list -v -keystore <archivo>`.
6. Descarga `google-services.json` **después** de los pasos anteriores y déjalo en `app/`. No está en git.

## Publicar las reglas de acceso

Hasta que se publiquen, el modo producción rechaza todas las peticiones y no se puede compartir nada. Hay que repetirlo cada vez que cambie `firestore.rules`, de una de estas dos formas:

- En la consola: **Firestore > Rules**, sustituye todo el texto por el de [`firestore.rules`](firestore.rules) y pulsa **Publish**.
- Desde aquí: `npm ci && npx firebase login && npx firebase deploy --only firestore:rules --project <id-del-proyecto>`.

## Probar

```sh
npm ci
npm test           # reglas, con el emulador de Firestore
npm run test:app   # la app con varios móviles simulados; las capturas quedan en app/build/screenshots
```

El emulador necesita Java 25. No toca ningún proyecto real.
