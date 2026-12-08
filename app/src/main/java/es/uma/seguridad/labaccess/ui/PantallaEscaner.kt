package es.uma.seguridad.labaccess.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import es.uma.seguridad.labaccess.datos.Registro
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/* ==========================================================================
   LECTOR DE CÓDIGOS QR · P3.3 (permiso peligroso justificado)
   Responsable: Pablo Cervantes Pardo.

   Es la función que justifica android.permission.CAMERA. Hasta P3.3 el
   permiso se pedía desde el listado y nada lo usaba; ahora:

   - Se pide AQUÍ, en contexto: sólo cuando el vigilante pulsa «Escanear QR».
     Quien no escanee nunca no verá nunca el diálogo del permiso.
   - Si se deniega, el resto de la aplicación sigue igual (degradación
     elegante). Si se deniega para siempre, se ofrece abrir los ajustes.
   - La cámara sólo está abierta mientras esta pantalla está visible: se
     liga al ciclo de vida y se desliga al salir.
   - No se guarda ninguna imagen. Sólo se usa Preview (en pantalla) e
     ImageAnalysis (en memoria, fotograma a fotograma). No hay ImageCapture,
     ni ficheros, ni red: ZXing decodifica en el propio terminal.
   - Lo leído es una entrada externa y se valida en EntradaExterna.codigoDesdeQr.
     Desde el fichaje con QR, el QR es la credencial de un empleado y solo
     lleva su código. Un QR válido NO lanza ningún Intent ni ficha nada: navega
     dentro de la aplicación a la pantalla de la credencial, que pregunta al
     servidor quién es y espera a que el vigilante confirme la entrada o la
     salida. Un QR no autoriza nada por sí mismo.
   ========================================================================== */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaEscaner(
    onCodigoValido: (String) -> Unit,
    onVolver: () -> Unit
) {
    val contexto = LocalContext.current
    var concedido by remember { mutableStateOf(tienePermisoCamara(contexto)) }
    var denegadoParaSiempre by remember { mutableStateOf(false) }
    var codigoRechazado by remember { mutableStateOf(false) }

    val lanzador = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { resultado ->
        concedido = resultado
        // Tras una denegación, si el sistema ya no deja explicar el motivo es
        // que el vigilante marcó «no volver a preguntar» (o lo denegó dos veces).
        denegadoParaSiempre = !resultado &&
            contexto.actividad()?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false
    }

    /*
     * [Cierre] Si el vigilante activa la cámara en Ajustes («Abrir ajustes») y
     * vuelve, la pantalla tiene que enterarse: se comprueba el permiso cada vez
     * que vuelve al primer plano. Antes seguía pidiendo abrir los ajustes hasta
     * salir del lector y volver a entrar. También al revés: si lo quita en
     * Ajustes, la vista de la cámara deja de mostrarse.
     */
    val cicloDeVidaPantalla = LocalLifecycleOwner.current
    DisposableEffect(cicloDeVidaPantalla) {
        val observador = LifecycleEventObserver { _, evento ->
            if (evento == Lifecycle.Event.ON_RESUME) {
                val ahora = tienePermisoCamara(contexto)
                concedido = ahora
                if (ahora) denegadoParaSiempre = false
            }
        }
        cicloDeVidaPantalla.lifecycle.addObserver(observador)
        onDispose { cicloDeVidaPantalla.lifecycle.removeObserver(observador) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Escanear credencial",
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
        if (concedido) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(relleno)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Enfoca el código QR de la credencial dentro del marco.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    VistaCamara(
                        modifier = Modifier.fillMaxSize(),
                        onLeido = { texto ->
                            val codigo = EntradaExterna.codigoDesdeQr(texto)
                            if (codigo != null) onCodigoValido(codigo) else codigoRechazado = true
                        }
                    )
                    MarcoVisorQr(
                        modifier = Modifier.size(220.dp),
                        color = Color.White.copy(alpha = 0.92f)
                    )
                }
                if (codigoRechazado) {
                    // Mensaje genérico: no se repite lo que dice el código.
                    BannerError(
                        mensaje = "Código no reconocido. Sólo se aceptan credenciales de LabAccess."
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(relleno)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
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
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        InsigniaCircular(
                            icono = Iconos.Qr,
                            descripcion = null,
                            tamano = 58.dp,
                            tamanoIcono = 28.dp
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "Acceso a la cámara",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Para leer el código QR de la credencial del empleado, LabAccess necesita " +
                                "usar la cámara. Las imágenes no se guardan ni salen del terminal.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(22.dp))
                        if (denegadoParaSiempre) {
                            Text(
                                text = "El permiso está denegado. Puedes activarlo en los ajustes de la aplicación.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = { contexto.abrirAjustesDeLaAplicacion() },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text("Abrir ajustes", style = MaterialTheme.typography.labelLarge)
                            }
                        } else {
                            Button(
                                onClick = { lanzador.launch(Manifest.permission.CAMERA) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text("Permitir cámara", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Sin la cámara el resto de la aplicación sigue funcionando.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

/**
 * Guías minimalistas de esquina sobre la vista previa para facilitar el encuadre del QR.
 */
@Composable
private fun MarcoVisorQr(
    modifier: Modifier,
    color: Color
) {
    Canvas(modifier = modifier) {
        val largo = size.minDimension * 0.18f
        val grosor = 3.dp.toPx()
        val w = size.width
        val h = size.height

        // Superior izquierda
        drawLine(color, Offset(0f, 0f), Offset(largo, 0f), grosor, StrokeCap.Round)
        drawLine(color, Offset(0f, 0f), Offset(0f, largo), grosor, StrokeCap.Round)
        // Superior derecha
        drawLine(color, Offset(w, 0f), Offset(w - largo, 0f), grosor, StrokeCap.Round)
        drawLine(color, Offset(w, 0f), Offset(w, largo), grosor, StrokeCap.Round)
        // Inferior izquierda
        drawLine(color, Offset(0f, h), Offset(largo, h), grosor, StrokeCap.Round)
        drawLine(color, Offset(0f, h), Offset(0f, h - largo), grosor, StrokeCap.Round)
        // Inferior derecha
        drawLine(color, Offset(w, h), Offset(w - largo, h), grosor, StrokeCap.Round)
        drawLine(color, Offset(w, h), Offset(w, h - largo), grosor, StrokeCap.Round)
    }
}

/**
 * Vista previa de la cámara trasera con análisis de fotogramas.
 * Avisa UNA sola vez por cada código distinto, para no navegar en bucle.
 */
@Composable
private fun VistaCamara(modifier: Modifier, onLeido: (String) -> Unit) {
    val contexto = LocalContext.current
    val cicloDeVida = LocalLifecycleOwner.current
    val vistaPrevia = remember { PreviewView(contexto) }
    val alLeer by rememberUpdatedState(onLeido)

    DisposableEffect(cicloDeVida) {
        val ejecutor: ExecutorService = Executors.newSingleThreadExecutor()
        val futuro = ProcessCameraProvider.getInstance(contexto)
        var proveedor: ProcessCameraProvider? = null
        /*
         * [Cierre] Si el vigilante sale del lector antes de que la cámara esté
         * lista, onDispose llega antes que este listener: el ejecutor ya está
         * cerrado y enganchar la cámara a él podía tumbar la aplicación. Los
         * dos corren en el hilo principal, así que basta con esta marca.
         */
        var cerrado = false

        futuro.addListener({
            if (cerrado) return@addListener
            val p = futuro.get()
            proveedor = p

            val preview = Preview.Builder().build().also {
                it.surfaceProvider = vistaPrevia.surfaceProvider
            }
            val analisis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { it.setAnalyzer(ejecutor, AnalizadorQr { texto ->
                    ContextCompat.getMainExecutor(contexto).execute { alLeer(texto) }
                }) }

            try {
                p.unbindAll()
                p.bindToLifecycle(cicloDeVida, CameraSelector.DEFAULT_BACK_CAMERA, preview, analisis)
            } catch (e: Exception) {
                // Terminal sin cámara trasera o cámara ocupada: se queda en negro.
                Registro.w("Escaner", "No se ha podido abrir la cámara: ${e.javaClass.simpleName}")
            }
        }, ContextCompat.getMainExecutor(contexto))

        onDispose {
            cerrado = true
            proveedor?.unbindAll()
            ejecutor.shutdown()
        }
    }

    AndroidView(factory = { vistaPrevia }, modifier = modifier)
}

/**
 * Analizador de CameraX: pasa el plano de luminancia (Y) de cada fotograma a
 * decodificarQr. No copia la imagen a ningún sitio fuera de este método.
 */
private class AnalizadorQr(private val alDetectar: (String) -> Unit) : ImageAnalysis.Analyzer {

    private var ultimo: String? = null

    override fun analyze(imagen: ImageProxy) {
        try {
            val plano = imagen.planes[0]
            val buffer = plano.buffer.also { it.rewind() }
            val datos = ByteArray(buffer.remaining()).also { buffer.get(it) }
            val texto = decodificarQr(datos, plano.rowStride, imagen.width, imagen.height)
            if (texto != null && texto != ultimo) {
                ultimo = texto
                alDetectar(texto)
            }
        } finally {
            imagen.close()
        }
    }
}

/**
 * Decodifica un QR con ZXing a partir de un plano de luminancia de 8 bits.
 * Sólo QR (no otros formatos). Devuelve null si no hay código legible.
 * Es interna para poder probarla en la JVM sin cámara (EntradaExternaTest).
 */
internal fun decodificarQr(datos: ByteArray, paso: Int, ancho: Int, alto: Int): String? {
    val fuente = PlanarYUVLuminanceSource(datos, paso, alto, 0, 0, ancho, alto, false)
    return try {
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(fuente)), PISTAS_QR).text
    } catch (e: NotFoundException) {
        null
    } catch (e: Exception) {
        // ChecksumException / FormatException: código dañado o parcial
        null
    }
}

private val PISTAS_QR = mapOf(
    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
    DecodeHintType.TRY_HARDER to true
)

private fun tienePermisoCamara(contexto: Context): Boolean =
    ContextCompat.checkSelfPermission(contexto, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED

/** Intent con destino explícito: la ficha de ESTA aplicación en Ajustes. */
private fun Context.abrirAjustesDeLaAplicacion() {
    startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

private fun Context.actividad(): Activity? {
    var actual = this
    while (actual is ContextWrapper) {
        if (actual is Activity) return actual
        actual = actual.baseContext
    }
    return null
}
