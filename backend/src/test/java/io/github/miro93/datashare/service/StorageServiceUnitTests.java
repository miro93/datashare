package io.github.miro93.datashare.service;

import io.github.miro93.datashare.properties.DatashareS3Properties;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class StorageServiceUnitTests {

    private final S3Client s3 = mock(S3Client.class);

    private final StorageService storage = new StorageService(this.s3,
            new DatashareS3Properties(URI.create("http://localhost:9000"), "us-east-1", "cle", "secret", "datashare"));

    private final MockMultipartFile file = new MockMultipartFile("file", "../../etc/passwd", "text/plain", new byte[]{1, 2});

    @Test
    void theObjectKeyNeverComesFromTheFileName() throws IOException {
        String key = this.storage.sendFile(this.file);

        ArgumentCaptor<PutObjectRequest> request = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(this.s3).putObject(request.capture(), any(RequestBody.class));
        assertThat(request.getValue().bucket()).isEqualTo("datashare");
        assertThat(request.getValue().key()).isEqualTo(key);
        assertThat(key).matches("^[0-9a-f-]{36}$");
    }

    @Test
    void twoUploadsOfTheSameFileGetDifferentKeys() throws IOException {
        assertThat(this.storage.sendFile(this.file)).isNotEqualTo(this.storage.sendFile(this.file));
    }

    @Test
    void anObjectCanBeDeleted() {
        this.storage.deleteFile("une-cle");

        ArgumentCaptor<DeleteObjectRequest> request = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(this.s3).deleteObject(request.capture());
        assertThat(request.getValue().bucket()).isEqualTo("datashare");
        assertThat(request.getValue().key()).isEqualTo("une-cle");
    }

}
