package com.neobank.mobile.core.security

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Verrouillage automatique : la session est fermée (retour à l'écran de connexion) si
 *  - l'application reste en arrière-plan plus de [BACKGROUND_LIMIT_MS] ;
 *  - ou si personne ne touche l'écran pendant [INACTIVITY_LIMIT_MS] alors qu'elle est ouverte.
 * Le jeton n'existant qu'en mémoire, le fermer suffit : il faut se reconnecter.
 */
@Singleton
class AutoLock(
    private val sessionManager: SessionManager,
    private val clock: () -> Long,
) {
    @Inject
    constructor(sessionManager: SessionManager) : this(sessionManager, System::currentTimeMillis)

    private var lastInteractionAt = clock()
    private var backgroundSince: Long? = null

    /** Appelé à chaque toucher ou touche clavier (Activity.onUserInteraction). */
    fun onUserInteraction() {
        lastInteractionAt = clock()
    }

    /** L'application passe en arrière-plan (Activity.onStop). */
    fun onBackground() {
        backgroundSince = clock()
    }

    /** L'application revient au premier plan (Activity.onStart). Retourne true si la session a été fermée. */
    fun onForeground(): Boolean {
        val since = backgroundSince ?: return false
        backgroundSince = null
        if (clock() - since >= BACKGROUND_LIMIT_MS) return lock()
        lastInteractionAt = clock()
        return false
    }

    /** Vérification périodique de l'inactivité au premier plan. Retourne true si la session a été fermée. */
    fun checkInactivity(): Boolean =
        if (clock() - lastInteractionAt >= INACTIVITY_LIMIT_MS) lock() else false

    private fun lock(): Boolean {
        if (sessionManager.isExpired()) return false   // personne n'est connecté : rien à verrouiller
        sessionManager.expireSession()
        return true
    }

    companion object {
        const val BACKGROUND_LIMIT_MS = 2 * 60 * 1000L
        const val INACTIVITY_LIMIT_MS = 5 * 60 * 1000L
        const val CHECK_INTERVAL_MS = 15 * 1000L
    }
}
