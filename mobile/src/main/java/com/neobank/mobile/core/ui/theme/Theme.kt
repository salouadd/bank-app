package com.neobank.mobile.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

// Tous les rôles sont renseignés : un rôle oublié reprend la couleur violette par défaut de Material 3
// (c'était la cause du texte illisible et du menu bleu nuit).
private val LightColorScheme = lightColorScheme(
    primary = LightAccent,
    onPrimary = Blanc,
    primaryContainer = LightAccentPale,
    onPrimaryContainer = LightAccentFonce,
    inversePrimary = DarkAccentClair,
    secondary = LightAccentFonce,
    onSecondary = Blanc,
    secondaryContainer = LightAccentPale,
    onSecondaryContainer = LightAccentFonce,
    tertiary = SuccesClair,
    onTertiary = Blanc,
    tertiaryContainer = LightSurfaceDouce,
    onTertiaryContainer = LightTexte,
    background = LightFond,
    onBackground = LightTexte,
    surface = LightSurface,
    onSurface = LightTexte,
    surfaceVariant = LightSurfaceDouce,
    onSurfaceVariant = LightTexteDoux,
    surfaceTint = LightSurface,
    inverseSurface = LightTexte,
    inverseOnSurface = LightFond,
    surfaceBright = LightSurface,
    surfaceDim = LightFond,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurface,
    surfaceContainerHigh = LightSurfaceDouce,
    surfaceContainerHighest = LightSurfaceDouce,
    outline = LightBordure,
    outlineVariant = LightBordure,
    error = ErreurClair,
    onError = Blanc,
    errorContainer = ErreurPaleClair,
    onErrorContainer = ErreurClair,
    scrim = LightTexte,
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkAccent,
    onPrimary = Blanc,
    primaryContainer = DarkAccentPale,
    onPrimaryContainer = DarkAccentClair,
    inversePrimary = LightAccent,
    secondary = DarkAccentClair,
    onSecondary = DarkFond,
    secondaryContainer = DarkAccentPale,
    onSecondaryContainer = DarkAccentClair,
    tertiary = SuccesSombre,
    onTertiary = DarkFond,
    tertiaryContainer = DarkSurfaceDouce,
    onTertiaryContainer = DarkTexte,
    background = DarkFond,
    onBackground = DarkTexte,
    surface = DarkSurface,
    onSurface = DarkTexte,
    surfaceVariant = DarkSurfaceDouce,
    onSurfaceVariant = DarkTexteDoux,
    surfaceTint = DarkSurface,
    inverseSurface = DarkTexte,
    inverseOnSurface = DarkFond,
    surfaceBright = DarkSurfaceDouce,
    surfaceDim = DarkFond,
    surfaceContainerLowest = DarkFond,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurface,
    surfaceContainerHigh = DarkSurfaceDouce,
    surfaceContainerHighest = DarkSurfaceDouce,
    outline = DarkBordure,
    outlineVariant = DarkBordure,
    error = ErreurSombre,
    onError = DarkFond,
    errorContainer = ErreurPaleSombre,
    onErrorContainer = ErreurSombre,
    scrim = DarkFond,
)

// Arrondis du web : rounded-lg (8) pour les boutons et menus, rounded-xl (12) pour les champs, rounded-2xl (16) pour les cartes
private val TadbirShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),   // champs de saisie, menus déroulants
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),       // cartes
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),   // boîtes de dialogue
)

@Composable
fun TadbirTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = TadbirTypography,
        shapes = TadbirShapes,
        content = content
    )
}
