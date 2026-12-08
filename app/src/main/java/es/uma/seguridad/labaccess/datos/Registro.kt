package es.uma.seguridad.labaccess.datos

/*
 * PASO 5b - Los registros en la version publicada
 *
 * Destino:  app/src/main/java/es/uma/seguridad/appbase/datos/Registro.kt
 *
 * En P3.1 arreglasteis dos fugas de registro: la linea del repositorio que
 * imprimia la respuesta entera del acceso, y el interceptor de OkHttp, que
 * bajasteis de BODY a BASIC.
 *
 * BASIC ya no imprime cuerpos ni cabeceras, pero sigue imprimiendo cada
 * URL, cada codigo de respuesta y cada tamano. En la version publicada eso
 * no deberia salir en absoluto: cualquier aplicacion con permiso de lectura
 * de registros, y cualquiera con el terminal en la mano y adb, lo ve.
 *
 * La regla de la sesion 3.6 es sencilla: en la variante que se publica no
 * hay registros. Y como no se puede confiar en acordarse de quitarlos, se
 * monta de forma que no puedan quedarse.
 *
 * COMO SE USA: donde teniais Log.d(...) ponedlo como Registro.d(...).
 * Son dos sitios en el proyecto base:
 *     datos/Repositorio.kt     la linea del acceso correcto
 *     datos/Repositorio.kt     la advertencia del catch, si la anadisteis en P3.1
 *
 * Para encontrarlos todos, en Android Studio: Edit > Find > Find in Files,
 * buscad   Log.    con el punto incluido.
 */

import android.util.Log
import es.uma.seguridad.labaccess.BuildConfig

object Registro {

    fun d(etiqueta: String, mensaje: String) {
        if (BuildConfig.DEBUG) Log.d(etiqueta, mensaje)
    }

    fun i(etiqueta: String, mensaje: String) {
        if (BuildConfig.DEBUG) Log.i(etiqueta, mensaje)
    }

    fun w(etiqueta: String, mensaje: String) {
        if (BuildConfig.DEBUG) Log.w(etiqueta, mensaje)
    }

    /**
     * Para errores que SI interesa ver en produccion. Nunca con datos del
     * usuario: el tipo de la excepcion y el sitio, nada mas.
     */
    fun error(etiqueta: String, mensaje: String) {
        Log.e(etiqueta, mensaje)
    }
}

/*
 * ---------------------------------------------------------------------------
 * Por que esto no lo arregla solo la ofuscacion del paso 6
 * ---------------------------------------------------------------------------
 *
 * R8 renombra clases y metodos, pero no borra llamadas a Log: esas llamadas
 * hacen algo, y R8 no puede saber que no las quereis. Hay una regla que se
 * lo dice (-assumenosideeffects sobre android.util.Log), pero depende de
 * que las optimizaciones esten activadas y es facil de romper sin darse
 * cuenta.
 *
 * Una comprobacion explicita en el codigo se ve, se audita y no depende de
 * la configuracion del compilador. Es la que pide la sesion 3.6.
 */
