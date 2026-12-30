CREATE TABLE projects (
    id UUID PRIMARY KEY,
    name TEXT NOT NULL,
    CONSTRAINT projects_name_not_blank CHECK (name ~ '[^[:space:]]')
);

CREATE TABLE submissions (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES projects (id),
    revision INTEGER NOT NULL,
    commit_sha VARCHAR(40) NOT NULL,
    status TEXT NOT NULL,
    build_number BIGINT,
    digest TEXT,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT submissions_project_revision_unique UNIQUE (project_id, revision),
    CONSTRAINT submissions_revision_positive CHECK (revision > 0),
    CONSTRAINT submissions_commit_sha_format CHECK (commit_sha ~ '^[0-9a-f]{40}$'),
    CONSTRAINT submissions_status_valid CHECK (
        status IN ('VERIFYING', 'TO_FIX', 'VERIFIED', 'DEPLOYING', 'READY', 'DEPLOY_FAILED')
    ),
    CONSTRAINT submissions_build_number_positive CHECK (build_number > 0),
    CONSTRAINT submissions_build_matches_status CHECK ((status = 'VERIFYING') = (build_number IS NULL)),
    CONSTRAINT submissions_digest_not_blank CHECK (digest ~ '[^[:space:]]'),
    CONSTRAINT submissions_digest_matches_status CHECK (
        (status IN ('DEPLOYING', 'READY', 'DEPLOY_FAILED')) = (digest IS NOT NULL)
    ),
    CONSTRAINT submissions_timestamps_ordered CHECK (updated_at >= created_at)
);
