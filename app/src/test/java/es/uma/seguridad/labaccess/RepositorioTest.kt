package es.uma.seguridad.labaccess

import es.uma.seguridad.labaccess.datos.*
import es.uma.seguridad.labaccess.modelo.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLPeerUnverifiedException

/**
 * Pruebas unitarias de la capa de red y repositorio (API remota + respaldo local).
 * No añaden dependencias externas: usan dobles en memoria sobre ApiServicio,
 * AlmacenSesion y RegistroAccesoDao.
 */
class RepositorioTest {

    private class SesionFalsa(
        var token: String? = null,
        var usuario: String? = null
    ) : AlmacenSesion {
        var sesionesCerradas = 0
        override fun guardarSesion(token: String, usuario: String) {
            this.token = token
            this.usuario = usuario
        }
        override fun obtenerToken(): String? = token
        override fun obtenerUsuario(): String? = usuario
        override fun cerrarSesion() {
            token = null
            usuario = null
            sesionesCerradas++
        }
    }

    private class DaoFalso(inicial: List<RegistroAccesoEntidad> = emptyList()) : RegistroAccesoDao {
        val filas = inicial.associateBy { it.id }.toMutableMap()
        override suspend fun obtenerDe(vigilante: String): List<RegistroAccesoEntidad> =
            filas.values.filter { it.vigilante == vigilante }.sortedByDescending { it.fecha }
        override suspend fun obtenerUnoDe(id: Int, vigilante: String): RegistroAccesoEntidad? =
            filas[id]?.takeIf { it.vigilante == vigilante }
        override suspend fun guardar(registros: List<RegistroAccesoEntidad>) {
            registros.forEach { filas[it.id] = it }
        }
        override suspend fun borrarDe(vigilante: String) {
            filas.entries.removeIf { it.value.vigilante == vigilante }
        }
    }

    private class ColaFalsa(
        private val fallarAlEncolar: Boolean = false,
        private val fallarAlQuitar: Boolean = false
    ) : ColaFichajes {
        data class Entrada(val id: Long, val vigilante: String, val codigo: String, val horaLocal: String)

        private var siguienteId = 1L
        val entradas = mutableListOf<Entrada>()

        override suspend fun encolar(vigilante: String, codigo: String, horaLocal: String) {
            if (fallarAlEncolar) throw IllegalStateException("Base bloqueada")
            entradas.add(Entrada(siguienteId++, vigilante, codigo, horaLocal))
        }

        override suspend fun pendientes(vigilante: String): List<FichajePendiente> =
            entradas.filter { it.vigilante == vigilante }
                .map { FichajePendiente(it.id, it.codigo, it.horaLocal) }

        override suspend fun quitar(id: Long) {
            if (fallarAlQuitar) throw IllegalStateException("Base cerrada")
            entradas.removeAll { it.id == id }
        }

        override suspend fun cuantos(vigilante: String): Int =
            entradas.count { it.vigilante == vigilante }
    }

    private class ApiFalsa(
        var onLogin: suspend (PeticionLogin) -> RespuestaLogin = { error("No esperado") },
        var onRegistros: suspend (String) -> RespuestaRegistros = { error("No esperado") },
        var onRegistro: suspend (String, Int) -> RegistroAcceso = { _, _ -> error("No esperado") },
        var onPerfil: suspend (String) -> Perfil = { error("No esperado") },
        var onEmpleado: suspend (String, String) -> Empleado = { _, _ -> error("No esperado") },
        var onFichar: suspend (String, PeticionFichaje) -> Fichaje = { _, _ -> error("No esperado") }
    ) : ApiServicio {
        var llamadas = 0
        override suspend fun login(peticion: PeticionLogin): RespuestaLogin {
            llamadas++
            return onLogin(peticion)
        }
        override suspend fun registros(autorizacion: String): RespuestaRegistros {
            llamadas++
            return onRegistros(autorizacion)
        }
        override suspend fun registro(autorizacion: String, id: Int): RegistroAcceso {
            llamadas++
            return onRegistro(autorizacion, id)
        }
        override suspend fun perfil(autorizacion: String): Perfil {
            llamadas++
            return onPerfil(autorizacion)
        }
        override suspend fun empleado(autorizacion: String, codigo: String): Empleado {
            llamadas++
            return onEmpleado(autorizacion, codigo)
        }
        override suspend fun fichar(autorizacion: String, peticion: PeticionFichaje): Fichaje {
            llamadas++
            return onFichar(autorizacion, peticion)
        }
    }

