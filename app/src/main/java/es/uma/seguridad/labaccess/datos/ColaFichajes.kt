package es.uma.seguridad.labaccess.datos

/* ==========================================================================
   COLA DE FICHAJES SIN RED (contrato común, docs/plan_fichaje_qr.md)

   Si al fichar no hay red, el fichaje se guarda aquí y se envía después con
   su hora local. La implementación real (Room sobre la base de datos cifrada
   con SQLCipher) es ColaFichajesRoom, más abajo.

   Los pendientes van siempre separados por vigilante: los de uno nunca se
   envían con el token de otro.
   ========================================================================== */

/** Un fichaje guardado sin red. horaLocal: "AAAA-MM-DD HH:MM" del terminal. */
data class FichajePendiente(
    val id: Long,
    val codigo: String,
    val horaLocal: String
)

interface ColaFichajes {

    suspend fun encolar(vigilante: String, codigo: String, horaLocal: String)

    /** Pendientes de este vigilante, del más antiguo al más reciente. */
    suspend fun pendientes(vigilante: String): List<FichajePendiente>

    suspend fun quitar(id: Long)

    suspend fun cuantos(vigilante: String): Int

    /** Cola que no guarda nada, para las pruebas que no la necesitan. */
    object Vacia : ColaFichajes {
        override suspend fun encolar(vigilante: String, codigo: String, horaLocal: String) {}
        override suspend fun pendientes(vigilante: String): List<FichajePendiente> = emptyList()
        override suspend fun quitar(id: Long) {}
        override suspend fun cuantos(vigilante: String): Int = 0
    }
}

/* ==========================================================================
   COLA SOBRE LA BASE CIFRADA

   Guarda los pendientes en la tabla fichajes_pendientes de la base cifrada
   con SQLCipher (datos/BaseDatos.kt): hereda su protección y su ciclo de vida.

   - Sin sesión desbloqueada proveedorDao devuelve null: no hay pendientes
     (0, lista vacía) y encolar falla en vez de fingir que guarda, para que
     el repositorio no responda «Pendiente» en falso.
   - Cada consulta filtra por vigilante.
   - Traspaso tras un 401: si vuelve a entrar el mismo vigilante, SesionLocal
     ha sacado sus pendientes de la base anterior antes de borrarla.
     tomarTraspaso los entrega una sola vez y aquí se escriben en la base
     nueva, en el primer uso de la cola.
   ========================================================================== */
class ColaFichajesRoom(
    private val proveedorDao: () -> FichajePendienteDao?,
    private val tomarTraspaso: (vigilante: String) -> List<FichajePendiente> = { emptyList() },
    private val devolverTraspaso: (vigilante: String, pendientes: List<FichajePendiente>) -> Unit = { _, _ -> }
) : ColaFichajes {

    override suspend fun encolar(vigilante: String, codigo: String, horaLocal: String) {
        // Defensa en profundidad: el lector ya valida el formato, pero a la base
        // cifrada solo llega algo con forma de credencial.
        require(FORMATO_CODIGO.matches(codigo)) { "Código de credencial no válido" }
        val dao = daoCon(vigilante)
            ?: throw IllegalStateException("La cola no está disponible sin la sesión desbloqueada")
        dao.insertar(FichajePendienteEntidad(vigilante = vigilante, codigo = codigo, horaLocal = horaLocal))
    }

    override suspend fun pendientes(vigilante: String): List<FichajePendiente> =
        daoCon(vigilante)?.pendientesDe(vigilante)?.map { FichajePendiente(it.id, it.codigo, it.horaLocal) }
            ?: emptyList()

    override suspend fun quitar(id: Long) {
        proveedorDao()?.quitar(id)
    }

    override suspend fun cuantos(vigilante: String): Int =
        daoCon(vigilante)?.cuantos(vigilante) ?: 0

    /** El DAO de la base abierta, después de volcar en ella el traspaso pendiente de este vigilante. */
    private suspend fun daoCon(vigilante: String): FichajePendienteDao? {
        val dao = proveedorDao() ?: return null
        val traspaso = tomarTraspaso(vigilante)
        if (traspaso.isNotEmpty()) {
            try {
                dao.insertarTodos(traspaso.map {
                    FichajePendienteEntidad(vigilante = vigilante, codigo = it.codigo, horaLocal = it.horaLocal)
                })
            } catch (e: Exception) {
                // Si no se han podido escribir, vuelven a memoria para el
                // siguiente uso de la cola en vez de perderse.
                devolverTraspaso(vigilante, traspaso)
                throw e
            }
        }
        return dao
    }

    private companion object {
        /** El formato del contrato: E seguida de 6 cifras (docs/plan_fichaje_qr.md). */
        val FORMATO_CODIGO = Regex("^E[0-9]{6}$")
    }
}
