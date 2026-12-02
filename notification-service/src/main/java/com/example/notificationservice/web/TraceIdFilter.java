package com.example.notificationservice.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Traçabilité (CONTRAT.md §3 et §9) : reprend le {@code X-Trace-Id} posé par le gateway, ou en crée un,
 * le met dans le MDC (clé {@code traceId}, présente dans chaque ligne de log) et le renvoie au client.
 * S'exécute avant Spring Security : même une réponse 401 ou 403 porte le traceId.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Trace-Id";
    public static final String MDC_KEY = "traceId";
    private static final String ATTRIBUTE = TraceIdFilter.class.getName();

    /** Même règle que le gateway : un identifiant reçu n'est gardé que s'il est inoffensif (pas d'injection dans les logs). */
    private static final Pattern SAFE_TRACE_ID = Pattern.compile("^[A-Za-z0-9-]{8,64}$");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // Le même identifiant est réutilisé si la requête repasse par /error
        Object known = request.getAttribute(ATTRIBUTE);
        String traceId = known instanceof String id ? id : resolve(request.getHeader(HEADER));
        request.setAttribute(ATTRIBUTE, traceId);
        MDC.put(MDC_KEY, traceId);
        response.setHeader(HEADER, traceId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }

    @Override
    protected boolean shouldNotFilterErrorDispatch() {
        return false;
    }

    /** Reprend l'identifiant reçu s'il est sûr, sinon en génère un nouveau. */
    public static String resolve(String incoming) {
        if (incoming != null && SAFE_TRACE_ID.matcher(incoming).matches()) {
            return incoming;
        }
        return UUID.randomUUID().toString();
    }

    /** TraceId de la requête en cours ({@code null} hors requête HTTP : tâche planifiée, consommateur Kafka...). */
    public static String current() {
        return MDC.get(MDC_KEY);
    }
}
