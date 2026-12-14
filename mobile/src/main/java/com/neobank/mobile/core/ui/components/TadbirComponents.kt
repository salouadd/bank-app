package com.neobank.mobile.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.neobank.mobile.R
import androidx.compose.material3.Button as M3Button
import androidx.compose.material3.OutlinedButton as M3OutlinedButton
import androidx.compose.material3.TopAppBar as M3TopAppBar

/*
 * Composants aux couleurs et formes de l'app web. Ils portent les mêmes noms que ceux de Material 3 :
 * un écran qui importe explicitement com.neobank.mobile.core.ui.components.Button utilise celui-ci
 * à la place de androidx.compose.material3.* (un import explicite l'emporte sur un import « * »).
 */

private val BoutonForme = RoundedCornerShape(10.dp)          // rounded-lg / rounded-xl du web
private val BoutonPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)

/** Bouton principal : fond terre cuite, texte blanc (submitClass du web). */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(
        disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
        disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
    ),
    content: @Composable RowScope.() -> Unit,
) = M3Button(
    onClick = onClick,
    modifier = modifier.heightIn(min = 48.dp),
    enabled = enabled,
    shape = BoutonForme,
    colors = colors,
    elevation = null,
    contentPadding = BoutonPadding,
    content = content,
)

/** Bouton secondaire : bordure fine et texte foncé (bouton « Déconnexion » du web). */
@Composable
fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(
        contentColor = MaterialTheme.colorScheme.onSurface,
    ),
    content: @Composable RowScope.() -> Unit,
) = M3OutlinedButton(
    onClick = onClick,
    modifier = modifier.heightIn(min = 48.dp),
    enabled = enabled,
    shape = BoutonForme,
    colors = colors,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    contentPadding = BoutonPadding,
    content = content,
)

/** Logo Tadbir : version foncée en mode clair, claire en mode sombre (BrandLogo du web). */
@Composable
fun TadbirLogo(modifier: Modifier = Modifier) {
    val logo = if (isSystemInDarkTheme()) R.drawable.tadbir_logo_light else R.drawable.tadbir_logo_dark
    Image(
        painter = painterResource(logo),
        contentDescription = "Tadbir",
        modifier = modifier.height(26.dp),
    )
}

/**
 * En-tête de l'app web : fond « surface », fine bordure en bas.
 * Titre commençant par « Tadbir - » (écrans principaux) : logo, séparateur, puis le nom de la section.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier) {
        M3TopAppBar(
            title = {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalTextStyle provides MaterialTheme.typography.titleMedium,
                ) { title() }
            },
            navigationIcon = navigationIcon,
            actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
                scrolledContainerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    }
}

/**
 * Mise en page des écrans de connexion et d'inscription (AuthLayout du web) : fond crème, carte blanche
 * bordée avec le logo, puis l'avertissement de sécurité sous la carte.
 */
@Composable
fun AuthLayout(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            androidx.compose.material3.Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 32.dp)) {
                    TadbirLogo(Modifier.height(34.dp))
                    content()
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(
                text = "◈  Vérifiez que vous utilisez l'application officielle Tadbir. " +
                    "Tadbir ne vous demandera jamais votre mot de passe par e-mail ou téléphone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

/** En-tête d'une page (petit sur-titre d'accent, grand titre, texte d'aide), comme sur le web. */
@Composable
fun PageHeading(eyebrow: String, title: String, subtitle: String? = null) {
    Column(Modifier.padding(top = 32.dp)) {
        Text(eyebrow, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onSurface)
        if (subtitle != null) {
            Spacer(Modifier.height(8.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Titre d'un écran principal : logo | SECTION, comme l'en-tête « Tadbir | Admin » du web. */
@Composable
fun BrandTitle(section: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
        modifier = Modifier.semantics { contentDescription = "Tadbir, $section" },
    ) {
        TadbirLogo()
        Spacer(Modifier.width(12.dp))
        VerticalDivider(Modifier.height(18.dp), color = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.width(12.dp))
        Text(
            text = section.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
