-- Le jeton public est une chaîne de 22 caractères (128 bits aléatoires en base64url, voir
-- docs/openapi.yaml), et non un UUID. Les jetons existants sont réécrits dans ce format.
ALTER TABLE fichier
    ALTER COLUMN jeton TYPE VARCHAR
        USING translate(rtrim(encode(uuid_send(jeton), 'base64'), '='), '+/', '-_');
