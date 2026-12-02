package io.github.miro93.datashare.util;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.util.unit.DataSize;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class UploadFileUtils {

    private static final String UNNAMED_FILE = "fichier";

    public static boolean isMaxSizeExceeded(DataSize size, DataSize maxSize) {
        return size.compareTo(maxSize) > 0;
    }

    /**
     * @param notAllowedExtensions extensions refusées, en minuscules
     * @param filenameExtension    extension du fichier, quelle que soit sa casse ; peut être absente
     */
    public static boolean isExtensionNotAllowed(Set<String> notAllowedExtensions, String filenameExtension) {
        return filenameExtension != null && notAllowedExtensions.contains(filenameExtension.toLowerCase(Locale.ROOT));
    }

    /**
     * Nom de fichier nettoyé ; c'est ce nom qui est contrôlé, stocké et renvoyé.
     * <ul>
     * <li>sans chemin : certains navigateurs envoient le chemin complet, et un client
     * malveillant peut y glisser des « ../ » ;</li>
     * <li>sans caractère invisible (contrôle, largeur nulle, sens d'écriture) ni point ou
     * espace final : Windows les ignore, « jeu.exe. » y serait donc un exécutable qui
     * échappe à la liste noire d'extensions ; de même pour ce qui suit un « : » ;</li>
     * <li>accents en forme composée (NFC).</li>
     * </ul>
     */
    public static String safeFilename(String originalFilename) {
        if (originalFilename == null) {
            return UNNAMED_FILE;
        }
        String filename = Normalizer.normalize(originalFilename, Normalizer.Form.NFC)
                .replaceAll("[\\p{Cc}\\p{Cf}]", "")
                .replace('\\', '/');
        filename = StringUtils.getFilename(filename)
                // « jeu.exe:photo.jpg » désigne sous Windows (NTFS) un flux caché du fichier jeu.exe.
                .replaceAll(":.*$", "")
                .replaceAll("[.\\s\\p{Z}]+$", "")
                .replaceAll("^[\\s\\p{Z}]+", "");
        return filename.isEmpty() ? UNNAMED_FILE : filename;
    }

    /** Taille lisible dans un message : « 1 Go », « 500 Mo ». */
    public static String readable(DataSize size) {
        if (size.toGigabytes() >= 1 && size.toBytes() == DataSize.ofGigabytes(size.toGigabytes()).toBytes()) {
            return size.toGigabytes() + " Go";
        }
        if (size.toMegabytes() >= 1) {
            return size.toMegabytes() + " Mo";
        }
        return size.toBytes() + " octets";
    }

}
