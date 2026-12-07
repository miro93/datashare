package io.github.miro93.datashare.controller;

import io.github.miro93.datashare.repository.TagRepository;

import java.util.Arrays;

/**
 * Aide commune aux tests des contrôleurs : pose des tags sur un fichier existant.
 */
final class TagFixtures {

    private TagFixtures() {
    }

    /** Remplace les tags du fichier par ces libellés, retrouvés ou créés pour {@code ownerId}. */
    static void tagFile(TagRepository tags, long fileId, long ownerId, String... labels) {
        tags.replaceLinks(fileId, Arrays.stream(labels).map(label -> tags.findOrCreate(ownerId, label)).toList());
    }

}
