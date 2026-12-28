# Clinc!

App Android gratuita y sin anuncios para llevar gastos compartidos en pareja o en familia: se apunta un gasto a mano o con la foto del ticket, se reparte y la app dice quién debe a quién. Las liquidaciones solo se registran (la app no mueve dinero) y las confirma la otra parte del pago.

Estado: se pueden crear grupos, apuntar y editar gastos con cualquier reparto, ver quién debe a quién y registrar y confirmar pagos. Un grupo empieza solo en el móvil; al invitar a alguien pasa a ser **compartido**: cada persona entra con su cuenta, desde su móvil, y confirma sus propios pagos. Se puede escanear un ticket (el texto se lee en el móvil y la foto no sale de él), cada gasto guarda su historial de cambios y la lista se filtra por mes, categoría y persona y el resumen mensual muestra cuánto se ha gastado por categoría y por persona. La especificación completa está en el documento de requisitos y arquitectura del proyecto.

## Estructura

| Módulo | Contenido |
| --- | --- |
| `domain` | Kotlin puro, sin Android ni Firebase: importes en céntimos, repartos, saldos, pagos sugeridos y ciclo de las liquidaciones. |
| `app` | Aplicación Android (Jetpack Compose). `ui` muestra datos y habla con `domain`; `data/local` guarda todo en el móvil con Room; `data/cloud` gestiona las cuentas, las invitaciones y la sincronización con Firebase. `GastosApplication` es el único sitio que elige la implementación. |
| `firebase` | Reglas de acceso de Firestore y sus pruebas. Aquí se decide qué puede hacer cada miembro. |

Reglas de cálculo (probadas en `domain/src/test`): los importes son céntimos enteros; las cuotas de un reparto suman siempre el total, y los céntimos sobrantes van a los mayores restos y, en empate, a quien pagó; el saldo se calcula siempre a partir de los movimientos y la suma de saldos es cero; una liquidación solo cambia el saldo cuando la confirma la otra parte.

## Base de datos local

Room 3, con el esquema de cada versión en `app/schemas`. Al cambiar una entidad hay que subir la versión de `GastosDatabase` y añadir una migración: no hay borrado automático, porque los datos no están en ningún otro sitio.

## Grupos compartidos

La app siempre lee y escribe en la base de datos del móvil, con o sin conexión. `CloudSync` envía lo pendiente y recibe lo de los demás mientras la app está abierta:

- **Enviar.** Cada gasto o pago de un grupo compartido queda en la tabla `outbox` hasta que el servidor lo acepta. Conserva su identificador, así que reenviarlo no lo duplica. Si dos personas editan el mismo gasto, queda el último que llega.
- **Recibir.** Solo se piden los cambios posteriores al último recibido, para no gastar la cuota gratuita de lecturas.
- **El grupo** (nombre, miembros, reparto por defecto) solo se cambia con conexión, en una transacción.
- **Invitar.** Cada código vale para una persona concreta del grupo, una sola vez y durante 7 días.

No hay servidor propio, así que lo que un miembro no debe poder hacer, como confirmar su propio pago, lo impiden las reglas de `firebase/firestore.rules`. Hay una excepción: al empezar a compartir se suben también los gastos y pagos que otros apuntaron en ese mismo móvil, y eso solo se admite mientras nadie más ha entrado.

## Escaneo de tickets

`Receipts` abre el escáner de documentos de Google (recorta y endereza, y deja elegir una foto de la galería; si el móvil no lo admite, se usa el selector de fotos), lee el texto con ML Kit y `readTicket` (en `domain`, probado) propone importe, fecha y comercio. Es solo una propuesta: nada se guarda hasta pulsar Guardar y la pantalla avisa de lo que no se ha leído con seguridad. La foto se guarda en la carpeta privada de la app, nunca en la nube ni en copias de seguridad, así que los demás miembros ven los datos del gasto pero no la imagen. Las reglas de lectura se ajustaron con tickets de ejemplo escritos a mano: falta medirlas con 50 tickets reales.

## Historial de cambios

Cada alta, cambio o borrado de un gasto anota quién, cuándo y el valor anterior y el nuevo de cada dato. Se guarda con el gasto, en la misma transacción, y viaja por la misma bandeja de salida; las reglas solo dejan añadir y cada persona firma lo suyo.

Para conectar la app con Firebase, sigue [`firebase/README.md`](firebase/README.md). Sin `app/google-services.json` compila y funciona igual, pero sin cuentas ni grupos compartidos.

