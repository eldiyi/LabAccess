package es.uma.seguridad.labaccess.ui

/* ==========================================================================
   VALIDACIÓN DE LO QUE ENTRA DE FUERA · P3.3 y fichaje con QR
   Responsable: Pablo Cervantes Pardo.

   La aplicación tiene dos puertas por las que llega un dato escrito por
   alguien que no es la propia aplicación:

     1. El enlace profundo appsegura://detalle/{id} (P2.3). Cualquier
        aplicación del terminal puede invocarlo. Trae el identificador de un
        registro.
     2. El código QR que lee la cámara. Cualquiera puede imprimir un QR y
        ponerlo delante del terminal de la garita. Trae el código de un
        empleado: appsegura://credencial/E000101.

   Las dos pasan por aquí, así que hay un único sitio donde se decide qué es
   un dato válido. NavType.IntType ya descarta lo que no es un entero en el
   enlace profundo, pero no comprueba el rango; y el QR llega como texto
   libre, sin ningún tipo que filtre nada.

   Lo que esto NO hace: decidir si el empleado puede entrar ni si el registro
   es de este vigilante. Eso es autorización y vive en el servidor.
   ========================================================================== */
object EntradaExterna {

    /** Un QR de credencial de LabAccess no necesita más que esto. */
    private const val LONGITUD_MAXIMA_QR = 64

    /** Código de empleado: "E" mayúscula y 6 cifras ASCII. */
    private val FORMATO_CODIGO_EMPLEADO = Regex("^E[0-9]{6}$")

    /**
     * Formato del QR de credencial: el esquema propio, el host «credencial» y
     * el código del empleado. Se compara entero (matchEntire), sin espacios,
     * mayúsculas en el esquema, parámetros ni fragmentos. El QR solo lleva el
     * código: el nombre y si puede entrar los dice el servidor.
     */
    private val FORMATO_QR = Regex("^appsegura://credencial/(E[0-9]{6})$")

    /**
     * Valida un identificador que ya es un entero (enlace profundo del detalle).
     * Devuelve null si no es positivo.
     */
    fun idRegistro(valor: Int): Int? = valor.takeIf { it > 0 }

    /**
     * Valida un código de empleado que llega por la navegación
     * (ruta credencial/{codigo}). Devuelve null si no encaja.
     */
    fun codigoEmpleado(valor: String?): String? =
        valor?.takeIf { FORMATO_CODIGO_EMPLEADO.matches(it) }

    /**
     * Valida el texto leído de un QR. Devuelve el código del empleado si es
     * una credencial de LabAccess, o null para cualquier otra cosa: URL de
     * otra web, otro esquema, el antiguo enlace del detalle, texto...
     *
     * El contenido rechazado NO se muestra ni se registra: puede ser cualquier
     * cosa que alguien haya decidido imprimir.
     */
    fun codigoDesdeQr(texto: String?): String? {
        if (texto == null || texto.length > LONGITUD_MAXIMA_QR) return null
        return FORMATO_QR.matchEntire(texto)?.groupValues?.get(1)
    }
}
