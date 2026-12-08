package es.uma.seguridad.labaccess

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.uma.seguridad.labaccess.datos.Repositorio
import es.uma.seguridad.labaccess.modelo.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Modelo de vista de la aplicación.
 *
 * Sostiene el estado de las pantallas y lanza el trabajo en viewModelScope, de
 * modo que las corrutinas se cancelan solas cuando la pantalla desaparece
 * (sesión 2.4.5, concurrencia estructurada). Si el usuario sale mientras una
 * descarga está en marcha, esa descarga se cancela: no termina después y
 * escribe datos de la sesión anterior.
 *
 * Está completo. En P2.2 sólo hay que leerlo.
 */
class VistaModelo(private val repositorio: Repositorio) : ViewModel() {

    private val _estadoLogin = MutableStateFlow<EstadoUi<RespuestaLogin>>(EstadoUi.Reposo)
    val estadoLogin: StateFlow<EstadoUi<RespuestaLogin>> = _estadoLogin.asStateFlow()

    private val _estadoLista = MutableStateFlow<EstadoUi<List<RegistroAcceso>>>(EstadoUi.Reposo)
    val estadoLista: StateFlow<EstadoUi<List<RegistroAcceso>>> = _estadoLista.asStateFlow()

    private val _estadoDetalle = MutableStateFlow<EstadoUi<RegistroAcceso>>(EstadoUi.Reposo)
    val estadoDetalle: StateFlow<EstadoUi<RegistroAcceso>> = _estadoDetalle.asStateFlow()

    /* Fichaje con QR (contrato común, docs/plan_fichaje_qr.md). */

    private val _estadoEmpleado = MutableStateFlow<EstadoUi<Empleado>>(EstadoUi.Reposo)
    val estadoEmpleado: StateFlow<EstadoUi<Empleado>> = _estadoEmpleado.asStateFlow()

    private val _estadoFichaje = MutableStateFlow<EstadoUi<ResultadoFichaje>>(EstadoUi.Reposo)
    val estadoFichaje: StateFlow<EstadoUi<ResultadoFichaje>> = _estadoFichaje.asStateFlow()

    /** Fichajes de este vigilante que esperan en la cola sin red. */
    private val _pendientes = MutableStateFlow(0)
    val pendientes: StateFlow<Int> = _pendientes.asStateFlow()

    fun entrar(usuario: String, clave: String) {
        viewModelScope.launch {
            _estadoLogin.value = EstadoUi.Cargando
            _estadoLogin.value = repositorio.iniciarSesion(usuario, clave)
        }
    }

    fun cargarRegistros() {
        viewModelScope.launch {
            _estadoLista.value = EstadoUi.Cargando
            _estadoLista.value = repositorio.obtenerRegistros()
        }
    }

    fun cargarDetalle(id: Int) {
        viewModelScope.launch {
            _estadoDetalle.value = EstadoUi.Cargando
            _estadoDetalle.value = repositorio.obtenerRegistro(id)
        }
    }

    /** Consulta quién es el dueño de la credencial leída. */
    fun consultarEmpleado(codigo: String) {
        viewModelScope.launch {
            _estadoFichaje.value = EstadoUi.Reposo
            _estadoEmpleado.value = EstadoUi.Cargando
            _estadoEmpleado.value = repositorio.consultarEmpleado(codigo)
        }
    }

    /** Registra la entrada o la salida, después de que el vigilante confirme. */
    fun fichar(codigo: String) {
        viewModelScope.launch {
            _estadoFichaje.value = EstadoUi.Cargando
            _estadoFichaje.value = repositorio.fichar(codigo)
            _pendientes.value = repositorio.contarPendientes()
        }
    }

    /** Vacía la pantalla de credencial al salir de ella. */
    fun limpiarFichaje() {
        _estadoEmpleado.value = EstadoUi.Reposo
        _estadoFichaje.value = EstadoUi.Reposo
    }

    /** Envía la cola sin red y actualiza el contador. */
    fun sincronizar() {
        viewModelScope.launch {
            repositorio.sincronizarPendientes()
            _pendientes.value = repositorio.contarPendientes()
        }
    }

    /**
     * Sesión caducada (401). Devuelve las pantallas a Reposo, como salir(), pero
     * NO cierra la sesión local: si vuelve a entrar el mismo vigilante, sus
     * fichajes sin enviar pasan a la base nueva (SesionLocal.tomarTraspaso).
     */
    fun volverAEntrar() {
        _estadoLogin.value = EstadoUi.Reposo
        _estadoLista.value = EstadoUi.Reposo
        _estadoDetalle.value = EstadoUi.Reposo
        _estadoEmpleado.value = EstadoUi.Reposo
        _estadoFichaje.value = EstadoUi.Reposo
        _pendientes.value = 0
    }

    /**
     * Cierre de sesión.
     *
     * Pide al repositorio que borre la sesión y devuelve las dos pantallas a
     * Reposo. Lo segundo no es decorativo: si el estado de acceso se quedara
     * en Exito, la navegación volvería a entrar sola en la lista.
     *
     * PARA EL CUADERNO: además del estado del modelo de vista y del token,
     * ¿qué otros rastros del usuario quedan en el dispositivo? Haz la lista
     * antes de seguir y compruébala en la sección 5.5.
     */
    fun salir() {
        /*
         * [P3.1] Los estados se vacían ANTES de cerrar la sesión: cerrarla
         * recompone la navegación desde cero, y si estadoLogin siguiera en
         * Exito la pantalla de acceso saltaría sola al listado.
         */
        _estadoLogin.value = EstadoUi.Reposo
        _estadoLista.value = EstadoUi.Reposo
        _estadoDetalle.value = EstadoUi.Reposo
        _estadoEmpleado.value = EstadoUi.Reposo
        _estadoFichaje.value = EstadoUi.Reposo
        _pendientes.value = 0
        viewModelScope.launch {
            repositorio.cerrarSesion()
        }
    }
}
