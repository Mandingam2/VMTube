-- Restrict authenticated role strictly to DML (SELECT, INSERT, UPDATE, DELETE) on user-owned sync tables
REVOKE TRUNCATE, REFERENCES, TRIGGER ON TABLE
    public.watch_history,
    public.video_watch_progress,
    public.local_playlists,
    public.local_playlist_items,
    public.counterpart_overrides,
    public.user_sync_state
FROM authenticated;
