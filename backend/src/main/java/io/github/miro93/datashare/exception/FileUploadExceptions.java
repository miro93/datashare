package io.github.miro93.datashare.exception;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * Refus d'un dépôt de fichier. Chaque exception porte sa réponse au format RFC 9457, avec le
 * code HTTP prévu par docs/openapi.yaml ; Spring la renvoie telle quelle au client.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class FileUploadExceptions {

    private static ProblemDetail problem(int status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), detail);
        problem.setTitle(title);
        return problem;
    }

    /** 413 : le fichier dépasse la taille autorisée. */
    public static class TooLarge extends ErrorResponseException {

        public TooLarge(String maxSize) {
            super(HttpStatusCode.valueOf(413), problem(413, "Fichier trop volumineux",
                    "La taille des fichiers est limitée à " + maxSize), null);
        }

    }

    /** 415 : extension en liste noire ou contenu réellement exécutable. */
    public static class ForbiddenType extends ErrorResponseException {

        public ForbiddenType() {
            super(HttpStatusCode.valueOf(415), problem(415, "Type de fichier interdit",
                    "Ce type de fichier n'est pas accepté"), null);
        }

    }

    /** 422 : l'antivirus a détecté un contenu malveillant. */
    public static class Infected extends ErrorResponseException {

        public Infected() {
            super(HttpStatusCode.valueOf(422), problem(422, "Fichier rejeté par l'antivirus",
                    "Le fichier contient un contenu malveillant et n'a pas été conservé"), null);
        }

    }

    /** 503 : sans antivirus, aucun fichier n'est accepté. */
    public static class AntivirusUnavailable extends ErrorResponseException {

        public AntivirusUnavailable(Throwable cause) {
            super(HttpStatusCode.valueOf(503), problem(503, "Antivirus indisponible",
                    "Le fichier n'a pas pu être analysé ; réessayez dans quelques instants"), cause);
        }

    }

}
