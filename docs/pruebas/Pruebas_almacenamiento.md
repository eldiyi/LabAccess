# Pruebas de almacenamiento local · LabAccess

| | |
|---|---|
| **Responsable** | Ignacio Ferrer Téllez (almacenamiento local, P3.1 y cola de fichajes sin red) |
| **Fecha** | 8 de diciembre de 2026 |
| **Rama probada** | `fix/auditoria-cierre` (`e9df989`), variante de depuración |
| **Entorno** | Emulador `google_apis` API 36 (Android 16) con `adb root`, PIN y una huella; backend `servidor.py` del grupo en HTTPS (`10.0.2.2:8080`) con nuestro certificado |
| **Capturas** | [Testing_Almacenamiento.docx](Testing_Almacenamiento.docx), numeradas como en este documento |
| **Resultado** | Las cinco pruebas superadas. Una observación de interfaz en la prueba C |

Las pruebas unitarias de la rama (51, entre ellas las 9 de `ColaFichajesTest`)
pasan. Lo que sigue comprueba en el emulador lo que esas pruebas no pueden ver:
el cifrado real del fichero, el ciclo de vida de la base y la clave ligada a la
huella.

## Qué se comprueba

| Prueba | Pregunta | Apartado del diseño |
|---|---|---|
| 0 | ¿El fichaje con QR funciona con red? (requisito para el resto) | 1.1 |
| A | ¿Un fichaje sin red queda cifrado en el terminal y se envía al volver la red? | 2.1, 2.3 |
| A2 | ¿Tras un 401, el mismo vigilante conserva sus fichajes pendientes? | 2.3, 2.5 |
| B | ¿Al salir con pendientes se avisa y se borra todo? | 2.3, 2.5 |
| C | ¿Una huella nueva invalida la sesión guardada y borra la base? | 2.2, 2.5 |

## Resultados

### Entorno · captura 1

Autoridad del laboratorio instalada en el almacén del sistema del emulador
(«Autoridad de laboratorio instalada en el almacén del sistema»), backend en
TLS respondiendo `{"estado": "ok"}` y una huella registrada («Finger 1»).

### Prueba 0 · Fichaje con red · capturas 2 y 3

| Paso | Esperado | Obtenido |
|---|---|---|
| Leer el QR `E000101` | La app consulta al servidor y muestra quién es | **Carmen Delgado**, Laboratorio de Criptografía, «Fuera de la sala» y el botón «Registrar ENTRADA» |
| Confirmar | El servidor registra la entrada con su hora | «Entrada · E000101» en la lista (19:23); en el backend `POST /api/fichajes` → `201` |

✅ Superada.

### Prueba A · Fichaje sin red, cifrado y envío diferido · capturas 4 a 9

| Paso | Esperado | Obtenido |
|---|---|---|
| Modo avión y leer `E000102` | Sin red no se sabe quién es: no se muestra ningún nombre y se ofrece guardar | «No se ha podido conectar», la explicación y «Guardar fichaje sin conexión». Ningún nombre |
| Guardar | Se guarda en la cola | «Guardado sin conexión · Se enviará al servidor cuando vuelva la red» |
| Volver a la lista | Contador de pendientes | «1 fichaje pendiente de enviar» |
| Con root, mirar el fichero (captura 7) | La base no es SQLite legible y el código no aparece en claro | Ver abajo |
| Quitar el modo avión y recargar | Se envía, marcado como diferido | «Entrada · E000102 (diferido, hora local: 18:32)», registrado por el servidor a las 19:37; `POST /api/fichajes` → `201` |

Comprobación con root, con el fichaje guardado (captura 7):

```
$ adb shell ls -l /data/data/es.uma.seguridad.labaccess/databases/
-rw------- 1 u0_a216 u0_a216  4096 ... labaccess.db
-rw------- 1 u0_a216 u0_a216 32768 ... labaccess.db-shm
-rw------- 1 u0_a216 u0_a216 37112 ... labaccess.db-wal

$ adb shell "head -c 16 .../databases/labaccess.db | od -c"
0000000 035  \n   [ 344   U 360 024   ' 327   2 236 021 277 333   v   r

$ adb shell "grep -rl E000102 /data/data/es.uma.seguridad.labaccess/"
(nada)

$ adb shell "grep -c E000102 .../databases/labaccess.db"
0
```

- Una base SQLite normal empieza por `SQLite format 3`; la nuestra empieza por
  bytes aleatorios (SQLCipher cifra también la cabecera).
- El código del empleado no aparece en **ningún** fichero de la aplicación,
  tampoco en `-wal` ni en `-shm`, aunque la app tiene un fichaje pendiente.
- Los tres ficheros son `rw-------` del usuario de la aplicación.

La hora declarada (18:32, reloj del emulador) y la de recepción (19:37, reloj
del servidor) no coinciden: parte es la zona horaria del emulador y parte el
tiempo sin red. Es justo el motivo por el que cuenta la hora del servidor y la
del terminal solo se guarda como declarada (diseño 2.3 y riesgo 14).

✅ Superada.

### Prueba A2 · El mismo vigilante conserva sus pendientes tras un 401 · capturas 10 a 12

Se guarda un fichaje sin red (`E000101`), se reinicia el backend (guarda las
sesiones en memoria, así que el token deja de valer) y se recarga con red.