    private fun errorHttp(codigo: Int): HttpException =
        HttpException(
            Response.error<Any>(
                codigo,
                """{"error":"fallo"}""".toResponseBody("application/json".toMediaType())
            )
        )

    // --- POST /api/login ---

    @Test
    fun iniciarSesion_exito_guardaTokenYUsuarioYOcultaTokenEnToString() = runBlocking {
        val sesion = SesionFalsa()
        val respuesta = RespuestaLogin("tok-secreto-123", "ana", "Ana Ruiz", "usuario")
        val api = ApiFalsa(onLogin = {
            assertEquals("ana", it.usuario)
            assertEquals("Practica2024", it.clave)
            respuesta
        })
        val repo = Repositorio(api, sesion) { null }

        val resultado = repo.iniciarSesion("ana", "Practica2024")

        assertEquals(EstadoUi.Exito(respuesta), resultado)
        assertEquals("tok-secreto-123", sesion.token)
        assertEquals("ana", sesion.usuario)
        assertFalse(respuesta.toString().contains("tok-secreto-123"))
        assertTrue(respuesta.toString().contains("<oculto>"))
    }

    @Test
    fun iniciarSesion_401y404_devuelvenElMismoErrorSinEnumerarUsuarios() = runBlocking {
        val repo401 = Repositorio(ApiFalsa(onLogin = { throw errorHttp(401) }), SesionFalsa()) { null }
        val repo404 = Repositorio(ApiFalsa(onLogin = { throw errorHttp(404) }), SesionFalsa()) { null }

        assertEquals(
            EstadoUi.Error(MotivoError.CredencialesNoValidas),
            repo401.iniciarSesion("ana", "mal")
        )
        assertEquals(
            EstadoUi.Error(MotivoError.CredencialesNoValidas),
            repo404.iniciarSesion("noexiste", "mal")
        )
    }

    @Test
    fun iniciarSesion_sinRedDevuelveSinConexion_yPinningConexionNoSegura() = runBlocking {
        val repoRed = Repositorio(ApiFalsa(onLogin = { throw IOException("timeout") }), SesionFalsa()) { null }
        val repoPin = Repositorio(
            ApiFalsa(onLogin = { throw SSLPeerUnverifiedException("pin mismatch") }),
            SesionFalsa()
        ) { null }

        assertEquals(EstadoUi.Error(MotivoError.SinConexion), repoRed.iniciarSesion("ana", "x"))
        assertEquals(EstadoUi.Error(MotivoError.ConexionNoSegura), repoPin.iniciarSesion("ana", "x"))
    }

    // --- GET /api/elementos ---

    @Test
    fun obtenerRegistros_sinToken_devuelveSesionCaducadaSinLlamarApi() = runBlocking {
        val api = ApiFalsa()
        val repo = Repositorio(api, SesionFalsa(token = null)) { null }

        assertEquals(EstadoUi.Error(MotivoError.SesionCaducada), repo.obtenerRegistros())
        assertEquals(0, api.llamadas)
    }

    @Test
    fun obtenerRegistros_exito_enviaBearerYGuardaCopiaLocalDelVigilante() = runBlocking {
        val dao = DaoFalso()
        val sesion = SesionFalsa(token = "abc", usuario = "ana")
        val remotos = listOf(RegistroAcceso(1, "Carlos", "Sala criogénica", "2026-12-01"))
        val api = ApiFalsa(onRegistros = { auth ->
            assertEquals("Bearer abc", auth)
            RespuestaRegistros(remotos)
        })
        val repo = Repositorio(api, sesion) { dao }

        val resultado = repo.obtenerRegistros()

        assertEquals(EstadoUi.Exito(remotos), resultado)
        val guardados = dao.obtenerDe("ana")
        assertEquals(1, guardados.size)
        assertEquals("ana", guardados.first().vigilante)
        assertEquals("Carlos", guardados.first().persona)
    }

