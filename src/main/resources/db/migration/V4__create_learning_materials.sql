CREATE TABLE study.learning_materials (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    certification_id bigint NOT NULL REFERENCES study.certifications(id) ON DELETE RESTRICT,
    name varchar(100) NOT NULL CHECK (char_length(btrim(name, E' 　\t')) > 0),
    material_type varchar(32) NOT NULL CHECK (material_type IN
        ('REFERENCE_BOOK','WORKBOOK','UDEMY','YOUTUBE','WEBSITE','PAST_EXAM','OTHER')),
    material_url varchar(2048) CHECK (material_url ~* '^https://[^[:space:]]+$'),
    author varchar(100) CHECK (char_length(author) > 0),
    status varchar(32) NOT NULL CHECK (status IN ('NOT_STARTED','IN_PROGRESS','COMPLETED')),
    memo varchar(1000) CHECK (char_length(memo) > 0),
    created_at timestamptz(6) NOT NULL,
    updated_at timestamptz(6) NOT NULL,
    UNIQUE (certification_id, id)
);

CREATE TABLE study.learning_material_images (
    material_id bigint PRIMARY KEY REFERENCES study.learning_materials(id) ON DELETE CASCADE,
    image_data bytea CHECK (octet_length(image_data) BETWEEN 1 AND 1048576),
    image_url varchar(2048) CHECK (image_url ~* '^https://[^[:space:]]+$'),
    CHECK ((image_data IS NULL) <> (image_url IS NULL))
);

ALTER TABLE study.study_records ADD COLUMN material_id bigint,
    ADD CONSTRAINT fk_study_records_certification_id_material_id
    FOREIGN KEY (certification_id, material_id)
    REFERENCES study.learning_materials(certification_id, id) ON DELETE RESTRICT;

CREATE INDEX idx_study_records_material_id_study_date_id
    ON study.study_records (material_id, study_date DESC, id DESC);
GRANT SELECT, INSERT, UPDATE, DELETE ON study.learning_materials, study.learning_material_images TO ${appRole};
