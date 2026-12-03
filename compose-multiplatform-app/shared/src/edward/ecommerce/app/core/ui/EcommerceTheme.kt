package edward.ecommerce.app.core.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val ShopperColors = lightColorScheme(
    primary = Color(0xFF315C4B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD4E8DC),
    secondary = Color(0xFF8A5A36),
    background = Color(0xFFF8F7F2),
    surface = Color(0xFFFFFEFA),
    error = Color(0xFFBA1A1A),
)

private val DefaultTypography = Typography()
private val ShopperTypography = Typography(
    headlineMedium = DefaultTypography.headlineMedium.copy(fontWeight = FontWeight.Bold),
    titleLarge = DefaultTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = DefaultTypography.bodyLarge.copy(lineHeight = 24.sp),
)

object ShopperSpacing {
    val small: Dp = 8.dp
    val medium: Dp = 16.dp
    val large: Dp = 24.dp
}

val MaterialTheme.spacing: ShopperSpacing
    get() = ShopperSpacing

@Composable
fun EcommerceTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ShopperColors,
        typography = ShopperTypography,
        content = content,
    )
}