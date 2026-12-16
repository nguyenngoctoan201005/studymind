-- =============================================================================
-- StudyMind PostgreSQL Schema (Flyway V1 — Synchronized with all 20 JPA Entities)
-- =============================================================================

-- 1. users
CREATE TABLE IF NOT EXISTS users (
    id            UUID PRIMARY KEY,
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    full_name     VARCHAR(150) NOT NULL,
    role          VARCHAR(20)  NOT NULL DEFAULT 'USER',
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT ck_users_email_lowercase CHECK (email = lower(email)),
    CONSTRAINT users_role_check CHECK (role IN ('USER', 'ADMIN'))
);

-- 2. refresh_tokens
CREATE TABLE IF NOT EXISTS refresh_tokens (
    id         UUID PRIMARY KEY,
    user_id    UUID         NOT NULL,
    token_hash VARCHAR(255) NOT NULL,
    expires_at TIMESTAMPTZ  NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_refresh_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_refresh_tokens_expiration CHECK (expires_at > created_at),
    CONSTRAINT ck_refresh_tokens_revocation CHECK (revoked_at IS NULL OR revoked_at >= created_at)
);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user_id ON refresh_tokens (user_id);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_expires_at ON refresh_tokens (expires_at);

-- 3. subjects
CREATE TABLE IF NOT EXISTS subjects (
    id                    UUID PRIMARY KEY,
    user_id               UUID         NOT NULL,
    name                  VARCHAR(150) NOT NULL,
    description           TEXT,
    exam_date             DATE,
    target_weekly_minutes INTEGER      NOT NULL DEFAULT 180,
    created_at            TIMESTAMPTZ  NOT NULL,
    updated_at            TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_subjects_user_name UNIQUE (user_id, name),
    CONSTRAINT fk_subjects_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_subjects_name_not_blank CHECK (length(trim(name)) > 0),
    CONSTRAINT ck_subjects_target_weekly_minutes CHECK (target_weekly_minutes >= 15 AND target_weekly_minutes <= 10080)
);

-- 4. documents
CREATE TABLE IF NOT EXISTS documents (
    id                 UUID PRIMARY KEY,
    user_id            UUID          NOT NULL,
    subject_id         UUID,
    title              VARCHAR(255)  NOT NULL,
    file_name          VARCHAR(255)  NOT NULL,
    file_path          VARCHAR(1024) NOT NULL,
    file_size          BIGINT        NOT NULL,
    content_type       VARCHAR(100)  NOT NULL DEFAULT 'application/pdf',
    source_format      VARCHAR(16)   NOT NULL DEFAULT 'PDF',
    status             VARCHAR(20)   NOT NULL DEFAULT 'UPLOADED',
    total_pages        INTEGER,
    total_chunks       INTEGER       NOT NULL DEFAULT 0,
    processing_version INTEGER       NOT NULL DEFAULT 1,
    error_message      TEXT,
    processed_at       TIMESTAMPTZ,
    last_read_page     INTEGER,
    max_read_page      INTEGER       NOT NULL DEFAULT 0,
    last_opened_at     TIMESTAMPTZ,
    created_at         TIMESTAMPTZ   NOT NULL,
    updated_at         TIMESTAMPTZ   NOT NULL,
    CONSTRAINT uk_documents_file_path UNIQUE (file_path),
    CONSTRAINT fk_documents_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_documents_subject FOREIGN KEY (subject_id) REFERENCES subjects (id) ON DELETE SET NULL,
    CONSTRAINT documents_source_format_check CHECK (source_format IN ('PDF', 'PPTX', 'DOCX')),
    CONSTRAINT documents_status_check CHECK (status IN ('UPLOADED', 'PROCESSING', 'READY', 'FAILED')),
    CONSTRAINT ck_documents_title CHECK (length(trim(title)) > 0),
    CONSTRAINT ck_documents_file_size CHECK (file_size > 0),
    CONSTRAINT ck_documents_total_pages CHECK (total_pages IS NULL OR total_pages > 0),
    CONSTRAINT ck_documents_total_chunks CHECK (total_chunks >= 0),
    CONSTRAINT ck_documents_processing_version CHECK (processing_version >= 1),
    CONSTRAINT ck_documents_last_read_page CHECK (last_read_page IS NULL OR last_read_page >= 1),
    CONSTRAINT ck_documents_max_read_page CHECK (max_read_page >= 0),
    CONSTRAINT ck_documents_ready CHECK (
        status <> 'READY' OR (
            total_pages IS NOT NULL
            AND total_pages > 0
            AND total_chunks > 0
            AND processed_at IS NOT NULL
        )
    )
);
CREATE INDEX IF NOT EXISTS idx_documents_user_created ON documents (user_id, created_at);
CREATE INDEX IF NOT EXISTS idx_documents_subject_id ON documents (subject_id);
CREATE INDEX IF NOT EXISTS idx_documents_user_status ON documents (user_id, status);

