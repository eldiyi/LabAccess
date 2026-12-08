# Documento de diseño de seguridad · LabAccess

| | |
|---|---|
| **Aplicación** | LabAccess, control de acceso a salas críticas (`es.uma.seguridad.labaccess`) |
| **Equipo** | Jorge Manuel Gutiérrez Melgar, Ignacio Ferrer Téllez, Eduardo Jiliberto Cañizal y Pablo Cervantes Pardo |
| **Estado** | Cerrado al terminar P3.3 (8 de diciembre de 2026): los cinco apartados completos, con la lista de verificación en 4.1 |
| **Lector previsto** | Un grupo auditor que no conoce al equipo y no puede preguntarle |

Este documento describe qué protege LabAccess, de quién, con qué medidas y qué
se ha decidido no proteger. Sustituye al [documento de alcance](Documento_de_Alcance.md)
del Bloque II, que se conserva como entregable de aquel bloque. El
[inventario de datos sensibles](inventario_datos_sensibles.md) es la tabla de
referencia de los datos y se mantiene al día con este documento.

---

## 1. La aplicación y su modelo de amenazas

> Revisado al añadir el fichaje con QR, después de P3.3.

### 1.1 Qué hace hoy la aplicación

El personal de seguridad de un laboratorio la usa en los terminales de los
puntos de paso. El vigilante inicia sesión con su usuario y contraseña, consulta
el listado de registros de acceso a la sala (quién entró, con qué detalle y a qué
hora) y abre el detalle de cada uno. Desde el fichaje con QR, además **registra
las entradas y salidas**: escanea la credencial del empleado, la aplicación le
enseña quién es y, cuando el vigilante lo confirma, el servidor anota la entrada
o la salida.

Lo que **existe** hoy, para no confundir al lector con lo previsto:

- La identidad la valida el backend del grupo, derivado del común de la asignatura. No hay integración con un directorio corporativo.
- Los registros se leen del servidor y se guardan en una copia local cifrada que vive lo mismo que la sesión.
- La credencial del empleado es un QR con su código y nada más (`appsegura://credencial/E` y seis cifras). La aplicación lo valida, pide al servidor el nombre, el departamento y si está autorizado, y no ficha nada sin la confirmación del vigilante (4.4). El QR ya no abre el detalle; el enlace profundo `appsegura://detalle/{id}` sigue como estaba.
- **El servidor decide** si el fichaje es una entrada o una salida y pone la hora. El vigilante que ficha sale del token, nunca de lo que envía la aplicación.
- **Hay cola de fichajes sin conexión.** Sin red no se puede consultar quién es el dueño de la credencial; si el vigilante conoce a la persona, puede guardar el fichaje igualmente. Se guarda cifrado en la misma base de la sesión, separado por vigilante, y se envía al volver a la lista con la hora del terminal; el servidor lo marca como diferido. La cola vive lo mismo que la sesión: al cerrarla se borra, y la aplicación avisa antes si quedan fichajes sin enviar. Tras un 401 la aplicación vuelve al login sin cerrar la sesión local, y si entra el mismo vigilante sus pendientes pasan a la sesión nueva (2.3 y 2.5).
- No hay claves de apertura ni comunicación con cerraduras: fichar no abre ninguna puerta.

### 1.2 Activos

| Activo | Por qué importa |
|---|---|
| Token de sesión del vigilante | Quien lo tenga actúa como ese vigilante ante el servidor hasta que caduque |
| Contraseña del vigilante | Da sesiones nuevas, y es probable que se reutilice en otros sistemas |
| Registros de acceso | Dicen quién entra en una sala crítica y a qué hora: sirven para ocultar una entrada o planear una |
| Fichajes, enviados y pendientes | Son la prueba de quién estaba dentro y desde cuándo. Uno falso o borrado da una coartada o esconde una presencia |
| Datos de empleado (código, nombre, departamento, autorización, si está dentro) | Dicen quién puede entrar y quién está dentro ahora mismo |
| Credencial QR del empleado | Quien la presenta ficha como ese empleado: el QR no lleva nada que lo ate a la persona |
| Identidad, nombre y rol del vigilante | Permiten saber quién está de guardia y suplantarlo |
| Metadatos de uso | Revelan horarios y turnos |

### 1.3 Adversarios considerados

1. **Quien tiene el terminal en la mano.** El compañero del relevo o alguien que lo encuentra en la garita, desbloqueado o no, con adb si la depuración está activa.
2. **Una aplicación maliciosa en el mismo terminal**, sin permisos especiales.
3. **Un proceso con privilegios totales** (root) en el terminal.
4. **Alguien conectado a la red del laboratorio**, que escucha o se interpone en el tráfico.
5. **Un vigilante legítimo que quiere ver lo que no le corresponde**, con su propio token y la API del servidor.
6. **Quien se presenta con la credencial de otro.** Basta una foto o una fotocopia del QR: el código no es secreto y se puede reutilizar. Busca entrar como un empleado autorizado o dejar constancia de que otro estaba dentro.
7. **Quien quiere fichajes falsos o con la hora cambiada.** Un vigilante o quien tenga el terminal puede cortar la red, cambiar la hora del terminal y fichar: el fichaje se queda en la cola con esa hora y se envía después. También puede llamar a `POST /api/fichajes` con su token y una `hora_local` inventada, sin pasar por la aplicación.

### 1.4 Adversarios descartados

> Revisado en P3.3: se mantienen los tres, con lo que el endurecimiento ha cambiado de cada uno.

- **Ataques de hardware al terminal** (extracción del chip, canales laterales contra el TEE): exceden lo que se puede defender desde la aplicación. Además no se ha comprobado si la clave está respaldada por hardware (riesgo 5).
- **Compromiso del servidor o de su base de datos**: el backend es el común de la asignatura con las dos rutas del fichaje añadidas por el grupo (3.2), y no es objeto de este proyecto. Sus fallos conocidos se declaran en el apartado 5 (riesgo 6).
- **Cadena de suministro de la tienda, del sistema operativo y de las bibliotecas**: se confía en la firma del sistema y en el código de las dependencias, que se ejecuta con los permisos de la aplicación. No se audita su código, pero sí se ha acotado: todas con versión fija, inventariadas (24 declaradas, 178 resueltas) y revisadas las que añaden superficie, como el receptor de `profileinstaller` y el permiso que trae `media3-common` ([inventario_dependencias.md](inventario_dependencias.md) y 4.6). El lector QR usa ZXing en lugar de ML Kit para no sumar servicios de Google con red.

El adversario con root (1.3, número 3) sigue considerado, pero el endurecimiento
no lo frena: la medida de resiliencia solo registra (4.7) y quien controla el
terminal puede leer la memoria del proceso (riesgo 2). Lo que se le exige es la
huella para abrir la clave del Keystore.

