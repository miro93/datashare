package io.github.miro93.datashare.dto;

import java.util.List;

/**
 * Corps de la requête de remplacement des tags d'un fichier (schéma TagsUpdate de docs/openapi.yaml).
 *
 * @param tags les nouveaux tags du fichier ; absent ou nul : tous les tags sont retirés
 */
public record TagsUpdate(List<String> tags) {
}
