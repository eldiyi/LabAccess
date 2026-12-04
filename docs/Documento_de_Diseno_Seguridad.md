# Documento de diseño de seguridad · LabAccess

| | |
|---|---|
| **Aplicación** | LabAccess, control de acceso a salas críticas (`es.uma.seguridad.labaccess`) |
| **Equipo** | Jorge Manuel Gutiérrez Melgar, Ignacio Ferrer Téllez, Eduardo Jiliberto Cañizal y Pablo Cervantes Pardo |
| **Estado** | Apartados 2 y 3 redactados (P3.1 y P3.2); 4 con la parte individual de P3.3; 1 y 5 con una primera versión |
| **Lector previsto** | Un grupo auditor que no conoce al equipo y no puede preguntarle |

Este documento describe qué protege LabAccess, de quién, con qué medidas y qué
se ha decidido no proteger. Sustituye al [documento de alcance](Documento_de_Alcance.md)
del Bloque II, que se conserva como entregable de aquel bloque. El
[inventario de datos sensibles](inventario_datos_sensibles.md) es la tabla de
referencia de los datos y se mantiene al día con este documento.

---

## 1. La aplicación y su modelo de amenazas

> Revisado al cerrar P3.3.

### 1.1 Qué hace hoy la aplicación

El personal de seguridad de un laboratorio la usa en los terminales de los
puntos de paso. El vigilante inicia sesión con su usuario y contraseña, consulta
el listado de registros de acceso a la sala (quién entró, con qué detalle y a qué
hora) y abre el detalle de cada uno.

Lo que **existe** hoy, para no confundir al lector con lo previsto:

- La identidad la valida el backend común de la asignatura. No hay integración con un directorio corporativo.
- Los registros se leen del servidor y se guardan en una copia local cifrada que vive lo mismo que la sesión. **No hay cola de fichajes sin conexión**: sin red, la aplicación no registra nada.
- La aplicación lee con la cámara el QR de la credencial (`appsegura://detalle/{id}`) y abre ese registro. Desde P3.3.
- No hay claves de apertura ni comunicación con cerraduras.

### 1.2 Activos

| Activo | Por qué importa |
|---|---|
| Token de sesión del vigilante | Quien lo tenga actúa como ese vigilante ante el servidor hasta que caduque |
| Contraseña del vigilante | Da sesiones nuevas, y es probable que se reutilice en otros sistemas |
| Registros de acceso | Dicen quién entra en una sala crítica y a qué hora: sirven para ocultar una entrada o planear una |
| Identidad, nombre y rol del vigilante | Permiten saber quién está de guardia y suplantarlo |
| Metadatos de uso | Revelan horarios y turnos |

### 1.3 Adversarios considerados

1. **Quien tiene el terminal en la mano.** El compañero del relevo o alguien que lo encuentra en la garita, desbloqueado o no, con adb si la depuración está activa.
2. **Una aplicación maliciosa en el mismo terminal**, sin permisos especiales.
3. **Un proceso con privilegios totales** (root) en el terminal.
4. **Alguien conectado a la red del laboratorio**, que escucha o se interpone en el tráfico.
5. **Un vigilante legítimo que quiere ver lo que no le corresponde**, con su propio token y la API del servidor.

### 1.4 Adversarios descartados

> Revisado en P3.3: se mantienen los tres, con lo que el endurecimiento ha cambiado de cada uno.

- **Ataques de hardware al terminal** (extracción del chip, canales laterales contra el TEE): exceden lo que se puede defender desde la aplicación. Además no se ha comprobado si la clave está respaldada por hardware (riesgo 5).
- **Compromiso del servidor o de su base de datos**: el backend es el común de la asignatura y no es objeto de este proyecto. Sus fallos conocidos se declaran en el apartado 5 (riesgo 6).
- **Cadena de suministro de la tienda, del sistema operativo y de las bibliotecas**: se confía en la firma del sistema y en el código de las dependencias, que se ejecuta con los permisos de la aplicación. No se audita su código, pero sí se ha acotado: todas con versión fija, inventariadas (24 declaradas, 178 resueltas) y revisadas las que añaden superficie, como el receptor de `profileinstaller` y el permiso que trae `media3-common` ([inventario_dependencias.md](inventario_dependencias.md) y 4.6). El lector QR usa ZXing en lugar de ML Kit para no sumar servicios de Google con red.

El adversario con root (1.3, número 3) sigue considerado, pero el endurecimiento
no lo frena: la medida de resiliencia solo registra (4.7) y quien controla el
terminal puede leer la memoria del proceso (riesgo 2). Lo que se le exige es la
huella para abrir la clave del Keystore.

---

## 2. Datos en reposo

LabAccess cifra todo lo que guarda en el terminal con una única clave del
Android Keystore, que exige la huella del vigilante en cada uso. Se implementó en
P3.1 a partir del material de la asignatura, con las ampliaciones marcadas en el
código con `[LabAccess]` o `[P3.1]`.

### 2.1 Qué se cifra y dónde

| Dato | Dónde queda | Cómo |
|---|---|---|
| Token de sesión y usuario | Campo `datos` de `shared_prefs/sesion.xml` | AES-256-GCM, en un único paquete `nonce:cifrado` |
| Contraseña de la base de datos | Dentro del mismo paquete | 32 bytes de `SecureRandom`, nunca en claro en disco |
| Registros de acceso | `databases/labaccess.db` (y `-wal`, `-shm`) | SQLCipher 4.6.1 con esa contraseña, página a página |
| Contraseña del vigilante | No se guarda | — |
| Correo y DNI | No llegan al terminal | — |