Contra los dos adversarios nuevos (6 y 7), la aplicación no puede comprobar que
la persona es la de la credencial ni que la hora del terminal es la buena. Lo que
se hace es que el vigilante confirme con la persona delante y vea su nombre y su
departamento (sin red no los ve y responde él de conocer a la persona), que el
servidor compruebe la autorización y ponga la hora de los
fichajes en línea, que los enviados desde la cola lleguen marcados como diferidos
y que cada fichaje quede a nombre del vigilante del token. Lo que queda abierto se
declara en el apartado 5.

### 1.5 Diagramas del modelo de amenazas

Los dos diagramas resumen este apartado junto con el 5. Son la versión para el
documento de los que el grupo mantiene en Mermaid en
[diagramas_labaccess.md](diagramas_labaccess.md), con el mismo contenido; ese
fichero tiene además el modelo de dominio, el de datos y los casos de uso.

![Modelo de amenazas: flujo de datos y fronteras de confianza](diagramas/modelo_amenazas.svg)

*Figura 1. Flujo de datos con sus cuatro fronteras de confianza. Cada caja dice
qué adversario la amenaza (A1 a A7, numerados como en 1.3) y con qué riesgo del
apartado 5 se relaciona.*

![Casos de desuso: ataques, usos amenazados y controles](diagramas/casos_desuso.svg)

*Figura 2. Casos de desuso: qué ataque amenaza cada uso de la aplicación y qué
control lo frena, con su estado.*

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
| Fichajes hechos sin red (código de credencial y hora del terminal) | La misma base, tabla `fichajes_pendientes` | Igual que los registros: misma base, misma contraseña |
| Contraseña del vigilante | No se guarda | — |
| Nombre, departamento y autorización del empleado | No se guardan: solo se muestran tras consultarlos al servidor | — |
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

**Fichajes pendientes.** Si al fichar no hay red, el fichaje se guarda en
`fichajes_pendientes` (`datos/ColaFichajes.kt`, `ColaFichajesRoom`) con lo mínimo
para reenviarlo: vigilante, código de credencial (`E` y seis cifras) y hora del
terminal. Ni el nombre del empleado ni el token. No se añade ninguna clave ni
fichero: la tabla hereda la protección y el ciclo de vida de la base.

- Solo se puede encolar con la sesión desbloqueada. Si la base no está abierta,
  `encolar` falla en lugar de fingir que guarda, y el repositorio responde con
  un error, nunca con «pendiente».
- Cada consulta filtra por vigilante: los pendientes de uno no se envían nunca
  con el token de otro.
- Solo se encola cuando la petición no ha podido salir (sin red). Un fallo de
  TLS (certificado no anclado) no se encola nunca, y un tiempo de espera
  agotado tampoco: la petición pudo llegar y registrarse, y reenviarla después
  la contaría dos veces, porque el servidor alterna entrada y salida. En ese
  caso la pantalla da un error y «Reintentar» vuelve a consultar al empleado
  antes de ofrecer el botón, así que el vigilante ve si ya consta dentro.
- Un fichaje sale de la cola cuando el servidor lo acepta (201) o lo rechaza
  (400, 403 o 404). Con 401, error del servidor o sin red se queda. Si el
  servidor lo acepta pero no se puede quitar de la cola, el envío se detiene
  ahí y no sigue con los demás (riesgo 15).
- La hora del terminal es solo un dato declarado. La que cuenta la pone el
  servidor al recibirlo (`hora_recepcion`), que guarda también la declarada y lo
  marca como diferido.
- **Tras un 401**, si vuelve a entrar el mismo vigilante, sus pendientes pasan a
  la base nueva: `SesionLocal` los lee de la base anterior antes de borrarla
  (la contraseña de SQLCipher cambia en cada sesión), los guarda en memoria y la
  cola los escribe en la base nueva la primera vez que la usa ese vigilante. Si
  esa escritura falla, vuelven a memoria y se intenta de nuevo en el siguiente
  uso. Si entra otro, se borran con la base anterior.
- **Al cerrar sesión** la aplicación avisa si hay pendientes. Si el vigilante sale
  igualmente, se borran con todo lo demás: no queda nada huérfano ni en claro
  esperando a una sesión que quizá no vuelva.

La base pasa a la versión 2 de Room con migración destructiva: es una caché que
ya se borra en cada sesión y una base de la versión 1 no se podría abrir con la
contraseña nueva.

### 2.4 Registros del sistema y copias de seguridad

- El interceptor de OkHttp registra solo método, ruta, código y tamaño en depuración (`BASIC`) y nada en publicación (`NONE`).
- `RespuestaLogin.toString()` oculta el token y el repositorio ya no registra la respuesta del inicio de sesión.
- `android:allowBackup="false"`, y `backup_rules.xml` y `data_extraction_rules.xml` excluyen todo en copia en la nube y en transferencia entre dispositivos.

### 2.5 Casos que no son el camino feliz

| Situación | Comportamiento |
|---|---|
| Se registra una huella nueva con sesión guardada | La clave queda invalidada. Se borran sesión, base de datos y clave, y se vuelve al acceso. El aviso «La sesión guardada ya no se puede recuperar» no sale en el acceso, sino después, al proteger la sesión nueva: es un fallo de interfaz conocido, que no cambia lo que se borra |
| Se registra una huella nueva sin sesión guardada | Al proteger la siguiente sesión se detecta la clave invalidada, se destruye y se crea otra |
| Se retira el bloqueo de pantalla | El sistema destruye la clave: igual que el caso anterior |
| Terminal sin huella ni bloqueo | La aplicación se niega a guardar la sesión y lo avisa, en lugar de cerrarse o guardar sin cifrar. «Cancelar y volver al acceso» borra la sesión recién iniciada y vuelve al acceso |
| Se cancela el diálogo al desbloquear | Se queda en la puerta con un aviso, sin mostrar datos |
| Se cancela el diálogo al proteger la sesión | La sesión sigue solo en memoria y la interfaz no se muestra. Se puede reintentar o volver al acceso, que la borra. Si muere el proceso no queda nada en disco |
| Falla el cifrado después de una huella correcta | Se avisa y la sesión sigue pendiente de proteger, sin cerrar la aplicación ni guardar nada |
| El paquete cifrado se ha manipulado | GCM lo detecta: se descarta todo y se vuelve a pedir el acceso |
| Sin red (o error del servidor) al cargar la lista | Se muestra la copia local cifrada de este vigilante con el aviso «Sin conexión con el servidor. Se muestran los datos guardados en este terminal, que pueden no estar al día», para que no se tome por el estado actual |
| Sin red al abrir un registro | Se muestra desde la copia local cifrada, con el mismo aviso que la lista, y solo si es de este vigilante |
| Fallo TLS o de anclaje (`SSLException`) | «La conexión con el servidor no es segura». No se muestra la copia local ni se encola ningún fichaje: puede haber alguien en medio (3.2) |
| Sesión caducada (401) en el detalle | Se vuelve al acceso sin cerrar la sesión local, como en la lista y en la credencial |
| Fichaje sin red con la sesión bloqueada | No se encola: la cola falla y se muestra un error. Nada se guarda sin cifrar |
| Se agota el tiempo de espera al fichar | No se encola, porque pudo registrarse. Se muestra un error y «Reintentar» vuelve a consultar al empleado: el botón dice ENTRADA o SALIDA según lo que tenga el servidor |
| Falla la escritura de los pendientes traspasados tras un 401 | Vuelven a memoria y se escriben en el siguiente uso de la cola |
| El servidor acepta un pendiente y no se puede quitar de la cola | El envío se detiene ahí. Se reenviaría en la siguiente sincronización (riesgo 15) |
| Salir con fichajes pendientes | Aviso antes de salir. Si se confirma, se borran con la base |
| 401 con pendientes y vuelve a entrar el mismo vigilante | Pasan a la base nueva y se envían en esa sesión |
| 401 con pendientes y entra otro vigilante | Se borran con la base anterior. Nunca se envían con el token de otro |
| El proceso muere tras el 401, antes de volver a entrar | Siguen en la base anterior, que no se ha tocado. Al entrar de nuevo el mismo vigilante se traspasan |
| El proceso muere tras volver a entrar y antes de usar la cola | Se pierden: solo estaban en memoria y la base anterior ya se ha borrado |
| Se invalida la clave con pendientes | Se pierden con la base, igual que los registros |

