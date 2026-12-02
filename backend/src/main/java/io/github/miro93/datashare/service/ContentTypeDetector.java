package io.github.miro93.datashare.service;

import io.github.miro93.datashare.config.TikaRuntimeHints;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.mime.MediaType;
import org.apache.tika.mime.MediaTypeRegistry;
import org.apache.tika.mime.MimeTypes;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.stereotype.Component;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Set;

/**
 * Type réel d'un fichier, lu dans ses premiers octets (Apache Tika) et non dans ce que le
 * client déclare : un exécutable renommé en image reste reconnu comme exécutable.
 */
@Component
@ImportRuntimeHints(TikaRuntimeHints.class)
public class ContentTypeDetector {

    private final MimeTypes mimeTypes = MimeTypes.getDefaultMimeTypes();

    /**
     * @param filename nom du fichier, utilisé seulement pour préciser un type déjà reconnu
     *                 (un .docx parmi les archives zip) ; peut être absent
     * @return le type MIME, {@code application/octet-stream} si le contenu est inconnu
     */
    public String detect(InputStream content, String filename) throws IOException {
        Metadata metadata = new Metadata();
        if (filename != null) {
            metadata.set(TikaCoreProperties.RESOURCE_NAME_KEY, filename);
        }
        // Tika relit le début du flux : il lui faut un flux qui sait revenir en arrière.
        return this.mimeTypes.detect(new BufferedInputStream(content), metadata).toString();
    }

    /**
     * Vrai si le type est l'un de ceux donnés ou en dérive (un exécutable Linux est une
     * variante du format ELF).
     */
    public boolean isOneOf(String detectedType, Set<String> types) {
        MediaTypeRegistry registry = this.mimeTypes.getMediaTypeRegistry();
        MediaType type = MediaType.parse(detectedType);
        while (type != null) {
            if (types.contains(type.getBaseType().toString())
                    || types.contains(registry.normalize(type).getBaseType().toString())) {
                return true;
            }
            type = registry.getSupertype(type);
        }
        return false;
    }

}
