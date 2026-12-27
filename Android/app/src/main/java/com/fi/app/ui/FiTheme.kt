package com.fi.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.BusinessCenter
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LaptopMac
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fi.app.R
import com.fi.app.model.ReceiptStatus

/**
 * iPad-caliber Fi design system for Android:
 * - Optically centered `SpaceMono-Regular` `"Fi"` badge (`#FAF9F6` on `#111113`), never inverted in dark mode
 * - Soft `#F5F5F7` light / `#0E0E11` dark canvas with crisp `#FFFFFF` / `#1B1B20` cards & subtle hairlines
 */
val SpaceMonoRegularFamily = FontFamily(Font(R.font.space_mono_regular, FontWeight.Normal))

object FiPalette {
    val brandDark = Color(0xFF111113)
    val brandInk = Color(0xFFFAF9F6)
    val green = Color(0xFF16A34A)
    val orange = Color(0xFFD97706)
    val indigo = Color(0xFF4F46E5)
    val red = Color(0xFFDC2626)

    @Composable
    fun canvas(): Color = if (isSystemInDarkTheme()) Color(0xFF0E0E11) else Color(0xFFF5F5F7)

    @Composable
    fun card(): Color = if (isSystemInDarkTheme()) Color(0xFF1B1B20) else Color(0xFFFFFFFF)

    @Composable
    fun hairline(): Color = if (isSystemInDarkTheme()) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.06f)

    @Composable
    fun subtleFill(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
}

private val FiLightScheme = lightColorScheme(
    primary = Color(0xFF111113),
    onPrimary = Color(0xFFFAF9F6),
    background = Color(0xFFF5F5F7),
    onBackground = Color(0xFF111113),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111113),
    surfaceVariant = Color(0xFFEEEEF1),
    onSurfaceVariant = Color(0xFF6B7280)
)

private val FiDarkScheme = darkColorScheme(
    primary = Color(0xFFFAF9F6),
    onPrimary = Color(0xFF111113),
    background = Color(0xFF0E0E11),
    onBackground = Color(0xFFFAF9F6),
    surface = Color(0xFF1B1B20),
    onSurface = Color(0xFFFAF9F6),
    surfaceVariant = Color(0xFF26262C),
    onSurfaceVariant = Color(0xFF9CA3AF)
)

@Composable
fun FiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) FiDarkScheme else FiLightScheme,
        content = content
    )
}

@Composable
fun FiLogoBadge(size: Dp = 30.dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(FiPalette.brandDark),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "Fi",
            fontFamily = SpaceMonoRegularFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (size.value * 0.46f).sp,
            color = FiPalette.brandInk
        )
    }
}

@Composable
fun FiCard(
    modifier: Modifier = Modifier,
    padding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = FiPalette.card(),
        border = BorderStroke(0.6.dp, FiPalette.hairline()),
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.padding(padding), content = content)
    }
}

@Composable
fun StatusPill(status: ReceiptStatus) {
    val (bg, fg) = when (status) {
        ReceiptStatus.CAPTURED -> FiPalette.subtleFill() to MaterialTheme.colorScheme.onSurfaceVariant
        ReceiptStatus.READY_FOR_AI -> FiPalette.orange.copy(alpha = 0.13f) to FiPalette.orange
        ReceiptStatus.EXTRACTED, ReceiptStatus.SYNCED -> FiPalette.green.copy(alpha = 0.13f) to FiPalette.green
    }
    Surface(shape = RoundedCornerShape(50), color = bg) {
        Text(
            text = status.displayName,
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun SoftChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else FiPalette.subtleFill()
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Surface(
        modifier = modifier,
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = bg
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                androidx.compose.material3.Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(14.dp).padding(end = 0.dp)
                )
                androidx.compose.foundation.layout.Spacer(Modifier.size(5.dp))
            }
            Text(
                text = text,
                color = fg,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

fun categoryIcon(category: String): ImageVector {
    val lower = category.lowercase()
    return when {
        lower.contains("meal") || lower.contains("food") || lower.contains("cafe") || lower.contains("coffee") -> Icons.Outlined.Restaurant
        lower.contains("transport") || lower.contains("travel") || lower.contains("fuel") -> Icons.Outlined.DirectionsCar
        lower.contains("software") || lower.contains("tool") || lower.contains("cloud") -> Icons.Outlined.LaptopMac
        lower.contains("office") || lower.contains("equip") -> Icons.Outlined.Computer
        lower.contains("grocer") || lower.contains("market") -> Icons.Outlined.ShoppingCart
        lower.contains("util") || lower.contains("internet") || lower.contains("power") -> Icons.Outlined.Bolt
        lower.contains("service") || lower.contains("consult") -> Icons.Outlined.BusinessCenter
        lower.contains("health") || lower.contains("med") -> Icons.Outlined.MedicalServices
        else -> Icons.AutoMirrored.Outlined.Label
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FiInfoTip(text: String, modifier: Modifier = Modifier) {
    var show by remember { mutableStateOf(false) }
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(text) } },
        state = rememberTooltipState(),
        modifier = modifier
    ) {
        Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = text,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier
                .size(16.dp)
                .clickable { show = true }
        )
    }
    if (show) {
        AlertDialog(
            onDismissRequest = { show = false },
            text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { show = false }) { Text("OK") } }
        )
    }
}
