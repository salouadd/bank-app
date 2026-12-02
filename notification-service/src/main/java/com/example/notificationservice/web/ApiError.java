package com.example.notificationservice.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * Format commun des erreurs, identique à celui du gateway (CONTRAT.md §8) :
 * {@code { "code": "NOT_FOUND", "message": "...", "traceId": "..." }}.
 * {@code fields} (facultatif) détaille les erreurs de validation, champ par champ.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiError(String code, String message, String traceId, Map<String, String> fields) {

    public static ApiError of(String code, String message) {
        return new ApiError(code, message, currentTraceId(), null);
    }

    public static ApiError of(String code, String message, Map<String, String> fields) {
        return new ApiError(code, message, currentTraceId(), fields);
    }

    /** Réponse avec le code générique du statut HTTP. */
    public static ResponseEntity<ApiError> response(HttpStatusCode status, String message) {
        return response(status, codeFor(status.value()), message);
    }

    public static ResponseEntity<ApiError> response(HttpStatusCode status, String code, String message) {
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(of(code, message));
    }

    /** Codes génériques du contrat (§8) ; un service peut utiliser un code plus précis (ex. INSUFFICIENT_FUNDS). */
    public static String codeFor(int status) {
        return switch (status) {
            case 400 -> "BAD_REQUEST";
            case 401 -> "UNAUTHORIZED";
            case 403 -> "FORBIDDEN";
            case 404 -> "NOT_FOUND";
            case 405 -> "METHOD_NOT_ALLOWED";
            case 409 -> "CONFLICT";
            case 413 -> "PAYLOAD_TOO_LARGE";
            case 415 -> "UNSUPPORTED_MEDIA_TYPE";
            case 422 -> "BUSINESS_RULE";
            case 429 -> "TOO_MANY_REQUESTS";
            case 502 -> "BAD_GATEWAY";
            case 503 -> "SERVICE_UNAVAILABLE";
            default -> status >= 500 ? "INTERNAL_ERROR" : "ERROR";
        };
    }

    /** Écrit l'erreur directement dans la réponse : pour les filtres de sécurité (401, 403), hors contrôleur. */
    public static void write(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"code\":\"" + escape(code) + "\",\"message\":\"" + escape(message)
                + "\",\"traceId\":\"" + escape(currentTraceId()) + "\"}");
    }

    private static String currentTraceId() {
        String current = TraceIdFilter.current();
        return current != null ? current : UUID.randomUUID().toString();
    }

    private static String escape(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }
}
