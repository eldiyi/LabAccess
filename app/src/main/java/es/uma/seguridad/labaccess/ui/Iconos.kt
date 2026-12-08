package es.uma.seguridad.labaccess.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Iconografía vectorial minimalista construida en Compose puro para evitar
 * añadir dependencias externas y mantener el inventario de librerías intacto.
 */
internal object Iconos {

    private fun trazo(
        nombre: String,
        anchoTrazo: Float = 1.9f,
        construir: PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = nombre,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = anchoTrazo,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) { construir() }
    }.build()

    val Escudo: ImageVector by lazy {
        trazo("Escudo") {
            moveTo(12f, 2.5f)
            lineTo(4.5f, 5.5f)
            verticalLineTo(11.5f)
            curveTo(4.5f, 16.4f, 7.7f, 20.3f, 12f, 21.8f)
            curveTo(16.3f, 20.3f, 19.5f, 16.4f, 19.5f, 11.5f)
            verticalLineTo(5.5f)
            close()
            // Marca de verificación interior
            moveTo(9.2f, 12.1f)
            lineTo(11.1f, 14f)
            lineTo(15.2f, 9.8f)
        }
    }

    val Candado: ImageVector by lazy {
        trazo("Candado") {
            // Arco superior
            moveTo(8f, 11f)
            verticalLineTo(7.5f)
            curveTo(8f, 5.3f, 9.8f, 3.5f, 12f, 3.5f)
            curveTo(14.2f, 3.5f, 16f, 5.3f, 16f, 7.5f)
            verticalLineTo(11f)
            // Cuerpo redondeado
            moveTo(6.5f, 11f)
            horizontalLineTo(17.5f)
            curveTo(18.3f, 11f, 19f, 11.7f, 19f, 12.5f)
            verticalLineTo(18.5f)
            curveTo(19f, 19.3f, 18.3f, 20f, 17.5f, 20f)
            horizontalLineTo(6.5f)
            curveTo(5.7f, 20f, 5f, 19.3f, 5f, 18.5f)
            verticalLineTo(12.5f)
            curveTo(5f, 11.7f, 5.7f, 11f, 6.5f, 11f)
            close()
            // Cerradura central
            moveTo(12f, 14.5f)
            verticalLineTo(16.8f)
        }
    }

    val Qr: ImageVector by lazy {
        trazo("Qr") {
            // Esquina superior izquierda
            moveTo(4f, 4f); horizontalLineTo(9f); verticalLineTo(9f); horizontalLineTo(4f); close()
            // Esquina superior derecha
            moveTo(15f, 4f); horizontalLineTo(20f); verticalLineTo(9f); horizontalLineTo(15f); close()
            // Esquina inferior izquierda
            moveTo(4f, 15f); horizontalLineTo(9f); verticalLineTo(20f); horizontalLineTo(4f); close()
            // Patrón inferior derecho
            moveTo(15f, 15f); horizontalLineTo(17.5f)
            moveTo(20f, 15f); verticalLineTo(20f); horizontalLineTo(15f)
            moveTo(15f, 17.5f); verticalLineTo(20f)
            moveTo(12f, 6f); verticalLineTo(12f); horizontalLineTo(6f)
            moveTo(12f, 15f); verticalLineTo(18f)
        }
    }

    val Recargar: ImageVector by lazy {
        trazo("Recargar") {
            moveTo(20f, 12f)
            arcTo(8f, 8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 17.6f, 6.3f)
            moveTo(20f, 4f)
            verticalLineTo(9f)
            horizontalLineTo(15f)
        }
    }

    val Salir: ImageVector by lazy {
        trazo("Salir") {
            moveTo(10f, 4f)
            horizontalLineTo(6f)
            curveTo(4.9f, 4f, 4f, 4.9f, 4f, 6f)
            verticalLineTo(18f)
            curveTo(4f, 19.1f, 4.9f, 20f, 6f, 20f)
            horizontalLineTo(10f)
            moveTo(15f, 16f)
            lineTo(20f, 12f)
            lineTo(15f, 8f)
            moveTo(20f, 12f)
            horizontalLineTo(9f)
        }
    }

    val Volver: ImageVector by lazy {
        trazo("Volver") {
            moveTo(19f, 12f)
            horizontalLineTo(5f)
            moveTo(11f, 6f)
            lineTo(5f, 12f)
            lineTo(11f, 18f)
        }
    }

    val FlechaDerecha: ImageVector by lazy {
        trazo("FlechaDerecha") {
            moveTo(9.5f, 6.5f)
            lineTo(15f, 12f)
            lineTo(9.5f, 17.5f)
        }
    }

    val Calendario: ImageVector by lazy {
        trazo("Calendario", anchoTrazo = 1.7f) {
            moveTo(5.5f, 5.5f)
            horizontalLineTo(18.5f)
            curveTo(19.3f, 5.5f, 20f, 6.2f, 20f, 7f)
            verticalLineTo(18.5f)
            curveTo(20f, 19.3f, 19.3f, 20f, 18.5f, 20f)
            horizontalLineTo(5.5f)
            curveTo(4.7f, 20f, 4f, 19.3f, 4f, 18.5f)
            verticalLineTo(7f)
            curveTo(4f, 6.2f, 4.7f, 5.5f, 5.5f, 5.5f)
            close()
            moveTo(16f, 3.5f); verticalLineTo(7f)
            moveTo(8f, 3.5f); verticalLineTo(7f)
            moveTo(4f, 10.5f); horizontalLineTo(20f)
        }
    }

    val Aviso: ImageVector by lazy {
        trazo("Aviso", anchoTrazo = 1.8f) {
            moveTo(12f, 3.5f)
            arcTo(8.5f, 8.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 11.99f, 3.5f)
            moveTo(12f, 8.5f)
            verticalLineTo(12.8f)
            moveTo(12f, 16f)
            verticalLineTo(16.2f)
        }
    }
}

/**
 * Insignia circular reutilizable para encabezados y estados vacíos.
 */
@Composable
internal fun InsigniaCircular(
    icono: ImageVector,
    descripcion: String?,
    tamano: Dp = 56.dp,
    tamanoIcono: Dp = 28.dp,
    colorFondo: Color = MaterialTheme.colorScheme.primaryContainer,
    colorIcono: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    Surface(
        modifier = Modifier.size(tamano),
        shape = CircleShape,
        color = colorFondo
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icono,
                contentDescription = descripcion,
                tint = colorIcono,
                modifier = Modifier.size(tamanoIcono)
            )
        }
    }
}

/** Sin conexión con el servidor: lo que se ve es la copia guardada en el terminal. */
internal const val AVISO_COPIA_LOCAL =
    "Sin conexión con el servidor. Se muestran los datos guardados en este terminal, que pueden no estar al día."

/**
 * Aviso discreto con fondo tintado para errores de validación o red.
 */
@Composable
internal fun BannerError(
    mensaje: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Iconos.Aviso,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = mensaje,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}
