package io.github.miro93.datashare.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

import java.util.Set;

/**
 * @param notAllowedExtensions   extensions refusées, en minuscules et sans point
 * @param notAllowedContentTypes types MIME réels refusés (et leurs variantes)
 * @param maxFileSize            taille maximale d'un fichier
 * @param downloadBaseUrl        adresse publique du site, à laquelle s'ajoute le jeton du fichier
 */
@ConfigurationProperties(prefix = "app.upload")
public record AppUploadProperties(
        Set<String> notAllowedExtensions,
        Set<String> notAllowedContentTypes,
        DataSize maxFileSize,
        String downloadBaseUrl
) {

}
