package com.grupopecuario.gpscamiones.ui.ds

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

/**
 * Material 3 queda como base funcional (accesibilidad, estados, gestos), pero con el
 * esquema monocromo: cualquier componente M3 que se use sin envolver hereda el sistema.
 */
private val esquemaMonocromo = lightColorScheme(
    primary = GpColor.Primary,
    onPrimary = GpColor.OnPrimary,
    primaryContainer = GpColor.Muted,
    onPrimaryContainer = GpColor.Foreground,
    secondary = GpColor.Foreground,
    onSecondary = GpColor.Surface,
    secondaryContainer = GpColor.Muted,
    onSecondaryContainer = GpColor.Foreground,
    tertiary = GpColor.Foreground,
    background = GpColor.Background,
    onBackground = GpColor.Foreground,
    surface = GpColor.Surface,
    onSurface = GpColor.Foreground,
    surfaceVariant = GpColor.Muted,
    onSurfaceVariant = GpColor.MutedForeground,
    surfaceContainerLowest = GpColor.Surface,
    surfaceContainerLow = GpColor.Surface,
    surfaceContainer = GpColor.Surface,
    surfaceContainerHigh = GpColor.Surface,
    surfaceContainerHighest = GpColor.Muted,
    surfaceTint = GpColor.Surface,
    outline = GpColor.Border,
    outlineVariant = GpColor.Border,
    error = GpColor.Danger,
    onError = GpColor.Surface,
    errorContainer = GpColor.DangerBg,
    onErrorContainer = GpColor.Danger,
    scrim = GpColor.Foreground
)

private val tipografia = Typography(
    headlineSmall = GpType.title,
    titleLarge = GpType.title,
    titleMedium = GpType.heading,
    titleSmall = GpType.subheading,
    bodyLarge = GpType.body,
    bodyMedium = GpType.bodySm,
    bodySmall = GpType.caption,
    labelLarge = GpType.label,
    labelMedium = GpType.micro,
    labelSmall = GpType.micro
)

private val formas = Shapes(
    extraSmall = RoundedCornerShape(GpRadius.sm),
    small = RoundedCornerShape(GpRadius.md),
    medium = RoundedCornerShape(GpRadius.lg),
    large = RoundedCornerShape(GpRadius.xl),
    extraLarge = RoundedCornerShape(GpRadius.xl)
)

@Composable
fun GpTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = esquemaMonocromo, typography = tipografia, shapes = formas, content = content)
}
