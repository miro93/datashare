package io.github.miro93.datashare.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "clamav.server")
public record ClamAvServerProperties(
        String host,
        Integer port,
        Integer timeoutMs,
        Integer chunkSize
) {
}
