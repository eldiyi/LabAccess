# LabAccess - Control de Acceso a Salas Críticas

## 1. Información General
* **Equipo**: Grupo LabAccess (Dominio Acceso)
* **Miembros y Responsabilidades**:
  * **Jorge Manuel Gutiérrez Melgar**: Autenticación de usuario
  * **Ignacio Ferrer Téllez**: Almacenamiento local de datos sensibles
  * **Eduardo Jiliberto Cañizal**: Comunicación con API remota
  * **Pablo Cervantes Pardo**: Permiso peligroso justificado
* **Dominio asignado**: Control de acceso a instalaciones (Grupos F y M)

---

> **Estado (fin del Bloque III, entrega del 8 de diciembre de 2026):** versión que se entrega para la auditoría del Bloque IV. La sesión se guarda cifrada y se desbloquea con la huella, la copia local va en una base SQLCipher, todo el tráfico va por HTTPS con anclaje de clave pública, y el lector QR permite fichar entradas y salidas, con una cola cifrada para cuando no hay red. La versión de publicación se firma con la clave del grupo y se reduce con R8.
>
> * Qué se protege, cómo y qué riesgos se asumen: [documento de diseño de seguridad](docs/Documento_de_Diseno_Seguridad.md).
> * Cómo arrancar el backend del grupo, preparar el emulador y entrar: [nota de puesta en marcha](docs/Nota_de_puesta_en_marcha.md).
> * Qué hace la aplicación y cómo está construida: [descripción de la aplicación](docs/Descripcion_de_la_aplicacion.md).
> * Cómo se hizo cada parte del Bloque III: memorias de [P3.1](docs/P3.1_Almacenamiento_local_seguro.md), [P3.2](docs/P3.2_Datos_en_transito.md) y [P3.3](docs/P3.3_Endurecimiento_y_entrega.md).
> * Pruebas en el emulador del almacenamiento y la cola de fichajes, con capturas: [registro de pruebas](docs/pruebas/Pruebas_almacenamiento.md).
> * La [sección 6](#6-proyecto-base-del-equipo-bloque-ii) describe el punto de partida del Bloque II (HTTP y sin protecciones) y se conserva como referencia.

---

## 2. Descripción de la Aplicación y Alcance (Apartado 5.1)
Nuestra aplicación será utilizada por el personal de seguridad de un laboratorio para ejercer el control de acceso del personal a una sala crítica, a la vez que mantiene un registro y monitorización centralizados de los efectivos a cargo en cada momento, qué personas entraron y a qué horas. 

Dentro de toda la información gestionada, consideramos que el **dato más sensible** son las **credenciales de acceso/tokens temporales del personal de seguridad** y el **registro histórico local de entradas a la sala crítica**, ya que su manipulación o exfiltración comprometería la trazabilidad de accesos y la integridad de las instalaciones protegidas.

### Requisitos Técnicos Mínimos
* **Autenticación de usuario**: Inicio de sesión del guardia/vigilante de seguridad contra el directorio corporativo (Active Directory / Microsoft Entra ID) para verificar su identidad y puesto de servicio antes de habilitar la consola de paso. — **Responsable:** *Jorge Manuel Gutiérrez Melgar*
* **Almacenamiento local de datos sensibles**: Persistencia local segura de los tokens de sesión de Active Directory (*Refresh/Access Tokens*), claves criptográficas de apertura y la cola de registros de paso (fichajes locales) en caso de caída temporal de red. — **Responsable:** *Ignacio Ferrer Téllez*
* **Llamada a una API remota**: Envío y sincronización periódica de los eventos de acceso y consulta en tiempo real al endpoint del directorio activo / servidor de control para verificar autorizaciones de empleados. — **Responsable:** *Eduardo Jiliberto Cañizal*
* **Al menos un permiso peligroso justificado**: Solicitud del permiso de hardware `android.permission.CAMERA` para el escaneo de los códigos QR o credenciales de entrada del personal en el acceso a la sala. — **Responsable:** *Pablo Cervantes Pardo*

---

## 3. Convenciones del Equipo (Apartado 5.2)

| Concepto | Valor acordado | Justificación técnica |
| :--- | :--- | :--- |
| **Nombre de paquete** | `es.uma.seguridad.labaccess` (`labaccess`) | Identificador único canónico en el sistema para evitar colisiones de instalación y mantener la nomenclatura académica requerida. |
| **`minSdk`** | `34` (Android 14) | Las empresas suelen utilizar gestores de contraseñas de terceros para el resto de sus operativas corporativas (no todas emplean *Google Password Manager*). A partir de API 34, el sistema estandariza la integración con gestores externos mediante la API nativa de *Credential Manager*. |
| **`targetSdk`** | `36` (Android 16) | Adopción formal de la última línea base del sistema según las directivas de publicación de Google Play y las restricciones de seguridad más recientes de Android (blindaje estricto de Intents, bloqueo de invocaciones de componentes en segundo plano y compatibilidad con las protecciones de memoria más recientes). |
| **Ramas y revisión** | Modelo Feature-Branch (`feature/*` -> `main`) | Cada integrante desarrollará su requisito/componente en una rama independiente. Solo se integrará en la rama principal tras haber sido comprobado, probado y revisado por el resto del equipo, evitando roturas en la base funcional del proyecto. |
| **Responsables** | Asignación directa nominal | Asignación unívoca de cada requisito técnico mínimo para garantizar la autoría y defensa técnica en las fases de construcción (Bloque II) y verificación (Bloque IV). |

---

## 4. Reconocimiento de Aplicación Real (Apartado 5.4)
Se ha seleccionado e inspeccionado la aplicación del dominio de control de acceso corporativo **Sigur Access App** (`com.sigursys.accessapp`) descargada de Google Play Store.

### Tabla de Observaciones Técnicas

| Qué mirar | Con qué herramienta | Observación del equipo |
| :--- | :--- | :--- |
| **Permisos declarados** | `aapt2 dump permissions` | Declara permisos de hardware y comunicación: `VIBRATE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `NFC`, `POST_NOTIFICATIONS`, `BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN` (con flag `neverForLocation`). Además, declara permisos heredados con versión acotada: `ACCESS_COARSE_LOCATION` (hasta API 28), `ACCESS_FINE_LOCATION` (hasta API 30), `BLUETOOTH` y `BLUETOOTH_ADMIN` (hasta API 30). |
| **Componentes exportados** | `apktool` + análisis del manifiesto | **Activities exportadas (2):** `com.sigursys.accessapp.MainActivity` y `com.sigursys.accessapp.MainActivityApi31`<br>**BroadcastReceiver exportado (1):** `androidx.profileInstaller.ProfileInstallReceiver`<br>**Service exportado (1):** `com.sigur.android.accessframework.AccessHostApduService` |
| **Esquemas de firma** | `apksigner verify --print-certs -v` | Firmado mediante clave de Google Play (Play App Signing). Titular: `CN=Android, OU=Android, O=Google Inc., L=Mountain View, ST=California, C=US`. SHA-256: `570c2ef7f33f6aa72a71a4e9fdd055538c1d2d8e650607fec36f09f745589048`. Incluye Source Stamp Signer de Google (`SHA-256: 3257d599...`). Esquemas de firma verificados. |
| **`minSdk` y `targetSdk`** | `aapt2 dump badging` | `minSdkVersion: '32'` (Android 12L)<br>`targetSdkVersion: '37'` |
| **Número de piezas instaladas** | `adb shell pm path` | **5 piezas (Split APKs / Android App Bundle):**<br>1. `base.apk`<br>2. `split_ble.apk` (módulo dinámico Bluetooth Low Energy)<br>3. `split_hce.apk` (módulo dinámico Host Card Emulation NFC)<br>4. `split_config.en.apk` (recursos de idioma)<br>5. `split_config.xxhdpi.apk` (densidad gráfica) |

### Para el cuaderno del equipo (Reflexiones de evaluación)
* **Justificación de permisos observados:** La aplicación utiliza Bluetooth Low Energy (BLE) y NFC para interactuar con cerraduras y tornos físicos. Es destacable el uso de buenas prácticas de retrocompatibilidad: los permisos invasivos de ubicación (`ACCESS_COARSE_LOCATION` y `ACCESS_FINE_LOCATION`) están restringidos con `maxSdkVersion='30'`, ya que en versiones modernas de Android (API 31+) se sustituyeron por los permisos no relacionados con geolocalización `BLUETOOTH_SCAN` y `BLUETOOTH_CONNECT`.
* **Componentes exportados:**
  * `MainActivity` y `MainActivityApi31`: Puntos de entrada para el usuario y compatibilidad con trampolines de splash screen de Android 12+.
  * `AccessHostApduService`: Servicio crítico exportado que implementa el protocolo HCE (Host-based Card Emulation) para intercambiar tramas APDU con los terminales de control de acceso NFC físicos externos.
* **Estructura modular (Split APKs):** El uso de splits permite aislar dependencias pesadas de hardware (BLE y HCE) en módulos cargados dinámicamente según las capacidades del dispositivo, reduciendo el tamaño del artefacto y la superficie expuesta.

---

## 5. Higiene del Repositorio y Git (Apartado 5.3)
* El repositorio cuenta con un fichero `.gitignore` configurado que excluye directorios generados (`/build`, `.gradle`), ficheros locales de entorno (`local.properties`) y cualquier fichero de almacén de claves (`*.jks`, `*.keystore`).
* Se respeta la política de **cero secretos en el histórico de commits**, evitando el registro de credenciales o tokens en claro en las revisiones del código.
* Tras P2.2, `.gitignore` excluye además certificados y claves (`*.pem`, `*.key`, `*.p12`), `.env` y las extracciones del dispositivo (`*.db`, `*.db-wal`, `*.db-shm`, `sesion.xml`), porque contienen tokens y datos en claro.
* El backend de la asignatura **no se versiona aquí**: su código lleva escritas las contraseñas de los usuarios de prueba.

---

## 6. Proyecto base del equipo (Bloque II)

### Implementación de referencia
La rama principal parte del proyecto base de la asignatura, adaptado a las convenciones del equipo (paquete `es.uma.seguridad.labaccess`, `minSdk` 34, `targetSdk` 36). No se han añadido medidas de protección: guardar en claro, registrar datos sensibles y usar HTTP son el punto de partida del Bloque III.

### Compilar y ejecutar
Hace falta Android Studio con el SDK de la API 37 y un emulador, además del backend del paquete `Material_comun_backend_y_proyecto_base` de la asignatura.

1. Arranca el backend desde su carpeta y comprueba que responde:
   ```powershell
   py servidor.py
   curl.exe http://localhost:8080/api/salud
   ```
2. Abre este repositorio en Android Studio, sincroniza Gradle y ejecuta en el emulador. Desde la línea de comandos: `.\gradlew.bat assembleDebug`.
3. Entra con un usuario de prueba de `backend/LEEME.md`, pulsa **Recargar** y abre una tarjeta para ver su detalle.

La dirección del backend es `ClienteRed.BASE_URL`, en `datos/ApiServicio.kt`. Vale `http://10.0.2.2:8080/` para el emulador; en un teléfono físico hay que poner la IP del ordenador.

### Del modelo base al dominio
El backend es común y no cambia, así que la API sigue usando `/api/elementos` y sus campos JSON originales; `@SerialName` los traduce a nuestro modelo. Por eso los datos que se ven son los de ejemplo de la asignatura, no registros reales de una sala.

| Proyecto base | LabAccess |
| :--- | :--- |
| `Elemento` | `RegistroAcceso` |
| `RespuestaElementos` | `RespuestaRegistros` |
| `ElementoEntidad` / `ElementoDao` | `RegistroAccesoEntidad` / `RegistroAccesoDao` |
| Campos `titulo` / `contenido` | Campos `persona` / `detalle` |
| Columna `propietario` | Columna `vigilante` |
| Tabla `elementos` | Tabla `registros_acceso` |
| Fichero `appbase.db` | Fichero `labaccess.db` |

### Interfaz y entradas externas
El listado abre cada registro en `ui/PantallaDetalle.kt`, por la ruta `detalle/{id}`. Esa misma pantalla se abre desde fuera con el enlace profundo `appsegura://detalle/{id}`:

```powershell
adb shell am start -a android.intent.action.VIEW -d "appsegura://detalle/2" es.uma.seguridad.labaccess
```

### Reparto de los requisitos en el código

| Requisito | Responsable | Dónde está | Estado |
| :--- | :--- | :--- | :--- |
| Autenticación de usuario | Jorge Manuel Gutiérrez Melgar | `datos/Repositorio.kt` (`iniciarSesion`, `cerrarSesion`), `ui/PantallaLogin.kt`, `ui/PuertaBiometrica.kt`, `ui/Navegacion.kt`, `ui/PantallaLista.kt` | Sesión desbloqueada con huella (P3.1). Un 401 devuelve al login sin cerrar la sesión local: si vuelve a entrar el mismo vigilante, sus fichajes pendientes pasan a la sesión nueva; si entra otro, se borran sin enviarse con su token. Al salir con fichajes sin enviar, la lista avisa antes |
| Almacenamiento local de datos sensibles | Ignacio Ferrer Téllez | `datos/SesionLocal.kt`, `datos/Cripto.kt`, `datos/BaseDatos.kt`, `datos/ColaFichajes.kt` | Sesión y base cifradas (Keystore + SQLCipher) desde P3.1. La cola de fichajes sin red va en la misma base cifrada, separada por vigilante. Se borra al cerrar sesión, al invalidarse la clave y al entrar otro vigilante |
| Llamada a una API remota | Eduardo Jiliberto Cañizal | `datos/ApiServicio.kt`, `datos/Repositorio.kt` (`obtenerRegistros`, `obtenerRegistro`, `consultarEmpleado`, `fichar`, `sincronizarPendientes`) | HTTPS con anclaje a la autoridad del laboratorio desde P3.2. Consulta del empleado y envío de fichajes; sin red, el fichaje se encola y se envía después con la hora del terminal |
| Permiso peligroso justificado | Pablo Cervantes Pardo | `ui/PantallaEscaner.kt`, `ui/EntradaExterna.kt`, `ui/PantallaCredencial.kt`, `AndroidManifest.xml` | Lector QR de credenciales (CameraX + ZXing, sin red) desde P3.3. El permiso se pide al abrir el lector; si se deniega, el resto sigue funcionando. El QR de la credencial (`appsegura://credencial/E` y seis cifras) se valida como entrada externa y no se ficha sin la confirmación del vigilante |

### Documentación
* [Inventario de datos sensibles](docs/inventario_datos_sensibles.md): tabla de la sección 6.2 de P2.2.
* [Documento de alcance](docs/Documento_de_Alcance.md): entregable del Bloque II, con la superficie expuesta.
* [Documento de diseño de seguridad](docs/Documento_de_Diseno_Seguridad.md): entregable del Bloque III, abierto en P3.1.
* [Inventario de dependencias](docs/inventario_dependencias.md): paso 7 de P3.3.

### Endurecimiento (P3.3)
La variante de publicación se firma con la configuración `publicacion`, que lee `claves.properties` en la raíz (fuera de git, igual que el `.jks`). Sin ese fichero, o sin el almacén que nombra, `assembleRelease` termina igual y deja `app-release-unsigned.apk`, que no se puede instalar hasta firmarlo. R8 reduce y ofusca toda la aplicación con las reglas de `app/src/main/keepRules/reglas.keep`. El detalle está en el apartado 4 del documento de diseño.
