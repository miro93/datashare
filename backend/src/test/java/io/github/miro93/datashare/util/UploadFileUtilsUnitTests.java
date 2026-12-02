package io.github.miro93.datashare.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.StringUtils;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class UploadFileUtilsUnitTests {

    private static final Set<String> NOT_ALLOWED = Set.of("exe", "bat");

    private static boolean isRefused(String originalFilename) {
        String filename = UploadFileUtils.safeFilename(originalFilename);
        return UploadFileUtils.isExtensionNotAllowed(NOT_ALLOWED, StringUtils.getFilenameExtension(filename));
    }

    @Test
    void thePathIsDropped() {
        assertThat(UploadFileUtils.safeFilename("../../etc/notes.txt")).isEqualTo("notes.txt");
        assertThat(UploadFileUtils.safeFilename("C:\\Users\\claire\\notes.txt")).isEqualTo("notes.txt");
    }

    @Test
    void aMissingNameGetsADefault() {
        assertThat(UploadFileUtils.safeFilename(null)).isEqualTo("fichier");
        assertThat(UploadFileUtils.safeFilename("  ")).isEqualTo("fichier");
        assertThat(UploadFileUtils.safeFilename("...")).isEqualTo("fichier");
    }

    @Test
    void anOrdinaryNameIsKept() {
        assertThat(UploadFileUtils.safeFilename("Compte rendu d'été.v2.pdf")).isEqualTo("Compte rendu d'été.v2.pdf");
        assertThat(isRefused("Compte rendu.pdf")).isFalse();
    }

    // Windows ignore les points et espaces finaux : « jeu.exe. » s'y ouvre comme « jeu.exe ».
    // Les caractères invisibles (contrôle, largeur nulle, sens d'écriture) masquent l'extension.
    @ParameterizedTest
    @ValueSource(strings = {"jeu.exe", "jeu.EXE", "jeu.exe.", "jeu.exe ", "jeu.exe. . ", "jeu.exe\u00A0",
            "jeu.exe\u200B", "jeu.ex\u200Be", "jeu.exe\u0000", "jeu.exe\t", "jeu.\u202Eexe", "jeu.exe::$DATA", "jeu.exe:photo.jpg", "jeu.exe. :photo.jpg"})
    void aBlacklistedExtensionCannotBeDisguised(String filename) {
        assertThat(isRefused(filename)).isTrue();
        assertThat(UploadFileUtils.safeFilename(filename)).isEqualToIgnoringCase("jeu.exe");
    }

    @Test
    void accentsAreStoredInComposedForm() {
        // « e » suivi d'un accent combinant devient le caractère « é ».
        assertThat(UploadFileUtils.safeFilename("re\u0301sume\u0301.txt")).isEqualTo("résumé.txt");
    }

}
