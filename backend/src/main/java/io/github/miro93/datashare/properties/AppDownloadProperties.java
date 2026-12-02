package io.github.miro93.datashare.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * @param ticketLifetime        durée de validité d'un ticket de téléchargement
 * @param passwordMaxFailures   essais de mot de passe ratés tolérés, par adresse IP et par fichier
 * @param passwordFailureWindow durée au bout de laquelle ces essais sont rendus
 */
@ConfigurationProperties(prefix = "app.download")
public record AppDownloadProperties(
        Duration ticketLifetime,
        int passwordMaxFailures,
        Duration passwordFailureWindow
) {

}