### 2.2 La clave y sus condiciones de uso

- La genera el propio Keystore (alias `labaccess_clave_datos`), AES de 256 bits en modo GCM. Su material no sale del almacén: la aplicación solo maneja una referencia.
- `setUserAuthenticationRequired(true)`: cada operación exige pasar por el diálogo biométrico.
- `setInvalidatedByBiometricEnrollment(true)`: si se registra una huella nueva, el sistema destruye la clave.
- El cifrador se entrega al `BiometricPrompt` como `CryptoObject` y solo se usa el que devuelve el diálogo. Saltarse la pantalla no sirve: sin autenticación no hay cifrador utilizable.
- El nonce lo genera el sistema en cada cifrado y la etiqueta GCM de 128 bits detecta cualquier manipulación del paquete.
- La sesión se abre una vez con la huella y desde ahí vive en memoria. Con una sola huella se abren la sesión y la base de datos: no hace falta una segunda clave con ventana de validez.

### 2.3 Cuánto vive cada dato

La copia local vive lo mismo que la sesión. El fichero de la base de datos se
borra entero, con `-wal`, `-shm` y `-journal`:

- al cerrar sesión;
- al invalidarse la clave;
- al iniciar una sesión nueva;
- al arrancar la aplicación sin sesión guardada (base de datos huérfana).

Al cerrar sesión, además, la contraseña de la base de datos se sobrescribe con
ceros en memoria. Al arrancar, la aplicación borra los campos en claro y la base
de datos sin cifrar que dejaba la versión del Bloque II.

### 2.4 Registros del sistema y copias de seguridad

- El interceptor de OkHttp registra solo método, ruta, código y tamaño en depuración (`BASIC`) y nada en publicación (`NONE`).
- `RespuestaLogin.toString()` oculta el token y el repositorio ya no registra la respuesta del inicio de sesión.
- `android:allowBackup="false"`, y `backup_rules.xml` y `data_extraction_rules.xml` excluyen todo en copia en la nube y en transferencia entre dispositivos.

### 2.5 Casos que no son el camino feliz

| Situación | Comportamiento |
|---|---|
| Se registra una huella nueva con sesión guardada | La clave queda invalidada. Se borran sesión, base de datos y clave, y se vuelve al acceso |
| Se registra una huella nueva sin sesión guardada | Al proteger la siguiente sesión se detecta la clave invalidada, se destruye y se crea otra |
| Se retira el bloqueo de pantalla | El sistema destruye la clave: igual que el caso anterior |
| Terminal sin huella ni bloqueo | La aplicación se niega a guardar la sesión y lo avisa, en lugar de cerrarse o guardar sin cifrar |
| Se cancela el diálogo al desbloquear | Se queda en la puerta con un aviso, sin mostrar datos |
| Se cancela el diálogo al proteger la sesión | La sesión sigue solo en memoria y la interfaz no se muestra. Si muere el proceso no queda nada en disco |
| El paquete cifrado se ha manipulado | GCM lo detecta: se descarta todo y se vuelve a pedir el acceso |

Si la clave se invalida solo se pierde la copia local de registros, que también
está en el servidor.

### 2.6 Antes y después

| Dato | Antes de P3.1 | Después de P3.1 | Qué sigue sin proteger |
|---|---|---|---|
| Token de sesión | En claro en `sesion.xml` | AES-256-GCM con clave del Keystore ligada a la huella | En memoria mientras la sesión está abierta. Viaja por la red (apartado 3) |
| Usuario del vigilante | En claro en `sesion.xml` y en la base de datos | Dentro del paquete cifrado y en la base de datos cifrada | En memoria. Se sabe que hay sesión guardada porque el campo `datos` existe |
| Registros de acceso | SQLite legible | SQLCipher, borrados al cerrar sesión | En memoria y en pantalla con la sesión abierta. El borrado no es seguro en la memoria flash |
| Contraseña de la base de datos | No existía | 32 bytes aleatorios dentro del paquete cifrado | En memoria mientras la sesión está abierta |
| Logcat | Contraseña, token, `Authorization` y registros | Método, ruta, código y tamaño en depuración; nada del interceptor en publicación | El tamaño de las respuestas permite análisis de tráfico |
| Copias de seguridad | `allowBackup="true"` y reglas vacías | Desactivadas y todo excluido | — |

Comprobado de nuevo al cerrar P3.3, con la release y desde un emulador con
privilegios de administrador (`adb root`), después de entrar como `ana`:

- `shared_prefs/sesion.xml` solo contiene el campo `datos`, con el paquete
  `nonce:cifrado` en Base64; ni usuario ni token en claro.
- `labaccess.db` no empieza por `SQLite format 3`, `sqlite3` responde
  «file is not a database», y ni ella ni `-wal` ni `-shm` contienen nombres,
  `token` ni `Bearer`.
- El `logcat` completo del inicio de sesión (vaciado antes de entrar) no tiene
  la contraseña, el token, `Authorization`, `Bearer` ni ninguna línea de OkHttp.

### 2.7 Qué queda fuera

