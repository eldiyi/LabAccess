package es.uma.seguridad.labaccess.ui

import es.uma.seguridad.labaccess.datos.Registro
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import es.uma.seguridad.labaccess.datos.SesionLocal
import javax.crypto.Cipher

/* ==========================================================================
   LA PUERTA BIOMÉTRICA
   Teoría: sesión 3.3, diapositivas 19 y 20.
   P3.1 · Ignacio Ferrer Téllez. Parte de paso4/PuertaBiometrica.kt del
   material; los cambios propios de LabAccess van marcados con [LabAccess].

   Fichero NUEVO del paso 4. Envuelve a la navegación: mientras la sesión
   guardada esté bloqueada, la aplicación no se muestra.

   LA IDEA QUE HAY QUE ENTENDER, Y NO ES LA QUE PARECE

   Lo que protege los datos no es este composable. Si un adversario parchea
   esta pantalla y la salta entera, no consigue nada: al otro lado no hay
   datos descifrados esperando, porque descifrar requiere un cifrador que
   sólo el sistema entrega, y sólo tras una autenticación correcta.

   Compara con lo que NO se hace aquí:

       if (sistema.haAutenticado()) { mostrarDatos() }     // frágil

   Eso es una variable dentro de un proceso que el adversario controla, y es
   la falacia de la sesión 3.1. Aquí, en cambio, el objeto criptográfico se le
   entrega al diálogo y se recoge después:

       prompt.authenticate(info, BiometricPrompt.CryptoObject(cifrador))
       ...
       resultado.cryptoObject?.cipher     // <- el único que sirve

   Sin autenticación correcta no hay cifrador utilizable, y sin cifrador no
   hay operación. La garantía está en el hardware, no en este if.
   ========================================================================== */

@Composable
fun PuertaBiometrica(
    actividad: FragmentActivity,
    sesion: SesionLocal,
    /**
     * [Cierre] Qué hacer si el vigilante no quiere (o no puede) proteger la
     * sesión recién iniciada. MainActivity pasa VistaModelo.salir(), que
     * vacía las pantallas y borra la sesión: se vuelve al acceso.
     */
    onCancelarGuardado: () -> Unit,
    contenido: @Composable () -> Unit
) {
    val estado by sesion.estado.collectAsState()
    var aviso by remember { mutableStateOf<String?>(null) }

    when (estado) {
        // No hay nada guardado todavía: que pase y se identifique.
        SesionLocal.Estado.SIN_SESION -> contenido()

        // Ya está abierta en memoria: la aplicación funciona con normalidad.
        SesionLocal.Estado.ABIERTA -> contenido()

        // Acaba de iniciar sesión y falta confirmar para guardarla cifrada.
        SesionLocal.Estado.PENDIENTE_DE_GUARDAR -> PantallaDePuerta(
            titulo = "Proteger tu sesión",
            explicacion = "Confirma con tu huella para guardar la sesión cifrada en este dispositivo.",
            textoBoton = "Confirmar",
            aviso = aviso,
            /*
             * [Cierre] Sin esta salida, un terminal sin huella o un vigilante que
             * cancela se quedaban en esta pantalla hasta cerrar la aplicación.
             */
            textoSecundario = "Cancelar y volver al acceso",
            onSecundario = {
                aviso = null
                onCancelarGuardado()
            },
            onPulsar = {
                /*
                 * [LabAccess] Crear la clave falla si el terminal no tiene
                 * bloqueo de pantalla o ninguna huella registrada
                 * (InvalidAlgorithmParameterException: "At least one biometric
                 * must be enrolled..."). En el material esto tumbaba la app.
                 *
                 * DECISIÓN DE DISEÑO: LabAccess se NIEGA a guardar la sesión en
                 * un terminal sin biometría, en lugar de guardarla con menos
                 * garantías. Un terminal de garita sin bloqueo es justo el
                 * escenario del adversario 3 del documento de alcance.
                 */
                val cifrador = try {
                    sesion.cifradorParaGuardar()
                } catch (e: Exception) {
                    Registro.w("PuertaBiometrica", "No se puede crear la clave: ${e.javaClass.simpleName}")
                    aviso = "Este terminal necesita bloqueo de pantalla y una huella registrada para usar LabAccess."
                    null
                }
                if (cifrador != null) {
                    pedirAutenticacion(
                        actividad = actividad,
                        titulo = "Proteger tu sesión",
                        subtitulo = "Tu sesión se guardará cifrada",
                        cifrador = cifrador,
                        onCorrecta = { autorizado ->
                            /*
                             * [Cierre] Cifrar puede fallar aún con la huella
                             * correcta (almacén de claves ocupado, clave
                             * invalidada en ese instante). Llega en el hilo
                             * principal: sin este try la aplicación se cerraba.
                             * La sesión sigue pendiente y se puede reintentar.
                             */
                            try {
                                sesion.completarGuardado(autorizado)
                                aviso = null
                            } catch (e: Exception) {
                                Registro.w("PuertaBiometrica", "No se ha podido guardar la sesión: ${e.javaClass.simpleName}")
                                aviso = "No se ha podido guardar la sesión. Inténtalo de nuevo."
                            }
                        },
                        onFallo = { mensaje -> aviso = mensaje }
                    )
                }
            }
        )

        // Hay sesión guardada: hay que desbloquearla para poder usarla.
        SesionLocal.Estado.BLOQUEADA -> PantallaDePuerta(
            titulo = "Desbloquear tus datos",
            explicacion = "Usa tu huella para abrir la sesión guardada en este dispositivo.",
            textoBoton = "Desbloquear",
            aviso = aviso,
            onPulsar = {
                /*
                 * Crear el cifrador puede fallar aquí mismo, antes de llegar
                 * al diálogo, si la clave ha sido invalidada. Es el caso de
                 * «se ha registrado una huella nueva»: se detecta, se
                 * descarta lo que ya no se puede recuperar y se avisa.
                 */
                val cifrador = try {
                    sesion.cifradorParaAbrir()
                } catch (e: Exception) {
                    sesion.descartarSesionIrrecuperable()
                    aviso = "La sesión guardada ya no se puede recuperar. Vuelve a iniciar sesión."
                    null
                }
                if (cifrador != null) {
                    pedirAutenticacion(
                        actividad = actividad,
                        titulo = "Desbloquear tus datos",
                        subtitulo = "Usa tu huella para acceder",
                        cifrador = cifrador,
                        onCorrecta = { autorizado ->
                            if (sesion.completarApertura(autorizado)) {
                                aviso = null
                            } else {
                                aviso = "La sesión guardada ya no se puede recuperar. Vuelve a iniciar sesión."
                            }
                        },
                        onFallo = { mensaje -> aviso = mensaje }
                    )
                }
            }
        )
    }
}