    @Test
    fun obtenerRegistros_sinRed_usaCopiaLocalAisladaPorVigilante() = runBlocking {
        val dao = DaoFalso(
            listOf(
                RegistroAccesoEntidad(1, "Entrada Ana", "Sala A", "2026-12-01", vigilante = "ana"),
                RegistroAccesoEntidad(2, "Entrada Luis", "Sala B", "2026-12-02", vigilante = "luis")
            )
        )
        val sesion = SesionFalsa(token = "abc", usuario = "ana")
        val api = ApiFalsa(onRegistros = { throw IOException("sin red") })
        val repo = Repositorio(api, sesion) { dao }

        val resultado = repo.obtenerRegistros()

        assertEquals(
            EstadoUi.Exito(listOf(RegistroAcceso(1, "Entrada Ana", "Sala A", "2026-12-01")), copiaLocal = true),
            resultado
        )
    }

    @Test
    fun obtenerRegistros_sinRedYSinCopiaLocal_devuelveSinConexion() = runBlocking {
        val sesion = SesionFalsa(token = "abc", usuario = "ana")
        val api = ApiFalsa(onRegistros = { throw IOException("sin red") })
        val repoSinDao = Repositorio(api, sesion) { null }
        val repoDaoVacio = Repositorio(api, sesion) { DaoFalso() }

        assertEquals(EstadoUi.Error(MotivoError.SinConexion), repoSinDao.obtenerRegistros())
        assertEquals(EstadoUi.Error(MotivoError.SinConexion), repoDaoVacio.obtenerRegistros())
    }

    @Test
    fun obtenerRegistros_http401_devuelveSesionCaducadaYNoSirveCache() = runBlocking {
        val dao = DaoFalso(
            listOf(RegistroAccesoEntidad(1, "Viejo", "Sala A", "2026-12-01", vigilante = "ana"))
        )
        val sesion = SesionFalsa(token = "caducado", usuario = "ana")
        val api = ApiFalsa(onRegistros = { throw errorHttp(401) })
        val repo = Repositorio(api, sesion) { dao }

        assertEquals(EstadoUi.Error(MotivoError.SesionCaducada), repo.obtenerRegistros())
    }

    @Test
    fun obtenerRegistros_http500_recurreACopiaLocal() = runBlocking {
        val dao = DaoFalso(
            listOf(RegistroAccesoEntidad(1, "Cache", "Sala A", "2026-12-01", vigilante = "ana"))
        )
        val sesion = SesionFalsa(token = "abc", usuario = "ana")
        val api = ApiFalsa(onRegistros = { throw errorHttp(500) })
        val repo = Repositorio(api, sesion) { dao }

        assertEquals(
            EstadoUi.Exito(listOf(RegistroAcceso(1, "Cache", "Sala A", "2026-12-01")), copiaLocal = true),
            repo.obtenerRegistros()
        )
    }

    @Test
    fun obtenerRegistros_falloTls_devuelveConexionNoSeguraYNoSirveCache() = runBlocking {
        val dao = DaoFalso(
            listOf(RegistroAccesoEntidad(1, "Cache", "Sala A", "2026-12-01", vigilante = "ana"))
        )
        val sesion = SesionFalsa(token = "abc", usuario = "ana")
        val api = ApiFalsa(onRegistros = { throw SSLPeerUnverifiedException("pin mismatch") })
        val repo = Repositorio(api, sesion) { dao }

        assertEquals(EstadoUi.Error(MotivoError.ConexionNoSegura), repo.obtenerRegistros())
    }

    // --- GET /api/elementos/{id} y GET /api/perfil ---