- Los secretos están en memoria mientras la sesión está abierta: el cifrado protege el disco, no el proceso.
- La biometría autentica a quien tiene una huella registrada en el terminal, no a un vigilante concreto (apartado 5).
- No se ha comprobado si la clave está respaldada por hardware (TEE o StrongBox).

---

## 3. Datos en tránsito

Toda la comunicación con el backend va por HTTPS a `https://10.0.2.2:8080/`, con
el tráfico en claro prohibido y la clave pública del servidor anclada. Se
implementó en P3.2.

### 3.1 Política de red declarada

La política está en `app/src/main/res/xml/network_security_config.xml` y es la
que lleva el artefacto publicado:

- **Se prohíbe el tráfico en claro** en toda la aplicación (`cleartextTrafficPermitted="false"` en `base-config` y en el dominio). El atributo `usesCleartextTraffic` se ha retirado del manifiesto.
- **Solo se aceptan las autoridades del sistema.** El artefacto publicado no confía en el almacén del usuario ni en ningún certificado propio.
- **Se ancla la clave pública del servidor** en el dominio `10.0.2.2`: dos resúmenes SHA-256 (el certificado en uso y uno de reserva) y caducidad el 30 de junio de 2027.

Las **excepciones de desarrollo** están separadas por variante, no solo por
bloque. La variante de depuración usa su propio fichero,
`app/src/debug/res/xml/network_security_config.xml`, idéntico al anterior más un
bloque `<debug-overrides>` que añade la autoridad de laboratorio del grupo
(`app/src/debug/res/raw/cert_laboratorio.pem`) y el almacén del usuario, donde
se instala la autoridad del proxy de intercepción. Ni ese fichero ni el
certificado entran en la release: se ha comprobado sobre el APK que la release
solo contiene la política sin excepciones y ningún `.pem`.

Las anclas de `<debug-overrides>` desactivan el anclaje para las cadenas que
terminan en ellas. En depuración, por tanto, el anclaje no se evalúa contra el
backend ni contra el proxy. Es lo que permite depurar.

### 3.2 Dirección del backend

La dirección es la misma en las dos variantes: `10.0.2.2`, el alias fijo con el
que el emulador llega a su ordenador, en el puerto 8080. El APK la lleva
compilada y quien lo audite no puede cambiarla, así que no podía ser la IP de la
red local de nadie. El certificado del backend incluye `10.0.2.2` entre sus
nombres alternativos.

El backend se arranca en TLS desde su carpeta:

```
PUERTO=8080 CERT=cert.pem CLAVE=clave.pem python3 servidor.py
```

### 3.3 Decisión sobre el anclaje en producción

> Borrador de redacción, pendiente de la votación del grupo (P3.2 6.2).

Aplicaríamos anclaje en producción. Por el canal viajan las credenciales de los
vigilantes y el registro de quién entra en una sala crítica: un intermediario
que los lea puede suplantar a un vigilante o planear una entrada. El riesgo
habitual del anclaje, dejar sin servicio a los usuarios cuando cambia el
certificado, aquí es menor: la misma organización administra el servidor y la
aplicación, los terminales son corporativos y se actualizan de forma gestionada,
y el certificado no cambia por sorpresa porque lo emite una autoridad propia.
Para no depender de una versión de emergencia, el anclaje lleva un segundo
resumen de reserva y una caducidad. Anclamos la clave pública de la hoja y no la
de la autoridad, porque así un certificado firmado por nuestra autoridad pero
con otra clave tampoco pasa.

### 3.4 Procedimiento de rotación

| | |
|---|---|
| **Dominio anclado** | `10.0.2.2` |
| **Caducidad declarada** | 30 de junio de 2027 |
| **Responsable del certificado del servidor** | Pendiente de asignar |
| **Responsable de publicar la aplicación** | Pendiente de asignar |

1. **Antelación.** El cambio se prepara con al menos 60 días de margen: unos 7 para revisión en la tienda y el resto para que los terminales gestionados instalen la versión nueva. Una rotación planificada nunca se hace en el último mes antes de la caducidad.
2. **Quién avisa a quién.** El responsable del servidor avisa por escrito al responsable de la aplicación antes de tocar el certificado. El cambio en el servidor no se hace hasta que el de la aplicación confirma qué versión publicada lleva los dos resúmenes vigentes.
3. **La rotación en sí.** El servidor pasa a servir `cert_reserva.pem`, cuyo resumen ya está en la aplicación, y nadie pierde el servicio. Después se genera una reserva nueva y se publica una versión con el par actualizado. Los resúmenes se cambian en los dos ficheros de política, el de `main` y el de `debug`.
4. **Usuarios que no actualizan a tiempo.** Mientras el servidor use uno de los dos certificados que conoce su versión, siguen funcionando. Si se usara un tercero, no podrían conectar hasta actualizar. Por eso solo se retira un resumen cuando la versión que lo sustituye está instalada en todos los terminales.
5. **Detección.** El fallo de anclaje se ve en el servidor como conexiones TLS cortadas sin petición. Tras cada cambio de certificado se vigila durante 48 horas el número de inicios de sesión por hora frente al de la semana anterior.
6. **Si nadie interviene.** Al pasar la caducidad, Android deja de aplicar el anclaje y la aplicación vuelve a la validación normal contra las autoridades del sistema. No deja de funcionar, pero pierde la protección del anclaje.

