package com.neobank.mobile.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.neobank.mobile.R

// Inter, la police de l'app web, intégrée à l'app (res/font/inter.ttf, police variable).
// Sans police intégrée, Android prend la police choisie dans les réglages du téléphone (ex. police manuscrite Samsung).
@OptIn(ExperimentalTextApi::class)
private fun inter(weight: FontWeight) = Font(
    resId = R.font.inter,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

val Inter = FontFamily(
    inter(FontWeight.Normal),
    inter(FontWeight.Medium),
    inter(FontWeight.SemiBold),
    inter(FontWeight.Bold),
)

// Pas de couleur ici : elle vient du thème (onSurface, onBackground...), sinon le texte reste foncé en mode sombre.
private fun style(size: Int, line: Int, weight: FontWeight, spacing: Double = 0.0) = TextStyle(
    fontFamily = Inter,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = spacing.sp,
)

val TadbirTypography = Typography(
    displayLarge = style(48, 56, FontWeight.SemiBold, -1.0),
    displayMedium = style(40, 48, FontWeight.SemiBold, -0.8),
    displaySmall = style(34, 40, FontWeight.SemiBold, -0.6),
    headlineLarge = style(30, 38, FontWeight.SemiBold, -0.5),   // text-3xl font-semibold tracking-tight
    headlineMedium = style(26, 34, FontWeight.SemiBold, -0.4),
    headlineSmall = style(22, 30, FontWeight.SemiBold, -0.3),
    titleLarge = style(20, 28, FontWeight.SemiBold, -0.2),
    titleMedium = style(16, 24, FontWeight.SemiBold),
    titleSmall = style(14, 20, FontWeight.Medium),
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(12, 16, FontWeight.Normal),
    labelLarge = style(14, 20, FontWeight.SemiBold),             // boutons : text-sm font-semibold
    labelMedium = style(12, 16, FontWeight.Medium),
    labelSmall = style(11, 16, FontWeight.Medium, 0.2),
)
