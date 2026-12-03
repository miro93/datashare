package io.github.miro93.datashare.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Le fichier déposé contient au moins un octet. Un fichier absent est laissé à {@code @NotNull}. */
@Documented
@Constraint(validatedBy = NotEmptyFileValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface NotEmptyFile {

    String message() default "Le fichier est vide";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
