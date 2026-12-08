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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import es.uma.seguridad.labaccess.modelo.*

/* ==========================================================================
   PANTALLA DE DETALLE
   Teoría: sesión 2.5 (Compose, elevación de estado y navegación).

   Esta pantalla SE ENTREGA HECHA, igual que las demás pantallas del proyecto
   base. El motivo es el mismo que en P2.2: lo que se evalúa en esta asignatura
   no es tu destreza con Compose, sino lo que seas capaz de demostrar sobre la
   aplicación. Construir una pantalla más no te enseñaría nada nuevo sobre
   seguridad; en cambio, lo que esta pantalla NO hace sí va a enseñarte bastante
   dentro de un rato.

   Léela buscando una ausencia concreta: aquí no hay ni una sola comprobación
   de sesión. No se pregunta si hay token, ni si el registro es tuyo, ni si
   deberías estar viendo esto. Eso no es un descuido ni una simplificación
   didáctica: es como se escriben las pantallas en un proyecto real, y es
   correcto que sea así. En el paso 4 comprobarás quién te detiene de verdad.
   ========================================================================== */

/**
 * Muestra un registro concreto.
 *
 * Aplica la elevación de estado de la sesión 2.5: el composable NO guarda el
 * registro ni sabe de dónde sale. Recibe un estado y dos funciones, y se limita
 * a dibujar. Toda la lógica vive en el modelo de vista y en el repositorio.
 *
 * Fíjate en los parámetros: `id` es una referencia, no contenido. Por la ruta
 * de navegación viaja el identificador y nada más, que es la regla 2.5.3.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaDetalle(
    id: Int?,
    estado: EstadoUi<RegistroAcceso>,
    onCargar: (Int) -> Unit,
    onVolver: () -> Unit
) {
    /*
     * [P3.3 · paso 5a] Esta es la pantalla que enseña quién entró y cuándo:
     * no se captura ni aparece en la vista de recientes. Aquí, en la lista y
     * en la credencial, no en toda la aplicación (acceso, puerta biométrica y
     * lector QR no muestran datos de terceros).
     */
    VentanaSegura()

    /*
     * LaunchedEffect lanza la carga UNA vez por cada valor distinto de `id`, y
     * la cancela sola si la pantalla desaparece antes de terminar. Es la
     * concurrencia estructurada de la sesión 2.4.5 aplicada a la interfaz: si
     * escribieras onCargar(id) suelto en el cuerpo del composable, se lanzaría
     * una petición en cada redibujado.
     *
     * Consecuencia que importa para el paso 3: basta con que esta pantalla se
     * abra para que la aplicación pida el registro al servidor. Nadie tiene que
     * pulsar nada.
     */
    LaunchedEffect(id) { if (id != null) onCargar(id) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (id != null) "Registro #$id" else "Registro no válido",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(relleno),
            contentAlignment = Alignment.Center
        ) {
            /*
             * El when cubre las cuatro variantes de la interfaz sellada y NO
             * lleva else. Si mañana añades un estado nuevo a EstadoUi, el
             * compilador se parará aquí y te obligará a decidir qué se muestra.
             * Compara esto con el when de PantallaLogin.kt, que sí tiene un
             * else: allí un estado nuevo pasaría desapercibido.
             */
            if (id == null) {
                BannerError(
                    mensaje = "Ha ocurrido un error. Inténtalo de nuevo.",
                    modifier = Modifier
                        .widthIn(max = 380.dp)
                        .padding(24.dp)
                )
                return@Box
            }
            when (estado) {
                is EstadoUi.Reposo -> CircularProgressIndicator(
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(32.dp)
                )

                is EstadoUi.Cargando -> CircularProgressIndicator(
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(32.dp)
                )

                is EstadoUi.Error -> BannerError(
                    mensaje = mensajeDeError(estado.motivo),
                    modifier = Modifier
                        .widthIn(max = 380.dp)
                        .padding(24.dp)
                )

                is EstadoUi.Exito -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (estado.copiaLocal) BannerError(mensaje = AVISO_COPIA_LOCAL)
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
                                        text = inicialDe(estado.datos.persona),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = estado.datos.persona,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = "Acceso #${estado.datos.id}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            CampoDetalle(
                                etiqueta = "DETALLE",
                                valor = estado.datos.detalle
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            CampoDetalle(
                                etiqueta = "FECHA",
                                valor = estado.datos.fecha
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CampoDetalle(
    etiqueta: String,
    valor: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = etiqueta,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = valor,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Traduce el motivo del error a un texto para la persona que usa la aplicación.
 *
 * Igual que en PantallaLogin.kt, el mensaje no revela detalles internos: ni
 * direcciones de servidor, ni rutas, ni trazas de excepciones (sesión 2.4.5).
 *
 * PARA EL CUADERNO: cuando en el paso 4 abras esta pantalla sin haber iniciado
 * sesión, aquí aparecerá uno de estos cuatro mensajes. Anota CUÁL, porque te
 * dice exactamente qué capa de la aplicación te ha detenido, y esa es la
 * pregunta central de la práctica de hoy.
 */
private fun mensajeDeError(motivo: MotivoError): String = when (motivo) {
    MotivoError.SinConexion -> "No se ha podido conectar. Inténtalo de nuevo."
    MotivoError.ConexionNoSegura -> "La conexión con el servidor no es segura. Avisa al responsable del sistema."
    MotivoError.CredencialesNoValidas -> "Usuario o contraseña incorrectos."
    MotivoError.SesionCaducada -> "La sesión ha caducado. Vuelve a entrar."
    MotivoError.Desconocido,
    MotivoError.CredencialDesconocida,
    MotivoError.NoAutorizado -> "Ha ocurrido un error. Inténtalo de nuevo."
}
