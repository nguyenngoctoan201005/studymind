--
-- PostgreSQL database dump
--

\restrict HbGozsl1eLREuT5ZCi4e5Ogz86Gte1syBF3u5Ghs4uaUjQgX5ESBioRSSIvvSJQ

-- Dumped from database version 17.12 (Debian 17.12-1.pgdg13+1)
-- Dumped by pg_dump version 17.12 (Debian 17.12-1.pgdg13+1)

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET transaction_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: chat_messages; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.chat_messages (
    id uuid NOT NULL,
    content text NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    message_order integer NOT NULL,
    model_name character varying(150),
    role character varying(20) NOT NULL,
    session_id uuid NOT NULL,
    CONSTRAINT chat_messages_role_check CHECK (((role)::text = ANY ((ARRAY['USER'::character varying, 'ASSISTANT'::character varying, 'SYSTEM'::character varying])::text[]))),
    CONSTRAINT ck_chat_messages_assistant_model CHECK ((((role)::text <> 'ASSISTANT'::text) OR ((model_name IS NOT NULL) AND (length(TRIM(BOTH FROM model_name)) > 0)))),
    CONSTRAINT ck_chat_messages_content CHECK ((length(TRIM(BOTH FROM content)) > 0)),
    CONSTRAINT ck_chat_messages_order CHECK ((message_order >= 1))
);


--
-- Name: chat_session_documents; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.chat_session_documents (
    document_id uuid NOT NULL,
    session_id uuid NOT NULL
);


--
-- Name: chat_sessions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.chat_sessions (
    id uuid NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    title character varying(255) NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    user_id uuid NOT NULL,
    CONSTRAINT ck_chat_sessions_title CHECK ((length(TRIM(BOTH FROM title)) > 0))
);


--
-- Name: document_summaries; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.document_summaries (
    id uuid NOT NULL,
    content text NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    model_name character varying(150) NOT NULL,
    processing_version integer NOT NULL,
    summary_type character varying(30) NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    document_id uuid NOT NULL,
    CONSTRAINT ck_document_summaries_content CHECK ((length(TRIM(BOTH FROM content)) > 0)),
    CONSTRAINT ck_document_summaries_model CHECK ((length(TRIM(BOTH FROM model_name)) > 0)),
    CONSTRAINT ck_document_summaries_version CHECK ((processing_version >= 1)),
    CONSTRAINT document_summaries_summary_type_check CHECK (((summary_type)::text = ANY ((ARRAY['SHORT'::character varying, 'DETAILED'::character varying, 'KEY_POINTS'::character varying])::text[])))
);


--
-- Name: documents; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.documents (
    id uuid NOT NULL,
    content_type character varying(100) DEFAULT 'application/pdf'::character varying NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    error_message text,
    file_name character varying(255) NOT NULL,
    file_path character varying(1024) NOT NULL,
    file_size bigint NOT NULL,
    processed_at timestamp(6) with time zone,
    processing_version integer DEFAULT 1 NOT NULL,
    status character varying(20) DEFAULT 'UPLOADED'::character varying NOT NULL,
    title character varying(255) NOT NULL,
    total_chunks integer DEFAULT 0 NOT NULL,
    total_pages integer,
    updated_at timestamp(6) with time zone NOT NULL,
    subject_id uuid,
    user_id uuid NOT NULL,
    CONSTRAINT ck_documents_file_size CHECK ((file_size > 0)),
    CONSTRAINT ck_documents_processing_version CHECK ((processing_version >= 1)),
    CONSTRAINT ck_documents_ready CHECK ((((status)::text <> 'READY'::text) OR ((total_pages IS NOT NULL) AND (total_pages > 0) AND (total_chunks > 0) AND (processed_at IS NOT NULL)))),
    CONSTRAINT ck_documents_title CHECK ((length(TRIM(BOTH FROM title)) > 0)),
    CONSTRAINT ck_documents_total_chunks CHECK ((total_chunks >= 0)),
    CONSTRAINT ck_documents_total_pages CHECK (((total_pages IS NULL) OR (total_pages > 0))),
    CONSTRAINT documents_status_check CHECK (((status)::text = ANY ((ARRAY['UPLOADED'::character varying, 'PROCESSING'::character varying, 'READY'::character varying, 'FAILED'::character varying])::text[])))
);


