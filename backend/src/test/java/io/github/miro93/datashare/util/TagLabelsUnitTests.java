package io.github.miro93.datashare.util;

import io.github.miro93.datashare.exception.TagExceptions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TagLabelsUnitTests {

    private static List<String> distinctLabels(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> "tag" + i).toList();
    }

    @Test
    void trimsAndDropsBlankLabels() {
        assertThat(TagLabels.clean(Arrays.asList(" a ", "", "  ", null))).containsExactly("a");
    }

    @Test
    void trimsUnicodeSpacesAndTheByteOrderMark() {
        // Espace insécable, espace fine insécable et BOM (U+FEFF), retirés comme par la règle du front.
        assertThat(TagLabels.clean(List.of("\u00A0a\u202F", "\uFEFFb\uFEFF", "\u00A0\u202F\uFEFF")))
                .containsExactly("a", "b");
    }

    @Test
    void keepsTheFirstSpellingOfCaseDuplicates() {
        assertThat(TagLabels.clean(List.of("Factures", "factures", "FACTURES"))).containsExactly("Factures");
    }

    @Test
    void countsCodePointsNotUtf16Units() {
        String thirtyEmoji = "😀".repeat(30);

        assertThat(TagLabels.clean(List.of(thirtyEmoji))).containsExactly(thirtyEmoji);
        assertThatThrownBy(() -> TagLabels.clean(List.of(thirtyEmoji + "😀")))
                .isInstanceOf(TagExceptions.Invalid.class)
                .hasMessageContaining("Un tag ne peut pas dépasser 30 caractères");
    }

    @Test
    void refusesACommaInALabel() {
        assertThatThrownBy(() -> TagLabels.clean(List.of("a,b")))
                .isInstanceOf(TagExceptions.Invalid.class)
                .hasMessageContaining("Un tag ne peut pas contenir de virgule");
    }

    @Test
    void refusesMoreThanTwentyTags() {
        assertThatThrownBy(() -> TagLabels.clean(distinctLabels(21)))
                .isInstanceOf(TagExceptions.Invalid.class)
                .hasMessageContaining("Un fichier porte au plus 20 tags");
    }

    @Test
    void twentyDistinctTagsAreAccepted() {
        assertThat(TagLabels.clean(distinctLabels(20))).hasSize(20);
    }

    @Test
    void duplicatesDoNotCountTowardsTheLimit() {
        List<String> labels = new ArrayList<>(distinctLabels(20));
        labels.add("TAG1");

        assertThat(TagLabels.clean(labels)).hasSize(20);
    }

    @Test
    void caseFoldingFollowsTheUniqueIndexNotTheLocale() {
        // « İ » devient « i » comme dans PostgreSQL, et non « i̇ » (i + point combinant) comme
        // String.toLowerCase : « i̇stanbul » est donc un autre tag, comme pour l'index unique.
        assertThat(TagLabels.clean(List.of("İstanbul", "istanbul", "i̇stanbul")))
                .containsExactly("İstanbul", "i̇stanbul");
    }

    @Test
    void theErrorTargetsTheTagsField() {
        assertThatThrownBy(() -> TagLabels.clean(List.of("a,b")))
                .isInstanceOfSatisfying(TagExceptions.Invalid.class, e -> assertThat(e.getBody().getProperties())
                        .extractingByKey("errors")
                        .isEqualTo(List.of(Map.of("field", "tags",
                                "message", "Un tag ne peut pas contenir de virgule"))));
    }

    @Test
    void mergesLabelsLikeTheLowerOfPostgresql() {
        // Issue #30 : sigma final grec et I pointé turc, mis en minuscules caractère par caractère.
        assertThat(TagLabels.clean(List.of("ΟΔΟΣ", "οδοσ"))).containsExactly("ΟΔΟΣ");
        assertThat(TagLabels.clean(List.of("İzmir", "izmir"))).containsExactly("İzmir");
    }

    @Test
    void lowerCaseMapsEachCharacterSeparately() {
        assertThat(TagLabels.lowerCase("ΟΔΟΣ")).isEqualTo("οδοσ");
        assertThat(TagLabels.lowerCase("İ")).isEqualTo("i");
        assertThat(TagLabels.lowerCase("Été 😀")).isEqualTo("été 😀");
    }

}
