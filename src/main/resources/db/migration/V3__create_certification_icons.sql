CREATE TABLE study.certification_icons (
    certification_id bigint PRIMARY KEY REFERENCES study.certifications(id) ON DELETE CASCADE,
    image_data bytea NOT NULL CHECK (octet_length(image_data) BETWEEN 1 AND 524288)
);

GRANT SELECT, INSERT, UPDATE, DELETE ON study.certification_icons TO ${appRole};
