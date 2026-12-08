package es.uma.seguridad.labaccess.modelo

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/* ==========================================================================
   MODELADO DE DATOS Y DE ESTADOS
   Teoría: sesión 2.4, apartado 2.4.3 (clases de datos y clases selladas).

   Aquí no hay lógica: sólo la forma de los datos que entran y salen, y los
   estados por los que pasa una pantalla. Es el fichero más corto del proyecto
   y el que más decisiones de seguridad condiciona.
   ========================================================================== */

/** Petición que se envía a POST /api/login */
@Serializable
data class PeticionLogin(
    val usuario: String,
    val clave: String
)

/**
 * Respuesta de POST /api/login.
 *
 * ATENCIÓN — sesión 2.4.3: esta clase guarda un token de sesión y, por ser una
 * clase de datos, el compilador le genera un toString() que incluye TODOS los
 * campos. Si en algún momento se registra este objeto, o aparece en el mensaje
 * de una excepción, el token sale completo en logcat.
 *
 * En Repositorio.kt hay una línea que lo registra a propósito, y en la sección
 * 5.1 de la práctica lo verás con tus propios ojos. En P3.1 lo corregirás.
 */
@Serializable
data class RespuestaLogin(
    val token: String,
    val usuario: String,
    val nombre: String,
    val rol: String
) {
    /**
     * [P3.1] Defensa en profundidad: aunque alguien vuelva a escribir
     * «imprime el objeto», el token no sale. El toString() generado se sustituye
     * por uno que lo oculta.
     */
    override fun toString(): String =
        "RespuestaLogin(token=<oculto>, usuario=$usuario, nombre=$nombre, rol=$rol)"
}

/**
 * Un registro de paso por el control de acceso a la sala crítica, devuelto por
 * GET /api/elementos.
 *
 * El backend es común a toda la asignatura y no conoce nuestro dominio: sigue
 * llamando «elementos» a su recurso y «titulo» y «contenido» a sus campos. Esos
 * nombres son el contrato con el servidor y no se tocan; @SerialName hace de
 * traductor entre su JSON y nuestro modelo. Los valores por defecto hacen que
 * un campo que falte no tumbe la aplicación.
 */
@Serializable
data class RegistroAcceso(
    val id: Int = 0,
    @SerialName("titulo") val persona: String = "",
    @SerialName("contenido") val detalle: String = "",
    val fecha: String = ""
)

/** Envoltorio de la respuesta de GET /api/elementos: la clave JSON sigue siendo «elementos». */
@Serializable
data class RespuestaRegistros(
    @SerialName("elementos") val registros: List<RegistroAcceso>
)

/**
 * Datos personales devueltos por GET /api/perfil.
 *
 * Fíjate en que aquí hay un DNI. Cuando en la sección 6.2 hagáis el inventario
 * de datos sensibles, éste es uno de los que hay que anotar.
 */
@Serializable
data class Perfil(
    val usuario: String = "",
    val nombre: String = "",
    val correo: String = "",
    val dni: String = "",
    val rol: String = ""
)

/* --------------------------------------------------------------------------
   FICHAJE CON QR (contrato común, docs/plan_fichaje_qr.md)

   El QR de la credencial lleva solo el código del empleado
   (appsegura://credencial/E000101). Con él se consulta quién es y se registra
   su entrada o su salida. El servidor decide si es ENTRADA o SALIDA y pone la
   hora; el vigilante sale del token, nunca del cuerpo.
   -------------------------------------------------------------------------- */

/** Respuesta de GET /api/empleados/{codigo}. */
@Serializable
data class Empleado(
    val codigo: String = "",
    val nombre: String = "",
    val departamento: String = "",
    val autorizado: Boolean = false,
    /** true si su último fichaje fue una entrada: el siguiente será una salida. */
    val dentro: Boolean = false
)

/**
 * Cuerpo de POST /api/fichajes.
 *
 * horaLocal es null en un fichaje normal. Solo se rellena al enviar un fichaje
 * que se quedó en la cola por falta de red ("AAAA-MM-DD HH:MM", hora del
 * terminal), y el servidor lo marca como diferido.
 */
@Serializable
data class PeticionFichaje(
    val codigo: String,
    @SerialName("hora_local") val horaLocal: String? = null
)

/** Respuesta de POST /api/fichajes. tipo es "ENTRADA" o "SALIDA". */
@Serializable
data class Fichaje(
    val id: Int = 0,
    val codigo: String = "",
    val nombre: String = "",
    val tipo: String = "",
    @SerialName("fecha_hora") val fechaHora: String = "",
    val diferido: Boolean = false
)

/** Lo que devuelve el repositorio al fichar. */
sealed interface ResultadoFichaje {
    /** El servidor lo ha registrado. */
    data class Registrado(val fichaje: Fichaje) : ResultadoFichaje

    /** No había red: se ha guardado cifrado en la cola y se enviará después. */
    data class Pendiente(val codigo: String) : ResultadoFichaje
}

/* --------------------------------------------------------------------------
   ESTADOS DE LA INTERFAZ

   Una clase sellada: el compilador conoce TODAS las variantes posibles, así
   que un when que las cubra todas no necesita rama por defecto, y si mañana
   se añade una variante el compilador señala cada sitio que hay que revisar.

   Míralo en acción en ui/PantallaLogin.kt y ui/PantallaLista.kt.

   PARA EL CUADERNO: si añadieras aquí un estado SesionCaducada, ¿qué te diría
   el compilador? ¿Y si en las pantallas se hubiera usado un else genérico?
   -------------------------------------------------------------------------- */

sealed interface EstadoUi<out T> {
    data object Reposo : EstadoUi<Nothing>
    data object Cargando : EstadoUi<Nothing>
    data class Exito<T>(val datos: T) : EstadoUi<T>
    data class Error(val motivo: MotivoError) : EstadoUi<Nothing>
}

/**
 * Los motivos de error.
 *
 * Modelar el fallo como un estado, y no como una excepción suelta, obliga a
 * decidir qué se muestra al usuario en cada caso. Fíjate en que el motivo NO
 * lleva el mensaje crudo de la excepción: en la sesión 2.4.5 vimos que esos
 * mensajes suelen contener rutas, direcciones de servidor y detalles internos
 * que no deben llegar a la pantalla.
 *
 * Fíjate también en que no hay un motivo «UsuarioNoExiste» separado de
 * «ContraseñaIncorrecta». Es deliberado, y el Repositorio explica por qué.
 */
sealed interface MotivoError {
    data object SinConexion : MotivoError
    data object CredencialesNoValidas : MotivoError
    data object SesionCaducada : MotivoError
    data object Desconocido : MotivoError

    /** Fichaje: el código no corresponde a ningún empleado (404). */
    data object CredencialDesconocida : MotivoError

    /** Fichaje: el empleado existe pero no tiene acceso a la sala (403). */
    data object NoAutorizado : MotivoError

    /**
     * [Cierre] Hay red, pero la conexión TLS no se ha podido establecer: el
     * certificado no es de una autoridad del sistema o su clave no es una de
     * las ancladas (SSLException). Puede ser un intermediario. No es lo mismo
     * que no tener red: no se muestra la copia local ni se encola nada.
     */
    data object ConexionNoSegura : MotivoError
}