Si la clave se invalida se pierde la copia local de registros, que también está
en el servidor, y los fichajes que no se hubieran enviado. Es el precio de que no
queden datos que nadie pueda abrir: el vigilante debe repetir esos fichajes.

### 2.6 Antes y después

| Dato | Antes de P3.1 | Después de P3.1 | Qué sigue sin proteger |
|---|---|---|---|
| Token de sesión | En claro en `sesion.xml` | AES-256-GCM con clave del Keystore ligada a la huella | En memoria mientras la sesión está abierta. Viaja por la red (apartado 3) |
| Usuario del vigilante | En claro en `sesion.xml` y en la base de datos | Dentro del paquete cifrado y en la base de datos cifrada | En memoria. Se sabe que hay sesión guardada porque el campo `datos` existe |
| Registros de acceso | SQLite legible | SQLCipher, borrados al cerrar sesión | En memoria y en pantalla con la sesión abierta. El borrado no es seguro en la memoria flash |
| Contraseña de la base de datos | No existía | 32 bytes aleatorios dentro del paquete cifrado | En memoria mientras la sesión está abierta |
| Fichajes sin red | No existían | SQLCipher en `fichajes_pendientes`, separados por vigilante y borrados con la base | En memoria durante el traspaso tras un 401. La hora del terminal la puede falsear quien lo controle: el servidor pone la suya |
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

Comprobado también con la cola de fichajes sin red, con la variante de
depuración de `feature/qr-register` en el emulador del grupo auditor
(`LabAccess_Auditor_API36`, con `adb root`). Después de entrar como `ana`,
cortar la red (modo avión), leer con la cámara el QR de `E000101` y pulsar
«Guardar fichaje sin conexión», la lista marca «1 fichaje pendiente de enviar»:

- `labaccess.db` sigue sin empezar por `SQLite format 3` y `sqlite3` responde
  «file is not a database». Ni en ella ni en `-wal`, `-shm` o `sesion.xml`
  aparecen el código `E000101`, el usuario, el nombre de la tabla, `hora_local`
  ni la fecha, ni en UTF-8 ni en UTF-16.
- Al volver la red, «Recargar» envía el pendiente: el servidor responde 201, la
  lista muestra «Entrada · E000101 (diferido, hora local: …)» y el contador
  desaparece.
- En el `logcat` el código solo aparece en las líneas del interceptor de OkHttp
  (la ruta `GET /api/empleados/E000101`), que en publicación no se añade (2.4).

La última comprobación, el 8 de diciembre sobre `fix/auditoria-cierre`, repite
en el emulador con `adb root` el fichaje sin red y su cifrado en disco, el
traspaso de los pendientes tras un 401, el aviso y el borrado al salir, y la
invalidación de la clave al registrar una huella nueva. Las cinco pruebas se
superaron. El registro, con capturas, está en
[pruebas/Pruebas_almacenamiento.md](pruebas/Pruebas_almacenamiento.md).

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

Los endpoints añadidos para el fichaje con QR pasan por el mismo cliente
(`datos/ApiServicio.kt`, `ClienteRed`) y la misma política HTTPS anclada a
`https://10.0.2.2:8080/`, sin modificar los pines ni `network_security_config.xml`:

- **`GET /api/empleados/{codigo}`**: consulta los datos de la credencial (`nombre`, `departamento`, `autorizado`, `dentro`). Exige `Authorization: Bearer <token>`, valida en el servidor el formato `^E[0-9]{6}$` y devuelve errores genéricos (`404` tanto si el código no existe como si el formato no es válido).
- **`POST /api/fichajes`**: registra la entrada o la salida (`{"codigo", "hora_local"}`). Exige `Authorization: Bearer <token>`, deriva el vigilante exclusivamente del token, comprueba `autorizado` (`403` si no procede), decide `ENTRADA` o `SALIDA` y asigna la hora del servidor; cuando llega `hora_local` desde la cola sin red, marca el fichaje como diferido y conserva `hora_recepcion`.
- **Fallo de anclaje frente a falta de red:** en `datos/Repositorio.kt`, una `SSLException` (certificado no anclado o error TLS) se trata aparte de una caída de red (`IOException`). El vigilante ve «La conexión con el servidor no es segura» (`MotivoError.ConexionNoSegura`), no «no se ha podido conectar»; la lista y el detalle no recurren a la copia local, para que no parezca que todo va bien; y no se encola nunca como fichaje pendiente. Comprobado en el emulador con la release y un certificado firmado por nuestra autoridad pero con otra clave: aviso de conexión no segura, ningún dato en pantalla y ninguna petición registrada en el servidor. Un tiempo de espera agotado (`SocketTimeoutException`) tampoco se encola, porque el servidor pudo haberlo registrado (2.3).

### 3.3 Decisión sobre el anclaje en producción

