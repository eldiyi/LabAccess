# Inventario de datos sensibles · LabAccess

Entregable de la sección 6.2 de P2.2, actualizado en P3.1 (sección 6.2). Las tres
primeras columnas describen el punto de partida del Bloque II y se conservan tal
cual, para que se vea qué cambió. La cuarta recoge el control aplicado, contra
qué adversario protege y qué queda fuera de su alcance.

En P3.1 se completa la parte del **dato en reposo**. El dato en tránsito se
completa en P3.2 y la superficie (pantalla, registros de la versión publicada,
componentes) en P3.3. El detalle de cada control está en los apartados 2 (reposo)
y 4 (superficie) del [documento de diseño de seguridad](Documento_de_Diseno_Seguridad.md).

| Dato | Dónde se guardaba (Bloque II) | Quién podía leerlo (Bloque II) | Cómo se protege |
|---|---|---|---|
| **Token de sesión** del vigilante | `shared_prefs/sesion.xml`, en claro. Logcat. Tráfico HTTP sin cifrar. | Cualquiera con adb y depuración activada. Cualquier observador en la red. | **Reposo (P3.1):** cifrado con AES-256-GCM dentro del campo `datos` de `sesion.xml`, con una clave del Android Keystore que exige la huella en cada uso y se invalida al registrar una huella nueva. Ya no aparece en logcat. **Protege de:** quien tiene el terminal o lo conecta con adb, otra aplicación del terminal y un proceso con root que no tiene la huella. **Fuera:** en memoria mientras la sesión está abierta, y viaja por la red (P3.2). |
| **Contraseña** del vigilante | No se guarda en el disco de la aplicación. Logcat. Tráfico HTTP sin cifrar. En el servidor, sin resumen ni sal. | Cualquiera con adb y depuración activada. Cualquier observador en la red. Quien tenga acceso al servidor. | **Reposo (P3.1):** sigue sin guardarse en el terminal, y ya no sale en logcat (interceptor en `BASIC` solo en depuración; desde P3.3 en publicación ni se añade). **Fuera:** viaja por la red (P3.2) y el servidor la guarda sin resumen ni sal (riesgo asumido: el backend es el común de la asignatura). |
| **Registros de acceso** (persona, detalle y fecha) | `databases/labaccess.db`, `-wal` y `-shm`, tabla `registros_acceso`, sin cifrar. Logcat. Tráfico HTTP sin cifrar. | Cualquiera con adb y depuración activada. Cualquier observador en la red. Cualquier otro vigilante con un token válido, porque `GET /api/elementos/{id}` no comprueba de quién es el registro. | **Reposo (P3.1):** base de datos cifrada con SQLCipher 4.6.1, con una contraseña aleatoria de 256 bits que viaja dentro del paquete cifrado de la sesión. El fichero se borra entero al cerrar sesión, al invalidarse la clave, al iniciar otra sesión y al arrancar sin sesión. Ya no aparecen en logcat. Copias de seguridad desactivadas. **Protege de:** quien extrae los ficheros con adb, otra aplicación y el vigilante del turno siguiente. **Fuera:** legibles en memoria y en pantalla con la sesión abierta; desde P3.3 la lista y el detalle no salen en la vista de recientes ni en capturas (`FLAG_SECURE`), aunque se pueden fotografiar. El borrado no es seguro en la memoria flash, viajan por la red (P3.2) y el servidor no comprueba a quién pertenecen (Bloque IV). |
| **Identidad del vigilante** (usuario, nombre y rol) | Usuario: `sesion.xml` y columna `vigilante` de la base de datos. Usuario, nombre y rol: logcat y tráfico HTTP sin cifrar. | Cualquiera con adb y depuración activada. Cualquier observador en la red. Cualquier usuario con un token válido, porque `GET /api/admin/usuarios` no comprueba el rol; ese listado añade el correo. | **Reposo (P3.1):** el usuario va dentro del paquete cifrado y de la base de datos cifrada. Nombre y rol ya no salen en logcat. **Protege de:** los mismos adversarios que el token. **Fuera:** en memoria con la sesión abierta. Se sabe que hay una sesión guardada porque el campo `datos` existe. Viaja por la red (P3.2) y el servidor entrega el listado de usuarios sin comprobar el rol (Bloque IV). |
| **Datos personales** del vigilante (correo y DNI) | Hoy no llegan al dispositivo: `obtenerPerfil()` existe, pero ninguna pantalla la llama. Solo están en el servidor, que los entrega por HTTP sin cifrar en `GET /api/perfil`. | Quien tenga el token de ese vigilante. Cualquier observador en la red si se llegara a hacer la petición. | **Reposo (P3.1):** no aplica: no se guardan en el terminal. **Fuera:** el servidor los entrega a quien tenga el token, y por la red (P3.2). |
| **Metadatos de uso** (quién llama, cuándo, a qué ruta y con qué resultado) | Registro del servidor. Logcat. Tráfico de red. | Quien tenga acceso al servidor. Cualquiera con adb y depuración activada. Cualquier observador en la red. Permiten deducir los horarios y turnos de cada vigilante. | **Reposo (P3.1):** en depuración, logcat muestra solo método, ruta, código y tamaño; en publicación, el interceptor no se añade. **Superficie (P3.3):** los mensajes propios del repositorio, la sesión, la puerta biométrica y el lector pasan por `datos/Registro.kt`, que solo escribe en depuración. **Fuera:** en publicación solo escribe la medida de resiliencia (`RESILIENCIA`: si la firma coincide y, si no, los dos resúmenes), a propósito. El registro del servidor y el tamaño y momento de cada petición en la red no dependen de la aplicación. |
| **Contenido de un código QR** leído con la cámara (P3.3) | No existía. | — | **Superficie (P3.3):** no se guarda ni se registra. Se valida en `ui/EntradaExterna.kt` (solo `appsegura://detalle/` y 1 a 9 cifras) y lo que no encaja se descarta sin mostrarlo. Los fotogramas se analizan en memoria y no se guardan. **Protege de:** quien imprime un QR malicioso y lo pone delante del terminal. **Fuera:** un QR válido abre el detalle de ese identificador, igual que el enlace profundo, y es el servidor quien decide si el vigilante puede verlo. |

Los datos que devuelve hoy el backend son los de ejemplo de la asignatura, no
registros reales de una sala. La clasificación se hace por lo que esos campos
contendrán en el dominio: quién entra, en qué sala y a qué hora.

## Datos previstos que aún no existen

No se incluyen en la tabla porque hoy no hay código que los maneje. Hay que
añadirlos cuando se implementen:

- Claves de apertura, si el proyecto las llega a incorporar.
- Una cola local de fichajes para seguir operando sin red. No está implementada. Si se añade, el borrado de la base de datos al invalidarse la clave dejaría de ser aceptable, porque se perderían fichajes que el servidor aún no tiene.
