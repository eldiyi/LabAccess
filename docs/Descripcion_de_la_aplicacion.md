# LabAccess · Descripción de la aplicación

| | |
|---|---|
| **Aplicación** | LabAccess, control de acceso a salas críticas |
| **Paquete** | `es.uma.seguridad.labaccess` · versión 1.0 (`versionCode` 1) |
| **Plataforma** | Android 14 o superior (`minSdk` 34, `targetSdk` 36), Kotlin y Jetpack Compose |
| **Equipo** | Jorge Manuel Gutiérrez Melgar, Ignacio Ferrer Téllez, Eduardo Jiliberto Cañizal y Pablo Cervantes Pardo |
| **Lector previsto** | El grupo auditor del Bloque IV, que recibe el APK sin el código |

Este documento explica qué hace LabAccess y cómo está construida, para que
quien la audite sepa qué esperar antes de abrirla. Las decisiones de seguridad,
con su justificación y lo que queda sin proteger, están en el
[documento de diseño de seguridad](Documento_de_Diseno_Seguridad.md). Cómo
arrancar el backend y entrar está en la
[nota de puesta en marcha](Nota_de_puesta_en_marcha.md).

---

## 1. Para qué sirve

El personal de seguridad de un laboratorio usa LabAccess en los terminales de
los puntos de paso de una sala crítica. Con ella el vigilante:

- **inicia sesión** con su usuario y su contraseña;
- **consulta los registros de acceso** a la sala (quién entró, con qué detalle y a qué hora) y abre cada uno;
- **ficha las entradas y salidas** de los empleados leyendo con la cámara el QR de su credencial;
- **sigue fichando sin red**, si conoce a la persona: el fichaje se guarda cifrado y se envía cuando vuelve la conexión.

Lo que **no** hace: no se integra con un directorio corporativo (la identidad la
valida el backend del grupo), no abre puertas ni habla con cerraduras, no
publica notificaciones y no comparte nada con otras aplicaciones.

## 2. Funcionalidades

![Casos de uso de LabAccess](diagramas/casos_uso.svg)

*Figura 1. Casos de uso. El vigilante es el único que usa la aplicación; el
empleado solo presenta su credencial. Lo que va al backend viaja siempre por
HTTPS anclado.*

### 2.1 Acceso y sesión protegida

1. El vigilante escribe su usuario y su contraseña y pulsa «Entrar». El backend devuelve un token de sesión.
2. La aplicación pide la huella para **proteger la sesión**: cifra el token con una clave del Android Keystore que exige la huella en cada uso. Si el terminal no tiene bloqueo de pantalla ni huella, no guarda la sesión y lo explica. «Cancelar y volver al acceso» descarta la sesión recién iniciada.
3. Al volver a abrir la aplicación, pide la huella para **desbloquear la sesión** y entra directamente a la lista. Si se cancela, se queda en la puerta sin mostrar ningún dato.
4. «Salir» cierra la sesión y borra todo lo guardado en el terminal. Si quedan fichajes sin enviar, avisa antes.
5. Si el servidor rechaza el token (401), la aplicación vuelve al acceso sin borrar la sesión local, para no perder los fichajes pendientes de ese vigilante.

### 2.2 Registros de acceso

- La lista muestra los registros del vigilante que ha iniciado sesión: persona, detalle, fecha y número de cada uno, con los fichajes marcados como entrada o salida. «Recargar» la actualiza.
- Al tocar un registro se abre su detalle.
- **Sin conexión**, la lista y el detalle se muestran desde la copia local cifrada con el aviso «Sin conexión con el servidor. Se muestran los datos guardados en este terminal, que pueden no estar al día».
- Si la conexión existe pero **no es segura** (el servidor no presenta el certificado esperado), la aplicación dice «La conexión con el servidor no es segura» y no enseña la copia local.
- Un registro también se puede abrir con el enlace `appsegura://detalle/{id}`, que solo acepta identificadores positivos.

### 2.3 Fichaje con QR

1. «Escanear QR», en la lista, abre el lector. El permiso de cámara se pide solo entonces. Si se deniega, la pantalla lo explica; si se deniega para siempre, ofrece «Abrir ajustes».
2. El lector solo acepta credenciales de LabAccess: `appsegura://credencial/` seguido de `E` y seis cifras. Cualquier otro QR da «Código no reconocido» y no abre nada.
3. Con una credencial válida, la aplicación pregunta al servidor quién es y muestra su nombre, su departamento y si está autorizado.
4. El vigilante comprueba que la persona que tiene delante es la de la pantalla y pulsa «Registrar ENTRADA» o «Registrar SALIDA». El servidor decide cuál toca según si el empleado ya está dentro y pone la hora. Si el empleado no está autorizado, no hay botón.
5. Tras registrar, el botón desaparece. «Escanear otra credencial» vuelve al lector.

