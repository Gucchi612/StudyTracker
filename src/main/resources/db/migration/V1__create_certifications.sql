CREATE TABLE study.certifications (
    id bigint GENERATED ALWAYS AS IDENTITY CONSTRAINT pk_certifications PRIMARY KEY,
    name varchar(100) NOT NULL CONSTRAINT ck_certifications_name CHECK (char_length(name) BETWEEN 1 AND 100),
    exam_date date,
    target_minutes integer NOT NULL CONSTRAINT ck_certifications_target_minutes CHECK (target_minutes BETWEEN 1 AND 60000),
    status varchar(32) NOT NULL CONSTRAINT ck_certifications_status CHECK (status IN ('NOT_STARTED','IN_PROGRESS','COMPLETED')),
    result varchar(32) NOT NULL CONSTRAINT ck_certifications_result CHECK (result IN ('NOT_TAKEN','PASSED','FAILED')),
    created_at timestamptz(6) NOT NULL,
    updated_at timestamptz(6) NOT NULL
);

GRANT SELECT, INSERT, UPDATE, DELETE ON study.certifications TO ${appRole};