/**
 * Lanza el diálogo del sistema con el objeto criptográfico asociado.
 *
 * El cifrador que llega a onCorrecta NO es el que se pasó: es el que devuelve
 * el resultado del diálogo. Usar el otro no funcionaría, y ésa es toda la
 * diferencia entre comprobar la autenticación y depender de ella.
 */
private fun pedirAutenticacion(
    actividad: FragmentActivity,
    titulo: String,
    subtitulo: String,
    cifrador: Cipher,
    onCorrecta: (Cipher) -> Unit,
    onFallo: (String) -> Unit
) {
    val ejecutor = ContextCompat.getMainExecutor(actividad)

    val dialogo = BiometricPrompt(
        actividad,
        ejecutor,
        object : BiometricPrompt.AuthenticationCallback() {

            override fun onAuthenticationSucceeded(resultado: BiometricPrompt.AuthenticationResult) {
                val autorizado = resultado.cryptoObject?.cipher
                if (autorizado == null) {
                    onFallo("El sistema no ha devuelto el objeto criptográfico.")
                } else {
                    onCorrecta(autorizado)
                }
            }

            override fun onAuthenticationError(codigo: Int, mensaje: CharSequence) {
                // Cancelar es un resultado legítimo, no un error del programa.
                onFallo("No se ha completado la autenticación.")
            }

            override fun onAuthenticationFailed() {
                // Huella no reconocida: el diálogo sigue abierto, no hay que hacer nada.
            }
        }
    )

    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(titulo)
        .setSubtitle(subtitulo)
        .setNegativeButtonText("Cancelar")
        .build()

    dialogo.authenticate(info, BiometricPrompt.CryptoObject(cifrador))
}

@Composable
private fun PantallaDePuerta(
    titulo: String,
    explicacion: String,
    textoBoton: String,
    aviso: String?,
    onPulsar: () -> Unit,
    textoSecundario: String? = null,
    onSecundario: (() -> Unit)? = null
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    InsigniaCircular(
                        icono = Iconos.Candado,
                        descripcion = null,
                        tamano = 60.dp,
                        tamanoIcono = 28.dp
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = titulo,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = explicacion,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(
                        onClick = onPulsar,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text(textoBoton, style = MaterialTheme.typography.labelLarge)
                    }

                    if (textoSecundario != null && onSecundario != null) {
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = onSecundario) {
                            Text(textoSecundario, style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    if (aviso != null) {
                        Spacer(Modifier.height(16.dp))
                        BannerError(mensaje = aviso)
                    }
                }
            }
        }
    }
}
