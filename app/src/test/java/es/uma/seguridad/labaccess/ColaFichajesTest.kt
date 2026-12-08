package es.uma.seguridad.labaccess

import es.uma.seguridad.labaccess.datos.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/**
 * Pruebas de ColaFichajesRoom sin emulador.
 *
 * El DAO es un doble en memoria que imita las consultas de Room (filtro por
 * vigilante, orden por id). Lo que se prueba es la lógica de la cola: la
 * separación por vigilante, el comportamiento sin base abierta y el traspaso.
 * El cifrado de la base en sí se comprobó en P3.1 con root.
 */
class ColaFichajesTest {

    private class DaoFalso(var fallosAlInsertarTodos: Int = 0) : FichajePendienteDao {
        val filas = mutableListOf<FichajePendienteEntidad>()
        private var siguienteId = 1L

        override suspend fun insertar(fichaje: FichajePendienteEntidad) {
            filas += fichaje.copy(id = siguienteId++)
        }
        override suspend fun insertarTodos(fichajes: List<FichajePendienteEntidad>) {
            if (fallosAlInsertarTodos > 0) {
                fallosAlInsertarTodos--
                throw IllegalStateException("Fallo de escritura")
            }
            fichajes.forEach { insertar(it) }
        }
        override suspend fun pendientesDe(vigilante: String) = pendientesDeAhora(vigilante)
        override fun pendientesDeAhora(vigilante: String) =
            filas.filter { it.vigilante == vigilante }.sortedBy { it.id }
        override suspend fun quitar(id: Long) {
            filas.removeAll { it.id == id }
        }
        override suspend fun cuantos(vigilante: String) = filas.count { it.vigilante == vigilante }
    }

    /** Imita SesionLocal.tomarTraspaso: entrega la lista una vez y solo a su vigilante. */
    private class TraspasoFalso(var vigilante: String?, var pendientes: List<FichajePendiente>) {
        fun tomar(quien: String): List<FichajePendiente> {
            if (quien != vigilante) return emptyList()
            return pendientes.also { vigilante = null; pendientes = emptyList() }
        }
        fun devolver(quien: String, lista: List<FichajePendiente>) {
            vigilante = quien
            pendientes = lista + pendientes
        }
    }

    @Test
    fun encola_y_devuelve_en_orden_de_llegada() = runBlocking {
        val dao = DaoFalso()
        val cola = ColaFichajesRoom({ dao })

        cola.encolar("vigilante1", "E000101", "2026-12-07 08:00")
        cola.encolar("vigilante1", "E000102", "2026-12-07 08:05")

        val pendientes = cola.pendientes("vigilante1")
        assertEquals(listOf("E000101", "E000102"), pendientes.map { it.codigo })
        assertEquals("2026-12-07 08:00", pendientes.first().horaLocal)
        assertEquals(2, cola.cuantos("vigilante1"))
    }

    @Test
    fun los_pendientes_de_un_vigilante_no_salen_en_la_cola_de_otro() = runBlocking {
        val dao = DaoFalso()
        val cola = ColaFichajesRoom({ dao })

        cola.encolar("vigilante1", "E000101", "2026-12-07 08:00")
        cola.encolar("vigilante2", "E000202", "2026-12-07 08:01")

        assertEquals(listOf("E000101"), cola.pendientes("vigilante1").map { it.codigo })
        assertEquals(listOf("E000202"), cola.pendientes("vigilante2").map { it.codigo })
        assertEquals(1, cola.cuantos("vigilante1"))
        assertEquals(0, cola.cuantos("otro"))
    }

    @Test
    fun quitar_borra_solo_ese_fichaje() = runBlocking {
        val dao = DaoFalso()
        val cola = ColaFichajesRoom({ dao })
        cola.encolar("vigilante1", "E000101", "2026-12-07 08:00")
        cola.encolar("vigilante1", "E000102", "2026-12-07 08:05")

        cola.quitar(cola.pendientes("vigilante1").first().id)

        assertEquals(listOf("E000102"), cola.pendientes("vigilante1").map { it.codigo })
    }

