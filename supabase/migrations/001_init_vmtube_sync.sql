-- Initial VMTube Cloud Sync & Auth schema (Free-tier Supabase Postgres)
-- Follows Supabase RLS & Postgres best practices:
-- - Every exposed public table has RLS enabled
-- - Policies target TO authenticated with (select auth.uid()) = user_id
-- - Explicit GRANT/REVOKE so anon cannot touch user data and tv_device_codes is service_role-only

CREATE TABLE IF NOT EXISTS public.watch_history (
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    media_id text NOT NULL,
    title text NOT NULL DEFAULT '',
    author text NOT NULL DEFAULT '',
    album text,
    duration_seconds bigint,
    thumbnail_url text NOT NULL DEFAULT '',
    content_mode text NOT NULL DEFAULT 'YOUTUBE',
    watched_at bigint NOT NULL DEFAULT 0,
    deleted_at bigint,
    PRIMARY KEY (user_id, media_id)
);

CREATE TABLE IF NOT EXISTS public.video_watch_progress (
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    media_id text NOT NULL,
    position_ms bigint NOT NULL DEFAULT 0,
    duration_ms bigint NOT NULL DEFAULT 0,
    completed boolean NOT NULL DEFAULT false,
    updated_at bigint NOT NULL DEFAULT 0,
    PRIMARY KEY (user_id, media_id)
);

CREATE TABLE IF NOT EXISTS public.local_playlists (
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    playlist_id text NOT NULL,
    title text NOT NULL DEFAULT '',
    created_at bigint NOT NULL DEFAULT 0,
    updated_at bigint NOT NULL DEFAULT 0,
    deleted_at bigint,
    PRIMARY KEY (user_id, playlist_id)
);

CREATE TABLE IF NOT EXISTS public.local_playlist_items (
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    playlist_id text NOT NULL,
    media_id text NOT NULL,
    position integer NOT NULL DEFAULT 0,
    title text NOT NULL DEFAULT '',
    author text NOT NULL DEFAULT '',
    album text,
    duration_seconds bigint,
    thumbnail_url text NOT NULL DEFAULT '',
    content_mode text NOT NULL DEFAULT 'YOUTUBE',
    added_at bigint NOT NULL DEFAULT 0,
    deleted_at bigint,
    PRIMARY KEY (user_id, playlist_id, media_id)
);

CREATE TABLE IF NOT EXISTS public.counterpart_overrides (
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    media_id text NOT NULL,
    audio_id text,
    audio_thumbnail_url text,
    video_id text,
    video_thumbnail_url text,
    album text,
    updated_at bigint NOT NULL DEFAULT 0,
    deleted_at bigint,
    PRIMARY KEY (user_id, media_id)
);

CREATE TABLE IF NOT EXISTS public.user_sync_state (
    user_id uuid PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    portable_settings jsonb NOT NULL DEFAULT '{}'::jsonb,
    recent_searches jsonb NOT NULL DEFAULT '[]'::jsonb,
    settings_updated_at bigint NOT NULL DEFAULT 0,
    recent_searches_updated_at bigint NOT NULL DEFAULT 0,
    history_cleared_at bigint NOT NULL DEFAULT 0,
    playback_session jsonb,
    session_updated_at bigint NOT NULL DEFAULT 0,
    session_device_id text
);

CREATE TABLE IF NOT EXISTS public.tv_device_codes (
    code text PRIMARY KEY,
    device_name text NOT NULL DEFAULT 'VMTube TV',
    status text NOT NULL DEFAULT 'pending',
    user_id uuid REFERENCES auth.users(id) ON DELETE CASCADE,
    user_email text,
    created_at timestamptz NOT NULL DEFAULT now(),
    expires_at timestamptz NOT NULL,
    approved_at timestamptz
);

CREATE INDEX IF NOT EXISTS idx_tv_device_codes_expires_at
    ON public.tv_device_codes (expires_at);

-- Enable RLS on all public tables
ALTER TABLE public.watch_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.video_watch_progress ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.local_playlists ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.local_playlist_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.counterpart_overrides ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_sync_state ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.tv_device_codes ENABLE ROW LEVEL SECURITY;

-- Restrict base grants: anon gets nothing; authenticated gets CRUD on user-owned tables only
REVOKE ALL ON TABLE public.watch_history FROM PUBLIC, anon;
REVOKE ALL ON TABLE public.video_watch_progress FROM PUBLIC, anon;
REVOKE ALL ON TABLE public.local_playlists FROM PUBLIC, anon;
REVOKE ALL ON TABLE public.local_playlist_items FROM PUBLIC, anon;
REVOKE ALL ON TABLE public.counterpart_overrides FROM PUBLIC, anon;
REVOKE ALL ON TABLE public.user_sync_state FROM PUBLIC, anon;
REVOKE ALL ON TABLE public.tv_device_codes FROM PUBLIC, anon, authenticated;

GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.watch_history TO authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.video_watch_progress TO authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.local_playlists TO authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.local_playlist_items TO authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.counterpart_overrides TO authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.user_sync_state TO authenticated;

-- Helper policies per table: explicit SELECT, INSERT, UPDATE (USING + WITH CHECK), DELETE for authenticated owner

-- watch_history
CREATE POLICY "watch_history_select_own" ON public.watch_history
    FOR SELECT TO authenticated USING ((select auth.uid()) = user_id);
CREATE POLICY "watch_history_insert_own" ON public.watch_history
    FOR INSERT TO authenticated WITH CHECK ((select auth.uid()) = user_id);
CREATE POLICY "watch_history_update_own" ON public.watch_history
    FOR UPDATE TO authenticated USING ((select auth.uid()) = user_id) WITH CHECK ((select auth.uid()) = user_id);
CREATE POLICY "watch_history_delete_own" ON public.watch_history
    FOR DELETE TO authenticated USING ((select auth.uid()) = user_id);

-- video_watch_progress
CREATE POLICY "video_watch_progress_select_own" ON public.video_watch_progress
    FOR SELECT TO authenticated USING ((select auth.uid()) = user_id);
CREATE POLICY "video_watch_progress_insert_own" ON public.video_watch_progress
    FOR INSERT TO authenticated WITH CHECK ((select auth.uid()) = user_id);
CREATE POLICY "video_watch_progress_update_own" ON public.video_watch_progress
    FOR UPDATE TO authenticated USING ((select auth.uid()) = user_id) WITH CHECK ((select auth.uid()) = user_id);
CREATE POLICY "video_watch_progress_delete_own" ON public.video_watch_progress
    FOR DELETE TO authenticated USING ((select auth.uid()) = user_id);

-- local_playlists
CREATE POLICY "local_playlists_select_own" ON public.local_playlists
    FOR SELECT TO authenticated USING ((select auth.uid()) = user_id);
CREATE POLICY "local_playlists_insert_own" ON public.local_playlists
    FOR INSERT TO authenticated WITH CHECK ((select auth.uid()) = user_id);
CREATE POLICY "local_playlists_update_own" ON public.local_playlists
    FOR UPDATE TO authenticated USING ((select auth.uid()) = user_id) WITH CHECK ((select auth.uid()) = user_id);
CREATE POLICY "local_playlists_delete_own" ON public.local_playlists
    FOR DELETE TO authenticated USING ((select auth.uid()) = user_id);

-- local_playlist_items
CREATE POLICY "local_playlist_items_select_own" ON public.local_playlist_items
    FOR SELECT TO authenticated USING ((select auth.uid()) = user_id);
CREATE POLICY "local_playlist_items_insert_own" ON public.local_playlist_items
    FOR INSERT TO authenticated WITH CHECK ((select auth.uid()) = user_id);
CREATE POLICY "local_playlist_items_update_own" ON public.local_playlist_items
    FOR UPDATE TO authenticated USING ((select auth.uid()) = user_id) WITH CHECK ((select auth.uid()) = user_id);
CREATE POLICY "local_playlist_items_delete_own" ON public.local_playlist_items
    FOR DELETE TO authenticated USING ((select auth.uid()) = user_id);

-- counterpart_overrides
CREATE POLICY "counterpart_overrides_select_own" ON public.counterpart_overrides
    FOR SELECT TO authenticated USING ((select auth.uid()) = user_id);
CREATE POLICY "counterpart_overrides_insert_own" ON public.counterpart_overrides
    FOR INSERT TO authenticated WITH CHECK ((select auth.uid()) = user_id);
CREATE POLICY "counterpart_overrides_update_own" ON public.counterpart_overrides
    FOR UPDATE TO authenticated USING ((select auth.uid()) = user_id) WITH CHECK ((select auth.uid()) = user_id);
CREATE POLICY "counterpart_overrides_delete_own" ON public.counterpart_overrides
    FOR DELETE TO authenticated USING ((select auth.uid()) = user_id);

-- user_sync_state
CREATE POLICY "user_sync_state_select_own" ON public.user_sync_state
    FOR SELECT TO authenticated USING ((select auth.uid()) = user_id);
CREATE POLICY "user_sync_state_insert_own" ON public.user_sync_state
    FOR INSERT TO authenticated WITH CHECK ((select auth.uid()) = user_id);
CREATE POLICY "user_sync_state_update_own" ON public.user_sync_state
    FOR UPDATE TO authenticated USING ((select auth.uid()) = user_id) WITH CHECK ((select auth.uid()) = user_id);
CREATE POLICY "user_sync_state_delete_own" ON public.user_sync_state
    FOR DELETE TO authenticated USING ((select auth.uid()) = user_id);
