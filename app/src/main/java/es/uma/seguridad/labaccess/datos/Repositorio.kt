package es.uma.seguridad.labaccess.datos

import es.uma.seguridad.labaccess.modelo.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.net.ssl.SSLException

/* ==========================================================================
   EL REPOSITORIO
   Teoría: sesión 2.5.4 (arquitectura por capas) y 2.4.5 (corrutinas).

   Es la ÚNICA puerta de acceso a los datos. La interfaz no sabe si la
   información viene de la red o de la base de datos local, y no debe saberlo.
   Cuando en el Bloque III se añada cifrado o anclaje de certificados se hará
   aquí y en el cliente de red, nunca en las pantallas.

   Fíjate en que todo el trabajo va dentro de withContext(Dispatchers.IO): es
   la regla de la sesión 2.4.5, nada de red ni de disco en el hilo principal.
   ========================================================================== */

class Repositorio(
    private val api: ApiServicio,
    private val sesion: AlmacenSesion,
    /*
     * Fichaje con QR: cola cifrada para los fichajes hechos sin red. Lleva
     * valor por defecto para que las pruebas que no la usan no cambien, y va
     * antes de proveedorDao para no romper la lambda final de las llamadas.
     */
    private val cola: ColaFichajes = ColaFichajes.Vacia,
    /*
     * [P3.1] Antes se recibía el DAO ya construido. Ahora la base de datos
     * está cifrada con una contraseña que sólo existe tras desbloquear la
     * sesión con la huella, así que se pide cuando hace falta. Devuelve null
     * si la sesión no está abierta.
     */
    private val proveedorDao: () -> RegistroAccesoDao?
) {

    /** Serializa el vaciado de la cola si sincronizar() y obtenerRegistros() coinciden. */
    private val mutexSincronizacion = Mutex()

    /**
     * Inicia sesión contra el backend y guarda el token si todo va bien.
     *
     * Devuelve un EstadoUi en lugar de lanzar excepciones: el fallo es un
     * estado más del flujo normal, como se vio en la sesión 2.4.5.
     */
    suspend fun iniciarSesion(usuario: String, clave: String): EstadoUi<RespuestaLogin> =
        withContext(Dispatchers.IO) {
            try {
                val respuesta = api.login(PeticionLogin(usuario, clave))

                /* ----------------------------------------------------------
                   EL REGISTRO DELIBERADO

                   Esta línea es el ejemplo de la sesión 2.4.3 puesto en una
                   aplicación de verdad. RespuestaLogin es una clase de datos,
                   así que su toString() lo genera el compilador e incluye
                   TODOS los campos... incluido el token.

                   Nadie ha escrito «imprime el token»: han escrito «imprime
                   el objeto». El resultado es el mismo.

                   En la sección 5.1 lo verás en logcat. Después prueba a
                   comentar esta línea, vuelve a ejecutar y comprueba que el
                   token desaparece: así demuestras la causa en lugar de
                   suponerla.
                   ---------------------------------------------------------- */
                // [P3.1 · paso 2a] Antes: Log.d("Repositorio", "Login correcto: $respuesta"),
                // que volcaba el token entero vía el toString() de la data class.
                Registro.d("Repositorio", "Login correcto")

                sesion.guardarSesion(respuesta.token, respuesta.usuario)
                EstadoUi.Exito(respuesta)

            } catch (e: HttpException) {
                /*
                 * El servidor ha respondido, pero con un código de error.
                 * 401 es contraseña incorrecta y 404 usuario inexistente: los
                 * tratamos IGUAL a propósito, para no confirmar qué cuentas
                 * existen. Es la idea de la sesión 2.4.5 sobre los mensajes
                 * que cuentan de más.
                 */
                when (e.code()) {
                    401, 404 -> EstadoUi.Error(MotivoError.CredencialesNoValidas)
                    else -> EstadoUi.Error(MotivoError.Desconocido)
                }
            } catch (e: SSLException) {
                // [Cierre] Certificado no anclado o error TLS: no es falta de red.
                Registro.w("Repositorio", "Fallo TLS al iniciar sesión: ${e.javaClass.simpleName}")
                EstadoUi.Error(MotivoError.ConexionNoSegura)
            } catch (e: IOException) {
                // No ha habido respuesta: red caída, backend apagado, dirección mal puesta
                EstadoUi.Error(MotivoError.SinConexion)
            } catch (e: Exception) {
                /*
                 * Cualquier otra cosa. Fíjate en lo que NO se hace: no se
                 * devuelve e.message a la interfaz. Esos mensajes llevan rutas,
                 * consultas y direcciones de servidor.
                 *
                 * [P3.1 · paso 4a] Pero tampoco se calla: un catch silencioso
                 * escondía los fallos del almacén de claves (tercera
                 * prohibición de la diapositiva 21). Se registra el TIPO de
                 * fallo y su causa, nunca el contenido ni el mensaje.
                 */
                Registro.w(
                    "Repositorio",
                    "Fallo al iniciar sesión: ${e.javaClass.simpleName}" +
                        " / causa: ${e.cause?.javaClass?.simpleName}"
                )
                EstadoUi.Error(MotivoError.Desconocido)
            }
        }

    /**
     * Descarga los registros de acceso del vigilante, guarda una copia local y los devuelve.
     * Si la red falla, devuelve la copia local en lugar de un error.
     */
    suspend fun obtenerRegistros(): EstadoUi<List<RegistroAcceso>> =
        withContext(Dispatchers.IO) {

            /*
             * El operador ?: de la sesión 2.4.2 en su uso más típico: si no hay
             * token se sale de la función con un estado de error. No hay !!, no
             * hay comprobación que se pueda olvidar, y el compilador no deja
             * continuar con un valor que podría faltar.
             */
            val token = sesion.obtenerToken()
                ?: return@withContext EstadoUi.Error(MotivoError.SesionCaducada)
            val vigilante = sesion.obtenerUsuario() ?: ""

            // [P3.1] La base de datos cifrada sólo existe con la sesión abierta
            val dao = proveedorDao()

            // Envía primero los fichajes encolados sin red de este vigilante para
            // que la lista que devuelve el servidor ya los incluya.
            sincronizarPendientes()

            try {
                val respuesta = api.registros("Bearer $token")

                // Copia local (cifrada), marcada con su vigilante
                dao?.guardar(
                    respuesta.registros.map { registro ->
                        RegistroAccesoEntidad(
                            id = registro.id,
                            persona = registro.persona,
                            detalle = registro.detalle,
                            fecha = registro.fecha,
                            vigilante = vigilante
                        )
                    }
                )
                EstadoUi.Exito(respuesta.registros)

            } catch (e: HttpException) {
                if (e.code() == 401) {
                    return@withContext EstadoUi.Error(MotivoError.SesionCaducada)
                }
                Registro.w("Repositorio", "Error HTTP al obtener registros: ${e.code()}")
                leerCopiaLocalOSinConexion(dao, vigilante)
            } catch (e: SSLException) {
                /*
                 * [Cierre] Con un fallo TLS NO se enseña la copia local: el
                 * vigilante vería datos de antes como si la conexión fuera bien,
                 * justo cuando puede haber alguien en medio. Se le dice.
                 */
                Registro.w("Repositorio", "Fallo TLS al obtener registros: ${e.javaClass.simpleName}")
                EstadoUi.Error(MotivoError.ConexionNoSegura)
            } catch (e: Exception) {
                Registro.w("Repositorio", "Fallo al obtener registros: ${e.javaClass.simpleName}")
                leerCopiaLocalOSinConexion(dao, vigilante)
            }
        }

    /**
     * Si la red o el servidor fallan (sin que el token haya sido rechazado),
     * recurrimos a la copia local cifrada de este vigilante.
     */
    private suspend fun leerCopiaLocalOSinConexion(
        dao: RegistroAccesoDao?,
        vigilante: String
    ): EstadoUi<List<RegistroAcceso>> {
        val copiaLocal = try {
            dao?.obtenerDe(vigilante).orEmpty()
        } catch (e: Exception) {
            Registro.w("Repositorio", "Copia local no disponible")
            emptyList()
        }
        return if (copiaLocal.isEmpty()) {
            EstadoUi.Error(MotivoError.SinConexion)
        } else {
            EstadoUi.Exito(
                copiaLocal.map { fila ->
                    RegistroAcceso(fila.id, fila.persona, fila.detalle, fila.fecha)
                }
            )
        }
    }

    suspend fun obtenerPerfil(): EstadoUi<Perfil> = withContext(Dispatchers.IO) {
        val token = sesion.obtenerToken()
            ?: return@withContext EstadoUi.Error(MotivoError.SesionCaducada)
        try {
            EstadoUi.Exito(api.perfil("Bearer $token"))
        } catch (e: HttpException) {
            when (e.code()) {
                401 -> EstadoUi.Error(MotivoError.SesionCaducada)
                else -> EstadoUi.Error(MotivoError.Desconocido)
            }
        } catch (e: SSLException) {
            Registro.w("Repositorio", "Fallo TLS al obtener perfil: ${e.javaClass.simpleName}")
            EstadoUi.Error(MotivoError.ConexionNoSegura)
        } catch (e: IOException) {
            EstadoUi.Error(MotivoError.SinConexion)
        } catch (e: Exception) {
            Registro.w("Repositorio", "Fallo al obtener perfil: ${e.javaClass.simpleName}")
            EstadoUi.Error(MotivoError.Desconocido)
        }
    }

    suspend fun obtenerRegistro(id: Int): EstadoUi<RegistroAcceso> =
        withContext(Dispatchers.IO) {
            val token = sesion.obtenerToken()
                ?: return@withContext EstadoUi.Error(MotivoError.SesionCaducada)
            try {
                EstadoUi.Exito(api.registro("Bearer $token", id))
            } catch (e: HttpException) {
                when (e.code()) {
                    401 -> EstadoUi.Error(MotivoError.SesionCaducada)
                    else -> EstadoUi.Error(MotivoError.Desconocido)
                }
            } catch (e: SSLException) {
                Registro.w("Repositorio", "Fallo TLS al obtener registro: ${e.javaClass.simpleName}")
                EstadoUi.Error(MotivoError.ConexionNoSegura)
            } catch (e: IOException) {
                /*
                 * [Cierre] Sin red, el detalle sale de la misma copia local
                 * cifrada que enseña la lista, y solo si es de este vigilante.
                 * Antes la lista se veía sin red pero cada registro no.
                 */
                leerUnoDeCopiaLocal(id) ?: EstadoUi.Error(MotivoError.SinConexion)
            } catch (e: Exception) {
                Registro.w("Repositorio", "Fallo al obtener registro: ${e.javaClass.simpleName}")
                EstadoUi.Error(MotivoError.Desconocido)
            }
        }

    /** El registro de la copia local de este vigilante, o null si no está. */
    private suspend fun leerUnoDeCopiaLocal(id: Int): EstadoUi<RegistroAcceso>? {
        val vigilante = sesion.obtenerUsuario() ?: return null
        val fila = try {
            proveedorDao()?.obtenerUnoDe(id, vigilante)
        } catch (e: Exception) {
            Registro.w("Repositorio", "Copia local no disponible")
            null
        } ?: return null
        return EstadoUi.Exito(RegistroAcceso(fila.id, fila.persona, fila.detalle, fila.fecha))
    }

    /* ----------------------------------------------------------------------
       FICHAJE CON QR (contrato común, docs/plan_fichaje_qr.md)
       ---------------------------------------------------------------------- */

    /**
     * Consulta quién es el dueño de una credencial (GET /api/empleados/{codigo}).
     * 404 → CredencialDesconocida, 401 → SesionCaducada, sin red → SinConexion.
     */
    suspend fun consultarEmpleado(codigo: String): EstadoUi<Empleado> =
        withContext(Dispatchers.IO) {
            val token = sesion.obtenerToken()
                ?: return@withContext EstadoUi.Error(MotivoError.SesionCaducada)
            try {
                EstadoUi.Exito(api.empleado("Bearer $token", codigo))
            } catch (e: HttpException) {
                when (e.code()) {
                    404 -> EstadoUi.Error(MotivoError.CredencialDesconocida)
                    401 -> EstadoUi.Error(MotivoError.SesionCaducada)
                    else -> {
                        Registro.w("Repositorio", "Error HTTP al consultar empleado: ${e.code()}")
                        EstadoUi.Error(MotivoError.Desconocido)
                    }
                }
            } catch (e: SSLException) {
                // [Cierre] Sin la opción de guardar sin conexión: no falta la red.
                Registro.w("Repositorio", "Fallo TLS al consultar empleado: ${e.javaClass.simpleName}")
                EstadoUi.Error(MotivoError.ConexionNoSegura)
            } catch (e: IOException) {
                EstadoUi.Error(MotivoError.SinConexion)
            } catch (e: Exception) {
                Registro.w("Repositorio", "Fallo al consultar empleado: ${e.javaClass.simpleName}")
                EstadoUi.Error(MotivoError.Desconocido)
            }
        }

    /**
     * Registra la entrada o la salida de un empleado (POST /api/fichajes).
     * 201 → Registrado, 403 → NoAutorizado, 404 → CredencialDesconocida,
     * 401 → SesionCaducada. Un fallo de TLS (SSLException) no se encola nunca.
     * Sin red (IOException) → cola.encolar(...) y Pendiente. Un 5xx no se encola.
     * Un tiempo de espera agotado tampoco: la petición pudo llegar y registrarse,
     * y reenviarla desde la cola contaría el fichaje dos veces (el servidor
     * alterna entrada y salida). Se devuelve SinConexion y decide el vigilante.
     */
    suspend fun fichar(codigo: String): EstadoUi<ResultadoFichaje> =
        withContext(Dispatchers.IO) {
            val token = sesion.obtenerToken()
                ?: return@withContext EstadoUi.Error(MotivoError.SesionCaducada)
            val vigilante = sesion.obtenerUsuario()
                ?: return@withContext EstadoUi.Error(MotivoError.SesionCaducada)

            try {
                val fichaje = api.fichar(
                    "Bearer $token",
                    PeticionFichaje(codigo = codigo, horaLocal = null)
                )
                EstadoUi.Exito(ResultadoFichaje.Registrado(fichaje))
            } catch (e: HttpException) {
                when (e.code()) {
                    403 -> EstadoUi.Error(MotivoError.NoAutorizado)
                    404 -> EstadoUi.Error(MotivoError.CredencialDesconocida)
                    401 -> EstadoUi.Error(MotivoError.SesionCaducada)
                    else -> {
                        Registro.w("Repositorio", "Error HTTP al fichar: ${e.code()}")
                        EstadoUi.Error(MotivoError.Desconocido)
                    }
                }
            } catch (e: SSLException) {
                // Un fallo TLS / anclaje no es falta de red: nunca se encola.
                Registro.w("Repositorio", "Fallo TLS al fichar: ${e.javaClass.simpleName}")
                EstadoUi.Error(MotivoError.ConexionNoSegura)
            } catch (e: SocketTimeoutException) {
                Registro.w("Repositorio", "Tiempo agotado al fichar: no se encola")
                EstadoUi.Error(MotivoError.SinConexion)
            } catch (e: IOException) {
                try {
                    cola.encolar(vigilante, codigo, horaLocalActual())
                    EstadoUi.Exito(ResultadoFichaje.Pendiente(codigo))
                } catch (errorCola: Exception) {
                    Registro.w("Repositorio", "No se pudo encolar fichaje: ${errorCola.javaClass.simpleName}")
                    EstadoUi.Error(MotivoError.Desconocido)
                }
            } catch (e: Exception) {
                Registro.w("Repositorio", "Fallo al fichar: ${e.javaClass.simpleName}")
                EstadoUi.Error(MotivoError.Desconocido)
            }
        }

    /**
     * Envía los fichajes de la cola de ESTE vigilante con su hora_local y quita
     * los que el servidor acepta (201) o rechaza definitivamente (400, 403, 404).
     * Con 401, 5xx o fallo de red/TLS se detiene y conserva el resto.
     * Devuelve cuántos fichajes ha aceptado el servidor. Se llama al cargar la lista.
     */
    suspend fun sincronizarPendientes(): Int =
        withContext(Dispatchers.IO) {
            mutexSincronizacion.withLock {
                val token = sesion.obtenerToken() ?: return@withLock 0
                val vigilante = sesion.obtenerUsuario() ?: return@withLock 0

                val pendientes = try {
                    cola.pendientes(vigilante)
                } catch (e: Exception) {
                    Registro.w("Repositorio", "Cola no disponible al sincronizar: ${e.javaClass.simpleName}")
                    return@withLock 0
                }
                if (pendientes.isEmpty()) return@withLock 0

                var enviados = 0
                for (item in pendientes) {
                    try {
                        api.fichar(
                            "Bearer $token",
                            PeticionFichaje(codigo = item.codigo, horaLocal = item.horaLocal)
                        )
                        enviados++
                        // Si no se puede quitar, se para: seguir enviando con la
                        // cola en un estado que no corresponde no tiene sentido.
                        if (!quitarDeCola(item.id)) break
                    } catch (e: HttpException) {
                        when (e.code()) {
                            400, 403, 404 -> quitarDeCola(item.id)
                            401 -> break
                            else -> {
                                Registro.w("Repositorio", "Error HTTP al sincronizar: ${e.code()}")
                                break
                            }
                        }
                    } catch (e: SSLException) {
                        Registro.w("Repositorio", "Fallo TLS al sincronizar: ${e.javaClass.simpleName}")
                        break
                    } catch (e: IOException) {
                        break
                    } catch (e: Exception) {
                        Registro.w("Repositorio", "Fallo al sincronizar: ${e.javaClass.simpleName}")
                        break
                    }
                }
                enviados
            }
        }

    /** Quita un fichaje de la cola. Devuelve false si no se ha podido. */
    private suspend fun quitarDeCola(id: Long): Boolean =
        try {
            cola.quitar(id)
            true
        } catch (e: Exception) {
            Registro.w("Repositorio", "No se pudo quitar de la cola: ${e.javaClass.simpleName}")
            false
        }

    private fun horaLocalActual(): String =
        LocalDateTime.now().format(FORMATO_HORA_LOCAL)

    /** Cuántos fichajes de este vigilante esperan en la cola. */
    suspend fun contarPendientes(): Int =
        withContext(Dispatchers.IO) {
            val vigilante = sesion.obtenerUsuario() ?: return@withContext 0
            try {
                cola.cuantos(vigilante)
            } catch (e: Exception) {
                Registro.w("Repositorio", "Cola no disponible: ${e.javaClass.simpleName}")
                0
            }
        }

    /**
     * Cierra la sesión.
     *
     * [P3.1] SesionLocal.cerrarSesion() borra ahora TODO lo del vigilante en el
     * dispositivo: secretos en memoria, preferencias y el fichero de la base de
     * datos cifrada con su -wal y su -shm. Antes sólo se vaciaban las
     * preferencias y los registros se quedaban en disco, en claro, para el
     * siguiente vigilante del relevo.
     */
    suspend fun cerrarSesion() {
        withContext(Dispatchers.IO) {
            sesion.cerrarSesion()
        }
    }

    private companion object {
        val FORMATO_HORA_LOCAL: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
    }
}
