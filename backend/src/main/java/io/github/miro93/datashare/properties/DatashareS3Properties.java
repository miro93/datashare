package io.github.miro93.datashare.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

@ConfigurationProperties(prefix = "datashare.s3")
public record DatashareS3Properties(
        URI endpoint,
        String region,
        String accessKey,
        String secretKey,
        String bucket
) {
}