--
-- Name: flyway_schema_history; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.flyway_schema_history (
    installed_rank integer NOT NULL,
    version character varying(50),
    description character varying(200) NOT NULL,
    type character varying(20) NOT NULL,
    script character varying(1000) NOT NULL,
    checksum integer,
    installed_by character varying(100) NOT NULL,
    installed_on timestamp without time zone DEFAULT now() NOT NULL,
    execution_time integer NOT NULL,
    success boolean NOT NULL
);


--
-- Name: message_sources; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.message_sources (
    id uuid NOT NULL,
    document_name character varying(255) NOT NULL,
    excerpt text NOT NULL,
    page_number integer NOT NULL,
    processing_version integer NOT NULL,
    qdrant_point_id uuid NOT NULL,
    relevance_score double precision NOT NULL,
    source_order integer NOT NULL,
    document_id uuid,
    message_id uuid NOT NULL,
    CONSTRAINT ck_message_sources_document_name CHECK ((length(TRIM(BOTH FROM document_name)) > 0)),
    CONSTRAINT ck_message_sources_excerpt CHECK ((length(TRIM(BOTH FROM excerpt)) > 0)),
    CONSTRAINT ck_message_sources_order CHECK ((source_order >= 1)),
    CONSTRAINT ck_message_sources_page CHECK ((page_number >= 1)),
    CONSTRAINT ck_message_sources_score CHECK (((relevance_score >= ('-1.0'::numeric)::double precision) AND (relevance_score <= (1.0)::double precision))),
    CONSTRAINT ck_message_sources_version CHECK ((processing_version >= 1))
);


--
-- Name: refresh_tokens; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.refresh_tokens (
    id uuid NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    revoked_at timestamp(6) with time zone,
    token_hash character varying(255) NOT NULL,
    user_id uuid NOT NULL,
    CONSTRAINT ck_refresh_tokens_expiration CHECK ((expires_at > created_at)),
    CONSTRAINT ck_refresh_tokens_revocation CHECK (((revoked_at IS NULL) OR (revoked_at >= created_at)))
);


--
-- Name: subjects; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.subjects (
    id uuid NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    description text,
    name character varying(150) NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    user_id uuid NOT NULL,
    CONSTRAINT ck_subjects_name_not_blank CHECK ((length(TRIM(BOTH FROM name)) > 0))
);


--
-- Name: users; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.users (
    id uuid NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    email character varying(255) NOT NULL,
    full_name character varying(150) NOT NULL,
    is_active boolean DEFAULT true NOT NULL,
    password_hash character varying(255) NOT NULL,
    role character varying(20) DEFAULT 'USER'::character varying NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    CONSTRAINT ck_users_email_lowercase CHECK (((email)::text = lower((email)::text))),
    CONSTRAINT users_role_check CHECK (((role)::text = ANY ((ARRAY['USER'::character varying, 'ADMIN'::character varying])::text[])))
);


--
-- Name: chat_messages chat_messages_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.chat_messages
    ADD CONSTRAINT chat_messages_pkey PRIMARY KEY (id);


--
-- Name: chat_session_documents chat_session_documents_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.chat_session_documents
    ADD CONSTRAINT chat_session_documents_pkey PRIMARY KEY (document_id, session_id);


--
-- Name: chat_sessions chat_sessions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.chat_sessions
    ADD CONSTRAINT chat_sessions_pkey PRIMARY KEY (id);


--
-- Name: document_summaries document_summaries_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.document_summaries
    ADD CONSTRAINT document_summaries_pkey PRIMARY KEY (id);


--
-- Name: documents documents_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.documents
    ADD CONSTRAINT documents_pkey PRIMARY KEY (id);


--
-- Name: flyway_schema_history flyway_schema_history_pk; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.flyway_schema_history
    ADD CONSTRAINT flyway_schema_history_pk PRIMARY KEY (installed_rank);


--
-- Name: message_sources message_sources_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.message_sources
    ADD CONSTRAINT message_sources_pkey PRIMARY KEY (id);


--
-- Name: refresh_tokens refresh_tokens_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.refresh_tokens
    ADD CONSTRAINT refresh_tokens_pkey PRIMARY KEY (id);


--
-- Name: subjects subjects_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.subjects
    ADD CONSTRAINT subjects_pkey PRIMARY KEY (id);


--
-- Name: chat_messages uk_chat_messages_session_order; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.chat_messages
    ADD CONSTRAINT uk_chat_messages_session_order UNIQUE (session_id, message_order);