Aplicamos anclaje en producción. Por el canal viajan las credenciales de los
vigilantes y el registro de quién entra en una sala crítica: un intermediario
que los lea puede suplantar a un vigilante o planear una entrada. El riesgo
habitual del anclaje, dejar sin servicio a los usuarios cuando cambia el
certificado, aquí es menor: la misma organización administra el servidor y la
aplicación, los terminales son corporativos y se actualizan de forma gestionada,
y el certificado no cambia por sorpresa porque lo emite una autoridad propia.
Para no depender de una versión de emergencia, el anclaje lleva un segundo
resumen de reserva y una caducidad. El coste lo asumimos: cada cambio de
certificado obliga a publicar antes una versión de la aplicación con el resumen
nuevo, con la antelación del procedimiento de 3.4. Anclamos la clave pública de
la hoja y no la de la autoridad, porque así un certificado firmado por nuestra
autoridad pero con otra clave tampoco pasa.

### 3.4 Procedimiento de rotación

| | |
|---|---|
| **Dominio anclado** | `10.0.2.2` |
| **Caducidad declarada** | 30 de junio de 2027 |
| **Responsable del certificado del servidor** | Administrador del servidor del laboratorio (equipo de servidor) |
| **Responsable de publicar la aplicación** | Responsable de publicación de LabAccess (equipo de aplicación) |

Los responsables son papeles de la organización que despliega LabAccess, no
personas: el procedimiento sigue valiendo aunque cambie quién ocupa cada uno.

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
| Datos de empleado (`GET /api/empleados/{codigo}`) | No existían | Cifrados en el mismo canal HTTPS anclado con token `Bearer` | Quien modifique la aplicación o controle el terminal, o cualquier vigilante con token válido que conozca el código |
| Fichajes (`POST /api/fichajes`) | No existían | Cifrados en el mismo canal HTTPS anclado; vigilante derivado del token y hora fijada en el servidor | Quien controle el terminal puede alterar `hora_local` en un fichaje diferido (el servidor registra `hora_recepcion` y lo marca como diferido) o reutilizar un QR copiado (apartado 5) |
| Metadatos de la conexión | Visibles: ruta, tamaños y horarios | Se ocultan rutas y contenido | Dirección del servidor, tamaño y momento de cada petición |
| Autorización del servidor | Sin comprobar la propiedad | Igual en los endpoints heredados; `POST /api/fichajes` sí exige `autorizado` y deriva el vigilante del token | El servidor sigue entregando registros ajenos en `GET /api/elementos/{id}` a cualquier token válido: cifrar el canal no lo toca (apartado 5) |

### 3.6 Lo que el canal no protege

- **La autorización del servidor.** `GET /api/elementos/{id}` devuelve registros de otros vigilantes y `GET /api/admin/usuarios` no comprueba el rol. Quien tenga un token válido lo consigue por un canal perfectamente cifrado.
- **El propio terminal.** El anclaje impide la intercepción con un proxy, pero no el análisis de quien controla el dispositivo: puede modificar la aplicación, leer su memoria o declarar una `hora_local` manipulada en un fichaje diferido (por eso el servidor conserva su propia `hora_recepcion` y lo marca como diferido).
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

> Parte individual de P3.3 (rama `feature/p3.3-pcp`), con las cifras medidas de
> nuevo el 8 de diciembre de 2026 sobre la release con el fichaje con QR (rama
> `docs/cierre-documento`). Esa release se firmó para medir con una clave de
> prueba que no es la del grupo: el tamaño, las clases y los tiempos no dependen
> de la clave. El artefacto entregado se firma con la clave del grupo, y lo único
> que cambia es el resumen de `FIRMA_ESPERADA` (4.7). La custodia de esa clave
> está en 4.8.

### 4.1 Lista de verificación