### 2.4 Fichaje sin red

- Sin red, la aplicación no puede saber de quién es la credencial y lo dice. Si el vigilante conoce a la persona, «Guardar fichaje sin conexión» lo guarda en la base cifrada, con la hora del terminal.
- La lista indica cuántos fichajes hay pendientes de enviar.
- Al volver a la lista o al pulsar «Recargar» con red, se envían. El servidor los acepta o los rechaza, pone su propia hora de recepción y los marca como diferidos.
- Los fichajes pendientes son de cada vigilante: nunca se envían con el token de otro.

![El fichaje con red y sin red](pruebas/capturas/fichaje_con_y_sin_red.png)

*Figura 2. El fichaje en el emulador. Con red, la aplicación dice quién es (1).
Sin red no sale ningún nombre y se ofrece guardar el fichaje (2), que queda en la
cola (3). Al volver la red llega al servidor marcado como diferido, con la hora
del terminal y la del servidor (4). Los dos primeros registros de la lista son
los de ejemplo del backend común. Capturas de las pruebas de almacenamiento del
grupo.*

## 3. Características de seguridad

Resumen; el detalle está en el documento de diseño.

| Aspecto | Qué hace LabAccess | Documento de diseño |
|---|---|---|
| Sesión en el terminal | Token cifrado con AES-256-GCM y una clave del Keystore ligada a la huella | 2.1 y 2.2 |
| Copia local y cola de fichajes | Base SQLCipher cuya contraseña va dentro de la sesión cifrada. Se borra al salir | 2.1 y 2.3 |
| Copias de seguridad | Desactivadas y todo excluido | 2.4 |
| Red | Solo HTTPS, sin tráfico en claro, solo autoridades del sistema y clave pública del servidor anclada | 3 |
| Entrada externa | Enlace profundo y QR validados en un único punto; el QR no lanza Intents | 4.4 |
| Pantalla | Lista, detalle y credencial no salen en recientes ni en capturas | 4.5 |
| Registros del sistema | Nada sensible en la versión publicada | 4.5 |
| Artefacto | Firmado con la clave del grupo, reducido con R8 y con una comprobación de firma que solo registra | 4.6 a 4.8 |
| Riesgos asumidos | 15, con su justificación | 5 |

## 4. Arquitectura

### 4.1 Vista general

```
APLICACIÓN (un solo proceso)

  MainActivity ── PuertaBiometrica ── Navegacion (Compose)
                                          │
        ui/  PantallaLogin · PantallaLista · PantallaDetalle
             PantallaEscaner · PantallaCredencial
                                          │
                                     VistaModelo
                                          │
                              datos/ Repositorio
               ┌──────────────────────────┼───────────────────────┐
         ClienteRed / ApiServicio   SesionLocal + Cripto     BaseDatos
         (Retrofit, OkHttp)         (Keystore, huella)       (Room + SQLCipher:
               │                                              registros y cola)
               │ HTTPS anclado
               ▼
BACKEND DEL GRUPO · https://10.0.2.2:8080/ (servidor.py)
```

### 4.2 Capas y ficheros

| Capa | Ficheros | Responsabilidad |
|---|---|---|
| Entrada | `MainActivity.kt` | Comprueba la firma (`Resiliencia`), crea la sesión, el repositorio y la cola, y monta la interfaz detrás de la puerta biométrica |
| Interfaz | `ui/PuertaBiometrica.kt` | Proteger la sesión tras el acceso y desbloquearla al abrir, con `BiometricPrompt` |
| | `ui/Navegacion.kt` | Grafo de pantallas: `login`, `lista`, `detalle/{id}` (con enlace profundo), `escaner` y `credencial/{codigo}` (sin enlace profundo) |
| | `ui/Pantalla*.kt` | Las cinco pantallas, en Jetpack Compose |
| | `ui/EntradaExterna.kt` | Único punto de validación del enlace profundo, del QR y de la ruta interna de la credencial |
| | `ui/VentanaSegura.kt` | `FLAG_SECURE` en las pantallas con datos de terceros |
| Estado | `VistaModelo.kt` | Estados de cada pantalla (`EstadoUi`: reposo, cargando, éxito o error con su motivo) y acciones del vigilante |
| Datos | `datos/Repositorio.kt` | Decide qué pedir al servidor, cuándo usar la copia local, qué encolar y cómo traducir cada fallo (sin red, conexión no segura, sesión caducada…) |
| | `datos/ApiServicio.kt` | Cliente Retrofit y OkHttp con la dirección del backend; registro de red solo en depuración |
| | `datos/SesionLocal.kt`, `datos/Cripto.kt` | Sesión cifrada, sus estados y la clave del Keystore |
| | `datos/BaseDatos.kt`, `datos/ColaFichajes.kt` | Base Room cifrada con SQLCipher: registros y fichajes pendientes |
| | `datos/Registro.kt` | Registros del sistema solo en depuración |
| Modelo | `modelo/Modelo.kt` | Datos que viajan en JSON (kotlinx.serialization) y estados de la interfaz |
| Resiliencia | `Resiliencia.kt` | Compara el certificado de firma con el del grupo y lo registra |
| Configuración | `res/xml/network_security_config.xml` | Política de red de la publicación; la de depuración está en `src/debug` |