    @Test
    fun obtenerRegistro_sinRed_usaCopiaLocalSoloDelVigilante() = runBlocking {
        val dao = DaoFalso(
            listOf(
                RegistroAccesoEntidad(1, "Entrada Ana", "Sala A", "2026-12-01", vigilante = "ana"),
                RegistroAccesoEntidad(2, "Entrada Luis", "Sala B", "2026-12-02", vigilante = "luis")
            )
        )
        val sesion = SesionFalsa(token = "tok", usuario = "ana")
        val repo = Repositorio(ApiFalsa(onRegistro = { _, _ -> throw IOException("sin red") }), sesion) { dao }

        assertEquals(
            EstadoUi.Exito(RegistroAcceso(1, "Entrada Ana", "Sala A", "2026-12-01"), copiaLocal = true),
            repo.obtenerRegistro(1)
        )
        // El de otro vigilante no sale de la copia local aunque esté en la base.
        assertEquals(EstadoUi.Error(MotivoError.SinConexion), repo.obtenerRegistro(2))
        assertEquals(EstadoUi.Error(MotivoError.SinConexion), repo.obtenerRegistro(99))
    }

    @Test
    fun obtenerRegistro_falloTls_devuelveConexionNoSeguraSinCopiaLocal() = runBlocking {
        val dao = DaoFalso(
            listOf(RegistroAccesoEntidad(1, "Entrada Ana", "Sala A", "2026-12-01", vigilante = "ana"))
        )
        val sesion = SesionFalsa(token = "tok", usuario = "ana")
        val repo = Repositorio(
            ApiFalsa(onRegistro = { _, _ -> throw SSLPeerUnverifiedException("pin mismatch") }),
            sesion
        ) { dao }

        assertEquals(EstadoUi.Error(MotivoError.ConexionNoSegura), repo.obtenerRegistro(1))
    }

    @Test
    fun obtenerRegistro_manejaExito401404YSinRed() = runBlocking {
        val sesion = SesionFalsa(token = "tok", usuario = "ana")
        val esperado = RegistroAcceso(2, "Cuenta", "Detalle", "2024-04-02")

        val repoOk = Repositorio(
            ApiFalsa(onRegistro = { auth, id ->
                assertEquals("Bearer tok", auth)
                assertEquals(2, id)
                esperado
            }),
            sesion
        ) { null }
        assertEquals(EstadoUi.Exito(esperado), repoOk.obtenerRegistro(2))

        val repo401 = Repositorio(ApiFalsa(onRegistro = { _, _ -> throw errorHttp(401) }), sesion) { null }
        assertEquals(EstadoUi.Error(MotivoError.SesionCaducada), repo401.obtenerRegistro(2))

        val repo404 = Repositorio(ApiFalsa(onRegistro = { _, _ -> throw errorHttp(404) }), sesion) { null }
        assertEquals(EstadoUi.Error(MotivoError.Desconocido), repo404.obtenerRegistro(999))

        val repoRed = Repositorio(ApiFalsa(onRegistro = { _, _ -> throw IOException("down") }), sesion) { null }
        assertEquals(EstadoUi.Error(MotivoError.SinConexion), repoRed.obtenerRegistro(2))
    }

    @Test
    fun obtenerPerfil_maneja401YSinRed() = runBlocking {
        val sesion = SesionFalsa(token = "tok", usuario = "ana")
        val repo401 = Repositorio(ApiFalsa(onPerfil = { throw errorHttp(401) }), sesion) { null }
        val repoRed = Repositorio(ApiFalsa(onPerfil = { throw IOException("down") }), sesion) { null }

        assertEquals(EstadoUi.Error(MotivoError.SesionCaducada), repo401.obtenerPerfil())
        assertEquals(EstadoUi.Error(MotivoError.SinConexion), repoRed.obtenerPerfil())
    }

    // --- ClienteRed y contrato JSON ---

    @Test
    fun clienteRed_usaHttpsYReutilizaInstancia() {
        assertTrue(ClienteRed.BASE_URL.startsWith("https://"))
        assertSame(ClienteRed.crear(), ClienteRed.crear())
    }