| Punto | Estado | Justificación o riesgo asumido |
|---|---|---|
| El artefacto se firma con la clave del grupo, no con la de depuración | Cumplido | Se firma con `claves-grupo.jks` (alias `grupo`, certificado `CN=LabAccess, OU=Grupo LabAccess SEM`, que no nombra a ninguna persona) mediante la configuración `publicacion`, que lee `claves.properties`. Los dos ficheros están fuera de git. Sin ellos, la release se construye sin firmar. Custodia en 4.8 |
| El artefacto publicado no declara `android:debuggable` | Cumplido | El manifiesto fusionado de `release` no lo lleva. Se confirma desde dentro: la medida del apartado 4.7 distingue la release de la variante de depuración |
| El artefacto publicado no lleva anclas de confianza de laboratorio | Cumplido | Ver 3.1: la release solo confía en las autoridades del sistema; `cert_laboratorio.pem` y `<debug-overrides>` viven en `src/debug` |
| Ningún componente innecesario está exportado | Cumplido | Exportados: `MainActivity` (lanzador y enlace profundo, necesarios) y `ProfileInstallReceiver`, que trae `profileinstaller` y exige el permiso `DUMP`, que solo tienen el shell y el sistema. El resto (`InitializationProvider`, `MetadataHolderService` de CameraX, `MultiInstanceInvalidationService` de Room) lleva `exported="false"`. Ver 4.2 |
| Cada permiso tiene justificación en una frase | Cumplido | Ver 4.3. `ACCESS_NETWORK_STATE`, que entraba con CameraX a través de `media3-common` sin uso nuestro, se retira con `tools:node="remove"`. Comprobado en el emulador con la release, que no declara el permiso (`aapt2 dump permissions`): el lector abre la cámara, lee la credencial `E000102` y rechaza un QR ajeno |
| El manifiesto fusionado del artefacto se ha revisado entero | Cumplido | `app/build/intermediates/merged_manifest/release/.../AndroidManifest.xml` con `manifest-merger-release-report.txt` para saber de dónde viene cada línea |
| Las entradas por Intent y enlace profundo se validan y se han probado con datos anómalos | Cumplido | `ui/EntradaExterna.kt` es el único sitio que decide qué es válido: el identificador del enlace profundo, el código de empleado del QR y el de la ruta interna de la credencial. 7 pruebas unitarias (`EntradaExternaTest.kt`) y dos rondas de enlaces anómalos en el emulador sin ningún cierre. Ver 4.4 |
| Ningún componente reenvía Intents sin comprobar destino | Cumplido | La aplicación no reenvía ningún Intent recibido. El único que crea es `ACTION_APPLICATION_DETAILS_SETTINGS` con `package:` de la propia aplicación (lector QR, si el permiso se denegó para siempre). El QR no lanza Intents: navega dentro del grafo |
| Los testigos de acción son inmutables y con destino explícito | No aplica | No hay ningún `PendingIntent` en el código (`grep -rn PendingIntent app/src/main/java` vacío): ni notificaciones, ni alarmas, ni widgets |
| Las copias de seguridad están controladas, en las dos versiones de las reglas | Cumplido | `allowBackup="false"` y todo excluido en `data_extraction_rules.xml` (Android 12+) y `backup_rules.xml` (11 y anteriores). Ver 2.4 |
| No hay registros con información sensible en la versión publicada | Cumplido, con una excepción declarada | `datos/Registro.kt` solo escribe `d`, `i` y `w` con `BuildConfig.DEBUG`; el interceptor de OkHttp ni se añade en la release y R8 lo elimina (0 apariciones de `HttpLoggingInterceptor` en `mapping.txt`). Comprobado con la release: en el `logcat` de una sesión entera (entrar, leer una credencial, fichar y leer un QR ajeno) no aparecen el usuario, la contraseña, el token, `Authorization`, el código ni el nombre del empleado, ni ninguna ruta de la API. Excepción deliberada: la medida de resiliencia escribe con `Log` en publicación (4.7) |
| Las pantallas sensibles no aparecen en la vista de recientes | Cumplido | La lista y el detalle, las dos pantallas que muestran quién entró y cuándo, y la de la credencial leída con el QR (nombre y departamento del empleado) usan `VentanaSegura()` (`FLAG_SECURE`): no salen en recientes ni admiten capturas (comprobado en el emulador con la release: captura en negro en la lista, en el detalle, al volver a la lista, en la credencial y en la miniatura de recientes). El resto (acceso, puerta biométrica y la vista de la cámara del lector) no muestra datos de terceros y sigue permitiendo capturas. `VentanaSegura` cuenta las pantallas que la piden para que, al pasar de una a otra, la que sale no quite la marca a la que entra |
| El portapapeles y las notificaciones se han revisado, aunque sea para declarar que no aplican | No aplica | Ver 4.5: no hay ninguna API de portapapeles ni de notificaciones, ni `POST_NOTIFICATIONS` en el manifiesto fusionado. La contraseña usa `PasswordVisualTransformation`, que en Compose no deja copiar ni cortar |
| Las dependencias tienen versión fija y están inventariadas | Cumplido | 24 declaradas, 178 módulos en el classpath de publicación, ninguna versión abierta. Inventario en [inventario_dependencias.md](inventario_dependencias.md) y resumen en 4.6 |
| La reducción de código está activa y cada regla de conservación tiene su motivo escrito | Cumplido | R8 activo para toda la aplicación (sin `packageScope`). Tres reglas propias, cada una con su motivo en `app/src/main/keepRules/reglas.keep`; R8 aplicó 118 `-keep` en total. Ver 4.6 |
| La medida de resiliencia está documentada con su límite y con el tiempo medido | Cumplido | Comprobación de firma, validada en positivo y en negativo. Eludida a propósito en unos 90 segundos con apktool y apksigner (4.7) |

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
| `INTERNET` | Nuestro | Hablar con el backend (inicio de sesión, registros, datos de la credencial y fichajes), siempre por HTTPS anclado |
| `CAMERA` | Nuestro | Leer el QR de la credencial del empleado en `ui/PantallaEscaner.kt` para registrar su entrada o su salida. Se pide solo al abrir el lector; si se deniega, el resto funciona y la pantalla lo explica. `uses-feature` con `required="false"`: se instala también en terminales sin cámara |
| `USE_BIOMETRIC` | `androidx.biometric` | El diálogo biométrico que libera la clave del Keystore (apartado 2) |
| `…DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | `androidx.core` | Permiso propio con `protectionLevel="signature"` que AndroidX usa para registrar receptores dinámicos no exportados. Solo lo tienen aplicaciones con nuestra firma |
| `ACCESS_NETWORK_STATE` | `androidx.media3:media3-common`, vía `camera-view` → `camera-video` | **Retirado** con `tools:node="remove"`. Permiso normal (no peligroso) que media3 usa para observar el tipo de red al reproducir; el lector no reproduce vídeo y ninguna línea nuestra lo usa. Comprobado: desaparece del manifiesto fusionado y del paquete instalado, y en el artefacto reducido no queda ninguna llamada a `ConnectivityManager` ni `NetworkTypeObserver` (R8 ya había eliminado ese código). Comprobado en ejecución, con la release y sin el permiso: el lector leyó la credencial `appsegura://credencial/E000102` desde la cámara virtual del emulador, mostró al empleado y registró su entrada (el backend recibió `GET /api/empleados/E000102` y `POST /api/fichajes`), y rechazó un QR ajeno con «Código no reconocido» |
| ~~`USE_FINGERPRINT`~~ | `androidx.biometric` | **Retirado** con `tools:node="remove"`: solo sirve en Android 9 y anteriores, y `minSdk` es 34 |

**Cámara.** Hasta P3.2 la aplicación pedía el permiso de cámara sin que nada la
usara (riesgo 7 del apartado 5). En P3.3 se ha implementado el lector: CameraX
para la vista previa y el análisis de fotogramas y el núcleo de ZXing para
decodificar. Se eligió ZXing y no ML Kit porque es Java puro, sin servicios de
Google ni telemetría, y no abre ninguna conexión propia. El botón de la lista ya
no pide el permiso: lleva al lector, que lo pide solo cuando hace falta. El
contenido del QR se trata como entrada externa (4.4).

### 4.4 Entrada externa: enlace profundo y QR

Hay dos puertas por las que llega un dato escrito por alguien que no es la
aplicación: el enlace profundo `appsegura://detalle/{id}`, que puede invocar
cualquier aplicación del terminal, y el QR, que cualquiera puede imprimir y
poner delante de la cámara de la garita. Las dos pasan por
`ui/EntradaExterna.kt`:

- **Enlace profundo.** `NavType.IntType` ya descarta lo que no es un entero, pero no el rango: `appsegura://detalle/-1` llegaba al servidor. Ahora `idRegistro()` rechaza todo lo que no sea positivo y la pantalla muestra «Registro no válido» sin hacer ninguna petición.
- **QR.** Desde el fichaje con QR, el QR es la credencial de un empleado y solo lleva su código: se acepta solo `appsegura://credencial/` seguido de `E` y 6 cifras, comparado entero, con un máximo de 64 caracteres. Cualquier otra cosa (otra URL, otro esquema, el antiguo enlace del detalle, minúsculas, parámetros, cifras no ASCII) se descarta sin mostrarla ni registrarla, y el QR no lanza ningún Intent: navega dentro de la aplicación a la pantalla de la credencial.
- **Ruta interna de la credencial.** `credencial/{codigo}` no tiene enlace profundo, así que ninguna otra aplicación puede abrir la pantalla de fichaje. Aun así, el código se vuelve a validar al llegar (`codigoEmpleado()`), como el identificador del detalle.

