package io.github.miro93.datashare.config;

import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.TypeReference;

/**
 * Caffeine choisit son implémentation de cache par réflexion, d'après les options du builder.
 * L'image native GraalVM n'embarque que les classes déclarées ici : sans elles, l'application
 * ne démarre pas en natif (ClassNotFoundException) alors que les tests JVM passent.
 */
public class CaffeineRuntimeHints implements RuntimeHintsRegistrar {

    // maximumSize + expireAfterAccess, clés et valeurs fortes : cache SSMSA, noeuds PSAMS.
    private static final String[] CAFFEINE_CLASSES = {"SSMSA", "PSAMS"};

    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        for (String name : CAFFEINE_CLASSES) {
            hints.reflection()
                    .registerType(TypeReference.of("com.github.benmanes.caffeine.cache." + name),
                            MemberCategory.INVOKE_DECLARED_CONSTRUCTORS, MemberCategory.ACCESS_DECLARED_FIELDS);
        }
    }

}