    @Test
    fun contratoJson_traduceSerialNameEIgnoraCamposDesconocidos() {
        val json = Json { ignoreUnknownKeys = true }
        val crudo = """
            {
              "elementos": [
                {"id": 2, "titulo": "Ana Ruiz", "contenido": "Sala 3", "fecha": "2026-12-07", "extra": 99}
              ],
              "servidor": "SEM-Practicas/1.0"
            }
        """.trimIndent()

        val respuesta = json.decodeFromString<RespuestaRegistros>(crudo)

        assertEquals(1, respuesta.registros.size)
        assertEquals(RegistroAcceso(2, "Ana Ruiz", "Sala 3", "2026-12-07"), respuesta.registros.first())
    }

    // --- GET /api/empleados/{codigo} ---

    @Test
    fun consultarEmpleado_exito_enviaBearerYDevuelveEmpleado() = runBlocking {
        val sesion = SesionFalsa(token = "tok-vig", usuario = "ana")
        val esperado = Empleado("E000101", "Laura Méndez", "Laboratorio", autorizado = true, dentro = false)
        val api = ApiFalsa(onEmpleado = { auth, codigo ->
            assertEquals("Bearer tok-vig", auth)
            assertEquals("E000101", codigo)
            esperado
        })
        val repo = Repositorio(api, sesion) { null }

        assertEquals(EstadoUi.Exito(esperado), repo.consultarEmpleado("E000101"))
    }

    @Test
    fun consultarEmpleado_sinToken_devuelveSesionCaducadaSinLlamarApi() = runBlocking {
        val api = ApiFalsa()
        val repo = Repositorio(api, SesionFalsa(token = null, usuario = "ana")) { null }

        assertEquals(EstadoUi.Error(MotivoError.SesionCaducada), repo.consultarEmpleado("E000101"))
        assertEquals(0, api.llamadas)
    }

    @Test
    fun consultarEmpleado_maneja404_401_500_sinRedYPinning() = runBlocking {
        val sesion = SesionFalsa(token = "tok", usuario = "ana")

        val repo404 = Repositorio(ApiFalsa(onEmpleado = { _, _ -> throw errorHttp(404) }), sesion) { null }
        val repo401 = Repositorio(ApiFalsa(onEmpleado = { _, _ -> throw errorHttp(401) }), sesion) { null }
        val repo500 = Repositorio(ApiFalsa(onEmpleado = { _, _ -> throw errorHttp(500) }), sesion) { null }
        val repoRed = Repositorio(ApiFalsa(onEmpleado = { _, _ -> throw IOException("sin red") }), sesion) { null }
        val repoPin = Repositorio(
            ApiFalsa(onEmpleado = { _, _ -> throw SSLPeerUnverifiedException("pin mismatch") }),
            sesion
        ) { null }

        assertEquals(EstadoUi.Error(MotivoError.CredencialDesconocida), repo404.consultarEmpleado("E999999"))
        assertEquals(EstadoUi.Error(MotivoError.SesionCaducada), repo401.consultarEmpleado("E000101"))
        assertEquals(EstadoUi.Error(MotivoError.Desconocido), repo500.consultarEmpleado("E000101"))
        assertEquals(EstadoUi.Error(MotivoError.SinConexion), repoRed.consultarEmpleado("E000101"))
        assertEquals(EstadoUi.Error(MotivoError.ConexionNoSegura), repoPin.consultarEmpleado("E000101"))
    }

    // --- POST /api/fichajes ---

    @Test
    fun fichar_201_devuelveRegistradoSinEncolar() = runBlocking {
        val sesion = SesionFalsa(token = "tok", usuario = "ana")
        val cola = ColaFalsa()
        val fichaje = Fichaje(7, "E000101", "Laura Méndez", "ENTRADA", "2026-12-07 18:05", diferido = false)
        val api = ApiFalsa(onFichar = { auth, peticion ->
            assertEquals("Bearer tok", auth)
            assertEquals("E000101", peticion.codigo)
            assertNull(peticion.horaLocal)
            fichaje
        })
        val repo = Repositorio(api, sesion, cola) { null }

        assertEquals(EstadoUi.Exito(ResultadoFichaje.Registrado(fichaje)), repo.fichar("E000101"))
        assertEquals(0, cola.cuantos("ana"))
    }