--
-- Name: document_summaries uk_document_summaries_type; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.document_summaries
    ADD CONSTRAINT uk_document_summaries_type UNIQUE (document_id, summary_type);


--
-- Name: documents uk_documents_file_path; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.documents
    ADD CONSTRAINT uk_documents_file_path UNIQUE (file_path);


--
-- Name: message_sources uk_message_sources_order; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.message_sources
    ADD CONSTRAINT uk_message_sources_order UNIQUE (message_id, source_order);


--
-- Name: refresh_tokens uk_refresh_tokens_token_hash; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.refresh_tokens
    ADD CONSTRAINT uk_refresh_tokens_token_hash UNIQUE (token_hash);


--
-- Name: subjects uk_subjects_user_name; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.subjects
    ADD CONSTRAINT uk_subjects_user_name UNIQUE (user_id, name);


--
-- Name: users uk_users_email; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT uk_users_email UNIQUE (email);


--
-- Name: users users_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);


--
-- Name: flyway_schema_history_s_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX flyway_schema_history_s_idx ON public.flyway_schema_history USING btree (success);


--
-- Name: idx_chat_session_documents_session; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_chat_session_documents_session ON public.chat_session_documents USING btree (session_id);


--
-- Name: idx_chat_sessions_user_updated; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_chat_sessions_user_updated ON public.chat_sessions USING btree (user_id, updated_at);


--
-- Name: idx_documents_subject_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_documents_subject_id ON public.documents USING btree (subject_id);


--
-- Name: idx_documents_user_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_documents_user_created ON public.documents USING btree (user_id, created_at);


--
-- Name: idx_documents_user_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_documents_user_status ON public.documents USING btree (user_id, status);


--
-- Name: idx_message_sources_document; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_message_sources_document ON public.message_sources USING btree (document_id);


--
-- Name: idx_refresh_tokens_expires_at; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_refresh_tokens_expires_at ON public.refresh_tokens USING btree (expires_at);


--
-- Name: idx_refresh_tokens_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_refresh_tokens_user_id ON public.refresh_tokens USING btree (user_id);


--
-- Name: chat_messages fk_chat_messages_session; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.chat_messages
    ADD CONSTRAINT fk_chat_messages_session FOREIGN KEY (session_id) REFERENCES public.chat_sessions(id) ON DELETE CASCADE;


--
-- Name: chat_session_documents fk_chat_session_documents_document; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.chat_session_documents
    ADD CONSTRAINT fk_chat_session_documents_document FOREIGN KEY (document_id) REFERENCES public.documents(id) ON DELETE CASCADE;


--
-- Name: chat_session_documents fk_chat_session_documents_session; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.chat_session_documents
    ADD CONSTRAINT fk_chat_session_documents_session FOREIGN KEY (session_id) REFERENCES public.chat_sessions(id) ON DELETE CASCADE;


--
-- Name: chat_sessions fk_chat_sessions_user; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.chat_sessions
    ADD CONSTRAINT fk_chat_sessions_user FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: document_summaries fk_document_summaries_document; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.document_summaries
    ADD CONSTRAINT fk_document_summaries_document FOREIGN KEY (document_id) REFERENCES public.documents(id) ON DELETE CASCADE;


--
-- Name: documents fk_documents_subject; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.documents
    ADD CONSTRAINT fk_documents_subject FOREIGN KEY (subject_id) REFERENCES public.subjects(id) ON DELETE SET NULL;


--
-- Name: documents fk_documents_user; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.documents
    ADD CONSTRAINT fk_documents_user FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: message_sources fk_message_sources_document; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.message_sources
    ADD CONSTRAINT fk_message_sources_document FOREIGN KEY (document_id) REFERENCES public.documents(id) ON DELETE SET NULL;


--
-- Name: message_sources fk_message_sources_message; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.message_sources
    ADD CONSTRAINT fk_message_sources_message FOREIGN KEY (message_id) REFERENCES public.chat_messages(id) ON DELETE CASCADE;


--
-- Name: refresh_tokens fk_refresh_tokens_user; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.refresh_tokens
    ADD CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: subjects fk_subjects_user; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.subjects
    ADD CONSTRAINT fk_subjects_user FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- PostgreSQL database dump complete
--

\unrestrict HbGozsl1eLREuT5ZCi4e5Ogz86Gte1syBF3u5Ghs4uaUjQgX5ESBioRSSIvvSJQ