### 3.5 Antes y después

| Aspecto | Antes de P3.2 | Después de P3.2 | Qué sigue sin proteger |
|---|---|---|---|
| Credenciales en tránsito | Visibles en el proxy, en claro por HTTP | Cifradas con TLS y ancladas | Visibles para quien modifique la aplicación o controle el terminal |
| Token de sesión | Visible en cada petición | Cifrado en el canal | Igual que las credenciales |
| Registros de acceso | Visibles en las respuestas | Cifrados en el canal | Igual que las credenciales |
| Metadatos de la conexión | Visibles: ruta, tamaños y horarios | Se ocultan rutas y contenido | Dirección del servidor, tamaño y momento de cada petición |
| Autorización del servidor | Sin comprobar la propiedad | Igual | El servidor sigue entregando registros ajenos a cualquier token válido: cifrar el canal no lo toca (apartado 5) |

### 3.6 Lo que el canal no protege

- **La autorización del servidor.** `GET /api/elementos/{id}` devuelve registros de otros vigilantes y `GET /api/admin/usuarios` no comprueba el rol. Quien tenga un token válido lo consigue por un canal perfectamente cifrado.
- **El propio terminal.** El anclaje impide la intercepción con un proxy, pero no el análisis de quien controla el dispositivo: puede modificar la aplicación o leer su memoria.
- **El análisis de tráfico.** El tamaño y el momento de cada petición siguen siendo visibles.

### 3.7 Cómo entra el grupo auditor

La release solo confía en las autoridades del sistema, así que contra nuestro
backend de laboratorio no conecta en un terminal normal. Es lo que pide P3.2 y
P3.3 lo da por correcto, pero el grupo auditor necesita entrar. No se ha
abierto ninguna excepción en la aplicación para eso: la confianza se añade en
el terminal del auditor, como haría un administrador con una autoridad interna.

- **Almacén del sistema.** En Android 14 o superior las autoridades del sistema
  están en el módulo APEX de Conscrypt (`/apex/com.android.conscrypt/cacerts`),
  de solo lectura. El script `instalar_autoridad_emulador.sh`, que va en la
  carpeta del backend, copia ese almacén a un tmpfs, le añade nuestra autoridad
  y lo monta encima del APEX en zygote y en las aplicaciones en marcha. Requiere
  una imagen Google APIs con `adb root` y no sobrevive a un reinicio.
- **Anclaje.** Tener la autoridad no basta: la aplicación ancla la clave pública
  de la hoja. El auditor tiene que servir nuestro `cert.pem` con `clave.pem`, o
  la reserva. Si vuelve a ejecutar `generar_certificado.sh`, se crean claves
  nuevas y la aplicación deja de conectar.
- **Comprobado** el 4 de diciembre de 2026 en un emulador Google APIs de la
  API 36: sin la autoridad, la release no conecta; con ella, el acceso con
  `ana` llega a la pantalla de proteger la sesión. Un certificado reemitido con
  `clave.pem` y firmado por nuestra autoridad conserva el pin `Bmfuh/Sb…`.

Los pasos están en la [nota de puesta en marcha](Nota_de_puesta_en_marcha.md).
Que la confianza dependa de un terminal con root es una condición del
laboratorio, no de producción: en producción el backend tendría un certificado
de una autoridad pública o la autoridad corporativa iría por la gestión de
dispositivos.

---

## 4. Superficie y endurecimiento

> Parte individual de P3.3 (rama `feature/p3.3-pcp`). Las cifras se han medido
> sobre el artefacto firmado con la clave individual de práctica; al consolidar
> y firmar con la clave del grupo (6.1) se repiten sobre el artefacto definitivo.
> La custodia de esa clave se escribe en la parte de grupo.

### 4.1 Lista de verificación

