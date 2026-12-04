package io.github.miro93.datashare.exception;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

import java.util.List;
import java.util.Map;

/**
 * Refus des tags envoyés par le client. Chaque exception porte sa réponse au format RFC 9457,
 * avec l'erreur rattachée au champ {@code tags} (schéma Problem de docs/openapi.yaml).
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TagExceptions {

    private static ProblemDetail problem(String title, String message) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(400), message);
        problem.setTitle(title);
        problem.setProperty("errors", List.of(Map.of("field", "tags", "message", message)));
        return problem;
    }

    /** 400 : un tag enfreint une règle (longueur, virgule, nombre de tags). */
    public static class Invalid extends ErrorResponseException {

        public Invalid(String message) {
            super(HttpStatusCode.valueOf(400), problem("Tags invalides", message), null);
        }

    }

    /** 400 : des tags accompagnent un dépôt anonyme. */
    public static class Anonymous extends ErrorResponseException {

        public Anonymous() {
            super(HttpStatusCode.valueOf(400), problem("Tags refusés",
                    "Les tags sont réservés aux utilisateurs connectés"), null);
        }

    }

}
