package es.uma.seguridad.labaccess

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import es.uma.seguridad.labaccess.datos.*
import es.uma.seguridad.labaccess.ui.Navegacion
import es.uma.seguridad.labaccess.ui.PuertaBiometrica
import es.uma.seguridad.labaccess.ui.theme.LabAccessTheme

/* ==========================================================================
   PUNTO DE ENTRADA · P3.1 (paso 4)

   1. FragmentActivity y no ComponentActivity: lo exige BiometricPrompt, que
      se apoya en el gestor de fragmentos para sobrevivir a un giro de
      pantalla con el dedo en el sensor.

   2. Una sola instancia de SesionLocal por proceso (SesionLocal.obtener()),
      compartida por el repositorio y la puerta biométrica: el VistaModelo
      sobrevive a los giros con el repositorio antiguo, y con una sesión por
      onCreate cada uno vería un token distinto.

   3. La navegación va envuelta en la puerta: mientras la sesión guardada esté
      bloqueada, la interfaz con datos no llega a componerse.

   4. La base de datos no se abre aquí: su contraseña sólo existe tras la
      huella, así que el repositorio la abre bajo demanda (proveedorDao).
   ========================================================================== */

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // [P3.3 · paso 8] Medida de resiliencia: comprueba la firma del artefacto.
        Resiliencia.comprobar(this)

        val sesion = SesionLocal.obtener(applicationContext)

        // Se captura el contexto de la APLICACIÓN, no la actividad: el
        // VistaModelo guarda este repositorio más allá de un giro de pantalla.
        val contextoApp = applicationContext

        val repositorio = Repositorio(
            api = ClienteRed.crear(),
            sesion = sesion,
            // Fichajes sin red, en la misma base cifrada (ver ColaFichajesRoom).
            cola = ColaFichajesRoom(
                proveedorDao = {
                    sesion.obtenerClaveBaseDatos()?.let { contrasena ->
                        BaseDatos.abrir(contextoApp, contrasena).fichajePendienteDao()
                    }
                },
                tomarTraspaso = sesion::tomarTraspaso,
                devolverTraspaso = sesion::devolverTraspaso
            ),
            proveedorDao = {
                sesion.obtenerClaveBaseDatos()?.let { contrasena ->
                    BaseDatos.abrir(contextoApp, contrasena).registroAccesoDao()
                }
            }
        )

        setContent {
            LabAccessTheme {
                val vistaModelo: VistaModelo = viewModel(factory = FabricaVistaModelo(repositorio))

                PuertaBiometrica(
                    actividad = this@MainActivity,
                    sesion = sesion,
                    onCancelarGuardado = { vistaModelo.salir() }
                ) {
                    // Tras desbloquear con la huella se entra directamente al listado.
                    Navegacion(vistaModelo, inicio = if (sesion.haySesion()) "lista" else "login")
                }
            }
        }
    }
}

class FabricaVistaModelo(private val repositorio: Repositorio) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        VistaModelo(repositorio) as T
}
