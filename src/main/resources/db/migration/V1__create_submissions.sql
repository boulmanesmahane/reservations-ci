CREATE TABLE submissions (
                             id BIGSERIAL PRIMARY KEY,
                             project VARCHAR(150) NOT NULL,
                             revision VARCHAR(50) NOT NULL,
                             sha VARCHAR(64) NOT NULL,
                             status VARCHAR(30) NOT NULL DEFAULT 'VERIFYING',
                             build_number BIGINT,
                             digest VARCHAR(255),

                             CONSTRAINT unique_project_revision
                                 UNIQUE (project, revision)
);