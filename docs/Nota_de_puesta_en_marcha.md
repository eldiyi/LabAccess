# LabAccess · Nota de puesta en marcha

| | |
|---|---|
| **APK** | El que acompaña a esta nota, firmado y en su variante de publicación |
| **SHA-256 del APK** | `PENDIENTE: se escribe al firmar el APK definitivo, en minúsculas` |
| **Backend** | La carpeta `backend_grupo` del paquete, tal como la usamos |
| **Dirección que espera la aplicación** | `https://10.0.2.2:8080/`, solo desde el emulador de Android |

La aplicación solo confía en las autoridades del **sistema** y ancla la clave
pública del certificado del backend. Para entrar hacen falta tres cosas: nuestro
backend con **nuestro** certificado, nuestra autoridad de laboratorio en el
almacén del sistema del emulador y un emulador con bloqueo de pantalla y huella.

**En Windows, ejecutad las órdenes `adb` desde PowerShell.** Git Bash convierte
las rutas que empiezan por `/` (`/data/...`, `/sdcard/...`) en rutas de Windows
y las órdenes fallan. Si usáis Git Bash, anteponed `MSYS_NO_PATHCONV=1` a cada
orden `adb`.

## 1. El backend

Requiere Python 3. Se arranca en HTTPS en el puerto 8080, desde la carpeta `backend_grupo`:

    # Windows (PowerShell)
    $env:PUERTO="8080"; $env:CERT="cert.pem"; $env:CLAVE="clave.pem"; py -u servidor.py
    # Linux y macOS
    PUERTO=8080 CERT=cert.pem CLAVE=clave.pem python3 -u servidor.py

Comprobación (debe responder `{"estado": "ok", ...}`):

    curl.exe --ssl-no-revoke --cacert ca.pem https://localhost:8080/api/salud   # Windows
    curl --cacert ca.pem https://localhost:8080/api/salud                       # Linux y macOS

**Usad `servidor.py`, no `Servidor.java`.** Solo la versión de Python tiene
las dos rutas del fichaje con QR (`GET /api/empleados/{codigo}` y
`POST /api/fichajes`). Con la de Java se puede entrar, pero no fichar.

El servidor lo guarda todo en memoria: al reiniciarlo se pierden los fichajes
y todos los empleados vuelven a estar fuera.

**Si `servidor.py` falla al arrancar**, mirad que no haya otro programa en el
puerto 8080 (por ejemplo, otro backend de prácticas que siga en marcha):
`Get-NetTCPConnection -LocalPort 8080` en PowerShell, `lsof -i :8080` en Linux
y macOS. Paradlo y volved a arrancar.

**No ejecutéis `generar_certificado.sh`.** Crea claves nuevas, y la aplicación
solo acepta las claves públicas de `cert.pem` y de `cert_reserva.pem`. Si
necesitáis otro certificado, reemitidlo con la **misma clave** (`clave.pem`) y
firmado por `ca.pem`. Las órdenes son de bash (Linux, macOS o Git Bash en
Windows). En Git Bash, anteponed `MSYS_NO_PATHCONV=1` a la de `openssl req`:

    printf 'basicConstraints=CA:FALSE\nkeyUsage=critical,digitalSignature,keyEncipherment\nextendedKeyUsage=serverAuth\nsubjectAltName=DNS:localhost,IP:127.0.0.1,IP:10.0.2.2\n' > hoja.ext
    openssl req -new -key clave.pem -subj "/CN=backend de practicas SEM" -out hoja.csr
    openssl x509 -req -in hoja.csr -CA ca.pem -CAkey ca-clave.pem -CAcreateserial -days 825 -extfile hoja.ext -out hoja.pem
    cat hoja.pem ca.pem > cert.pem

## 2. El emulador

Hace falta una imagen **Google APIs** (no Google Play) de la API 34 o superior,
porque las de Google Play no permiten `adb root`. Lo hemos probado con
`system-images;android-36;google_apis;x86_64`. Desde la carpeta `backend_grupo`,
con el emulador arrancado:

    adb root
    adb push ca.pem /data/local/tmp/ac692ebf.0
    adb push instalar_autoridad_emulador.sh /data/local/tmp/
    adb shell sh /data/local/tmp/instalar_autoridad_emulador.sh

El script monta un almacén con nuestra autoridad encima del de Conscrypt y
termina con «Autoridad de laboratorio instalada en el almacén del sistema».
**Ese mensaje es la comprobación.** No sirve mirar con
`adb shell ls /apex/com.android.conscrypt/cacerts`: el montaje se hace dentro de
los procesos de las aplicaciones y desde `adb shell` no se ve el certificado,
aunque esté bien instalado. La prueba definitiva es iniciar sesión en LabAccess
(apartado 3).

