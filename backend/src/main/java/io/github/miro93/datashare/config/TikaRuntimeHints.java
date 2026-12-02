package io.github.miro93.datashare.config;

import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;

/**
 * Tika lit sa table des types MIME dans un fichier XML de son jar. L'image native GraalVM
 * n'embarque que les ressources déclarées ici.
 */
public class TikaRuntimeHints implements RuntimeHintsRegistrar {

    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        hints.resources().registerPattern("org/apache/tika/mime/*.xml");
    }

}
