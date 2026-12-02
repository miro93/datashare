package io.github.miro93.datashare.util;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.util.unit.DataSize;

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
     * Nom de fichier sans chemin : certains navigateurs envoient le chemin complet, et un
     * client malveillant peut y glisser des « ../ ».
     */
    public static String safeFilename(String originalFilename) {
        if (!StringUtils.hasText(originalFilename)) {
            return UNNAMED_FILE;
        }
        String filename = StringUtils.getFilename(originalFilename.replace('\\', '/'));
        return StringUtils.hasText(filename) ? filename : UNNAMED_FILE;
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
