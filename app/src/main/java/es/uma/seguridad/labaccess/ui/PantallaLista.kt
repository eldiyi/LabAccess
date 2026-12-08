package es.uma.seguridad.labaccess.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.uma.seguridad.labaccess.modelo.*

/**
 * Listado de registros de acceso.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaLista(
    estado: EstadoUi<List<RegistroAcceso>>,
    /** Fichajes de este vigilante que esperan en la cola sin red. */
    pendientes: Int,
    /**
     * Sesión caducada (401): vuelve al login SIN cerrar la sesión local, para
     * que los pendientes no se pierdan si entra de nuevo el mismo vigilante.
     */
    onVolverAEntrar: () -> Unit,
    onRecargar: () -> Unit,
    onSalir: () -> Unit,
    onAbrir: (Int) -> Unit,
    onEscanear: () -> Unit
) {
    /*
     * [P3.3 · paso 5a] La lista enseña nombre, detalle y hora de cada entrada
     * a la sala: igual de sensible que el detalle. No se captura ni aparece en
     * la vista de recientes.
     */
    VentanaSegura()

    /*
     * Al cerrar sesión se borra la base cifrada, y con ella la
     * cola. Si quedan fichajes sin enviar, se avisa antes de salir.
     */
    var avisoSalida by remember { mutableStateOf(false) }
    val pedirSalida = {
        if (pendientes > 0) avisoSalida = true else onSalir()
    }

    if (avisoSalida) {
        AlertDialog(
            onDismissRequest = { avisoSalida = false },
            icon = {
                Icon(
                    imageVector = Iconos.Aviso,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp)
                )
            },
            title = { Text("Hay fichajes sin enviar") },
            text = {
                Text(
                    if (pendientes == 1) {
                        "Queda 1 fichaje guardado sin conexión. Si sales ahora, se borra " +
                            "y no llegará al servidor. Recarga con red para enviarlo antes."
                    } else {
                        "Quedan $pendientes fichajes guardados sin conexión. Si sales ahora, " +
                            "se borran y no llegarán al servidor. Recarga con red para enviarlos antes."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        avisoSalida = false
                        onSalir()
                    }
                ) {
                    Text("Salir igualmente")
                }
            },
            dismissButton = {
                TextButton(onClick = { avisoSalida = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Registros de acceso",
                            style = MaterialTheme.typography.titleLarge
                        )
                        if (pendientes > 0) {
                            Text(
                                text = if (pendientes == 1) {
                                    "1 fichaje pendiente de enviar"
                                } else {
                                    "$pendientes fichajes pendientes de enviar"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                actions = {
                    IconButton(onClick = onRecargar) {
                        Icon(
                            imageVector = Iconos.Recargar,
                            contentDescription = "Recargar",
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IconButton(onClick = pedirSalida) {
                        Icon(
                            imageVector = Iconos.Salir,
                            contentDescription = "Salir",
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            /*
             * [P3.3] El botón lleva al lector QR, y es esa pantalla la que pide
             * el permiso de cámara, sólo cuando hace falta.
             */
            ExtendedFloatingActionButton(
                onClick = onEscanear,
                shape = RoundedCornerShape(16.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = {
                    Icon(
                        imageVector = Iconos.Qr,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                },
                text = { Text("Escanear QR", style = MaterialTheme.typography.labelLarge) }
            )
        }
    ) { relleno ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(relleno),
            contentAlignment = Alignment.Center
        ) {
            when (estado) {
                is EstadoUi.Reposo -> EstadoCentradoLista(
                    titulo = "Sin datos cargados",
                    mensaje = "Pulsa recargar para consultar los últimos accesos.",
                    textoAccion = "Cargar registros",
                    onAccion = onRecargar
                )

                is EstadoUi.Cargando -> CircularProgressIndicator(
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(32.dp)
                )

                is EstadoUi.Error -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 380.dp)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    BannerError(mensaje = mensajeDeErrorLista(estado.motivo))
                    if (estado.motivo == MotivoError.SesionCaducada) {
                        Button(
                            onClick = onVolverAEntrar,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Volver a entrar")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onRecargar,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Reintentar")
                        }
                    }
                }

                is EstadoUi.Exito -> {
                    if (estado.datos.isEmpty()) {
                        EstadoCentradoLista(
                            titulo = "No hay registros",
                            mensaje = "Todavía no figura ninguna entrada en esta cuenta.",
                            textoAccion = "Recargar",
                            onAccion = onRecargar
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 14.dp,
                                bottom = 96.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (estado.copiaLocal) {
                                item { BannerError(mensaje = AVISO_COPIA_LOCAL) }
                            }
                            item {
                                val n = estado.datos.size
                                Text(
                                    text = if (n == 1) "1 REGISTRO" else "$n REGISTROS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
                                )
                            }
                            items(estado.datos, key = { it.id }) { registro ->
                                TarjetaRegistro(
                                    registro = registro,
                                    onClick = { onAbrir(registro.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun mensajeDeErrorLista(motivo: MotivoError): String = when (motivo) {
    MotivoError.SinConexion -> "No se ha podido conectar. Inténtalo de nuevo."
    MotivoError.ConexionNoSegura -> "La conexión con el servidor no es segura. Avisa al responsable del sistema."
    MotivoError.SesionCaducada -> "La sesión ha caducado. Vuelve a entrar."
    MotivoError.CredencialesNoValidas,
    MotivoError.Desconocido,
    MotivoError.CredencialDesconocida,
    MotivoError.NoAutorizado -> "No se han podido cargar los registros."
}

@Composable
private fun TarjetaRegistro(
    registro: RegistroAcceso,
    onClick: () -> Unit
) {
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                modifier = Modifier.size(42.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = inicialDe(registro.persona),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = registro.persona,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    tipoDeFichaje(registro.detalle)?.let { EtiquetaFichaje(it) }
                }
                Text(
                    text = registro.detalle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Iconos.Calendario,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = registro.fecha,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "· #${registro.id}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            Icon(
                imageVector = Iconos.FlechaDerecha,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun EstadoCentradoLista(
    titulo: String,
    mensaje: String,
    textoAccion: String,
    onAccion: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 360.dp)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        InsigniaCircular(
            icono = Iconos.Escudo,
            descripcion = null,
            tamano = 52.dp,
            tamanoIcono = 26.dp
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = titulo,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = mensaje,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(18.dp))
        OutlinedButton(
            onClick = onAccion,
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(textoAccion)
        }
    }
}

/* --------------------------------------------------------------------------
   ENTRADA O SALIDA

   El servidor guarda cada fichaje como un elemento más del vigilante, con
   contenido «Entrada · E000101» o «Salida · E000101» (docs/plan_fichaje_qr.md).
   La fila solo mira cómo empieza ese texto: los demás registros no llevan
   etiqueta.
   -------------------------------------------------------------------------- */

internal enum class TipoFichaje { ENTRADA, SALIDA }

internal fun tipoDeFichaje(contenido: String): TipoFichaje? = when {
    contenido.startsWith("Entrada · ") -> TipoFichaje.ENTRADA
    contenido.startsWith("Salida · ") -> TipoFichaje.SALIDA
    else -> null
}

@Composable
private fun EtiquetaFichaje(tipo: TipoFichaje) {
    val entrada = tipo == TipoFichaje.ENTRADA
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (entrada) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        }
    ) {
        Text(
            text = if (entrada) "ENTRADA" else "SALIDA",
            style = MaterialTheme.typography.labelSmall,
            color = if (entrada) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSecondaryContainer
            },
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

internal fun inicialDe(texto: String): String =
    texto.trim().firstOrNull()?.uppercase() ?: "#"
