package io.github.miro93.datashare.service;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ContentTypeDetectorUnitTests {

    private static final Set<String> EXECUTABLES = Set.of(
            "application/x-msdownload", "application/x-elf", "application/x-mach-o", "application/x-sh");

    private static final byte[] WINDOWS_EXE = bytes(0x4D, 0x5A, 0x90, 0x00, 0x03, 0x00, 0x00, 0x00);

    private static final byte[] LINUX_ELF = bytes(0x7F, 0x45, 0x4C, 0x46, 0x02, 0x01, 0x01, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x02, 0x00, 0x3E, 0x00);

    private static final byte[] MACOS_MACH_O = bytes(0xCF, 0xFA, 0xED, 0xFE, 0x07, 0x00, 0x00, 0x01);

    private static final byte[] PNG = bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D);

    private final ContentTypeDetector detector = new ContentTypeDetector();

    private static byte[] bytes(int... values) {
        byte[] result = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = (byte) values[i];
        }
        return result;
    }

    private String detect(byte[] content, String filename) throws IOException {
        return this.detector.detect(new ByteArrayInputStream(content), filename);
    }

    @Test
    void anImageIsRecognisedFromItsContent() throws IOException {
        assertThat(detect(PNG, "photo.png")).isEqualTo("image/png");
    }

    @Test
    void theContentWinsOverTheExtension() throws IOException {
        // Un exécutable Windows renommé en image reste un exécutable.
        String type = detect(WINDOWS_EXE, "photo.jpg");

        assertThat(type).doesNotStartWith("image/");
        assertThat(this.detector.isOneOf(type, EXECUTABLES)).isTrue();
    }

    @Test
    void linuxAndMacosBinariesAreExecutables() throws IOException {
        assertThat(this.detector.isOneOf(detect(LINUX_ELF, "notes.txt"), EXECUTABLES)).isTrue();
        assertThat(this.detector.isOneOf(detect(MACOS_MACH_O, "notes.txt"), EXECUTABLES)).isTrue();
    }

    @Test
    void aShellScriptIsAnExecutable() throws IOException {
        byte[] script = "#!/bin/sh\nrm -rf /\n".getBytes(StandardCharsets.UTF_8);

        assertThat(this.detector.isOneOf(detect(script, "notes.txt"), EXECUTABLES)).isTrue();
    }

    @Test
    void ordinaryFilesAreNotExecutables() throws IOException {
        byte[] text = "Bonjour, voici le compte rendu.".getBytes(StandardCharsets.UTF_8);

        assertThat(this.detector.isOneOf(detect(text, "notes.txt"), EXECUTABLES)).isFalse();
        assertThat(this.detector.isOneOf(detect(PNG, "photo.png"), EXECUTABLES)).isFalse();
    }

    @Test
    void theFileNameIsOptional() throws IOException {
        assertThat(detect(PNG, null)).isEqualTo("image/png");
    }

}
