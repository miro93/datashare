package io.github.miro93.datashare.validation;

import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;

/**
 * Hibernate Validator instancie les validateurs par réflexion. Ceux du projet doivent être
 * déclarés pour l'image native GraalVM, sinon la validation échoue en natif seulement.
 */
public class ValidationRuntimeHints implements RuntimeHintsRegistrar {

    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        hints.reflection().registerType(NotEmptyFileValidator.class, MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS);
    }
}
