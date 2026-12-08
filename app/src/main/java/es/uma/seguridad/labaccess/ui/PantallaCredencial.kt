package es.uma.seguridad.labaccess.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.uma.seguridad.labaccess.modelo.*

/* ==========================================================================
   CREDENCIAL LEÍDA CON EL QR · fichaje de entradas y salidas
   Responsable: Pablo Cervantes Pardo.

   Se llega aquí SOLO desde el lector (la ruta no tiene enlace profundo), con
   el código ya validado en EntradaExterna. La pantalla:

   - Pregunta al servidor quién es el dueño de la credencial. El QR solo trae
     el código: el nombre, el departamento y si puede entrar los dice el
     servidor, no lo que alguien haya impreso.
   - NO ficha nada por sí sola. El vigilante mira a la persona que tiene
     delante, comprueba que es quien dice la pantalla y confirma. Es la
     defensa contra una credencial fotografiada o copiada.
   - El botón dice qué se va a registrar (ENTRADA o SALIDA) según lo que
     cuenta el servidor, que es quien decide al final.
   - Tras fichar, el botón desaparece: un segundo toque no ficha dos veces.
   - Muestra nombre y departamento de un tercero, así que no se captura ni
     sale en la vista de recientes (VentanaSegura), igual que lista y detalle.
   - No escribe en el registro del sistema ni el código ni el nombre.
   ========================================================================== */

/**
 * @param codigo código ya validado con EntradaExterna.codigoEmpleado, o null.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaCredencial(
    codigo: String?,
    estadoEmpleado: EstadoUi<Empleado>,
    estadoFichaje: EstadoUi<ResultadoFichaje>,
    onConsultar: (String) -> Unit,
    onFichar: (String) -> Unit,
    onEscanearOtra: () -> Unit,
    onVolver: () -> Unit
) {
    VentanaSegura()

    /*
     * Una consulta por credencial leída. Al girar la pantalla no se repite: la
     * consulta nueva borraría «Entrada registrada» y volvería a ofrecer el
     * botón, ahora con la acción contraria. Solo se repite si el estado se ha
     * perdido (Reposo), por ejemplo si el sistema cerró el proceso.
     */
    var consultado by rememberSaveable(codigo) { mutableStateOf(false) }
    LaunchedEffect(codigo) {
        if (codigo != null && (!consultado || estadoEmpleado is EstadoUi.Reposo)) {
            consultado = true
            onConsultar(codigo)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Credencial", style = MaterialTheme.typography.titleLarge) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                navigationIcon = {
                    IconButton(onClick = onVolver) {
                        Icon(
                            imageVector = Iconos.Volver,
                            contentDescription = "Volver",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            )
        }
    ) { relleno ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(relleno)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (codigo == null) {
                BannerError(mensaje = "Credencial no válida.")
                BotonEscanearOtra(onEscanearOtra)
                return@Column
            }

            when (estadoEmpleado) {
                is EstadoUi.Reposo, is EstadoUi.Cargando -> CircularProgressIndicator(
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.padding(top = 48.dp).size(32.dp)
                )

                is EstadoUi.Error -> {
                    BannerError(mensaje = mensajeDeErrorCredencial(estadoEmpleado.motivo))
                    if (estadoEmpleado.motivo == MotivoError.SinConexion) {
                        FichajeSinConexion(estadoFichaje, onFichar = { onFichar(codigo) })
                    }
                    BotonEscanearOtra(onEscanearOtra)
                }

                is EstadoUi.Exito -> {
                    val empleado = estadoEmpleado.datos
                    // Tras registrar, el estado lo da la respuesta del servidor,
                    // no la consulta de antes de fichar.
                    val registrado = ((estadoFichaje as? EstadoUi.Exito)?.datos
                        as? ResultadoFichaje.Registrado)?.fichaje
                    val dentro = registrado?.let { it.tipo == "ENTRADA" } ?: empleado.dentro
                    FichaEmpleado(empleado, dentro)
                    ZonaFichaje(
                        empleado = empleado,
                        estadoFichaje = estadoFichaje,
                        onFichar = { onFichar(codigo) },
                        onReintentar = { onConsultar(codigo) }
                    )
                    BotonEscanearOtra(onEscanearOtra)
                }
            }
        }
    }
}

@Composable
private fun FichaEmpleado(empleado: Empleado, dentro: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                modifier = Modifier.size(52.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = empleado.nombre.trim().firstOrNull()?.uppercase() ?: "?",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = empleado.nombre,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = empleado.departamento,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Etiqueta(
                    texto = if (dentro) "Dentro de la sala" else "Fuera de la sala",
                    destacada = dentro
                )
            }
        }
    }
}