    @Test
    fun fichar_sinToken_devuelveSesionCaducadaSinLlamarApiNiEncolar() = runBlocking {
        val api = ApiFalsa()
        val cola = ColaFalsa()
        val repo = Repositorio(api, SesionFalsa(token = null, usuario = "ana"), cola) { null }

        assertEquals(EstadoUi.Error(MotivoError.SesionCaducada), repo.fichar("E000101"))
        assertEquals(0, api.llamadas)
        assertEquals(0, cola.cuantos("ana"))
    }

    @Test
    fun fichar_403_404_401_devuelvenMotivoCorrectoYSinEncolar() = runBlocking {
        val sesion = SesionFalsa(token = "tok", usuario = "ana")
        val cola = ColaFalsa()

        val repo403 = Repositorio(ApiFalsa(onFichar = { _, _ -> throw errorHttp(403) }), sesion, cola) { null }
        val repo404 = Repositorio(ApiFalsa(onFichar = { _, _ -> throw errorHttp(404) }), sesion, cola) { null }
        val repo401 = Repositorio(ApiFalsa(onFichar = { _, _ -> throw errorHttp(401) }), sesion, cola) { null }

        assertEquals(EstadoUi.Error(MotivoError.NoAutorizado), repo403.fichar("E000103"))
        assertEquals(EstadoUi.Error(MotivoError.CredencialDesconocida), repo404.fichar("E999999"))
        assertEquals(EstadoUi.Error(MotivoError.SesionCaducada), repo401.fichar("E000101"))
        assertEquals(0, cola.cuantos("ana"))
    }

    @Test
    fun fichar_5xx_devuelveDesconocidoYNoEncola() = runBlocking {
        val sesion = SesionFalsa(token = "tok", usuario = "ana")
        val cola = ColaFalsa()
        val repo500 = Repositorio(ApiFalsa(onFichar = { _, _ -> throw errorHttp(500) }), sesion, cola) { null }
        val repo503 = Repositorio(ApiFalsa(onFichar = { _, _ -> throw errorHttp(503) }), sesion, cola) { null }

        assertEquals(EstadoUi.Error(MotivoError.Desconocido), repo500.fichar("E000101"))
        assertEquals(EstadoUi.Error(MotivoError.Desconocido), repo503.fichar("E000101"))
        assertEquals(0, cola.cuantos("ana"))
    }

    @Test
    fun fichar_falloTlsOPinning_devuelveConexionNoSeguraYNoEncola() = runBlocking {
        val sesion = SesionFalsa(token = "tok", usuario = "ana")
        val cola = ColaFalsa()
        val repo = Repositorio(
            ApiFalsa(onFichar = { _, _ -> throw SSLPeerUnverifiedException("pin mismatch") }),
            sesion,
            cola
        ) { null }

        assertEquals(EstadoUi.Error(MotivoError.ConexionNoSegura), repo.fichar("E000101"))
        assertEquals(0, cola.cuantos("ana"))
    }

    @Test
    fun fichar_sinRed_encolaConHoraLocalYDevuelvePendiente() = runBlocking {
        val sesion = SesionFalsa(token = "tok", usuario = "ana")
        val cola = ColaFalsa()
        val repo = Repositorio(ApiFalsa(onFichar = { _, _ -> throw IOException("sin red") }), sesion, cola) { null }

        val resultado = repo.fichar("E000101")

        assertEquals(EstadoUi.Exito(ResultadoFichaje.Pendiente("E000101")), resultado)
        assertEquals(1, cola.cuantos("ana"))
        val encolado = cola.pendientes("ana").first()
        assertEquals("E000101", encolado.codigo)
        assertTrue(Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}$").matches(encolado.horaLocal))
    }

    @Test
    fun fichar_tiempoAgotado_noEncolaPorqueLaPeticionPudoLlegar() = runBlocking {
        val sesion = SesionFalsa(token = "tok", usuario = "ana")
        val cola = ColaFalsa()
        val repo = Repositorio(
            ApiFalsa(onFichar = { _, _ -> throw SocketTimeoutException("timeout") }),
            sesion,
            cola
        ) { null }

        assertEquals(EstadoUi.Error(MotivoError.SinConexion), repo.fichar("E000101"))
        assertEquals(0, cola.cuantos("ana"))
    }