### 4.3 Bibliotecas principales

Jetpack Compose y Navigation para la interfaz; `androidx.biometric` para la
huella; Room y SQLCipher para la base cifrada; Retrofit, OkHttp y
kotlinx.serialization para la red; CameraX y el núcleo de ZXing para el lector
QR (sin servicios de Google ni red propia). 24 dependencias declaradas, todas con
versión fija; el inventario completo está en
[inventario_dependencias.md](inventario_dependencias.md).

### 4.4 Backend

El backend del grupo es el común de la asignatura en Python (`servidor.py`) con
dos rutas añadidas para el fichaje. Va siempre en el paquete y es el que hay que
desplegar: el común no tiene esas rutas.

| Ruta | Uso en la aplicación | Comprobaciones del servidor |
|---|---|---|
| `POST /api/login` | Acceso | Usuario y contraseña |
| `GET /api/elementos` | Lista de registros | Token; devuelve los del vigilante |
| `GET /api/elementos/{id}` | Detalle | Token; **no** comprueba que el registro sea del vigilante (riesgo 6) |
| `GET /api/empleados/{codigo}` | Datos de la credencial | Token y formato del código; `404` genérico |
| `POST /api/fichajes` | Registrar entrada o salida | Token, formato, que el empleado esté autorizado; el vigilante sale del token y la hora la pone el servidor |

El servidor guarda todo en memoria. Las rutas heredadas conservan las
debilidades intencionadas del backend común, declaradas en el riesgo 6 del
documento de diseño.

### 4.5 Modelo de datos

![Modelo de datos del terminal y del backend](diagramas/modelo_datos.svg)

*Figura 3. Lo que guarda el terminal, todo cifrado y borrado al cerrar la
sesión, y lo que guarda el backend, en memoria. Las relaciones en teja son las
que cruzan la red. Los diagramas de este documento salen de
[diagramas_labaccess.md](diagramas_labaccess.md), donde el grupo los mantiene en
Mermaid.*

## 5. Funcionamiento paso a paso

1. **Arranque.** Se comprueba la firma del APK (solo se registra). Si no hay sesión guardada, se muestra el acceso; si la hay, la puerta pide la huella.
2. **Acceso.** `POST /api/login`. Con el token, la puerta pide la huella para cifrarlo y guardarlo, y se genera una contraseña aleatoria nueva para la base de esta sesión.
3. **Lista.** Al llegar, se envían los fichajes pendientes de este vigilante. Los registros se piden con «Cargar registros» o «Recargar», y la respuesta se guarda en la base cifrada como copia local.
4. **Detalle.** `GET /api/elementos/{id}`. Sin red, desde la copia local y solo si el registro es de este vigilante.
5. **Fichaje.** Lector → validación del QR → `GET /api/empleados/{codigo}` → confirmación del vigilante → `POST /api/fichajes`. Sin red, el fichaje va a la cola cifrada.
6. **Salida.** Se borran la sesión, la base (registros y cola) y la contraseña de la base en memoria.

## 6. Usuarios y datos de prueba

| Usuario | Contraseña | Rol |
|---|---|---|
| `ana` | `Practica2024` | usuario |
| `luis` | `Practica2024` | usuario |
| `admin` | `Administrador` | administrador |

| Empleado | Credencial | Estado |
|---|---|---|
| Carmen Delgado | `E000101` | Autorizada |
| Javier Navarro | `E000102` | Autorizado |
| Lucía Herrera | `E000103` | Sin acceso |

Los QR de prueba están en `backend_grupo/qr_prueba`, junto con uno inexistente
(`E999999`) y dos que no son credenciales de LabAccess. Cómo ponerlos delante de
la cámara del emulador está en la nota de puesta en marcha.

## 7. Requisitos para usarla

- Un emulador Android con imagen Google APIs (no Google Play) de la API 34 o superior, con PIN y huella registrada.
- Python 3 para el backend.
- La autoridad del grupo instalada en el almacén del sistema del emulador, con el script que va en `backend_grupo`.

Los pasos están en la [nota de puesta en marcha](Nota_de_puesta_en_marcha.md), y los detalles, en el apartado 8.

## 8. Puesta en marcha: detalles y problemas frecuentes