**Un QR válido no ficha nada.** La pantalla de la credencial pregunta al
servidor quién es el dueño del código (nombre, departamento, si puede entrar y
si está dentro) y muestra un botón que dice qué se va a registrar, «Registrar
ENTRADA» o «Registrar SALIDA». El fichaje solo se envía cuando el vigilante lo
confirma, después de comprobar que la persona que tiene delante es la de la
pantalla. Si el servidor dice que no está autorizada, no se ofrece el botón.
Tras registrar, el botón desaparece, de modo que un segundo toque no ficha dos
veces, tampoco si se gira la pantalla: la credencial no se vuelve a consultar al
recrearse la actividad, porque esa consulta borraría «Entrada registrada» y
ofrecería el botón con la acción contraria. Al escanear varias credenciales seguidas, «Volver» desde el lector lleva
siempre a la lista, nunca a la credencial de un empleado anterior: esa pantalla
volvería a consultarlo y ofrecería fichar a alguien que ya no está delante. Sin red no se puede saber quién es: la pantalla lo dice y permite
guardar el fichaje en la cola cifrada para enviarlo después, y entonces es el
servidor quien lo acepta o lo rechaza.

Pruebas: 7 pruebas unitarias en `app/src/test/.../EntradaExternaTest.kt`, todas
correctas: 4 de `EntradaExternaTest` sobre la validación (enlace profundo,
código de empleado de la ruta interna, QR válido y una veintena de QR anómalos)
y 3 de `LectorQrTest`, que generan un QR, lo decodifican con ZXing y lo pasan
por la misma validación. Además, en el emulador las dos rondas de enlaces del
material (un identificador válido, uno inexistente `999999`,
`../../etc/passwd`, `-1` y un número de 20 cifras) sin ningún cierre; el `-1`
ya no aparece en el registro del servidor. Con la release y la cámara virtual del
emulador, 8 de diciembre de 2026: la credencial autorizada ofrece «Registrar
ENTRADA» y el servidor recibe un solo fichaje; la no autorizada no ofrece botón;
`E999999` da «Credencial no reconocida»; y siete QR anómalos (URL ajena, enlace
del detalle, minúsculas, parámetros, cifras árabes, 300 caracteres y espacio
final) dan «Código no reconocido» sin ninguna petición al servidor. El permiso se
comprobó denegado una vez, denegado para siempre («Abrir ajustes») y concedido
desde Ajustes al volver al lector.

Lo que esto **no** hace: decidir si el registro pertenece a este vigilante ni si
el empleado puede entrar. Eso es autorización y vive en el servidor (riesgo 6).

### 4.5 Las cinco fugas que no se cierran cifrando

| Fuga | Estado | Cómo se ha comprobado |
|---|---|---|
| Pantalla: vista de recientes y capturas | Cerrada en la lista, el detalle y la credencial | `VentanaSegura()` pone `FLAG_SECURE` en las dos pantallas con registros y en la de la credencial leída con el QR, y lo quita al salir de la última. En el emulador, con la release, la captura de la credencial y su miniatura en recientes salen en negro |
| Registros de la versión publicada | Cerrada, con la excepción de la medida de resiliencia | `Log.*` sustituido por `Registro.*`; el interceptor de red solo se añade en depuración y no está en el artefacto. El `logcat` de una sesión completa con la release no contiene ningún dato de la sesión ni del empleado (4.1) |
| Copias de seguridad | Cerrada | Apartado 2.4 |
| Portapapeles | No aplica | `grep` de `ClipboardManager`, `setPrimaryClip`, `LocalClipboard` y `SelectionContainer` vacío. Ningún texto de la aplicación se puede seleccionar, y el campo de contraseña usa `PasswordVisualTransformation`, que en Compose desactiva copiar y cortar |
| Notificaciones | No aplica | `grep` de `NotificationManager`, `NotificationCompat` y `PendingIntent` vacío, y el manifiesto fusionado no declara `POST_NOTIFICATIONS`. Si en el futuro se añaden, no pueden llevar datos de registros en la pantalla de bloqueo |

### 4.6 Reducción de código y dependencias

**R8.** En `app/build.gradle.kts` la reducción venía activada pero limitada a las
librerías con `packageScope` (experimental), así que nuestro código no se
reducía. Se quitó esa línea: R8 trabaja ahora sobre toda la aplicación.

| Medida | Sin reducir | Con R8 |
|---|---|---|
| Tamaño del APK firmado | 56,4 MB | 26,3 MB |
| Clases en los `.dex` | 25 009 | 4 488 (4 494 tras los arreglos del cierre) |
| Ficheros `.java` que saca jadx | 11 485 | 4 437 |
| Paquete `es.uma.seguridad.labaccess` legible en jadx | Entero (67 ficheros) | Solo `MainActivity`, `datos/BaseDatos` (y `_Impl`) y `modelo/*`; el resto en `defpackage/` con nombres como `k20` (`ClienteRed`), `nf2` (`Repositorio`), `y20` (`ColaFichajesRoom`) o `nn0` (`EntradaExterna`) |

Medido el 8 de diciembre de 2026 sobre la release con el fichaje con QR. Las dos
columnas salen del mismo código y solo cambia `optimization { enable }` en
`app/build.gradle.kts`, para que la única diferencia sea la optimización. Las
clases se cuentan en la cabecera de cada `.dex` (`class_defs_size`). Los
ficheros, en la salida de `jadx -d`. Tras el P3.3 las cifras eran 56,1 MB y
26,1 MB, y 11 463 y 4 318 ficheros: el fichaje con QR apenas las mueve. Los
arreglos de la revisión final (2.5 y 3.2) dejan el tamaño en 26,3 MB y suman
6 clases; el resto de las cifras no se ha vuelto a medir.

**Reglas de conservación** (`app/src/main/keepRules/reglas.keep`):

1. **Atributos de firma y anotaciones, y `retrofit2.Call` y `Continuation`.** Retrofit construye `ApiServicio` por reflexión leyendo las firmas genéricas de los métodos `suspend`; sin ellas no sabe qué tipo deserializar.
2. **`es.uma.seguridad.labaccess.modelo.**` con sus miembros y su `Companion`.** kotlinx.serialization escribe y lee el JSON por el nombre de cada propiedad: si R8 los renombrase, el JSON dejaría de coincidir con el backend. Consecuencia medida: en `mapping.txt` cada clase del modelo se mapea sobre sí misma, y en jadx `PeticionLogin`, `RespuestaLogin`, `RegistroAcceso`, `RespuestaRegistros`, `Perfil`, `EstadoUi` y `MotivoError` se leen enteras, igual que las del fichaje: `Empleado`, `Fichaje`, `PeticionFichaje` y `ResultadoFichaje`. Es el precio de serializar por nombre.
3. **Subclases de `RoomDatabase` con su constructor.** Room busca la implementación generada por el nombre de la clase más `_Impl`. La regla se queda porque el proyecto usa Room (`datos/BaseDatos.kt` extiende `RoomDatabase`; `room-runtime`, `room-ktx` y `room-compiler` en el fichero de construcción).
4. **Una regla que no se pone:** `-keep` de `Resiliencia`. No se usa por reflexión y conservarla escribiría su nombre en claro en el artefacto.