    @Test
    fun fichar_sinRedPeroColaNoDisponible_devuelveErrorYNoPendienteEnFalso() = runBlocking {
        val sesion = SesionFalsa(token = "tok", usuario = "ana")
        val colaBloqueada = ColaFalsa(fallarAlEncolar = true)
        val repo = Repositorio(
            ApiFalsa(onFichar = { _, _ -> throw IOException("sin red") }),
            sesion,
            colaBloqueada
        ) { null }

        assertEquals(EstadoUi.Error(MotivoError.Desconocido), repo.fichar("E000101"))
    }

    // --- sincronizarPendientes() y sincronización al cargar la lista ---

    @Test
    fun sincronizarPendientes_enviaEnOrdenConHoraLocalYRespetaAislamientoPorVigilante() = runBlocking {
        val sesion = SesionFalsa(token = "tok-ana", usuario = "ana")
        val cola = ColaFalsa().apply {
            encolar("ana", "E000101", "2026-12-07 10:00")
            encolar("luis", "E000102", "2026-12-07 10:05")
            encolar("ana", "E000102", "2026-12-07 10:10")
        }
        val enviadas = mutableListOf<PeticionFichaje>()
        val api = ApiFalsa(onFichar = { auth, peticion ->
            assertEquals("Bearer tok-ana", auth)
            enviadas.add(peticion)
            Fichaje(1, peticion.codigo, "Persona", "ENTRADA", "2026-12-07 10:15", diferido = true)
        })
        val repo = Repositorio(api, sesion, cola) { null }

        val enviados = repo.sincronizarPendientes()

        assertEquals(2, enviados)
        assertEquals(
            listOf(
                PeticionFichaje("E000101", "2026-12-07 10:00"),
                PeticionFichaje("E000102", "2026-12-07 10:10")
            ),
            enviadas
        )
        assertEquals(0, cola.cuantos("ana"))
        assertEquals(1, cola.cuantos("luis"))
    }

    @Test
    fun sincronizarPendientes_quitaRechazadosDefinitivosYContinuaConElResto() = runBlocking {
        val sesion = SesionFalsa(token = "tok", usuario = "ana")
        val cola = ColaFalsa().apply {
            encolar("ana", "E000100", "2026-12-07 09:59") // 400 petición inválida
            encolar("ana", "E000103", "2026-12-07 10:00") // 403 no autorizado
            encolar("ana", "E999999", "2026-12-07 10:01") // 404 desconocido
            encolar("ana", "E000101", "2026-12-07 10:02") // 201 aceptado
        }
        val api = ApiFalsa(onFichar = { _, peticion ->
            when (peticion.codigo) {
                "E000100" -> throw errorHttp(400)
                "E000103" -> throw errorHttp(403)
                "E999999" -> throw errorHttp(404)
                else -> Fichaje(9, peticion.codigo, "Laura", "ENTRADA", "2026-12-07 10:05", diferido = true)
            }
        })
        val repo = Repositorio(api, sesion, cola) { null }

        val enviados = repo.sincronizarPendientes()

        assertEquals(1, enviados)
        assertEquals(0, cola.cuantos("ana"))
    }

    @Test
    fun sincronizarPendientes_con401_500_oSinRed_conservaPendientesYSeDetiene() = runBlocking {
        val sesion = SesionFalsa(token = "tok", usuario = "ana")

        suspend fun comprobarParada(fallo: Throwable) {
            val cola = ColaFalsa().apply {
                encolar("ana", "E000101", "2026-12-07 10:00")
                encolar("ana", "E000102", "2026-12-07 10:05")
            }
            val api = ApiFalsa(onFichar = { _, peticion ->
                if (peticion.codigo == "E000101") {
                    Fichaje(1, peticion.codigo, "Laura", "ENTRADA", "2026-12-07 10:10", diferido = true)
                } else {
                    throw fallo
                }
            })
            val repo = Repositorio(api, sesion, cola) { null }

            assertEquals(1, repo.sincronizarPendientes())
            assertEquals(1, cola.cuantos("ana"))
            assertEquals("E000102", cola.pendientes("ana").first().codigo)
        }

        comprobarParada(errorHttp(401))
        comprobarParada(errorHttp(500))
        comprobarParada(IOException("sin red"))
        comprobarParada(SSLPeerUnverifiedException("pin mismatch"))
    }

