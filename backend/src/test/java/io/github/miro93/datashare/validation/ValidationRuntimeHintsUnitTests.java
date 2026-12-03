package io.github.miro93.datashare.validation;

import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;

import static org.assertj.core.api.Assertions.assertThat;

class ValidationRuntimeHintsUnitTests {

    @Test
    void theNativeImageCanInstantiateTheEmptyFileValidator() throws NoSuchMethodException {
        RuntimeHints hints = new RuntimeHints();
        new ValidationRuntimeHints().registerHints(hints, getClass().getClassLoader());

        assertThat(RuntimeHintsPredicates.reflection()
                .onConstructorInvocation(NotEmptyFileValidator.class.getConstructor())).accepts(hints);
    }
}
