package io.github.miro93.datashare.util;

import io.github.miro93.datashare.exception.TagExceptions;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Règles sur les libellés de tags envoyés par le client.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TagLabels {

    public static final int MAX_LENGTH = 30;

    public static final int MAX_TAGS = 20;

    /**
     * Nettoie la liste brute : blancs de début et de fin retirés (espaces Unicode et BOM compris),
     * libellés vides ignorés, doublons fusionnés sans tenir compte de la casse ({@link Locale#ROOT}, comme {@code lower()} de l'index
     * unique) en gardant la première écriture rencontrée.
     *
     * @throws TagExceptions.Invalid si un libellé dépasse 30 caractères Unicode (points de code) ou
     *                               contient une virgule, ou s'il reste plus de 20 tags
     */
    public static List<String> clean(Collection<String> raw) {
        final Map<String, String> labels = new LinkedHashMap<>();
        for (String value : raw) {
            final String label = value == null ? "" : trim(value);
            if (label.isEmpty()) {
                continue;
            }
            if (label.indexOf(',') >= 0) {
                throw new TagExceptions.Invalid("Un tag ne peut pas contenir de virgule");
            }
            if (label.codePointCount(0, label.length()) > MAX_LENGTH) {
                throw new TagExceptions.Invalid("Un tag ne peut pas dépasser 30 caractères");
            }
            labels.putIfAbsent(label.toLowerCase(Locale.ROOT), label);
        }
        if (labels.size() > MAX_TAGS) {
            throw new TagExceptions.Invalid("Un fichier porte au plus 20 tags");
        }
        return List.copyOf(labels.values());
    }

    /**
     * Retire les blancs de début et de fin comme le front : blancs Java, espaces Unicode (insécable,
     * espace fine…) et BOM (U+FEFF), que {@link String#strip()} garde.
     */
    private static String trim(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && isBlank(value.codePointAt(start))) {
            start += Character.charCount(value.codePointAt(start));
        }
        while (end > start && isBlank(value.codePointBefore(end))) {
            end -= Character.charCount(value.codePointBefore(end));
        }
        return value.substring(start, end);
    }

    private static boolean isBlank(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint) || codePoint == 0xFEFF;
    }

}