| Paso | Esperado | Obtenido |
|---|---|---|
| Recargar con el token caducado | 401: se pide volver a entrar y el pendiente no se pierde | «La sesión ha caducado. Vuelve a entrar.» con «1 fichaje pendiente de enviar» aún visible. En el backend, el intento de envío con el token viejo: `POST /api/fichajes` → `401` |
| Volver a entrar como `ana` | Los pendientes pasan a la base nueva y se envían | `POST /api/login` → `200` y, 30 s después, `POST /api/fichajes` → `201` |
| Recargar | El fichaje llega como diferido | «Entrada · E000101 (diferido, hora local: 18:44)», registrado a las 19:51 |

Al llegar a la lista, la aplicación envía la cola sola (`sincronizar()` en
`ui/Navegacion.kt`), así que el contador no llega a verse tras volver a entrar.
La prueba es el `201` en el backend: el servidor se acababa de reiniciar, de
modo que ese fichaje solo puede venir de la cola. Ha sobrevivido al 401 y al
cambio de base, cuya contraseña es nueva en cada sesión (traspaso de
`SesionLocal`, diseño 2.3).

✅ Superada.

### Prueba B · Al salir se avisa y se borra todo · capturas 13 y 14

| Paso | Esperado | Obtenido |
|---|---|---|
| Con 1 pendiente, comprobar el disco | Base presente y sesión guardada cifrada | `labaccess.db`, `-shm` y `-wal`; `sesion.xml` solo tiene el campo `datos`, en Base64 `nonce:cifrado`, sin usuario ni token |
| Pulsar «Salir» | Aviso antes de perder fichajes | «Hay fichajes sin enviar · Queda 1 fichaje guardado sin conexión. Si sales ahora, se borra y no llegará al servidor…» con «Cancelar» y «Salir igualmente» |
| «Salir igualmente» | Se borra la base y la sesión | Carpeta `databases` vacía (ni `-wal` ni `-shm`) y `sesion.xml` reducido a `<map />` |

✅ Superada.

### Prueba C · Una huella nueva invalida la sesión · capturas 15 y 16

Con la sesión guardada, se cierra la app sin salir (`am force-stop`), se
registra una segunda huella en Ajustes y se vuelve a abrir.

| Paso | Esperado | Obtenido |
|---|---|---|
| Antes | Base presente | `labaccess.db`, `-shm` y `-wal` |
| Abrir la app tras la huella nueva | La clave del Keystore está invalidada: se descarta todo y se pide entrar de nuevo, sin mostrar datos | Se vuelve al acceso sin mostrar ningún dato. El aviso «La sesión guardada ya no se puede recuperar. Vuelve a iniciar sesión.» aparece más tarde (ver la observación) |
| Después | Base borrada | Carpeta `databases` vacía |

✅ Superada, con una observación:

> **Observación (interfaz, no de seguridad).** Al detectar la clave
> invalidada, `PuertaBiometrica` descarta la sesión y la puerta pasa al estado
> sin sesión, que muestra directamente la pantalla de acceso; el aviso queda
> guardado y no se ve ahí. Aparece después, en «Proteger tu sesión», tras volver
> a entrar (captura 15). La protección funciona (base y sesión borradas, ningún
> dato a la vista), pero el aviso llega a destiempo. Se arreglaría mostrando el
> aviso en la pantalla de acceso y limpiándolo al cambiar de estado.

## Cómo repetirlas

Montaje según [Nota_de_puesta_en_marcha.md](../Nota_de_puesta_en_marcha.md)
(backend, autoridad del laboratorio, PIN `1234` y huella). Órdenes desde
PowerShell, usuario `ana`. Los QR están en `backend_grupo\qr_prueba`.

```powershell
# Poner un QR en la pared de la escena virtual de la cámara
adb emu virtualscene-image wall "<ruta>\backend_grupo\qr_prueba\E000102_autorizado.png"

# Quitar y poner la red
adb shell cmd connectivity airplane-mode enable
adb shell cmd connectivity airplane-mode disable

# Mirar el disco de la aplicación (necesita adb root)
adb root
adb shell ls -l /data/data/es.uma.seguridad.labaccess/databases/
adb shell "head -c 16 /data/data/es.uma.seguridad.labaccess/databases/labaccess.db | od -c"
adb shell "grep -rl E000102 /data/data/es.uma.seguridad.labaccess/"
adb shell cat /data/data/es.uma.seguridad.labaccess/shared_prefs/sesion.xml

# Prueba C: cerrar sin salir y tocar el sensor con otro dedo al registrar la huella
adb shell am force-stop es.uma.seguridad.labaccess
adb shell am start -a android.settings.FINGERPRINT_ENROLL
adb emu finger touch 2
```

Para la prueba A2 basta con reiniciar el backend (`Ctrl + C` y volver a
lanzarlo) después de guardar el pendiente y antes de recargar con red.

Notas del entorno que nos costó encontrar:

- Imagen **Google APIs**, no Google Play: la segunda no permite `adb root`.
- Gráficos del emulador en `angle_indirect`; con *Hardware* la pantalla sale
  negra y con *Software* la cámara virtual lo bloquea.
- Las pantallas con datos llevan `FLAG_SECURE`: las capturas se hicieron con
  la herramienta de recortes de Windows sobre la ventana del emulador, porque
  `adb screencap` y el botón de captura del emulador las devuelven en negro.