## Tus datos: exportar y borrar la cuenta
- **Exportar** (menú de la pantalla principal o pantalla de cuenta): un CSV con `;`, coma decimal y BOM UTF-8 (se abre bien en Excel) con los gastos y los pagos propios de todos los grupos del móvil, incluido lo borrado y rechazado. Los textos que empiezan por `=`, `+`, `-` o `@` llevan una comilla delante para que no se ejecuten como fórmula. Funciona sin cuenta.
- **Borrar la cuenta** (pantalla de cuenta): pide volver a identificarse (contraseña o selector de Google). La cuenta sale de cada grupo compartido en una transacción, sus gastos siguen a nombre de «Antiguo miembro» y se anulan los porcentajes; si era la única cuenta, se borran el grupo y todos sus documentos. Nunca se bloquea por deudas. Después se borra la cuenta de Firebase y, en el móvil, los grupos compartidos y las fotos de sus tickets.
- Límites conocidos, sin Cloud Functions: una invitación sin usar (máx. 7 días) conserva el nombre del miembro hasta caducar, y si se corta la conexión a mitad quedan grupos ya abandonados y otros no; volver a pulsar borrar lo completa.

## Gastos recurrentes

Al apuntar un gasto nuevo se puede elegir «Repetir» (cada semana, mes o año). La plantilla se guarda en Room (`recurring_expenses`) y `RecurringGenerator` apunta, al abrir la app, los gastos que ya han vencido. Cada gasto generado es normal: viaja por la bandeja de salida y se ve igual en los demás móviles. Su identificador y su fecha de creación salen solo de la plantilla y de la fecha, así que generarlo dos veces escribe lo mismo, y uno que ya existe, aunque esté borrado, no se vuelve a crear. Un gasto del 31 cae el último día de los meses cortos. Si la app lleva mucho sin abrirse se generan como mucho 120 de golpe.

Límite conocido: la plantilla vive solo en el móvil que la creó, así que los gastos se generan solo cuando se abre la app en ese móvil. Compartir las plantillas exigiría cambiar las reglas de Firestore.

## Pantalla de entrada

Con Firebase, lo primero que sale es la pantalla de entrada (`LoginScreen`): logotipo, bienvenida, «Continuar con Google» y correo y contraseña (entrar o registrarse). «Continuar sin cuenta» deja usar la app solo en este móvil; se recuerda en `LoginChoice` y se olvida al entrar con una cuenta verificada, así que tras cerrar sesión vuelve la entrada. Sin `google-services.json` no hay cuentas y la pantalla no sale.

## Reparto por ingresos

En el formulario del grupo se escribe lo que gana cada persona al mes y «Calcular porcentajes» rellena el reparto por defecto en proporción (`percentFromIncomes`, probado: suman siempre 100 % y el resto va por identificador). Los ingresos **no se guardan ni se envían**: solo viven mientras se edita el formulario; lo que queda en el grupo, y se comparte, son los porcentajes, igual que antes. No cambia Room ni las reglas de Firestore.

## Ticket por líneas

Al escanear, además del total se leen las líneas de compra (`Ticket.items`: lo que hay antes del primer subtotal, total o IVA, con descripción e importe; con varias cifras vale la última). En el gasto aparece «Líneas del ticket» con una ficha por persona en cada línea: se marca quién ha tomado cada una y `splitByItems` calcula un reparto por importes exactos (lo compartido, a partes iguales; si las líneas no suman el total —IVA aparte, propina, una línea sin leer— la diferencia se reparte en proporción). Es solo una propuesta y todo es editable. No cambia Room ni las reglas de Firestore: el gasto guardado es un reparto por importes como cualquier otro. Las líneas se leen con las mismas reglas escritas a mano que el total, pendientes de medir con tickets reales.

## Requisitos

- JDK 17 o superior (se probó con 21).
- Android SDK con la plataforma `android-37.2` y `build-tools;36.0.0`. Indica su ruta con `ANDROID_HOME` o en `local.properties` (`sdk.dir=...`). Android Studio lo instala solo.
- No hace falta instalar Gradle: se usa el wrapper (Gradle 9.6.1).

## Compilar, probar y ejecutar

```sh
./gradlew test             # tests de domain y app, incluidos los que recorren las pantallas (Robolectric)
./gradlew :domain:test     # solo el dominio, sin Android SDK
./gradlew lintDebug        # análisis estático
./gradlew assembleDebug    # APK en app/build/outputs/apk/debug/
./gradlew installDebug     # instala en un móvil o emulador conectado
```

Las pruebas de grupos compartidos usan el emulador de Firebase (Node 22 y Java 25) y se saltan si no está en marcha:

```sh
cd firebase && npm ci
npm test                   # reglas de acceso
npm run test:app           # varios móviles compartiendo un grupo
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

`.github/workflows/ci.yml` compila y pasa los tests, el lint y las pruebas con el emulador de Firebase en cada push y pull request.