-- 5. document_extracted_pages
CREATE TABLE IF NOT EXISTS document_extracted_pages (
    id                 UUID PRIMARY KEY,
    document_id        UUID         NOT NULL,
    processing_version INTEGER      NOT NULL DEFAULT 1,
    page_number        INTEGER      NOT NULL,
    page_title         VARCHAR(255),
    content            TEXT         NOT NULL,
    CONSTRAINT uk_doc_extracted_pages_doc_ver_page UNIQUE (document_id, processing_version, page_number),
    CONSTRAINT fk_doc_extracted_pages_document FOREIGN KEY (document_id) REFERENCES documents (id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_doc_extracted_pages_doc_ver
    ON document_extracted_pages (document_id, processing_version, page_number);

-- 6. document_summaries
CREATE TABLE IF NOT EXISTS document_summaries (
    id                 UUID PRIMARY KEY,
    document_id        UUID         NOT NULL,
    summary_type       VARCHAR(30)  NOT NULL,
    content            TEXT         NOT NULL,
    model_name         VARCHAR(150) NOT NULL,
    processing_version INTEGER      NOT NULL,
    created_at         TIMESTAMPTZ  NOT NULL,
    updated_at         TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_document_summaries_type UNIQUE (document_id, summary_type),
    CONSTRAINT fk_document_summaries_document FOREIGN KEY (document_id) REFERENCES documents (id) ON DELETE CASCADE,
    CONSTRAINT document_summaries_summary_type_check CHECK (
        summary_type IN ('SHORT', 'DETAILED', 'KEY_POINTS', 'GLOSSARY', 'STUDY_GUIDE')
    ),
    CONSTRAINT ck_document_summaries_version CHECK (processing_version >= 1),
    CONSTRAINT ck_document_summaries_content CHECK (length(trim(content)) > 0),
    CONSTRAINT ck_document_summaries_model CHECK (length(trim(model_name)) > 0)
);

-- 7. document_bookmarks
CREATE TABLE IF NOT EXISTS document_bookmarks (
    id          UUID PRIMARY KEY,
    user_id     UUID         NOT NULL,
    document_id UUID         NOT NULL,
    page_number INTEGER      NOT NULL,
    label       VARCHAR(120),
    created_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_document_bookmarks_user_doc_page UNIQUE (user_id, document_id, page_number),
    CONSTRAINT fk_document_bookmarks_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_document_bookmarks_document FOREIGN KEY (document_id) REFERENCES documents (id) ON DELETE CASCADE,
    CONSTRAINT ck_document_bookmarks_page_number CHECK (page_number >= 1)
);
CREATE INDEX IF NOT EXISTS idx_document_bookmarks_user_doc
    ON document_bookmarks (user_id, document_id, page_number);

-- 8. chat_sessions
CREATE TABLE IF NOT EXISTS chat_sessions (
    id         UUID PRIMARY KEY,
    user_id    UUID         NOT NULL,
    title      VARCHAR(255) NOT NULL,
    study_mode VARCHAR(30)  NOT NULL DEFAULT 'QA',
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_chat_sessions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_chat_sessions_title CHECK (length(trim(title)) > 0),
    CONSTRAINT chat_sessions_study_mode_check CHECK (study_mode IN ('QA', 'SOCRATIC', 'FEYNMAN', 'EXAM_DRILL'))
);
CREATE INDEX IF NOT EXISTS idx_chat_sessions_user_updated ON chat_sessions (user_id, updated_at);

-- 9. chat_session_documents
CREATE TABLE IF NOT EXISTS chat_session_documents (
    session_id  UUID NOT NULL,
    document_id UUID NOT NULL,
    PRIMARY KEY (session_id, document_id),
    CONSTRAINT fk_chat_session_documents_session FOREIGN KEY (session_id) REFERENCES chat_sessions (id) ON DELETE CASCADE,
    CONSTRAINT fk_chat_session_documents_document FOREIGN KEY (document_id) REFERENCES documents (id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_chat_session_documents_session ON chat_session_documents (session_id);

-- 10. chat_messages
CREATE TABLE IF NOT EXISTS chat_messages (
    id            UUID PRIMARY KEY,
    session_id    UUID         NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    content       TEXT         NOT NULL,
    message_order INTEGER      NOT NULL,
    model_name    VARCHAR(150),
    created_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_chat_messages_session_order UNIQUE (session_id, message_order),
    CONSTRAINT fk_chat_messages_session FOREIGN KEY (session_id) REFERENCES chat_sessions (id) ON DELETE CASCADE,
    CONSTRAINT chat_messages_role_check CHECK (role IN ('USER', 'ASSISTANT', 'SYSTEM')),
    CONSTRAINT ck_chat_messages_order CHECK (message_order >= 1),
    CONSTRAINT ck_chat_messages_content CHECK (length(trim(content)) > 0),
    CONSTRAINT ck_chat_messages_assistant_model CHECK (
        role <> 'ASSISTANT' OR (model_name IS NOT NULL AND length(trim(model_name)) > 0)
    )
);

-- 11. message_sources
CREATE TABLE IF NOT EXISTS message_sources (
    id                 UUID PRIMARY KEY,
    message_id         UUID             NOT NULL,
    document_id        UUID,
    qdrant_point_id    UUID             NOT NULL,
    document_name      VARCHAR(255)     NOT NULL,
    page_number        INTEGER          NOT NULL,
    excerpt            TEXT             NOT NULL,
    relevance_score    DOUBLE PRECISION NOT NULL,
    processing_version INTEGER          NOT NULL,
    source_order       INTEGER          NOT NULL,
    CONSTRAINT uk_message_sources_order UNIQUE (message_id, source_order),
    CONSTRAINT fk_message_sources_message FOREIGN KEY (message_id) REFERENCES chat_messages (id) ON DELETE CASCADE,
    CONSTRAINT fk_message_sources_document FOREIGN KEY (document_id) REFERENCES documents (id) ON DELETE SET NULL,
    CONSTRAINT ck_message_sources_page CHECK (page_number >= 1),
    CONSTRAINT ck_message_sources_version CHECK (processing_version >= 1),
    CONSTRAINT ck_message_sources_order CHECK (source_order >= 1),
    CONSTRAINT ck_message_sources_excerpt CHECK (length(trim(excerpt)) > 0),
    CONSTRAINT ck_message_sources_document_name CHECK (length(trim(document_name)) > 0),
    CONSTRAINT ck_message_sources_score CHECK (relevance_score >= -1.0 AND relevance_score <= 1.0)
);
CREATE INDEX IF NOT EXISTS idx_message_sources_document ON message_sources (document_id);

-- 12. study_notes
CREATE TABLE IF NOT EXISTS study_notes (
    id          UUID PRIMARY KEY,
    user_id     UUID         NOT NULL,
    subject_id  UUID,
    document_id UUID,
    page_number INTEGER,
    message_id  UUID,
    title       VARCHAR(200) NOT NULL,
    content     TEXT         NOT NULL,
    color_tag   VARCHAR(20)  NOT NULL DEFAULT 'DEFAULT',
    is_pinned   BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_study_notes_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_study_notes_subject FOREIGN KEY (subject_id) REFERENCES subjects (id) ON DELETE SET NULL,
    CONSTRAINT fk_study_notes_document FOREIGN KEY (document_id) REFERENCES documents (id) ON DELETE SET NULL,
    CONSTRAINT fk_study_notes_message FOREIGN KEY (message_id) REFERENCES chat_messages (id) ON DELETE SET NULL,
    CONSTRAINT study_notes_color_tag_check CHECK (color_tag IN ('DEFAULT', 'BLUE', 'GREEN', 'AMBER', 'PURPLE', 'ROSE')),
    CONSTRAINT ck_study_notes_title CHECK (length(trim(title)) > 0),
    CONSTRAINT ck_study_notes_content CHECK (length(trim(content)) > 0),
    CONSTRAINT ck_study_notes_page_number CHECK (page_number IS NULL OR page_number >= 1)
);
CREATE INDEX IF NOT EXISTS idx_study_notes_user_pinned_updated ON study_notes (user_id, is_pinned, updated_at);
CREATE INDEX IF NOT EXISTS idx_study_notes_user_doc ON study_notes (user_id, document_id);
CREATE INDEX IF NOT EXISTS idx_study_notes_user_subject ON study_notes (user_id, subject_id);

-- 13. flashcard_decks
CREATE TABLE IF NOT EXISTS flashcard_decks (
    id          UUID PRIMARY KEY,
    user_id     UUID         NOT NULL,
    subject_id  UUID,
    document_id UUID,
    title       VARCHAR(255) NOT NULL,
    description TEXT,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_flashcard_decks_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_flashcard_decks_subject FOREIGN KEY (subject_id) REFERENCES subjects (id) ON DELETE SET NULL,
    CONSTRAINT fk_flashcard_decks_document FOREIGN KEY (document_id) REFERENCES documents (id) ON DELETE SET NULL,
    CONSTRAINT ck_flashcard_decks_title CHECK (length(trim(title)) > 0)
);
CREATE INDEX IF NOT EXISTS idx_flashcard_decks_user_updated ON flashcard_decks (user_id, updated_at);
CREATE INDEX IF NOT EXISTS idx_flashcard_decks_document ON flashcard_decks (document_id);
CREATE INDEX IF NOT EXISTS idx_flashcard_decks_subject ON flashcard_decks (subject_id);

-- 14. flashcards
CREATE TABLE IF NOT EXISTS flashcards (
    id                   UUID PRIMARY KEY,
    deck_id              UUID             NOT NULL,
    front_text           TEXT             NOT NULL,
    back_text            TEXT             NOT NULL,
    hint                 TEXT,
    source_document_id   UUID,
    source_document_name VARCHAR(255),
    source_page_number   INTEGER,
    source_message_id    UUID,
    ease_factor          DOUBLE PRECISION NOT NULL DEFAULT 2.5,
    interval_days        INTEGER          NOT NULL DEFAULT 0,
    repetitions          INTEGER          NOT NULL DEFAULT 0,
    next_review_at       TIMESTAMPTZ      NOT NULL,
    last_reviewed_at     TIMESTAMPTZ,
    created_at           TIMESTAMPTZ      NOT NULL,
    updated_at           TIMESTAMPTZ      NOT NULL,
    CONSTRAINT fk_flashcards_deck FOREIGN KEY (deck_id) REFERENCES flashcard_decks (id) ON DELETE CASCADE,
    CONSTRAINT fk_flashcards_source_doc FOREIGN KEY (source_document_id) REFERENCES documents (id) ON DELETE SET NULL,
    CONSTRAINT fk_flashcards_source_msg FOREIGN KEY (source_message_id) REFERENCES chat_messages (id) ON DELETE SET NULL,
    CONSTRAINT ck_flashcards_front CHECK (length(trim(front_text)) > 0),
    CONSTRAINT ck_flashcards_back CHECK (length(trim(back_text)) > 0),
    CONSTRAINT ck_flashcards_ease CHECK (ease_factor >= 1.3)
);
CREATE INDEX IF NOT EXISTS idx_flashcards_deck_next_review ON flashcards (deck_id, next_review_at);
CREATE INDEX IF NOT EXISTS idx_flashcards_source_doc ON flashcards (source_document_id);

-- 15. flashcard_review_logs
CREATE TABLE IF NOT EXISTS flashcard_review_logs (
    id                     UUID PRIMARY KEY,
    flashcard_id           UUID             NOT NULL,
    user_id                UUID             NOT NULL,
    rating                 VARCHAR(16)      NOT NULL,
    previous_interval_days INTEGER          NOT NULL,
    new_interval_days      INTEGER          NOT NULL,
    previous_ease_factor   DOUBLE PRECISION NOT NULL,
    new_ease_factor        DOUBLE PRECISION NOT NULL,
    reviewed_at            TIMESTAMPTZ      NOT NULL,
    CONSTRAINT fk_flashcard_review_logs_card FOREIGN KEY (flashcard_id) REFERENCES flashcards (id) ON DELETE CASCADE,
    CONSTRAINT fk_flashcard_review_logs_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT flashcard_review_logs_rating_check CHECK (rating IN ('AGAIN', 'HARD', 'GOOD', 'EASY'))
);
CREATE INDEX IF NOT EXISTS idx_flashcard_review_logs_card ON flashcard_review_logs (flashcard_id);
CREATE INDEX IF NOT EXISTS idx_flashcard_review_logs_user_time ON flashcard_review_logs (user_id, reviewed_at);

-- 16. quizzes
CREATE TABLE IF NOT EXISTS quizzes (
    id             UUID PRIMARY KEY,
    user_id        UUID         NOT NULL,
    subject_id     UUID,
    document_id    UUID,
    title          VARCHAR(255) NOT NULL,
    difficulty     VARCHAR(20)  NOT NULL DEFAULT 'MEDIUM',
    question_count INTEGER      NOT NULL,
    page_from      INTEGER,
    page_to        INTEGER,
    model_name     VARCHAR(150) NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_quizzes_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_quizzes_subject FOREIGN KEY (subject_id) REFERENCES subjects (id) ON DELETE SET NULL,
    CONSTRAINT fk_quizzes_document FOREIGN KEY (document_id) REFERENCES documents (id) ON DELETE SET NULL,
    CONSTRAINT quizzes_difficulty_check CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    CONSTRAINT ck_quizzes_title CHECK (length(trim(title)) > 0),
    CONSTRAINT ck_quizzes_question_count CHECK (question_count >= 1)
);
CREATE INDEX IF NOT EXISTS idx_quizzes_user_created ON quizzes (user_id, created_at);
CREATE INDEX IF NOT EXISTS idx_quizzes_document ON quizzes (document_id);
CREATE INDEX IF NOT EXISTS idx_quizzes_subject ON quizzes (subject_id);

-- 17. quiz_questions
CREATE TABLE IF NOT EXISTS quiz_questions (
    id                   UUID PRIMARY KEY,
    quiz_id              UUID         NOT NULL,
    question_order       INTEGER      NOT NULL,
    question_type        VARCHAR(20)  NOT NULL DEFAULT 'MCQ',
    question_text        TEXT         NOT NULL,
    options_json         TEXT         NOT NULL,
    correct_option_index INTEGER      NOT NULL,
    explanation          TEXT         NOT NULL,
    source_document_id   UUID,
    source_document_name VARCHAR(255),
    source_page_number   INTEGER,
    source_excerpt       TEXT,
    CONSTRAINT uk_quiz_questions_order UNIQUE (quiz_id, question_order),
    CONSTRAINT fk_quiz_questions_quiz FOREIGN KEY (quiz_id) REFERENCES quizzes (id) ON DELETE CASCADE,
    CONSTRAINT fk_quiz_questions_source_doc FOREIGN KEY (source_document_id) REFERENCES documents (id) ON DELETE SET NULL,
    CONSTRAINT quiz_questions_question_type_check CHECK (question_type IN ('MCQ', 'TRUE_FALSE')),
    CONSTRAINT ck_quiz_questions_order CHECK (question_order >= 1),
    CONSTRAINT ck_quiz_questions_correct_index CHECK (correct_option_index >= 0)
);
CREATE INDEX IF NOT EXISTS idx_quiz_questions_quiz ON quiz_questions (quiz_id);

-- 18. quiz_attempts
CREATE TABLE IF NOT EXISTS quiz_attempts (
    id               UUID PRIMARY KEY,
    quiz_id          UUID             NOT NULL,
    user_id          UUID             NOT NULL,
    score            DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    total_questions  INTEGER          NOT NULL,
    correct_count    INTEGER          NOT NULL DEFAULT 0,
    duration_seconds INTEGER          NOT NULL DEFAULT 0,
    status           VARCHAR(20)      NOT NULL DEFAULT 'IN_PROGRESS',
    started_at       TIMESTAMPTZ      NOT NULL,
    completed_at     TIMESTAMPTZ,
    CONSTRAINT fk_quiz_attempts_quiz FOREIGN KEY (quiz_id) REFERENCES quizzes (id) ON DELETE CASCADE,
    CONSTRAINT fk_quiz_attempts_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT quiz_attempts_status_check CHECK (status IN ('IN_PROGRESS', 'COMPLETED'))
);
CREATE INDEX IF NOT EXISTS idx_quiz_attempts_quiz_user ON quiz_attempts (quiz_id, user_id);
CREATE INDEX IF NOT EXISTS idx_quiz_attempts_user_started ON quiz_attempts (user_id, started_at);

-- 19. quiz_attempt_answers
CREATE TABLE IF NOT EXISTS quiz_attempt_answers (
    id                    UUID PRIMARY KEY,
    attempt_id            UUID        NOT NULL,
    question_id           UUID        NOT NULL,
    selected_option_index INTEGER,
    is_correct            BOOLEAN     NOT NULL DEFAULT FALSE,
    answered_at           TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_quiz_attempt_answers_question UNIQUE (attempt_id, question_id),
    CONSTRAINT fk_quiz_attempt_answers_attempt FOREIGN KEY (attempt_id) REFERENCES quiz_attempts (id) ON DELETE CASCADE,
    CONSTRAINT fk_quiz_attempt_answers_question FOREIGN KEY (question_id) REFERENCES quiz_questions (id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_quiz_attempt_answers_attempt ON quiz_attempt_answers (attempt_id);
CREATE INDEX IF NOT EXISTS idx_quiz_attempt_answers_question ON quiz_attempt_answers (question_id);

-- 20. daily_study_stats
CREATE TABLE IF NOT EXISTS daily_study_stats (
    id                  UUID PRIMARY KEY,
    user_id             UUID        NOT NULL,
    study_date          DATE        NOT NULL,
    total_seconds       INTEGER     NOT NULL DEFAULT 0,
    reading_updates     INTEGER     NOT NULL DEFAULT 0,
    flashcards_reviewed INTEGER     NOT NULL DEFAULT 0,
    quizzes_completed   INTEGER     NOT NULL DEFAULT 0,
    updated_at          TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_daily_study_stats_user_date UNIQUE (user_id, study_date),
    CONSTRAINT fk_daily_study_stats_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_daily_study_stats_non_negative CHECK (
        total_seconds >= 0 AND reading_updates >= 0 AND flashcards_reviewed >= 0 AND quizzes_completed >= 0
    )
);
CREATE INDEX IF NOT EXISTS idx_daily_study_stats_user_date ON daily_study_stats (user_id, study_date);
