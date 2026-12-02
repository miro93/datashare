package io.github.miro93.datashare.client;

import io.github.miro93.datashare.exception.FileUploadExceptions;
import io.github.miro93.datashare.properties.ClamAvServerProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import xyz.capybara.clamav.ClamavClient;
import xyz.capybara.clamav.ClamavException;
import xyz.capybara.clamav.commands.scan.result.ScanResult;

import java.io.InputStream;

@Service
@RequiredArgsConstructor
@Slf4j
public class ClamAvClientService {

    private final ClamAvServerProperties clamAvServerProperties;
    private final ClamavClient clamAvClient;

    /**
     * @throws FileUploadExceptions.AntivirusUnavailable si ClamAV ne répond pas : un fichier
     *                                                   non analysé n'est jamais considéré comme sain
     */
    public boolean scanHasMalware(InputStream inputStream) {
        log.debug("Scanning malware");
        try {
            return !ScanResult.OK.INSTANCE.equals(scan(inputStream));
        } catch (ClamavException e) {
            log.error("ClamAV unavailable", e);
            throw new FileUploadExceptions.AntivirusUnavailable(e);
        }
    }

    private ScanResult scan(InputStream inputStream) {
        if (clamAvServerProperties.chunkSize() != null && clamAvServerProperties.chunkSize() > 0) {
            return clamAvClient.scan(inputStream, clamAvServerProperties.chunkSize());
        }
        return clamAvClient.scan(inputStream);
    }

}
