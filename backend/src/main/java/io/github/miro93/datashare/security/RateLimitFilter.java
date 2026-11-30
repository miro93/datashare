package io.github.miro93.datashare.security;

import java.io.IOException;
import java.time.Duration;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limite globale du nombre de requêtes par adresse IP, appliquée avant l'authentification.
 * Les règles métier plus fines (essais de mot de passe par fichier, uploads anonymes)
 * s'ajouteront avec les fonctionnalités concernées.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RateLimitFilter extends OncePerRequestFilter {

	// ponytail: compteurs en mémoire, valables pour une seule instance de l'API ;
	// passer à un stockage partagé (Bucket4j + Redis ou PostgreSQL) si l'API est répliquée.
	// La taille est bornée pour qu'un flot d'adresses IP ne puisse pas épuiser la mémoire.
	private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
		.maximumSize(100_000)
		.expireAfterAccess(Duration.ofMinutes(10))
		.build();

	private final int requestsPerMinute;

	RateLimitFilter(@Value("${datashare.rate-limit.requests-per-minute}") int requestsPerMinute) {
		this.requestsPerMinute = requestsPerMinute;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return request.getRequestURI().startsWith("/actuator/health");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		// getRemoteAddr() est l'adresse du client réel : Tomcat ne lit X-Forwarded-For que si la
		// requête vient d'un proxy interne de confiance (server.forward-headers-strategy=native).
		Bucket bucket = this.buckets.get(request.getRemoteAddr(), ip -> newBucket());
		ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
		if (probe.isConsumed()) {
			chain.doFilter(request, response);
			return;
		}
		long retryAfterSeconds = Math.max(1, Duration.ofNanos(probe.getNanosToWaitForRefill()).toSeconds());
		response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
		response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.getWriter().write("""
				{"title":"Too Many Requests","status":429,"detail":"Trop de requêtes depuis cette adresse IP"}""");
	}

	private Bucket newBucket() {
		return Bucket.builder()
			.addLimit(limit -> limit.capacity(this.requestsPerMinute)
				.refillGreedy(this.requestsPerMinute, Duration.ofMinutes(1)))
			.build();
	}

}
