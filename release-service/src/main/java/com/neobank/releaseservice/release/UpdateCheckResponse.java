package com.neobank.releaseservice.release;

/**
 * Réponse de {@code GET /releases/check-update}.
 *
 * @param mandatory vrai si AU MOINS une version publiée plus récente que celle installée est obligatoire :
 *                  sauter une version obligatoire n'est pas permis
 * @param latest    dernière version publiée du canal, ou null s'il n'y en a pas
 */
public record UpdateCheckResponse(boolean updateAvailable, boolean mandatory, ReleaseResponse latest) {
}
