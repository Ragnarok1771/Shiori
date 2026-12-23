package com.mangamanhwa.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import coil3.compose.AsyncImage
import com.mangamanhwa.app.data.ReadingStatus

/** Portada con el título superpuesto, como en las apps de manga habituales. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MangaCoverCard(
    title: String,
    coverUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    /** Etiqueta destacada debajo del tipo (p. ej. "NUEVO · 2"). */
    highlight: String? = null,
    /** Texto pequeño bajo la portada (p. ej. "45 caps." o "Cap. 12"). */
    caption: String? = null,
    /** La portada no se pudo cargar (para buscar otra o, si no hay, ocultarla con el filtro de calidad). */
    onCoverError: (() -> Unit)? = null,
    /**
     * La portada se difumina (o no se muestra en Android 11 o anterior) mientras no se sabe si la obra es
     * +18: así no se ve un instante antes de ocultarse.
     */
    obscured: Boolean = false,
    /** Se está buscando la portada (en vez del marcador de "sin portada", un indicador de carga). */
    coverLoading: Boolean = false,
    /** M5 §4.4: vista de lista (portada pequeña y, al lado, título y datos) en vez de la tarjeta de cuadrícula. */
    list: Boolean = false,
    /** M9: lo que se ve de la tarjeta y cómo (Ajustes › Apariencia). Null: como siempre. */
    style: com.mangamanhwa.app.data.CardStyle? = null,
) {
    val look = style ?: com.mangamanhwa.app.data.CardStyle.HOME
    val badge = badge.takeIf { look.format }
    val highlight = highlight.takeIf { look.news }
    val caption = caption.takeIf { look.progress || look.source }
    val titleStyle = when (look.titleSize) {
        -1 -> MaterialTheme.typography.labelMedium
        1 -> MaterialTheme.typography.titleSmall
        else -> MaterialTheme.typography.labelLarge
    }
    val fit = if (look.fitCover) ContentScale.Fit else ContentScale.Crop
    if (list) {
        androidx.compose.foundation.layout.Row(
            modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(56.dp).aspectRatio(0.7f).clip(RoundedCornerShape((look.corner - 2).coerceAtLeast(0).dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                CoverImage(title, coverUrl, onCoverError, obscured, coverLoading, fit)
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                // En lista el título se ve siempre: sin él la fila no diría qué obra es.
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = look.titleLines, overflow = TextOverflow.Ellipsis)
                if (badge != null || highlight != null) {
                    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 3.dp)) {
                        if (badge != null) Pill(badge, com.mangamanhwa.app.ui.theme.categoryColor(com.mangamanhwa.app.ui.theme.ThemeColor.TAGS), com.mangamanhwa.app.ui.theme.contentOn(com.mangamanhwa.app.ui.theme.categoryColor(com.mangamanhwa.app.ui.theme.ThemeColor.TAGS)))
                        if (highlight != null) Pill(highlight, NewBadgeColor, com.mangamanhwa.app.ui.theme.contentOn(NewBadgeColor), bold = true)
                    }
                }
                if (caption != null) {
                    Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
        return
    }
    val pills: @Composable () -> Unit = {
        if (badge != null) {
            Pill(badge, com.mangamanhwa.app.ui.theme.categoryColor(com.mangamanhwa.app.ui.theme.ThemeColor.TAGS), com.mangamanhwa.app.ui.theme.contentOn(com.mangamanhwa.app.ui.theme.categoryColor(com.mangamanhwa.app.ui.theme.ThemeColor.TAGS)))
        }
        if (highlight != null) {
            Pill(highlight, NewBadgeColor, com.mangamanhwa.app.ui.theme.contentOn(NewBadgeColor), bold = true)
        }
    }
    Column(modifier = modifier.clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.7f)
                .clip(RoundedCornerShape(look.corner.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                // M9: sin el título a la vista, TalkBack sigue diciendo qué obra es.
                .then(if (look.title) Modifier else Modifier.semantics { contentDescription = title }),
        ) {
            CoverImage(title, coverUrl, onCoverError, obscured, coverLoading, fit)
            if (look.labelsOnCover && look.title) Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.85f),
                        ),
                    ),
            )
            if (look.labelsOnCover && look.title) {
                Text(
                    text = title,
                    style = titleStyle,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = look.titleLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp),
                )
            }
            // Etiquetas apiladas en la esquina: nunca se tapan entre sí.
            if (look.labelsOnCover) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                ) { pills() }
            }
        }
        if (!look.labelsOnCover) {
            // M9: etiquetas y título debajo, con la portada limpia (en una fila que salta de línea: nunca se tapan).
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) { pills() }
            if (look.title) {
                Text(
                    title,
                    style = titleStyle,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = look.titleLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp, start = 2.dp),
                )
            }
        }
        if (caption != null) {
            Text(
                caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp, start = 2.dp),
            )
        }
    }
}