R8 aplicó **118 reglas `-keep`** según `configuration.txt`: las nuestras más las
que traen dentro las bibliotecas (`META-INF/proguard/`) y las de la plataforma.
Para saber qué se ha conservado, un auditor no puede fiarse de nuestro fichero:
tiene que leer `configuration.txt` y `seeds.txt`.

**Lo que la ofuscación no hace.** Renombra identificadores, no cifra. Buscando
las mismas cadenas en los dos artefactos decompilados
(`grep -rnE "10\.0\.2\.2|appsegura|Iniciar"`):

- `https://10.0.2.2:8080/` aparece en los dos; en el reducido, en `defpackage/x2.java`. `ClienteRed` ya no se incorpora a `MainActivity` como tras el P3.3: se conserva renombrada (`ClienteRed -> k20`).
- `appsegura://detalle/{id}` (grafo de navegación) y la expresión regular de la credencial, `^appsegura://credencial/(E[0-9]{6})$`, aparecen en los dos; en el reducido, en `defpackage/jn.java` y `defpackage/nn0.java`.
- «Iniciar» no aparece en ninguno de los dos: nuestro botón dice «Entrar». Buscando «Entrar», sale en los dos. Los textos de la interfaz siguen enteros y con tildes (por ejemplo «Registro no válido», «Escanear QR» y «Guardar fichaje sin conexión»).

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
[inventario_dependencias.md](inventario_dependencias.md). El fichaje con QR no
ha añadido ninguna dependencia: `gradle/libs.versions.toml` y el bloque de
dependencias de `app/build.gradle.kts` no han cambiado desde el P3.3.

### 4.7 Medida de resiliencia: comprobación de firma

`Resiliencia.kt` (material `ComprobarFirma.kt`), llamada en la primera línea de
`MainActivity.onCreate`. Calcula el SHA-256 del certificado con el que está
firmado el artefacto en ejecución y lo compara con `FIRMA_ESPERADA`. **Solo
registra, no bloquea.**

- **Contra quién protege.** Contra quien coge el `.apk`, lo modifica (quita el anclaje, reactiva registros, cambia el servidor) y lo redistribuye: al volver a firmarlo sin nuestra clave, la firma cambia.
- **Validación.** En la release firmada con la clave que espera, «Firma correcta». En la variante de depuración, firmada con otra clave, «FIRMA DISTINTA DE LA ESPERADA» con los dos resúmenes. Las dos lecturas junto con la línea `START` de `ActivityTaskManager`. Repetido en negativo el 8 de diciembre con la release del fichaje firmada con una clave de prueba: «FIRMA DISTINTA DE LA ESPERADA», la esperada `6feeaefe…` y la real `d7508890…`.
- **Cuánto cuesta eludirla.** Como solo registra, un artefacto refirmado funciona igual: la comprobación se elude sin tocarla, como hemos visto instalando la variante de depuración. Hacerlo con intención también es rápido. Lo hemos medido sobre la release: `apktool d`, `grep RESILIENCIA` en el smali (sale en `MainActivity.smali`, con el resumen esperado en una `const-string`), sustituir ese resumen por el de una clave nueva, `apktool b`, `zipalign` y `apksigner sign`. Al abrir el APK modificado, firmado con la otra clave, el registro dice «Firma correcta». **Medido: 41 segundos de reloj** tras el P3.3, y **91 y 85 segundos** en dos ejecuciones el 8 de diciembre sobre la release con el fichaje, desde el APK original hasta esa línea, con el procedimiento ya conocido y escrito en un guion que incluye instalar y abrir la aplicación. La diferencia está en el equipo y en el emulador, no en la medida: el resumen sigue en la misma `const-string` de `MainActivity.smali`. Quien lo haga por primera vez a mano necesita además decompilar y buscar, y estimamos de 10 a 20 minutos.
- **Por qué es tan fácil de encontrar.** R8 ha incorporado `Resiliencia` dentro de `MainActivity` (`Resiliencia -> R8$$REMOVED$$CLASS$$855`, con `comprobar` y `resumenDeLaFirma` dentro de `onCreate`), que es justo la clase que conserva su nombre. Ahí están en claro la etiqueta `RESILIENCIA`, los mensajes y el resumen esperado: buscar «RESILIENCIA» o «FIRMA» en jadx lleva directamente a ella.
- **Lo que regala.** Escribe con `Log` en publicación, a propósito, para poder observarla. A cambio, el registro del terminal anuncia que la medida existe, su etiqueta y, cuando falla, los dos resúmenes que compara. Lo aceptamos porque el resumen del certificado es público (lo da `apksigner` a cualquiera con el APK) y la medida no protege ningún secreto.
- **Qué pasa si alguien la elude.** Nada más: no hay ningún dato que dependa de ella. Descarta al atacante perezoso y deja rastro en el registro si se reempaqueta sin cuidado; no es una barrera. La protección real del canal y de los datos son el anclaje (apartado 3) y el cifrado ligado a la huella (apartado 2), que un artefacto modificado no hereda: la clave del Keystore no sale del terminal original.
- **Resumen esperado.** `FIRMA_ESPERADA` es el resumen del certificado de la clave del grupo (`cb33d832…8b4aa5`, 4.8). Durante la parte individual era el de `claves-practica.jks`. Si algún día se firma con otra clave, hay que cambiarlo, o dirá siempre «distinta».

### 4.8 Custodia de la clave de firma

El artefacto que se entrega se firma con una sola clave, la del grupo:
almacén `claves-grupo.jks`, alias `grupo`, RSA de 2048 bits y validez de 10
años. Su certificado identifica al grupo y no a ninguno de sus miembros.
Quien tenga el almacén y su contraseña puede publicar una versión que Android
acepte como actualización de la nuestra, y que la comprobación de 4.7 dé por
buena.

| Pregunta | Respuesta |
|---|---|
| **Quién guarda el almacén y dónde** | Jorge Manuel Gutiérrez Melgar, en su equipo, en la raíz del proyecto, donde lo lee `claves.properties`. Los dos ficheros están en `.gitignore` y no se han subido nunca al repositorio. Hay una copia del almacén en una carpeta privada de Google Drive compartida solo con los cuatro miembros del grupo |
| **Qué pasa si esa persona no viene el día de la entrega** | Cualquiera de los otros tres descarga la copia de Drive, escribe su propio `claves.properties` con la contraseña y firma. Todos tienen el almacén y la contraseña, así que la entrega no depende de una sola persona |
| **Dónde está la contraseña** | En el gestor de contraseñas de cada uno de los cuatro. Nunca junto al almacén: ni en la carpeta de Drive ni en el repositorio. Se pasó una sola vez por el chat del grupo y el mensaje se borró después de que los cuatro la guardaran |

