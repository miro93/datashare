package io.github.miro93.datashare.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("fichier")
public class FileData {

    @Id
    @Column("id_fichier")
    private Long id;

    @Column("jeton")
    private String token;

    @Column("nom_original")
    private String originalName;

    @Column("type_mime")
    private String mimeType;

    @Column("taille_octets")
    private Long sizeInBytes;

    @Column("cle_stockage")
    private String storageKey;

    @Column("hash_mot_de_passe")
    private String passwordHash;

    @Column("date_envoi")
    private Instant sentDate;

    @Column("date_expiration")
    private Instant expirationDate;

    @Column("date_purge_contenu")
    private Instant purgeDataDate;

    @Column("id_utilisateur")
    private Long ownerId;

}
