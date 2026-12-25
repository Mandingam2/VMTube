-- Add covering index on tv_device_codes.user_id FK to satisfy Postgres advisor lint 0001
CREATE INDEX IF NOT EXISTS idx_tv_device_codes_user_id
    ON public.tv_device_codes (user_id);
