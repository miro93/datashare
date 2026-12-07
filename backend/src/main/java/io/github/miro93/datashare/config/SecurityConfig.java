package io.github.miro93.datashare.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.CrossOriginResourcePolicyHeaderWriter.CrossOriginResourcePolicy;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;
import java.util.UUID;

@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                // Refus par défaut : tout nouvel endpoint public doit être ajouté ici explicitement.
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**").permitAll()
                        // Dépôt ouvert aux anonymes ; un JWT présent mais invalide reste refusé (401).
                        .requestMatchers(HttpMethod.POST, "/api/v1/files").permitAll()
                        // Téléchargement par lien : le jeton du lien tient lieu de droit d'accès.
                        .requestMatchers(HttpMethod.GET, "/api/v1/downloads/*", "/api/v1/downloads/*/content").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/downloads/*/tickets").permitAll()
                        .anyRequest().authenticated())
                // JWT Keycloak : signature, expiration, émetteur et audience (voir application.properties).
                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Pas de cookie ni de session : l'API n'accepte que des jetons Bearer, donc pas de CSRF possible.
                // À RÉACTIVER le jour où un cookie d'authentification ou de session est introduit
                // (alerte CodeQL java/spring-disabled-csrf-protection laissée ouverte pour s'en souvenir).
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER))
                        .frameOptions(HeadersConfigurer.FrameOptionsConfig::deny)
                        // Aucune page tierce ne peut inclure une réponse de l'API (<img>, <script>…) ;
                        // sans effet sur les appels fetch en CORS ni sur les téléchargements par navigation.
                        .crossOriginResourcePolicy(corp -> corp.policy(CrossOriginResourcePolicy.SAME_ORIGIN))
                        // Les réponses de l'API (métadonnées d'un lien privé…) ne doivent pas être indexées.
                        .addHeaderWriter(new StaticHeadersWriter("X-Robots-Tag", "noindex, nofollow")))
                .build();
    }

    /**
     * Le sujet du JWT est l'identifiant Keycloak de l'utilisateur, un UUID. Un autre sujet est refusé
     * dès la validation du jeton (401) ; Spring Boot ajoute ce validateur à l'émetteur et à l'audience.
     */
    @Bean
    OAuth2TokenValidator<Jwt> subjectIsKeycloakUserId() {
        return new JwtClaimValidator<String>(JwtClaimNames.SUB, SecurityConfig::isUuid);
    }

    private static boolean isUuid(String subject) {
        if (subject == null) {
            return false;
        }
        try {
            UUID.fromString(subject);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${datashare.cors.allowed-origins}") List<String> allowedOrigins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE"));
        config.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE));
        config.setExposedHeaders(List.of(HttpHeaders.RETRY_AFTER, HttpHeaders.CONTENT_DISPOSITION));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

}
