package com.neobank.mobile.core.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

@Composable
fun FlagSecureEffect() {
    val context = LocalView.current.context
    DisposableEffect(Unit) {
        val activity = findActivity(context)
        activity?.window?.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        // On ne retire jamais le drapeau : MainActivity protège toute l'application, et le retirer en quittant
        // un écran sensible laisserait les écrans suivants (accueil, solde) sans protection.
        onDispose { }
    }
}

private fun findActivity(context: Context): Activity? {
    var ctx = context
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
