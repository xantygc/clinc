# Clinc!

App Android gratuita y sin anuncios para llevar gastos compartidos en pareja o en familia: se apunta un gasto a mano o con la foto del ticket, se reparte y la app dice quién debe a quién. Las liquidaciones solo se registran (la app no mueve dinero) y las confirma la otra parte del pago.

Estado: **esqueleto**. Hay un núcleo de dominio probado y una pantalla de inicio provisional. Aún no hay pantallas completas, Firebase ni OCR. La especificación completa está en el documento de requisitos y arquitectura del proyecto.

## Estructura

| Módulo | Contenido |
| --- | --- |
| `domain` | Kotlin puro, sin Android ni Firebase: importes en céntimos, repartos, saldos, pagos sugeridos y ciclo de las liquidaciones. |
| `app` | Aplicación Android (Jetpack Compose). `ui` muestra datos, `data` implementa los repositorios (hoy en memoria; después Firestore) y habla con `domain`. |

Reglas de cálculo (probadas en `domain/src/test`): los importes son céntimos enteros; las cuotas de un reparto suman siempre el total, y los céntimos sobrantes van a los mayores restos y, en empate, a quien pagó; el saldo se calcula siempre a partir de los movimientos y la suma de saldos es cero; una liquidación solo cambia el saldo cuando la confirma la otra parte.

## Requisitos

- JDK 17 o superior (se probó con 21).
- Android SDK con la plataforma `android-37.2` y `build-tools;36.0.0`. Indica su ruta con `ANDROID_HOME` o en `local.properties` (`sdk.dir=...`). Android Studio lo instala solo.
- No hace falta instalar Gradle: se usa el wrapper (Gradle 9.6.1).

## Compilar, probar y ejecutar

```sh
./gradlew test             # tests unitarios de domain y app
./gradlew :domain:test     # solo el dominio, sin Android SDK
./gradlew lintDebug        # análisis estático
./gradlew assembleDebug    # APK en app/build/outputs/apk/debug/
./gradlew installDebug     # instala en un móvil o emulador conectado
```

También se puede abrir la carpeta en Android Studio y ejecutar la configuración `app`.

## Publicar en Google Play

El paquete de release (`./gradlew bundleRelease`), los iconos, los gráficos de la ficha y la lista de pasos pendientes están en [`store/PLAY_STORE.md`](store/PLAY_STORE.md).

## Cambiar el nombre o el identificador

Ambos viven en un único sitio, `gradle.properties`:

```properties
gastos.appName=Clinc!
gastos.applicationId=io.github.xantygc.clinc
```

El paquete del código (`com.xantygc.gastos`) no lleva la marca a propósito. El `applicationId` pasa a ser definitivo con la primera subida a Google Play, y el nombre «Clinc!» aún no tiene la marca comprobada.

## Integración continua

`.github/workflows/ci.yml` compila y pasa los tests unitarios y el lint en cada push y pull request.
