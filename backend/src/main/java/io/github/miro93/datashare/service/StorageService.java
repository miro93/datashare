package io.github.miro93.datashare.service;

import io.github.miro93.datashare.properties.DatashareS3Properties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class StorageService {

    private final S3Client s3Client;
    private final DatashareS3Properties s3Properties;

    /**
     * Envoie le contenu dans le stockage S3.
     *
     * @return la clé de l'objet créé : aléatoire, jamais tirée du nom du fichier, pour que
     * deux dépôts ne s'écrasent pas et que le client ne choisisse pas l'emplacement
     */
    public String sendFile(MultipartFile file) throws IOException {
        final String key = UUID.randomUUID().toString();

        try (InputStream content = file.getInputStream()) {
            s3Client.putObject(
                    PutObjectRequest.builder().bucket(s3Properties.bucket()).key(key).build(),
                    RequestBody.fromInputStream(content, file.getSize())
            );
        }

        return key;
    }

    public void deleteFile(String key) {
        s3Client.deleteObject(DeleteObjectRequest.builder().bucket(s3Properties.bucket()).key(key).build());
    }

}
