package es.uma.seguridad.labaccess.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import es.uma.seguridad.labaccess.VistaModelo
import es.uma.seguridad.labaccess.modelo.EstadoUi
import es.uma.seguridad.labaccess.modelo.MotivoError

/**
 * Navegación entre pantallas. ESTÁ TERMINADA: no hace falta tocarla en P2.2.
 *
 * En la práctica P2.3 se ampliará con argumentos de ruta y enlaces profundos,
 * y se comprobará que la navegación no es un control de seguridad (sesión 2.5.3).
 */
@Composable
fun Navegacion(
    vistaModelo: VistaModelo,
    /**
     * [P3.1] Pantalla de entrada. MainActivity pasa "lista" cuando la sesión ya
     * se ha desbloqueado con la huella, para no pedir otra vez la contraseña.
     */
    inicio: String = "login"
) {
    val navController = rememberNavController()
    val estadoLogin by vistaModelo.estadoLogin.collectAsState()
    val estadoLista by vistaModelo.estadoLista.collectAsState()
    val estadoDetalle by vistaModelo.estadoDetalle.collectAsState()
    val pendientes by vistaModelo.pendientes.collectAsState()

    NavHost(navController = navController, startDestination = inicio) {

        composable("login") {
            PantallaLogin(
                estado = estadoLogin,
                onEntrar = { usuario, clave -> vistaModelo.entrar(usuario, clave) }
            )
            if (estadoLogin is EstadoUi.Exito) {
                navController.navigate("lista") {
                    popUpTo("login") { inclusive = true }
                }
            }
        }

        composable("lista") {
            /*
             * Fichaje con QR: al llegar a la lista se intenta enviar la cola sin
             * red. sincronizar() usa el token y el usuario de la sesión abierta,
             * así que solo salen los pendientes de este vigilante; los de otro no
             * existen, porque la base cifrada se borra al cerrar sesión y al
             * entrar otro vigilante.
             */
            LaunchedEffect(Unit) { vistaModelo.sincronizar() }
            PantallaLista(
                estado = estadoLista,
                pendientes = pendientes,
                onVolverAEntrar = {
                    vistaModelo.volverAEntrar()
                    navController.navigate("login") {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                },
                onRecargar = {
                    vistaModelo.sincronizar()
                    vistaModelo.cargarRegistros()
                },
                onSalir = {
                    vistaModelo.salir()
                    navController.navigate("login") {
                        popUpTo("lista") { inclusive = true }
                    }
                },
                onAbrir = { identificador -> navController.navigate("detalle/$identificador") },
                onEscanear = { navController.navigate("escaner") }
            )
        }

        // [P3.3] Lector QR: la función que justifica el permiso de cámara.
        composable("escaner") {
            PantallaEscaner(
                onCodigoValido = { codigo ->
                    // Navegación INTERNA: el QR no lanza ningún Intent. El
                    // escáner sale de la pila para no volver a leer el mismo código.
                    // Solo la primera lectura navega: mientras se cambia de
                    // pantalla la cámara puede entregar otra, y apilaría una
                    // segunda credencial. La pila queda siempre lista → credencial.
                    if (navController.currentDestination?.route == "escaner") {
                        navController.navigate("credencial/$codigo") {
                            popUpTo("lista")
                        }
                    }
                },
                onVolver = { navController.popBackStack() }
            )
        }

        /*
         * Fichaje con QR (contrato común, docs/plan_fichaje_qr.md). Solo se
         * llega desde el lector: esta ruta NO tiene enlace profundo, para que
         * ninguna otra aplicación pueda abrir la pantalla de fichaje. El código
         * se vuelve a validar al llegar, como el identificador del detalle.
         */
        composable(
            route = "credencial/{codigo}",
            arguments = listOf(navArgument("codigo") { type = NavType.StringType })
        ) { entrada ->
            val codigo = EntradaExterna.codigoEmpleado(entrada.arguments?.getString("codigo"))
            val estadoEmpleado by vistaModelo.estadoEmpleado.collectAsState()
            val estadoFichaje by vistaModelo.estadoFichaje.collectAsState()

            /*
             * Sesión: si el servidor rechaza el token (401) al consultar o al
             * fichar, no se ficha nada ni se encola, y se vuelve al login, como
             * en la lista. Sin salir(): la sesión local no se cierra, para que
             * los pendientes pasen a la sesión nueva si vuelve a entrar el mismo
             * vigilante. Si entra otro, se borran sin enviarse con su token.
             */
            val sesionCaducada = (estadoEmpleado as? EstadoUi.Error)?.motivo == MotivoError.SesionCaducada ||
                (estadoFichaje as? EstadoUi.Error)?.motivo == MotivoError.SesionCaducada
            LaunchedEffect(sesionCaducada) {
                if (sesionCaducada) {
                    vistaModelo.volverAEntrar()
                    navController.navigate("login") {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                }
            }

            PantallaCredencial(
                codigo = codigo,
                estadoEmpleado = estadoEmpleado,
                estadoFichaje = estadoFichaje,
                onConsultar = { vistaModelo.consultarEmpleado(it) },
                onFichar = { vistaModelo.fichar(it) },
                onEscanearOtra = {
                    vistaModelo.limpiarFichaje()
                    // El lector queda siempre encima de la lista: al volver no
                    // reaparece la credencial de otra persona con su botón de fichar.
                    navController.navigate("escaner") {
                        popUpTo("lista")
                    }
                },
                onVolver = {
                    vistaModelo.limpiarFichaje()
                    navController.popBackStack()
                }
            )
        }

        composable(
            route = "detalle/{id}",
            arguments = listOf(navArgument("id") { type = NavType.IntType }),
            deepLinks = listOf(navDeepLink { uriPattern = "appsegura://detalle/{id}" })
        ) { entrada ->
            /*
             * [P3.3 · paso 4] El tipo IntType descarta lo que no es un entero,
             * pero no el rango: appsegura://detalle/-1 llegaba hasta aquí y se
             * pedía al servidor. Ahora un identificador no válido ni se pide
             * ni se escribe en el título.
             */
            val id = EntradaExterna.idRegistro(entrada.arguments?.getInt("id") ?: 0)

            /*
             * [Cierre] Sesión caducada (401) en el detalle: se vuelve al login
             * como en la lista y en la credencial, sin cerrar la sesión local.
             * Antes solo salía el aviso y, al volver atrás, la lista seguía
             * enseñando los datos de antes.
             */
            val sesionCaducada = (estadoDetalle as? EstadoUi.Error)?.motivo == MotivoError.SesionCaducada
            LaunchedEffect(sesionCaducada) {
                if (sesionCaducada) {
                    vistaModelo.volverAEntrar()
                    navController.navigate("login") {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                }
            }

            PantallaDetalle(
                id = id,
                estado = estadoDetalle,
                onCargar = { vistaModelo.cargarDetalle(it) },
                onVolver = { navController.popBackStack() }
            )
        }
    }
}
