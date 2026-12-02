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

    // Clés et valeurs fortes, maximumSize, et selon le cache :
    // - expireAfterAccess (compteurs de limitation) : cache SSMSA, noeuds PSAMS ;
    // - expireAfterWrite (tickets de téléchargement) : cache SSMSW, noeuds PSWMS.
    private static final String[] CAFFEINE_CLASSES = {"SSMSA", "PSAMS", "SSMSW", "PSWMS"};

    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        for (String name : CAFFEINE_CLASSES) {
            hints.reflection()
                    .registerType(TypeReference.of("com.github.benmanes.caffeine.cache." + name),
                            MemberCategory.INVOKE_DECLARED_CONSTRUCTORS, MemberCategory.ACCESS_DECLARED_FIELDS);
        }
    }

}
