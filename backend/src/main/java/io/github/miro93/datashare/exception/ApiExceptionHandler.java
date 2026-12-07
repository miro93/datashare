package io.github.miro93.datashare.exception;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.List;
import java.util.Map;

/**
 * Erreurs de l'API au format RFC 9457. La classe mère traite déjà les erreurs Spring MVC
 * (dont le fichier trop volumineux, 413) et les {@link FileUploadExceptions}.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    /**
     * Erreurs de validation : ajoute la liste des champs invalides (schéma Problem du contrat).
     */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> Map.of(
                        "field", error.getField(),
                        // Erreur de conversion (texte à la place d'un nombre) : pas de détail interne.
                        "message", error.isBindingFailure() || error.getDefaultMessage() == null
                                ? "Valeur invalide" : error.getDefaultMessage()))
                .toList();
        ProblemDetail problem = ex.getBody();
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    /**
     * Corps multipart illisible (tronqué, délimiteur absent) : erreur du client, 400 au lieu de 500.
     * Le fichier trop volumineux, sous-classe de cette exception, garde son 413 (gestionnaire plus précis).
     */
    @ExceptionHandler(MultipartException.class)
    ProblemDetail handleMalformedMultipart() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Corps multipart invalide.");
    }

}