@Composable
private fun ZonaFichaje(
    empleado: Empleado,
    estadoFichaje: EstadoUi<ResultadoFichaje>,
    onFichar: () -> Unit,
    onReintentar: () -> Unit
) {
    if (!empleado.autorizado) {
        // Se dice y no se ofrece el botón; el servidor lo rechazaría igual (403).
        BannerError(mensaje = "Esta persona no tiene acceso a la sala. No se puede registrar.")
        return
    }

    val accion = if (empleado.dentro) "SALIDA" else "ENTRADA"

    when (estadoFichaje) {
        is EstadoUi.Reposo -> {
            Text(
                text = "Comprueba que la persona que tienes delante es quien indica la credencial antes de registrar.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onFichar,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Text("Registrar $accion", style = MaterialTheme.typography.labelLarge)
            }
        }

        is EstadoUi.Cargando -> CircularProgressIndicator(
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(32.dp)
        )

        is EstadoUi.Error -> {
            BannerError(mensaje = mensajeDeErrorCredencial(estadoFichaje.motivo))
            // Tras un tiempo agotado o un error del servidor no se sabe si el
            // fichaje llegó a registrarse. Reintentar no lo reenvía: vuelve a
            // consultar al empleado, el botón dice lo que toca según el
            // servidor (ENTRADA o SALIDA) y el vigilante confirma de nuevo.
            if (estadoFichaje.motivo == MotivoError.SinConexion ||
                estadoFichaje.motivo == MotivoError.ConexionNoSegura ||
                estadoFichaje.motivo == MotivoError.Desconocido
            ) {
                OutlinedButton(
                    onClick = onReintentar,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Reintentar", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        is EstadoUi.Exito -> AvisoResultado(estadoFichaje.datos)
    }
}

/**
 * Sin red no se puede saber quién es ni si puede entrar. Si el vigilante
 * conoce a la persona, puede guardar el fichaje en la cola cifrada; el
 * servidor lo comprobará (y lo rechazará si no está autorizado) al enviarlo.
 */
@Composable
private fun FichajeSinConexion(
    estadoFichaje: EstadoUi<ResultadoFichaje>,
    onFichar: () -> Unit
) {
    when (estadoFichaje) {
        is EstadoUi.Reposo -> {
            Text(
                text = "Sin conexión no se puede comprobar quién es. Si conoces a la persona, " +
                    "guarda el fichaje: se comprobará y se enviará al volver la red.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            OutlinedButton(
                onClick = onFichar,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Guardar fichaje sin conexión", style = MaterialTheme.typography.labelLarge)
            }
        }
        is EstadoUi.Cargando -> CircularProgressIndicator(
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(32.dp)
        )
        is EstadoUi.Error -> BannerError(mensaje = mensajeDeErrorCredencial(estadoFichaje.motivo))
        is EstadoUi.Exito -> AvisoResultado(estadoFichaje.datos)
    }
}

@Composable
private fun AvisoResultado(resultado: ResultadoFichaje) {
    val (titulo, detalle) = when (resultado) {
        is ResultadoFichaje.Registrado -> {
            val tipo = if (resultado.fichaje.tipo == "SALIDA") "Salida" else "Entrada"
            "$tipo registrada" to resultado.fichaje.fechaHora
        }
        is ResultadoFichaje.Pendiente ->
            "Guardado sin conexión" to "Se enviará al servidor cuando vuelva la red."
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = titulo,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            if (detalle.isNotBlank()) {
                Text(
                    text = detalle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}

@Composable
private fun Etiqueta(texto: String, destacada: Boolean) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (destacada) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = texto,
            style = MaterialTheme.typography.labelMedium,
            color = if (destacada) MaterialTheme.colorScheme.onSecondaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun BotonEscanearOtra(onEscanearOtra: () -> Unit) {
    TextButton(onClick = onEscanearOtra) {
        Text("Escanear otra credencial", style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Mensajes sin detalles internos. CredencialDesconocida no repite el código
 * leído: el QR puede traer cualquier cosa que alguien haya impreso.
 */
private fun mensajeDeErrorCredencial(motivo: MotivoError): String = when (motivo) {
    MotivoError.SinConexion -> "No se ha podido conectar. Inténtalo de nuevo."
    MotivoError.ConexionNoSegura -> "La conexión con el servidor no es segura. Avisa al responsable del sistema."
    MotivoError.SesionCaducada -> "La sesión ha caducado. Vuelve a entrar."
    MotivoError.CredencialDesconocida -> "Credencial no reconocida."
    MotivoError.NoAutorizado -> "Esta persona no tiene acceso a la sala."
    MotivoError.CredencialesNoValidas,
    MotivoError.Desconocido -> "Ha ocurrido un error. Inténtalo de nuevo."
}
