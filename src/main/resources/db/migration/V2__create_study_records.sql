CREATE TABLE study.study_records (
    id bigint GENERATED ALWAYS AS IDENTITY CONSTRAINT pk_study_records PRIMARY KEY,
    certification_id bigint NOT NULL,
    study_date date NOT NULL,
    duration_minutes integer NOT NULL,
    memo varchar(1000),
    category varchar(32) NOT NULL,
    created_at timestamptz(6) NOT NULL,
    updated_at timestamptz(6) NOT NULL,
    CONSTRAINT fk_study_records_certification_id FOREIGN KEY (certification_id)
        REFERENCES study.certifications(id) ON DELETE RESTRICT,
    CONSTRAINT ck_study_records_duration_minutes CHECK (duration_minutes BETWEEN 1 AND 1440),
    CONSTRAINT ck_study_records_category CHECK (category IN
        ('TEXTBOOK', 'VIDEO_COURSE', 'PRACTICE', 'MOCK_EXAM', 'HANDS_ON', 'OTHER'))
);

CREATE INDEX idx_study_records_certification_id_study_date ON study.study_records (certification_id, study_date);
CREATE INDEX idx_study_records_study_date ON study.study_records (study_date);

GRANT SELECT, INSERT, UPDATE, DELETE ON study.study_records TO ${appRole};