    @Test
    fun sincronizarPendientes_siNoSePuedeQuitar_paraTrasElPrimero() = runBlocking {
        val sesion = SesionFalsa(token = "tok", usuario = "ana")
        val cola = ColaFalsa(fallarAlQuitar = true).apply {
            encolar("ana", "E000101", "2026-12-07 10:00")
            encolar("ana", "E000102", "2026-12-07 10:05")
        }
        val api = ApiFalsa(onFichar = { _, peticion ->
            Fichaje(1, peticion.codigo, "Persona", "ENTRADA", "2026-12-07 10:15", diferido = true)
        })
        val repo = Repositorio(api, sesion, cola) { null }

        assertEquals(1, repo.sincronizarPendientes())
        assertEquals(1, api.llamadas)
    }

    @Test
    fun sincronizarPendientes_sinToken_devuelveCeroYSinLlamarApi() = runBlocking {
        val cola = ColaFalsa().apply { encolar("ana", "E000101", "2026-12-07 10:00") }
        val api = ApiFalsa()
        val repo = Repositorio(api, SesionFalsa(token = null, usuario = "ana"), cola) { null }

        assertEquals(0, repo.sincronizarPendientes())
        assertEquals(0, api.llamadas)
        assertEquals(1, cola.cuantos("ana"))
    }

    @Test
    fun obtenerRegistros_sincronizaPendientesAntesDePedirLaLista() = runBlocking {
        val sesion = SesionFalsa(token = "tok", usuario = "ana")
        val cola = ColaFalsa().apply { encolar("ana", "E000101", "2026-12-07 10:00") }
        val orden = mutableListOf<String>()
        val remotos = listOf(RegistroAcceso(10, "Laura Méndez", "Entrada · E000101", "2026-12-07 10:05"))
        val api = ApiFalsa(
            onFichar = { _, peticion ->
                orden.add("fichar:${peticion.codigo}:${peticion.horaLocal}")
                Fichaje(10, peticion.codigo, "Laura Méndez", "ENTRADA", "2026-12-07 10:05", diferido = true)
            },
            onRegistros = {
                orden.add("registros")
                RespuestaRegistros(remotos)
            }
        )
        val repo = Repositorio(api, sesion, cola) { null }

        val resultado = repo.obtenerRegistros()

        assertEquals(EstadoUi.Exito(remotos), resultado)
        assertEquals(listOf("fichar:E000101:2026-12-07 10:00", "registros"), orden)
        assertEquals(0, cola.cuantos("ana"))
    }

    @Test
    fun contratoJsonFichaje_serializaHoraLocalYDeserializaEmpleadoYFichaje() {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        val cuerpoDirecto = json.encodeToString(PeticionFichaje("E000101"))
        val cuerpoDiferido = json.encodeToString(PeticionFichaje("E000101", "2026-12-07 18:05"))
        assertEquals("""{"codigo":"E000101","hora_local":null}""", cuerpoDirecto)
        assertEquals("""{"codigo":"E000101","hora_local":"2026-12-07 18:05"}""", cuerpoDiferido)

        val empleado = json.decodeFromString<Empleado>(
            """{"codigo":"E000101","nombre":"Laura Méndez","departamento":"Laboratorio","autorizado":true,"dentro":false,"extra":1}"""
        )
        assertEquals(Empleado("E000101", "Laura Méndez", "Laboratorio", autorizado = true, dentro = false), empleado)

        val fichaje = json.decodeFromString<Fichaje>(
            """{"id":7,"codigo":"E000101","nombre":"Laura Méndez","tipo":"ENTRADA","fecha_hora":"2026-12-07 18:05","diferido":true,"hora_recepcion":"2026-12-07 18:10"}"""
        )
        assertEquals(Fichaje(7, "E000101", "Laura Méndez", "ENTRADA", "2026-12-07 18:05", diferido = true), fichaje)
    }
}
