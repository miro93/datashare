package io.github.miro93.datashare.exception;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * Refus d'une demande sur l'espace personnel. Chaque exception porte sa réponse au format
 * RFC 9457, avec le code HTTP prévu par docs/openapi.yaml.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class MyFilesExceptions {

    private static ProblemDetail problem(int status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), detail);
        problem.setTitle(title);
        return problem;
    }

    /** 400 : le filtre {@code status} n'est ni all, ni active, ni expired. */
    public static class InvalidStatus extends ErrorResponseException {

        public InvalidStatus() {
            super(HttpStatusCode.valueOf(400), problem(400, "Filtre invalide",
                    "Le filtre status doit valoir all, active ou expired"), null);
        }

    }

    /** 404 : aucun fichier de cet utilisateur ne porte ce jeton. */
    public static class UnknownFile extends ErrorResponseException {

        public UnknownFile() {
            super(HttpStatusCode.valueOf(404), problem(404, "Fichier inconnu",
                    "Aucun fichier de votre espace ne porte ce jeton"), null);
        }

    }

}