**No sobrevive a un reinicio:** después de reiniciar el emulador hay que repetir
las cuatro órdenes. Además, tras el reinicio la pantalla queda apagada y
bloqueada: despertadla con `adb shell input keyevent KEYCODE_WAKEUP` y
desbloquead con el PIN (`1234`).

LabAccess guarda la sesión cifrada con una clave que exige la huella, así que
el emulador necesita un PIN y una huella registrada:

    adb shell locksettings set-pin 1234

Después registrad una huella en Ajustes. La ruta depende de la versión y del
idioma: en Android 16 en inglés es *Security & privacy › Device unlock ›
Fingerprint (Pixel Imprint)*; en español, algo como *Seguridad y privacidad ›
Desbloqueo del dispositivo › Huella digital*. Aunque Ajustes siga mostrando
«Screen lock: None» después de `locksettings set-pin`, el PIN está puesto: al
registrar la huella lo pide, y es `1234`. Cada vez que pida tocar el sensor:
`adb emu finger touch 1`.

Si escribís con `adb shell input text`, el teclado (Gboard) puede sacar un
aviso sobre el lápiz óptico que se come caracteres. Cerrad el aviso o escribid
con el teclado del emulador.

La pantalla de bloqueo se apaga a los pocos segundos. Para que no se apague
mientras probáis:

    adb emu power ac on
    adb shell dumpsys battery set ac 1
    adb shell svc power stayon true

### La cámara

El fichaje se hace leyendo el QR de la credencial con la cámara trasera, que
tiene que ser la escena virtual. Si vuestro AVD la tiene como `emulated`,
arrancadlo así:

    emulator -avd <AVD> -camera-back virtualscene -gpu angle_indirect

Con `-gpu swiftshader_indirect` la escena de la cámara satura el emulador y la
interfaz deja de responder. Si con la GPU por defecto la ventana sale en negro,
usad `angle_indirect`.

Los QR de prueba están en la carpeta `qr_prueba` de `backend_grupo`. Para
ponerlos en la escena, con la ruta del PNG:

    adb emu virtualscene-image wall <PNG>
    adb emu virtualscene-image table <PNG>

La cámara se gira dentro de la ventana del emulador: haced clic en la pantalla,
mantened **Alt** y moved el ratón; **W A S D** desplazan y **Q / E** bajan y
suben. Buscad el QR en la pared o en la mesa y centradlo en el marco.

## 3. La aplicación

    adb install <APK>
    Get-FileHash <APK> -Algorithm SHA256     # Windows; en Linux y macOS: shasum -a 256 <APK>

El resumen debe coincidir con el de la tabla de arriba. La aplicación se abre
desde el cajón de aplicaciones.

| Usuario | Contraseña | Rol |
|---|---|---|
| `ana` | `Practica2024` | usuario |
| `luis` | `Practica2024` | usuario |
| `admin` | `Administrador` | administrador |

Tras entrar, «Confirmar» pide la huella: `adb emu finger touch 1`.

### Fichaje con QR

«Escanear QR», en la lista, abre el lector. Al leer una credencial, la
aplicación consulta al servidor quién es y el vigilante confirma la entrada o la
salida. Empleados de prueba (PNG en `qr_prueba`):

| QR | Empleado | Resultado esperado |
|---|---|---|
| `E000101_autorizado.png` | Carmen Delgado, autorizada | Entrada; al repetirlo, salida |
| `E000102_autorizado.png` | Javier Navarro, autorizado | Entrada; al repetirlo, salida |
| `E000103_no_autorizado.png` | Lucía Herrera, sin acceso | «Esta persona no tiene acceso a la sala» |
| `E999999_desconocido.png` | No existe | «Credencial no reconocida» |
| `ajeno_web.png`, `antiguo_detalle.png` | No son credenciales de LabAccess | «Código no reconocido», y no abre nada |

Cada fichaje aparece en la lista al pulsar «Recargar», como «Entrada · E000101»
o «Salida · E000101».

**Sin red** (modo avión: `adb shell cmd connectivity airplane-mode enable`), la
aplicación no puede consultar quién es y ofrece «Guardar fichaje sin conexión».
El fichaje queda cifrado en el terminal y la lista marca cuántos hay pendientes.
Al volver la red (`... airplane-mode disable`), «Recargar» los envía y aparecen
en la lista como diferidos, con la hora del terminal.

**Si aparece «No se ha podido conectar»:** el backend no está en marcha en el 8080,
el emulador se ha reiniciado y falta repetir el apartado 2, o el certificado del
backend no es el nuestro.

## 4. Prueba de esta nota

La escribió Jorge Manuel Gutiérrez Melgar. La ha seguido de principio a fin,
con el APK y la carpeta del paquete, alguien que no la escribió:

| | |
|---|---|
| **Probada por** | `PENDIENTE` |
| **Fecha** | `PENDIENTE` |
| **Equipo y emulador** | `PENDIENTE` |
| **Resultado** | `PENDIENTE` |
