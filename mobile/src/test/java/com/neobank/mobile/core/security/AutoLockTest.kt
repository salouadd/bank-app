package com.neobank.mobile.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AutoLockTest {

    private var now = 1_000_000L
    private lateinit var session: SessionManager
    private lateinit var lock: AutoLock

    @Before
    fun setUp() {
        session = SessionManager()
        session.saveToken("jeton", expiresInSeconds = 3600)
        lock = AutoLock(session) { now }
    }

    @Test
    fun `retour apres plus de 2 minutes en arriere-plan ferme la session`() {
        lock.onBackground()
        now += AutoLock.BACKGROUND_LIMIT_MS
        assertTrue(lock.onForeground())
        assertNull(session.getToken())
        assertTrue(session.sessionExpired.value)
    }

    @Test
    fun `retour rapide garde la session`() {
        lock.onBackground()
        now += 30_000
        assertFalse(lock.onForeground())
        assertEquals("jeton", session.getToken())
    }

    @Test
    fun `5 minutes sans toucher l'ecran ferme la session`() {
        now += AutoLock.INACTIVITY_LIMIT_MS - 1
        assertFalse(lock.checkInactivity())
        now += 1
        assertTrue(lock.checkInactivity())
        assertNull(session.getToken())
    }

    @Test
    fun `chaque interaction repousse le verrouillage`() {
        now += 4 * 60_000
        lock.onUserInteraction()
        now += 4 * 60_000
        assertFalse(lock.checkInactivity())
        assertEquals("jeton", session.getToken())
    }

    @Test
    fun `apres un retour rapide le compteur d'inactivite repart de zero`() {
        now += 4 * 60_000
        lock.onBackground()
        now += 60_000
        assertFalse(lock.onForeground())
        now += 4 * 60_000
        assertFalse(lock.checkInactivity())
    }

    @Test
    fun `sans session ouverte rien n'est verrouille`() {
        session.clearSession()
        now += AutoLock.INACTIVITY_LIMIT_MS
        assertFalse(lock.checkInactivity())
        assertFalse(session.sessionExpired.value)
    }
}