| Punto | Estado | Justificación o riesgo asumido |
|---|---|---|
| El artefacto se firma con la clave del grupo, no con la de depuración | Parcial | Se firma con una clave de publicación propia (`claves-practica.jks`, configuración `publicacion` leída de `claves.properties`, los dos fuera de git), no con la de depuración. La clave del grupo se genera y se aplica en la parte de grupo (6.1) |
| El artefacto publicado no declara `android:debuggable` | Cumplido | El manifiesto fusionado de `release` no lo lleva. Se confirma desde dentro: la medida del apartado 4.7 distingue la release de la variante de depuración |
| El artefacto publicado no lleva anclas de confianza de laboratorio | Cumplido | Ver 3.1: la release solo confía en las autoridades del sistema; `cert_laboratorio.pem` y `<debug-overrides>` viven en `src/debug` |
| Ningún componente innecesario está exportado | Cumplido | Exportados: `MainActivity` (lanzador y enlace profundo, necesarios) y `ProfileInstallReceiver`, que trae `profileinstaller` y exige el permiso `DUMP`, que solo tienen el shell y el sistema. El resto (`InitializationProvider`, `MetadataHolderService` de CameraX, `MultiInstanceInvalidationService` de Room) lleva `exported="false"`. Ver 4.2 |
| Cada permiso tiene justificación en una frase | Cumplido | Ver 4.3. `ACCESS_NETWORK_STATE`, que entraba con CameraX a través de `media3-common` sin uso nuestro, se retira con `tools:node="remove"`. Comprobado en el emulador sin el permiso: el lector abre la cámara, lee un QR válido y abre su registro, y rechaza uno ajeno |
| El manifiesto fusionado del artefacto se ha revisado entero | Cumplido | `app/build/intermediates/merged_manifest/release/.../AndroidManifest.xml` con `manifest-merger-release-report.txt` para saber de dónde viene cada línea |
| Las entradas por Intent y enlace profundo se validan y se han probado con datos anómalos | Cumplido | `ui/EntradaExterna.kt` es el único sitio que decide qué es un identificador válido, para el enlace profundo y para el QR. 6 pruebas unitarias (`EntradaExternaTest.kt`) y dos rondas de enlaces anómalos en el emulador sin ningún cierre. Ver 4.4 |
| Ningún componente reenvía Intents sin comprobar destino | Cumplido | La aplicación no reenvía ningún Intent recibido. El único que crea es `ACTION_APPLICATION_DETAILS_SETTINGS` con `package:` de la propia aplicación (lector QR, si el permiso se denegó para siempre). El QR no lanza Intents: navega dentro del grafo |
| Los testigos de acción son inmutables y con destino explícito | No aplica | No hay ningún `PendingIntent` en el código (`grep -rn PendingIntent app/src/main/java` vacío): ni notificaciones, ni alarmas, ni widgets |
| Las copias de seguridad están controladas, en las dos versiones de las reglas | Cumplido | `allowBackup="false"` y todo excluido en `data_extraction_rules.xml` (Android 12+) y `backup_rules.xml` (11 y anteriores). Ver 2.4 |
| No hay registros con información sensible en la versión publicada | Cumplido, con una excepción declarada | `datos/Registro.kt` solo escribe `d`, `i` y `w` con `BuildConfig.DEBUG`; el interceptor de OkHttp ni se añade en la release y R8 lo elimina (0 apariciones de `HttpLoggingInterceptor` en `mapping.txt`). Excepción deliberada: la medida de resiliencia escribe con `Log` en publicación (4.7) |
| Las pantallas sensibles no aparecen en la vista de recientes | Cumplido | La lista y el detalle, las dos pantallas que muestran quién entró y cuándo, usan `VentanaSegura()` (`FLAG_SECURE`): no salen en recientes ni admiten capturas (las dos, comprobadas en el emulador con la release: captura en negro en la lista, en el detalle, al volver a la lista y en la miniatura de recientes). El resto (acceso, puerta biométrica, lector QR) no muestra datos de terceros y sigue permitiendo capturas. `VentanaSegura` cuenta las pantallas que la piden para que, al pasar de una a otra, la que sale no quite la marca a la que entra |
| El portapapeles y las notificaciones se han revisado, aunque sea para declarar que no aplican | No aplica | Ver 4.5: no hay ninguna API de portapapeles ni de notificaciones, ni `POST_NOTIFICATIONS` en el manifiesto fusionado. La contraseña usa `PasswordVisualTransformation`, que en Compose no deja copiar ni cortar |
| Las dependencias tienen versión fija y están inventariadas | Cumplido | 24 declaradas, 178 módulos en el classpath de publicación, ninguna versión abierta. Inventario en [inventario_dependencias.md](inventario_dependencias.md) y resumen en 4.6 |
| La reducción de código está activa y cada regla de conservación tiene su motivo escrito | Cumplido | R8 activo para toda la aplicación (sin `packageScope`). Tres reglas propias, cada una con su motivo en `app/src/main/keepRules/reglas.keep`; R8 aplicó 118 `-keep` en total. Ver 4.6 |
| La medida de resiliencia está documentada con su límite y con el tiempo medido | Cumplido | Comprobación de firma, validada en positivo y en negativo. Eludida a propósito en 41 segundos con apktool y apksigner (4.7) |

### 4.2 Componentes exportados

| Componente | Origen | Exportado | Por qué |
|---|---|---|---|
| `MainActivity` | Nuestro manifiesto | Sí | Lanzador y destino del enlace profundo `appsegura://detalle/{id}`. Toda la entrada externa pasa por la validación de 4.4 |
| `androidx.profileinstaller.ProfileInstallReceiver` | `profileinstaller` (Compose) | Sí | Lo añade una dependencia. Exige `android.permission.DUMP`: ninguna aplicación de terceros puede invocarlo |
| `androidx.startup.InitializationProvider` | `startup-runtime` | No | Inicializa bibliotecas al arrancar |
| `androidx.camera.core.impl.MetadataHolderService` | CameraX | No | Además `enabled="false"`: solo guarda metadatos |
| `androidx.room.MultiInstanceInvalidationService` | Room | No | Solo para la propia aplicación |

La ofuscación no toca esta lista: en `mapping.txt` aparece
`es.uma.seguridad.labaccess.MainActivity -> es.uma.seguridad.labaccess.MainActivity`,
porque el sistema la instancia por su nombre. **Ofuscar encarece entender el
código, no encontrar la puerta**: quien abra el artefacto empieza por donde dice
el manifiesto.

### 4.3 Permisos

