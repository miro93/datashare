package io.github.miro93.datashare.client;

import io.github.miro93.datashare.exception.FileUploadExceptions;
import io.github.miro93.datashare.properties.ClamAvServerProperties;
import org.junit.jupiter.api.Test;
import xyz.capybara.clamav.ClamavClient;
import xyz.capybara.clamav.ClamavException;
import xyz.capybara.clamav.commands.scan.result.ScanResult;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class ClamAvClientServiceUnitTests {

    private static final int CHUNK_SIZE = 2048;

    private final ClamavClient client = mock(ClamavClient.class);

    private final ClamAvClientService service = new ClamAvClientService(
            new ClamAvServerProperties("localhost", 3310, 1000, CHUNK_SIZE), this.client);

    private final InputStream content = new ByteArrayInputStream(new byte[]{1, 2, 3});

    @Test
    void aCleanFileHasNoMalware() {
        given(this.client.scan(this.content, CHUNK_SIZE)).willReturn(ScanResult.OK.INSTANCE);

        assertThat(this.service.scanHasMalware(this.content)).isFalse();
    }

    @Test
    void aDetectedVirusIsReported() {
        given(this.client.scan(this.content, CHUNK_SIZE))
                .willReturn(new ScanResult.VirusFound(Map.of("stream", List.of("Win.Test.EICAR_HDB-1"))));

        assertThat(this.service.scanHasMalware(this.content)).isTrue();
    }

    @Test
    void anUnreachableAntivirusIsNotMistakenForACleanFile() {
        given(this.client.scan(this.content, CHUNK_SIZE))
                .willThrow(new ClamavException(new RuntimeException("connexion refusée")));

        assertThatThrownBy(() -> this.service.scanHasMalware(this.content))
                .isInstanceOf(FileUploadExceptions.AntivirusUnavailable.class);
    }

}