El riesgo que queda es el de cualquier secreto compartido: cuatro copias de la
contraseña son cuatro sitios de los que puede salir. Lo aceptamos porque perder
la clave es peor. Sin ella no se puede publicar ninguna actualización de la
aplicación y habría que distribuir otra distinta.

---

## 5. Riesgos asumidos

> Se amplía a lo largo del bloque. Cada riesgo dice qué queda expuesto y por qué se acepta.

1. **La biometría autentica a quien tiene una huella registrada en el terminal, no a un vigilante concreto.** Si varios guardias registran su huella en el mismo terminal de garita, cualquiera de ellos puede desbloquear la sesión guardada de otro. Lo mitiga el borrado al cerrar sesión, pero no si alguien deja la sesión abierta.
2. **Los secretos están en memoria mientras la sesión está abierta.** Un adversario con root y la aplicación desbloqueada puede leerlos. Defenderse de eso exige medidas del sistema, no de la aplicación.
3. **Basta un toque al abrir la aplicación.** Una vez desbloqueada, la sesión sigue abierta hasta que se cierra o muere el proceso; el botón de inicio no la cierra.
4. **El borrado de ficheros no es seguro a nivel físico**, aunque lo borrado ya estaba cifrado.
5. **No se ha comprobado si la clave está respaldada por hardware.**
6. **El servidor no comprueba la autorización.** `GET /api/elementos/{id}` devuelve registros de otros vigilantes y `GET /api/admin/usuarios` no comprueba el rol. Además guarda las contraseñas sin resumen ni sal, los tokens son predecibles (usuario y hora en Base64) y no caducan, no hay límite de intentos y el inicio de sesión dice si el usuario existe. Son debilidades heredadas del backend común, que el grupo no ha tocado: solo ha añadido las dos rutas del fichaje, que sí comprueban el token, el formato y la autorización (3.2). Lo que esas dos rutas tampoco hacen es limitar el número de consultas: con un token válido se puede recorrer `GET /api/empleados/{codigo}` y sacar la lista de empleados con su departamento y si están dentro. La aplicación no puede compensar nada de esto.
7. **El contenido de un QR lo escribe cualquiera.** El permiso de cámara está justificado por el lector de credenciales (4.3). Quien imprima un QR y lo ponga delante del terminal solo consigue que la aplicación pregunte al servidor por un código de empleado con el formato correcto; todo lo demás se descarta sin mostrarlo (4.4). El QR no ficha nada sin que el vigilante lo confirme. El permiso `ACCESS_NETWORK_STATE` que traía CameraX por `media3-common` se ha retirado (4.3).
8. **La ofuscación no oculta lo esencial.** El modelo de datos, la dirección del servidor, la ruta del enlace profundo, los textos de la interfaz y la medida de resiliencia se leen en el artefacto reducido (4.6 y 4.7). Se acepta porque ningún secreto depende de que no se lean.
9. **`FLAG_SECURE` no protege de todo.** Lista y detalle no salen en recientes ni en capturas, pero se pueden fotografiar con otro teléfono y un servicio de accesibilidad lee el texto sin pasar por la imagen.
10. **Portapapeles: no aplica hoy.** Ningún texto de la aplicación se puede seleccionar ni copiar, y el campo de contraseña no deja copiar ni cortar (4.5). El riesgo aparecería si alguien añade un `SelectionContainer` o un botón de copiar en la lista o el detalle: cualquier aplicación en primer plano o el teclado podrían leer lo copiado. Una funcionalidad así tendría que marcar el contenido como sensible (`EXTRA_IS_SENSITIVE`) o no existir.
11. **Notificaciones: no aplica hoy.** La aplicación no publica notificaciones ni declara `POST_NOTIFICATIONS` (4.5). Si se añadieran, por ejemplo para avisar de una entrada, no podrían llevar el nombre ni la hora en la pantalla de bloqueo (`VISIBILITY_PRIVATE` o `SECRET`), y cualquier `PendingIntent` tendría que ser inmutable y con destino explícito.
12. **Una credencial QR se puede fotografiar y reutilizar.** El QR es estático y solo lleva el código del empleado: quien lo copie puede presentarlo como si fuera suyo. Se acepta porque el fichaje no es automático: el vigilante ve en pantalla el nombre y el departamento que da el servidor, y tiene que confirmar con la persona delante. Además, el servidor comprueba que el empleado está autorizado y deja registrado qué vigilante hizo cada fichaje y cuándo. Lo que no cubre es un vigilante que confirme sin mirar; un QR con caducidad o firmado por el servidor lo evitaría, a costa de que la credencial deje de ser una tarjeta impresa.
13. **Los fichajes sin red pueden perderse antes de enviarse.** Viven en la base cifrada de la sesión (2.3), así que se borran con ella: si el vigilante sale con pendientes (la aplicación avisa antes), si se invalida la clave, si tras un 401 entra otro vigilante, o si el proceso muere justo después de volver a entrar y antes de usar la cola. En esos casos el fichaje hay que repetirlo. Se acepta porque la alternativa es guardarlos fuera de la sesión, sin la huella o a nombre de nadie, y que el siguiente turno pueda leerlos o enviarlos con su token. Tras un 401, si vuelve a entrar el mismo vigilante, no se pierden: pasan a su base nueva (2.3 y 2.5). Durante ese traspaso están en memoria, como el resto de secretos de la sesión (riesgo 2).
14. **La hora de un fichaje sin red la declara el terminal.** Quien controle el terminal puede cambiar su reloj. Por eso el servidor guarda su propia hora de recepción, que es la que cuenta, junto a la declarada, y marca el fichaje como diferido: la diferencia entre las dos queda a la vista de quien revise los registros.
15. **Un fichaje pendiente se puede enviar dos veces en un caso concreto.** Si el servidor acepta un pendiente (201) y justo después la base se cierra (salida, 401 o clave invalidada) antes de quitarlo de la cola, se queda en ella y la siguiente sincronización del mismo vigilante lo reenvía. Como el servidor decide entrada o salida según si el empleado está dentro, el segundo envío invierte el estado. La aplicación lo acota: deja de enviar en cuanto no puede quitar uno (2.3). Cerrarlo del todo exige que el servidor reconozca un fichaje repetido, por ejemplo con un identificador único por fichaje, y el servidor no lo hace. Se acepta porque la ventana es de milisegundos y los dos fichajes quedan registrados, con su vigilante y marcados como diferidos, así que la inversión se ve al revisarlos.
