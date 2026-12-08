# LabAccess · Nota de puesta en marcha

| | |
|---|---|
| **APK** | El que acompaña a esta nota, firmado y en su variante de publicación |
| **SHA-256 del APK** | `7ac4583f312e7e3613d95c0793a85a53e8d495edb17a9cd84c502d1f135ac9ea` |
| **Backend** | La carpeta `backend_grupo` del paquete, tal como la usamos |
| **Dirección que espera la aplicación** | `https://10.0.2.2:8080/`, solo desde el emulador de Android |

Para entrar hacen falta tres cosas: nuestro backend con **nuestro** certificado
(la aplicación ancla su clave pública), nuestra autoridad de laboratorio en el
almacén del **sistema** del emulador, y un emulador con PIN y huella. En
Windows, las órdenes `adb` van en PowerShell; en Git Bash, anteponed
`MSYS_NO_PATHCONV=1`. Detalles y problemas frecuentes: apartado 8 de la
descripción de la aplicación.

## 1. Backend (Python 3, desde la carpeta `backend_grupo`)

    $env:PUERTO="8080"; $env:CERT="cert.pem"; $env:CLAVE="clave.pem"; py -u servidor.py   # Windows
    PUERTO=8080 CERT=cert.pem CLAVE=clave.pem python3 -u servidor.py                    # Linux y macOS
    curl.exe --ssl-no-revoke --cacert ca.pem https://localhost:8080/api/salud            # Windows: responde "ok"
    curl --cacert ca.pem https://localhost:8080/api/salud                                # Linux y macOS

Usad **solo `servidor.py`**: `Servidor.java` y Docker no tienen las rutas del
fichaje. **No ejecutéis `generar_certificado.sh`**: crea claves nuevas y la
aplicación deja de conectar.

## 2. Emulador (imagen Google APIs, no Google Play, API 34 o superior)

Probado con `system-images;android-36;google_apis;x86_64`. Arrancadlo con la
cámara virtual, instalad la autoridad desde `backend_grupo` y poned PIN y huella.
**La autoridad hay que reinstalarla tras cada reinicio.** `emulator` está en la
carpeta `emulator` del SDK (en Windows, `%LOCALAPPDATA%\Android\Sdk\emulator`),
que no suele estar en el PATH.

    emulator -avd <AVD> -camera-back virtualscene -gpu angle_indirect
    adb root
    adb push ca.pem /data/local/tmp/ac692ebf.0
    adb push instalar_autoridad_emulador.sh /data/local/tmp/
    adb shell sh /data/local/tmp/instalar_autoridad_emulador.sh
    adb shell locksettings set-pin 1234

El script termina con «Autoridad de laboratorio instalada en el almacén del
sistema»: esa es la comprobación. Después registrad una huella en Ajustes (pide
el PIN, `1234`); cada vez que pida tocar el sensor, `adb emu finger touch 1`.

## 3. Aplicación

    adb install <APK>
    Get-FileHash <APK> -Algorithm SHA256       # Linux y macOS: shasum -a 256 <APK>

El resumen debe coincidir con el de la tabla de arriba. Usuarios: `ana` y `luis` con `Practica2024` (rol usuario) y `admin` con
`Administrador` (administrador). Tras «Entrar», «Confirmar» pide la huella.

**Fichaje con QR.** «Escanear QR», en la lista, abre el lector. Poned un PNG de
`backend_grupo/qr_prueba` en la escena con `adb emu virtualscene-image wall <PNG>`
(o `table`) y buscadlo en la ventana del emulador con **Alt** + ratón y **W A S D**.
Encuadrado una vez, los demás PNG se cambian con la misma orden; la escena tarda
unos segundos en mostrarlos.

| QR | Resultado esperado |
|---|---|
| `E000101_autorizado.png`, `E000102_autorizado.png` | Entrada; al repetirlo, salida. Aparece en la lista al pulsar «Recargar» |
| `E000103_no_autorizado.png` | «Esta persona no tiene acceso a la sala» |
| `E999999_desconocido.png` | «Credencial no reconocida» |
| `ajeno_web.png`, `antiguo_detalle.png` | «Código no reconocido», y no abre nada |

**Sin red** (`adb shell cmd connectivity airplane-mode enable`), la aplicación
ofrece «Guardar fichaje sin conexión». Al volver la red (`... disable`),
«Recargar» lo envía y aparece como diferido.

**«No se ha podido conectar»:** backend parado, emulador reiniciado sin
reinstalar la autoridad o certificado que no es el nuestro.

**Prueba de esta nota.** La escribió Jorge Manuel Gutiérrez Melgar. La siguió
de principio a fin Jorge, el autor, el 8 de diciembre de 2026, en un entorno
limpio: Windows 11, un AVD nuevo Google APIs API 36, el backend descomprimido del
zip y el APK entregado. Todo salió como se espera. Se añadió dónde está
`emulator` y que la escena tarda en cambiar de PNG. Ningún otro miembro del grupo
pudo probarla antes de la entrega.
