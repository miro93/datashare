package io.github.miro93.datashare.config;

import io.github.miro93.datashare.properties.ClamAvServerProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import xyz.capybara.clamav.ClamavClient;
import xyz.capybara.clamav.Platform;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ClamAvServerProperties.class)
class ClamAvClientConfig {

    @Bean
    ClamavClient clamAvClient(ClamAvServerProperties clamAvServerProperties) {
        return new ClamavClient(clamAvServerProperties.host(), clamAvServerProperties.port(), Platform.JVM_PLATFORM, clamAvServerProperties.timeoutMs());
    }
}
