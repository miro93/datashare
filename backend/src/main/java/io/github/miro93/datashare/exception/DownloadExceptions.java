package io.github.miro93.datashare.exception;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

import java.util.List;
import java.util.Map;

/**
 * Refus d'un téléchargement par lien. Chaque exception porte sa réponse au format RFC 9457,
 * avec le code HTTP prévu par docs/openapi.yaml ; Spring la renvoie telle quelle au client.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class DownloadExceptions {

    private static ProblemDetail problem(int status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), detail);
        problem.setTitle(title);
        return problem;
    }

    /** 404 : aucun fichier ne porte ce jeton. */
    public static class UnknownLink extends ErrorResponseException {

        public UnknownLink() {
            super(HttpStatusCode.valueOf(404), problem(404, "Lien inconnu",
                    "Ce lien de téléchargement n'existe pas"), null);
        }

    }

    /** 410 : le lien a existé mais le fichier n'est plus disponible. */
    public static class ExpiredLink extends ErrorResponseException {

        public ExpiredLink() {
            super(HttpStatusCode.valueOf(410), problem(410, "Lien expiré",
                    "Ce lien a expiré ; le fichier n'est plus disponible"), null);
        }

    }

    /** 400 : le fichier est protégé et aucun mot de passe n'a été envoyé. */
    public static class PasswordRequired extends ErrorResponseException {

        public PasswordRequired() {
            super(HttpStatusCode.valueOf(400), problem(400, "Mot de passe requis",
                    "Ce fichier est protégé par un mot de passe"), null);
            getBody().setProperty("errors",
                    List.of(Map.of("field", "password", "message", "Le mot de passe est obligatoire")));
        }

    }

    /** 403 : le mot de passe ne correspond pas. */
    public static class WrongPassword extends ErrorResponseException {

        public WrongPassword() {
            super(HttpStatusCode.valueOf(403), problem(403, "Mot de passe incorrect",
                    "Le mot de passe ne correspond pas à ce fichier"), null);
        }

    }

    /** 403 : ticket absent, inconnu, expiré, déjà utilisé ou délivré pour un autre fichier. */
    public static class InvalidTicket extends ErrorResponseException {

        public InvalidTicket() {
            super(HttpStatusCode.valueOf(403), problem(403, "Ticket invalide",
                    "Le ticket de téléchargement est absent, expiré ou déjà utilisé"), null);
        }

    }

    /** 429 : trop d'essais de mot de passe ratés sur ce fichier depuis cette adresse IP. */
    public static class TooManyAttempts extends ErrorResponseException {

        private final long retryAfterSeconds;

        public TooManyAttempts(long retryAfterSeconds) {
            super(HttpStatusCode.valueOf(429), problem(429, "Trop d'essais",
                    "Trop de mots de passe incorrects pour ce fichier ; réessayez plus tard"), null);
            this.retryAfterSeconds = retryAfterSeconds;
        }

        @Override
        public HttpHeaders getHeaders() {
            HttpHeaders headers = new HttpHeaders();
            headers.set(HttpHeaders.RETRY_AFTER, Long.toString(this.retryAfterSeconds));
            return headers;
        }

    }

}