/** La portada (o su marcador mientras carga o si no hay), difuminada mientras no se sabe si es +18. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.CoverImage(
    title: String,
    coverUrl: String?,
    onCoverError: (() -> Unit)?,
    obscured: Boolean,
    coverLoading: Boolean,
    fit: ContentScale = ContentScale.Crop,
) {
    var failed by remember(coverUrl) { mutableStateOf(false) }
    if (coverUrl == null && coverLoading) {
        androidx.compose.material3.CircularProgressIndicator(
            strokeWidth = 2.dp,
            modifier = Modifier.align(Alignment.Center).size(24.dp),
        )
    } else if (coverUrl == null || failed) {
        // Sin portada: un marcador en su lugar (nunca un hueco vacío).
        Icon(
            Icons.AutoMirrored.Filled.MenuBook,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.align(Alignment.Center).size(40.dp),
        )
    }
    val canBlur = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
    if (coverUrl != null && (!obscured || canBlur)) {
        AsyncImage(
            model = coverUrl,
            contentDescription = title,
            contentScale = fit,
            onError = {
                failed = true
                onCoverError?.invoke()
            },
            modifier = Modifier.fillMaxSize().then(if (obscured) Modifier.blur(28.dp) else Modifier),
        )
    }
}

@Composable
private fun Pill(text: String, background: Color, content: Color, bold: Boolean = false) {
    Surface(color = background, shape = RoundedCornerShape(6.dp), shadowElevation = 2.dp) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            color = content,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/** Amarillo intenso para que "NUEVO" destaque sobre cualquier portada. */
/** Color de la etiqueta "NUEVO" (se puede cambiar en Ajustes > Apariencia). */
val NewBadgeColor: Color
    @androidx.compose.runtime.Composable
    @androidx.compose.runtime.ReadOnlyComposable
    get() = com.mangamanhwa.app.ui.theme.LocalThemeColors.current[com.mangamanhwa.app.ui.theme.ThemeColor.NEW_BADGE]

/** Capítulos de la etiqueta "NUEVO" de [entry] hoy (cambia sola a medianoche, ver [com.mangamanhwa.app.data.Today]). */
@Composable
fun newLabelCount(entry: com.mangamanhwa.app.data.local.LibraryEntity): Int {
    val day by com.mangamanhwa.app.data.Today.day.collectAsState()
    return com.mangamanhwa.app.data.NewLabel.count(entry, day.date, day.zone)
}

fun newBadgeText(count: Int): String? = when {
    count <= 0 -> null
    count == 1 -> "NUEVO"
    else -> "NUEVO · $count"
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
fun MessageBox(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    icon: ImageVector = Icons.Outlined.CloudOff,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = message,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

val GridPadding = PaddingValues(12.dp)

/** Color de cada estado de lectura (puntos de las secciones y del selector). */
@androidx.compose.runtime.Composable
@androidx.compose.runtime.ReadOnlyComposable
fun statusColor(status: ReadingStatus): Color {
    val colors = com.mangamanhwa.app.ui.theme.LocalThemeColors.current
    return colors[
        when (status) {
            ReadingStatus.READING -> com.mangamanhwa.app.ui.theme.ThemeColor.READING
            ReadingStatus.PAUSED -> com.mangamanhwa.app.ui.theme.ThemeColor.PAUSED
            ReadingStatus.PLANNED -> com.mangamanhwa.app.ui.theme.ThemeColor.PLANNED
            ReadingStatus.COMPLETED -> com.mangamanhwa.app.ui.theme.ThemeColor.COMPLETED
            ReadingStatus.DROPPED -> com.mangamanhwa.app.ui.theme.ThemeColor.DROPPED
        },
    ]
}

/** Pregunta la edad antes de mostrar contenido para adultos. */
@Composable
fun AdultGateDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Contenido para adultos") },
        text = {
            Text(
                "Vas a activar obras, géneros y extensiones solo para mayores de edad (+18).\n\n¿Tienes 18 años o más?",
            )
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onConfirm) { Text("Sí, tengo 18 o más") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("No") } },
    )
}