| Permiso | Origen | Justificación |
|---|---|---|
| `INTERNET` | Nuestro | Hablar con el backend (inicio de sesión y registros), siempre por HTTPS anclado |
| `CAMERA` | Nuestro | Leer el QR de la credencial del empleado en `ui/PantallaEscaner.kt`. Se pide solo al abrir el lector; si se deniega, el resto funciona y la pantalla lo explica. `uses-feature` con `required="false"`: se instala también en terminales sin cámara |
| `USE_BIOMETRIC` | `androidx.biometric` | El diálogo biométrico que libera la clave del Keystore (apartado 2) |
| `…DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | `androidx.core` | Permiso propio con `protectionLevel="signature"` que AndroidX usa para registrar receptores dinámicos no exportados. Solo lo tienen aplicaciones con nuestra firma |
| `ACCESS_NETWORK_STATE` | `androidx.media3:media3-common`, vía `camera-view` → `camera-video` | **Retirado** con `tools:node="remove"`. Permiso normal (no peligroso) que media3 usa para observar el tipo de red al reproducir; el lector no reproduce vídeo y ninguna línea nuestra lo usa. Comprobado: desaparece del manifiesto fusionado y del paquete instalado, y en el artefacto reducido no queda ninguna llamada a `ConnectivityManager` ni `NetworkTypeObserver` (R8 ya había eliminado ese código). Comprobado en ejecución, con la release y sin el permiso: el lector leyó `appsegura://detalle/2` desde la cámara virtual del emulador y abrió el registro 2 (el backend recibió `GET /api/elementos/2`), y rechazó un QR ajeno con «Código no reconocido» |
| ~~`USE_FINGERPRINT`~~ | `androidx.biometric` | **Retirado** con `tools:node="remove"`: solo sirve en Android 9 y anteriores, y `minSdk` es 34 |

**Cámara.** Hasta P3.2 la aplicación pedía el permiso de cámara sin que nada la
usara (riesgo 7 del apartado 5). En P3.3 se ha implementado el lector: CameraX
para la vista previa y el análisis de fotogramas y el núcleo de ZXing para
decodificar. Se eligió ZXing y no ML Kit porque es Java puro, sin servicios de
Google ni telemetría, y no abre ninguna conexión propia. El botón de la lista ya
no pide el permiso: lleva al lector, que lo pide solo cuando hace falta. El
contenido del QR se trata como entrada externa (4.4).

### 4.4 Entrada externa: enlace profundo y QR

Hay dos puertas por las que llega un identificador de registro escrito por
alguien que no es la aplicación: el enlace profundo `appsegura://detalle/{id}`,
que puede invocar cualquier aplicación del terminal, y el QR, que cualquiera
puede imprimir y poner delante de la cámara de la garita. Las dos pasan por
`ui/EntradaExterna.kt`:

- **Enlace profundo.** `NavType.IntType` ya descarta lo que no es un entero, pero no el rango: `appsegura://detalle/-1` llegaba al servidor. Ahora `idRegistro()` rechaza todo lo que no sea positivo y la pantalla muestra «Registro no válido» sin hacer ninguna petición.
- **QR.** Se acepta solo `appsegura://detalle/` seguido de 1 a 9 cifras sin signo ni ceros a la izquierda, comparado entero, con un máximo de 64 caracteres. Cualquier otra cosa (otra URL, otro esquema, texto, números fuera de rango) se descarta sin mostrarla ni registrarla, y el QR no lanza ningún Intent: navega dentro de la aplicación.

Pruebas: 6 pruebas unitarias en `app/src/test/.../EntradaExternaTest.kt`, todas
correctas: 3 de `EntradaExternaTest` sobre la validación y 3 de `LectorQrTest`,
que generan un QR, lo decodifican con ZXing y lo pasan por la misma validación.
Además, en el emulador las dos rondas de enlaces del material (un
identificador válido, uno inexistente `999999`, `../../etc/passwd`, `-1` y un
número de 20 cifras) sin ningún cierre; el `-1` ya no aparece en el registro del
servidor.

Lo que esto **no** hace: decidir si el registro pertenece a este vigilante. Eso
es autorización y vive en el servidor (riesgo 6).

### 4.5 Las cinco fugas que no se cierran cifrando

| Fuga | Estado | Cómo se ha comprobado |
|---|---|---|
| Pantalla: vista de recientes y capturas | Cerrada en la lista y en el detalle | `VentanaSegura()` pone `FLAG_SECURE` en las dos pantallas con registros y lo quita al salir de la última. En el emulador, el detalle sale en blanco en recientes |
| Registros de la versión publicada | Cerrada, con la excepción de la medida de resiliencia | `Log.*` sustituido por `Registro.*`; el interceptor de red solo se añade en depuración y no está en el artefacto |
| Copias de seguridad | Cerrada | Apartado 2.4 |
| Portapapeles | No aplica | `grep` de `ClipboardManager`, `setPrimaryClip`, `LocalClipboard` y `SelectionContainer` vacío. Ningún texto de la aplicación se puede seleccionar, y el campo de contraseña usa `PasswordVisualTransformation`, que en Compose desactiva copiar y cortar |
| Notificaciones | No aplica | `grep` de `NotificationManager`, `NotificationCompat` y `PendingIntent` vacío, y el manifiesto fusionado no declara `POST_NOTIFICATIONS`. Si en el futuro se añaden, no pueden llevar datos de registros en la pantalla de bloqueo |

### 4.6 Reducción de código y dependencias

**R8.** En `app/build.gradle.kts` la reducción venía activada pero limitada a las
librerías con `packageScope` (experimental), así que nuestro código no se
reducía. Se quitó esa línea: R8 trabaja ahora sobre toda la aplicación.

