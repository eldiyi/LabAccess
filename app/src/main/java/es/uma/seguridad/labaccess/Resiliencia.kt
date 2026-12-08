package es.uma.seguridad.labaccess

/*
 * ===========================================================================
 *  PASO 8 - MEDIDA 1 DE 3: comprobar la firma del propio artefacto
 * ===========================================================================
 *
 *  Destino:  app/src/main/java/es/uma/seguridad/appbase/Resiliencia.kt
 *            (se copia con ESE nombre, no con el de este fichero)
 *
 *  ELEGID UNA SOLA de las tres medidas. Las tres definen el mismo
 *  "object Resiliencia" con el mismo metodo "comprobar", asi que la linea
 *  que se anade en MainActivity es la misma en los tres casos:
 *
 *      override fun onCreate(savedInstanceState: Bundle?) {
 *          super.onCreate(savedInstanceState)
 *          Resiliencia.comprobar(this)        // <-- esta
 *          ...
 *      }
 *
 *  ---------------------------------------------------------------------------
 *  CONTRA QUE ADVERSARIO PROTEGE
 *  ---------------------------------------------------------------------------
 *  Contra quien coge vuestro .apk, lo modifica (quita el anclaje de P3.2,
 *  activa los registros, cambia la direccion del backend) y lo redistribuye.
 *  Al modificarlo tiene que volver a firmarlo, y no tiene vuestra clave
 *  privada, asi que la firma sera otra y esta comprobacion lo detecta.
 *
 *  ---------------------------------------------------------------------------
 *  COMO SE ELUDE
 *  ---------------------------------------------------------------------------
 *  Buscando la constante de abajo en el artefacto decompilado y poniendo en
 *  su sitio el resumen de la clave del atacante. O mas simple: borrando la
 *  llamada de MainActivity. Las dos cosas requieren volver a firmar, que es
 *  justo lo que el atacante ya iba a hacer.
 *
 *  ---------------------------------------------------------------------------
 *  CUANTO CUESTA ELUDIRLA - rellenadlo vosotros tras intentarlo
 *  ---------------------------------------------------------------------------
 *  Con las herramientas de P2.1 (jadx para leer, apktool para reconstruir,
 *  apksigner para firmar), a alguien que lo haya hecho antes le lleva
 *  ________ minutos. A nosotros nos ha llevado ________.
 *
 *  ---------------------------------------------------------------------------
 *  QUE PASA SI ALGUIEN LA ELUDE
 *  ---------------------------------------------------------------------------
 *  Nada mas: no es una capa de la que dependa ningun dato. Ese es el punto.
 *  La medida encarece el trabajo y descarta al atacante perezoso; no
 *  protege ningun secreto, porque el secreto sigue estando donde estaba.
 * ===========================================================================
 */

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import android.util.Log
import java.security.MessageDigest

object Resiliencia {

    private const val ETIQUETA = "RESILIENCIA"

    /**
     * Resumen SHA-256 del certificado con el que firmasteis el artefacto.
     *
     * COMO SE OBTIENE: lo imprime apksigner en el paso 1, en la linea
     *
     *     Signer #1 certificate SHA-256 digest: 3f2a1b...
     *
     * Ese valor viene en hexadecimal con dos puntos o sin ellos. Pegadlo
     * aqui en MINUSCULAS y SIN separadores.
     */
    // [LabAccess · P3.3 6.1] Certificado de la clave del grupo (claves-grupo.jks,
    // alias grupo, CN=LabAccess). Si algún día se firma con otra clave, hay que
    // cambiarlo aquí, o dirá siempre «distinta».
    private const val FIRMA_ESPERADA = "cb33d8320c7d05e8d8fb071dfed2fa25898dde80b326d576cffc431d278b4aa5"

    fun comprobar(contexto: Context) {
        val actual = resumenDeLaFirma(contexto)

        if (actual == null) {
            Log.w(ETIQUETA, "No se ha podido leer la firma del artefacto")
            return
        }

        if (actual.equals(FIRMA_ESPERADA, ignoreCase = true)) {
            Log.w(ETIQUETA, "Firma correcta")
        } else {
            Log.w(ETIQUETA, "FIRMA DISTINTA DE LA ESPERADA")
            Log.w(ETIQUETA, "  esperada: $FIRMA_ESPERADA")
            Log.w(ETIQUETA, "  real:     $actual")

            // Que hacer aqui es una DECISION, y hay que justificarla en el
            // documento. Cerrar la aplicacion de golpe es lo mas vistoso y
            // lo mas facil de parchear. Degradar la funcionalidad, o avisar
            // al servidor, es mas util y mas discreto.
            //
            // Para la practica basta con el registro. Si quereis probar el
            // cierre, descomentad:
            //
            // (contexto as? android.app.Activity)?.finishAffinity()
        }
    }

    private fun resumenDeLaFirma(contexto: Context): String? = try {
        val gestor = contexto.packageManager
        val paquete = contexto.packageName

        val firmas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = gestor.getPackageInfo(
                paquete, PackageManager.GET_SIGNING_CERTIFICATES
            )
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            gestor.getPackageInfo(paquete, PackageManager.GET_SIGNATURES).signatures
        }

        firmas?.firstOrNull()?.let { firma ->
            MessageDigest.getInstance("SHA-256")
                .digest(firma.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }
    } catch (e: Exception) {
        Log.w(ETIQUETA, "Error al leer la firma: ${e.javaClass.simpleName}")
        null
    }
}

/*
 * ---------------------------------------------------------------------------
 *  COMO COMPROBAR QUE FUNCIONA
 * ---------------------------------------------------------------------------
 *
 *  1. Con el artefacto de publicacion instalado, mirad el registro:
 *
 *         adb logcat -d -s RESILIENCIA
 *
 *     Tiene que decir "Firma correcta".
 *
 *  2. Ahora instalad la variante de DEPURACION, que esta firmada con la
 *     clave automatica de Android Studio y por tanto tiene otra firma:
 *
 *         adb uninstall es.uma.seguridad.labaccess
 *         .\gradlew.bat installDebug          (Windows)
 *         ./gradlew installDebug              (Linux y macOS)
 *         adb logcat -c
 *         (abrid la aplicacion)
 *         adb logcat -d -s RESILIENCIA
 *
 *     Tiene que decir "FIRMA DISTINTA DE LA ESPERADA". Esa es la captura
 *     que va al cuaderno.
 *
 *  3. Y la pregunta honesta: acabais de "eludir" vuestra propia medida sin
 *     ninguna herramienta, simplemente instalando otra variante. Cuanto mas
 *     costaria hacerlo con intencion?
 */