    @Test
    fun sin_base_abierta_no_hay_pendientes_y_quitar_no_falla() = runBlocking {
        val cola = ColaFichajesRoom({ null })

        assertEquals(emptyList<FichajePendiente>(), cola.pendientes("vigilante1"))
        assertEquals(0, cola.cuantos("vigilante1"))
        cola.quitar(1)  // no lanza
    }

    @Test
    fun sin_base_abierta_encolar_falla_en_vez_de_fingir_que_guarda() = runBlocking {
        val cola = ColaFichajesRoom({ null })
        try {
            cola.encolar("vigilante1", "E000101", "2026-12-07 08:00")
            fail("Debía lanzar IllegalStateException")
        } catch (e: IllegalStateException) {
            // esperado: el repositorio no puede responder «Pendiente»
        }
    }

    @Test
    fun encolar_rechaza_lo_que_no_es_una_credencial() = runBlocking {
        val dao = DaoFalso()
        val cola = ColaFichajesRoom({ dao })
        for (malo in listOf("", "E12345", "E1234567", "e000101", "X000101", "E00010A", "E000101\n", "' OR 1=1 --")) {
            try {
                cola.encolar("vigilante1", malo, "2026-12-07 08:00")
                fail("Debía rechazar «$malo»")
            } catch (e: IllegalArgumentException) {
                // esperado
            }
        }
        assertTrue(dao.filas.isEmpty())
    }

    @Test
    fun el_traspaso_se_vuelca_una_vez_y_solo_para_su_vigilante() = runBlocking {
        val dao = DaoFalso()
        val traspaso = TraspasoFalso(
            "vigilante1",
            listOf(
                FichajePendiente(7, "E000101", "2026-12-07 07:50"),
                FichajePendiente(9, "E000102", "2026-12-07 07:55")
            )
        )
        val cola = ColaFichajesRoom({ dao }, traspaso::tomar)

        // Otro vigilante usa la cola primero: no recibe nada ajeno.
        assertEquals(0, cola.cuantos("vigilante2"))
        assertTrue(dao.filas.isEmpty())

        // El dueño los recibe, en su orden y ANTES del fichaje nuevo.
        cola.encolar("vigilante1", "E000103", "2026-12-07 08:10")
        assertEquals(
            listOf("E000101", "E000102", "E000103"),
            cola.pendientes("vigilante1").map { it.codigo }
        )

        // Usos posteriores no los duplican.
        assertEquals(3, cola.cuantos("vigilante1"))
        assertEquals(3, cola.pendientes("vigilante1").size)
    }

    @Test
    fun si_falla_la_escritura_el_traspaso_no_se_pierde() = runBlocking {
        val dao = DaoFalso(fallosAlInsertarTodos = 1)
        val traspaso = TraspasoFalso("vigilante1", listOf(FichajePendiente(1, "E000101", "2026-12-07 07:50")))
        val cola = ColaFichajesRoom({ dao }, traspaso::tomar, traspaso::devolver)

        assertThrows(IllegalStateException::class.java) { runBlocking { cola.cuantos("vigilante1") } }
        assertEquals(1, cola.cuantos("vigilante1"))  // en el siguiente uso llegan
        assertEquals("E000101", cola.pendientes("vigilante1").single().codigo)
    }

    @Test
    fun sin_base_abierta_el_traspaso_no_se_consume() = runBlocking {
        var dao: FichajePendienteDao? = null
        val traspaso = TraspasoFalso("vigilante1", listOf(FichajePendiente(1, "E000101", "2026-12-07 07:50")))
        val cola = ColaFichajesRoom({ dao }, traspaso::tomar)

        assertEquals(0, cola.cuantos("vigilante1"))  // aún bloqueada
        dao = DaoFalso()
        assertEquals(1, cola.cuantos("vigilante1"))  // tras desbloquear, llegan
    }
}
