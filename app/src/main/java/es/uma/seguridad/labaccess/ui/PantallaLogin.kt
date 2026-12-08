package es.uma.seguridad.labaccess.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import es.uma.seguridad.labaccess.modelo.*

/**
 * Pantalla de acceso.
 *
 * Sigue el patrón de elevación de estado de la sesión 2.5: el composable no
 * guarda el resultado de la operación, lo recibe, y comunica lo que ocurre
 * mediante la función onEntrar.
 */
@Composable
fun PantallaLogin(
    estado: EstadoUi<RespuestaLogin>,
    onEntrar: (String, String) -> Unit
) {
    var usuario by remember { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }

    val cargando = estado is EstadoUi.Cargando
    val puedeEntrar = usuario.isNotBlank() && clave.isNotBlank() && !cargando

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            InsigniaCircular(
                icono = Iconos.Escudo,
                descripcion = null,
                tamano = 64.dp,
                tamanoIcono = 32.dp
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "LabAccess",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Control de acceso a laboratorios",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(32.dp))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutlinedTextField(
                        value = usuario,
                        onValueChange = { usuario = it },
                        label = { Text("Usuario") },
                        singleLine = true,
                        enabled = !cargando,
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Siempre con PasswordVisualTransformation: evita exposición visual
                    // y mantiene deshabilitados copiar/cortar en Compose (diseño §4.1 y §4.5).
                    OutlinedTextField(
                        value = clave,
                        onValueChange = { clave = it },
                        label = { Text("Contraseña") },
                        singleLine = true,
                        enabled = !cargando,
                        shape = RoundedCornerShape(12.dp),
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { if (puedeEntrar) onEntrar(usuario.trim(), clave) }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (estado is EstadoUi.Error) {
                        BannerError(mensaje = textoDeError(estado.motivo))
                    }

                    Spacer(Modifier.height(2.dp))

                    Button(
                        onClick = { onEntrar(usuario.trim(), clave) },
                        enabled = puedeEntrar,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        if (cargando) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Entrando…", style = MaterialTheme.typography.labelLarge)
                        } else {
                            Text("Entrar", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Traduce el motivo a un texto para el usuario.
 *
 * Fíjate en que el mensaje NO revela detalles internos: nada de direcciones de
 * servidor, rutas ni trazas. Es la idea de la sesión 2.4.5.
 */
private fun textoDeError(motivo: MotivoError): String = when (motivo) {
    MotivoError.SinConexion -> "No se ha podido conectar. Inténtalo de nuevo."
    MotivoError.ConexionNoSegura -> "La conexión con el servidor no es segura. Avisa al responsable del sistema."
    MotivoError.CredencialesNoValidas -> "Usuario o contraseña incorrectos."
    MotivoError.SesionCaducada -> "La sesión ha caducado. Vuelve a entrar."
    MotivoError.Desconocido,
    MotivoError.CredencialDesconocida,
    MotivoError.NoAutorizado -> "Ha ocurrido un error. Inténtalo de nuevo."
}