| Medida | Sin reducir (`release-sin-reducir.apk`) | Con R8 (`app-release.apk`) |
|---|---|---|
| Tamaño | 56,1 MB | 26,1 MB |
| Clases decompiladas por jadx | 8 889 (11 463 ficheros `.java`) | 3 109 (4 318 ficheros `.java`) |
| Paquete `es.uma.seguridad.labaccess` legible en jadx | Entero | Solo `MainActivity`, `datos/BaseDatos` (y `_Impl`) y `modelo/*`; el resto en `defpackage/` con nombres como `xl0`, `b3`, `d9` |

El término de comparación es el artefacto ya endurecido (pasos 3 a 5) justo
antes de activar R8, para que la única diferencia sea la optimización.

**Reglas de conservación** (`app/src/main/keepRules/reglas.keep`):

1. **Atributos de firma y anotaciones, y `retrofit2.Call` y `Continuation`.** Retrofit construye `ApiServicio` por reflexión leyendo las firmas genéricas de los métodos `suspend`; sin ellas no sabe qué tipo deserializar.
2. **`es.uma.seguridad.labaccess.modelo.**` con sus miembros y su `Companion`.** kotlinx.serialization escribe y lee el JSON por el nombre de cada propiedad: si R8 los renombrase, el JSON dejaría de coincidir con el backend. Consecuencia medida: en `mapping.txt` cada clase del modelo se mapea sobre sí misma, y en jadx `PeticionLogin`, `RespuestaLogin`, `RegistroAcceso`, `RespuestaRegistros`, `Perfil`, `EstadoUi` y `MotivoError` se leen enteras. Es el precio de serializar por nombre.
3. **Subclases de `RoomDatabase` con su constructor.** Room busca la implementación generada por el nombre de la clase más `_Impl`. La regla se queda porque el proyecto usa Room (`datos/BaseDatos.kt` extiende `RoomDatabase`; `room-runtime`, `room-ktx` y `room-compiler` en el fichero de construcción).
4. **Una regla que no se pone:** `-keep` de `Resiliencia`. No se usa por reflexión y conservarla escribiría su nombre en claro en el artefacto.

R8 aplicó **118 reglas `-keep`** según `configuration.txt`: las nuestras más las
que traen dentro las bibliotecas (`META-INF/proguard/`) y las de la plataforma.
Para saber qué se ha conservado, un auditor no puede fiarse de nuestro fichero:
tiene que leer `configuration.txt` y `seeds.txt`.

**Lo que la ofuscación no hace.** Renombra identificadores, no cifra. Buscando
las mismas cadenas en los dos artefactos decompilados
(`grep -rnE "10\.0\.2\.2|appsegura|Iniciar"`):

- `https://10.0.2.2:8080/` aparece en los dos; en el reducido, dentro de `MainActivity.java`, porque R8 ha incorporado `ClienteRed` ahí (`ClienteRed -> R8$$REMOVED$$CLASS$$851`).
- `appsegura://detalle/{id}` (grafo de navegación) y la expresión regular del QR aparecen en los dos; en el reducido, en `defpackage/b3.java` y `defpackage/xl0.java`.
- «Iniciar» no aparece en ninguno de los dos: nuestro botón dice «Entrar». Buscando «Entrar», sale en los dos. Los textos de la interfaz siguen enteros y con tildes (por ejemplo «Registro no válido» y «Escanear QR»).

Con el modelo legible, la dirección del servidor, la ruta del enlace profundo y
los textos de la interfaz, ofuscar añade, a nuestro juicio, de minutos a una hora
de trabajo a quien ya sabe usar jadx: no protege nada que esté en el artefacto.

**Dependencias.** La aplicación declara 24 dependencias y en el artefacto de
publicación se resuelven 178 módulos distintos, todos con versión fija (la
búsqueda de `+`, `latest.release` y rangos en `gradle/libs.versions.toml` sale
vacía). Las que no elegimos directamente son 155, y la que nos ha hecho mirar
dos veces es `androidx.media3:media3-common`: entra con el lector QR a través de
`camera-view` → `camera-video` y añadía `ACCESS_NETWORK_STATE` sin que ninguna
línea nuestra lo usara; se ha retirado (4.3). `profileinstaller`, que añade el receptor exportado de 4.2,
es el mismo hallazgo visto desde el manifiesto. Detalle en
[inventario_dependencias.md](inventario_dependencias.md).

### 4.7 Medida de resiliencia: comprobación de firma

`Resiliencia.kt` (material `ComprobarFirma.kt`), llamada en la primera línea de
`MainActivity.onCreate`. Calcula el SHA-256 del certificado con el que está
firmado el artefacto en ejecución y lo compara con `FIRMA_ESPERADA`. **Solo
registra, no bloquea.**

