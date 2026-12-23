package app.tracksss.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.PaymentItem

private val ink = Color(0xFF121115)
private val graphite = Color(0xFF1B1A20)
private val slate = Color(0xFF27262F)
private val ivory = Color(0xFFF5F3FA)
private val ash = Color(0xFFAAA7B4)
private val lavender = Color(0xFFB5A9E5)
private val plum = Color(0xFF38324E)

object LedgerColors {
    val dusk = Color(0xFF514669)
    val violet = Color(0xFF393255)
    val selected = Color(0xFF7062A5)
    val received = Color(0xFF8BBAA1)
    val paid = Color(0xFFD39380)
    val transfer = Color(0xFF92A9C5)

    fun balance(paise: Long): Color = when {
        paise > 0 -> received
        paise < 0 -> paid
        else -> transfer
    }
}

fun PaymentItem.amountColor(): Color = when {
    kind == PaymentKind.SELF_TRANSFER || kind == PaymentKind.REPAYMENT ||
        kind == PaymentKind.CARD_BILL || paidByFriend -> LedgerColors.transfer

    payment.direction == Direction.CREDIT -> LedgerColors.received

    else -> LedgerColors.paid
}

private val darkColors = darkColorScheme(
    primary = lavender, onPrimary = ink, primaryContainer = plum, onPrimaryContainer = lavender,
    inversePrimary = plum, surfaceTint = lavender,
    secondary = lavender, onSecondary = ink, secondaryContainer = plum, onSecondaryContainer = lavender,
    tertiary = LedgerColors.transfer, onTertiary = ink,
    tertiaryContainer = Color(0xFF222F3C), onTertiaryContainer = LedgerColors.transfer,
    error = LedgerColors.paid, onError = ink,
    errorContainer = Color(0xFF422721), onErrorContainer = ivory,
    background = ink, onBackground = ivory, surface = ink, onSurface = ivory,
    inverseSurface = ivory, inverseOnSurface = ink,
    surfaceVariant = slate, onSurfaceVariant = ash,
    surfaceDim = ink, surfaceBright = slate,
    surfaceContainerLowest = ink, surfaceContainerLow = graphite,
    surfaceContainer = graphite, surfaceContainerHigh = slate, surfaceContainerHighest = slate,
    outline = Color(0xFF797585), outlineVariant = Color(0xFF34323D)
)

// Use physical pixels for the visible edges, leaving type and touch targets density-aware.
private const val EDGE_PX = 2f

val edge: Dp
    @Composable get() = with(LocalDensity.current) { EDGE_PX.toDp() }

private val corner = RoundedCornerShape(EDGE_PX)
private val shapes = Shapes(
    extraSmall = corner,
    small = corner,
    medium = corner,
    large = corner,
    extraLarge = corner
)

private fun TextStyle.figure(size: Int) = copy(
    fontWeight = FontWeight.SemiBold,
    fontSize = size.sp,
    lineHeight = (size + 8).sp,
    letterSpacing = (-0.025).em,
    fontFeatureSettings = "tnum"
)

private val typography = Typography().run {
    copy(
        displaySmall = displaySmall.figure(38),
        headlineSmall = headlineSmall.figure(26),
        titleLarge = titleLarge.figure(22),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        titleSmall = titleSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.35.sp),
        bodyLarge = bodyLarge.copy(letterSpacing = 0.sp),
        bodyMedium = bodyMedium.copy(letterSpacing = 0.1.sp),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold)
    )
}

@Composable
fun TracksssTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColors, shapes = shapes, typography = typography, content = content)
}