La nota de puesta en marcha tiene, en una página, lo necesario para entrar.
Aquí está lo que amplía la nota y lo que hace falta cuando algo no sale a la primera.

### 8.1 Backend

- **Si `servidor.py` no arranca**, mirad si hay otro programa en el puerto 8080 (por ejemplo, otro backend de prácticas en marcha): `Get-NetTCPConnection -LocalPort 8080` en PowerShell, `lsof -i :8080` en Linux y macOS. Paradlo y volved a arrancar.
- **`Servidor.java` y el contenedor de Docker no sirven.** Con el de Java se puede entrar, pero no fichar: no tiene las rutas del fichaje. El Docker copia `servidor.py` pero no los certificados, así que sirve en claro y la aplicación no conecta.
- **Al reiniciar el servidor** se pierden los fichajes y todos los empleados vuelven a estar fuera. La aplicación puede pedir que se entre de nuevo, porque el servidor ya no reconoce el token anterior.
- **Si necesitáis otro certificado**, no ejecutéis `generar_certificado.sh`: crea claves nuevas y la aplicación solo acepta las claves públicas de `cert.pem` y de `cert_reserva.pem`. Reemitidlo con la **misma clave** (`clave.pem`) y firmado por `ca.pem`. Las órdenes son de bash (Linux, macOS o Git Bash en Windows); en Git Bash, anteponed `MSYS_NO_PATHCONV=1` a la de `openssl req`:

```
printf 'basicConstraints=CA:FALSE\nkeyUsage=critical,digitalSignature,keyEncipherment\nextendedKeyUsage=serverAuth\nsubjectAltName=DNS:localhost,IP:127.0.0.1,IP:10.0.2.2\n' > hoja.ext
openssl req -new -key clave.pem -subj "/CN=backend de practicas SEM" -out hoja.csr
openssl x509 -req -in hoja.csr -CA ca.pem -CAkey ca-clave.pem -CAcreateserial -days 825 -extfile hoja.ext -out hoja.pem
cat hoja.pem ca.pem > cert.pem
```

### 8.2 Emulador

- **Por qué Google APIs y no Google Play:** las imágenes de Google Play no permiten `adb root`, y sin él no se puede instalar la autoridad en el almacén del sistema.
- **La autoridad no se ve con `ls`.** El script la monta dentro de los procesos de las aplicaciones, así que `adb shell ls /apex/com.android.conscrypt/cacerts` no la muestra aunque esté bien instalada. La comprobación es el mensaje final del script y, la definitiva, iniciar sesión en LabAccess.
- **Tras reiniciar el emulador**, además de repetir la instalación de la autoridad, la pantalla queda apagada y bloqueada: despertadla con `adb shell input keyevent KEYCODE_WAKEUP` y desbloquead con el PIN (`1234`).
- **Registrar la huella.** La ruta de Ajustes depende de la versión y del idioma: en Android 16 en inglés es *Security & privacy › Device unlock › Fingerprint (Pixel Imprint)*; en español, algo como *Seguridad y privacidad › Desbloqueo del dispositivo › Huella digital*. Aunque Ajustes siga mostrando «Screen lock: None» después de `locksettings set-pin`, el PIN está puesto: al registrar la huella lo pide. Cada vez que pida tocar el sensor: `adb emu finger touch 1`.
- **Para que la pantalla no se apague** mientras probáis:

```
adb emu power ac on
adb shell dumpsys battery set ac 1
adb shell svc power stayon true
```

- **Teclado.** Si escribís con `adb shell input text`, Gboard puede sacar un aviso sobre el lápiz óptico que se come caracteres. Cerrad el aviso o escribid con el teclado del emulador.
- **Cámara.** El lector usa la cámara trasera, que tiene que ser la escena virtual (`-camera-back virtualscene`) y no `emulated`. Con `-gpu swiftshader_indirect` la escena satura el emulador y la interfaz deja de responder; si con la GPU por defecto la ventana sale en negro, usad `angle_indirect`.
- **Mover la cámara virtual.** Haced clic en la pantalla del emulador, mantened **Alt** y moved el ratón; **W A S D** desplazan y **Q / E** bajan y suben. El QR puesto con `wall` aparece en la pared y con `table`, en la mesa.

### 8.3 Aplicación

- **Cada fichaje aparece en la lista** al pulsar «Recargar», como «Entrada · E000101» o «Salida · E000101». Los enviados desde la cola sin red llevan además «(diferido, hora local: …)».
- **«No se ha podido conectar»:** el backend no está en marcha en el 8080, el emulador se ha reiniciado y falta reinstalar la autoridad, o el certificado del backend no es el nuestro.
- **«La conexión con el servidor no es segura»:** el servidor presenta un certificado cuya clave no es la anclada (por ejemplo, uno nuevo de `generar_certificado.sh`).