- **Contra quién protege.** Contra quien coge el `.apk`, lo modifica (quita el anclaje, reactiva registros, cambia el servidor) y lo redistribuye: al volver a firmarlo sin nuestra clave, la firma cambia.
- **Validación.** En la release, «Firma correcta». En la variante de depuración, firmada con otra clave, «FIRMA DISTINTA DE LA ESPERADA» con los dos resúmenes. Las dos lecturas junto con la línea `START` de `ActivityTaskManager`.
- **Cuánto cuesta eludirla.** Como solo registra, un artefacto refirmado funciona igual: la comprobación se elude sin tocarla, como hemos visto instalando la variante de depuración. Hacerlo con intención también es rápido. Lo hemos medido sobre la release: `apktool d`, `grep RESILIENCIA` en el smali (sale en `MainActivity.smali`, con el resumen esperado en una `const-string`), sustituir ese resumen por el de una clave nueva, `apktool b`, `zipalign` y `apksigner sign`. Al abrir el APK modificado, firmado con la otra clave, el registro dice «Firma correcta». **Medido: 41 segundos de reloj** desde el APK original hasta esa línea, con el procedimiento ya conocido y escrito en un guion. Quien lo haga por primera vez a mano necesita además decompilar y buscar, y estimamos de 10 a 20 minutos.
- **Por qué es tan fácil de encontrar.** R8 ha incorporado `Resiliencia` dentro de `MainActivity` (`Resiliencia -> R8$$REMOVED$$CLASS$$850`), que es justo la clase que conserva su nombre. Ahí están en claro la etiqueta `RESILIENCIA`, los mensajes y el resumen esperado: buscar «RESILIENCIA» o «FIRMA» en jadx lleva directamente a ella.
- **Lo que regala.** Escribe con `Log` en publicación, a propósito, para poder observarla. A cambio, el registro del terminal anuncia que la medida existe, su etiqueta y, cuando falla, los dos resúmenes que compara. Lo aceptamos porque el resumen del certificado es público (lo da `apksigner` a cualquiera con el APK) y la medida no protege ningún secreto.
- **Qué pasa si alguien la elude.** Nada más: no hay ningún dato que dependa de ella. Descarta al atacante perezoso y deja rastro en el registro si se reempaqueta sin cuidado; no es una barrera. La protección real del canal y de los datos son el anclaje (apartado 3) y el cifrado ligado a la huella (apartado 2), que un artefacto modificado no hereda: la clave del Keystore no sale del terminal original.
- **Límite para la consolidación.** `FIRMA_ESPERADA` es hoy el resumen del certificado de `claves-practica.jks`. Al firmar con la clave del grupo hay que cambiarlo, o dirá siempre «distinta».

---

## 5. Riesgos asumidos

> Se amplía a lo largo del bloque. Cada riesgo dice qué queda expuesto y por qué se acepta.

1. **La biometría autentica a quien tiene una huella registrada en el terminal, no a un vigilante concreto.** Si varios guardias registran su huella en el mismo terminal de garita, cualquiera de ellos puede desbloquear la sesión guardada de otro. Lo mitiga el borrado al cerrar sesión, pero no si alguien deja la sesión abierta.
2. **Los secretos están en memoria mientras la sesión está abierta.** Un adversario con root y la aplicación desbloqueada puede leerlos. Defenderse de eso exige medidas del sistema, no de la aplicación.
3. **Basta un toque al abrir la aplicación.** Una vez desbloqueada, la sesión sigue abierta hasta que se cierra o muere el proceso; el botón de inicio no la cierra.
4. **El borrado de ficheros no es seguro a nivel físico**, aunque lo borrado ya estaba cifrado.
5. **No se ha comprobado si la clave está respaldada por hardware.**
6. **El servidor no comprueba la autorización.** `GET /api/elementos/{id}` devuelve registros de otros vigilantes y `GET /api/admin/usuarios` no comprueba el rol. Además guarda las contraseñas sin resumen ni sal. Es el backend común de la asignatura y no se ha modificado; la aplicación no puede compensarlo.
7. **El contenido de un QR lo escribe cualquiera.** El permiso de cámara ya está justificado: en P3.3 se implementó el lector de credenciales (4.3). Quien imprima un QR y lo ponga delante del terminal solo consigue abrir el detalle de un identificador válido, igual que con el enlace profundo (4.4); todo lo demás se descarta sin mostrarlo. El permiso `ACCESS_NETWORK_STATE` que traía CameraX por `media3-common` se ha retirado (4.3).
8. **La ofuscación no oculta lo esencial.** El modelo de datos, la dirección del servidor, la ruta del enlace profundo, los textos de la interfaz y la medida de resiliencia se leen en el artefacto reducido (4.6 y 4.7). Se acepta porque ningún secreto depende de que no se lean.
9. **`FLAG_SECURE` no protege de todo.** Lista y detalle no salen en recientes ni en capturas, pero se pueden fotografiar con otro teléfono y un servicio de accesibilidad lee el texto sin pasar por la imagen.
10. **Portapapeles: no aplica hoy.** Ningún texto de la aplicación se puede seleccionar ni copiar, y el campo de contraseña no deja copiar ni cortar (4.5). El riesgo aparecería si alguien añade un `SelectionContainer` o un botón de copiar en la lista o el detalle: cualquier aplicación en primer plano o el teclado podrían leer lo copiado. Una funcionalidad así tendría que marcar el contenido como sensible (`EXTRA_IS_SENSITIVE`) o no existir.
11. **Notificaciones: no aplica hoy.** La aplicación no publica notificaciones ni declara `POST_NOTIFICATIONS` (4.5). Si se añadieran, por ejemplo para avisar de una entrada, no podrían llevar el nombre ni la hora en la pantalla de bloqueo (`VISIBILITY_PRIVATE` o `SECRET`), y cualquier `PendingIntent` tendría que ser inmutable y con destino explícito.
