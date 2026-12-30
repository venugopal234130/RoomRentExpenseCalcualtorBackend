ALTER TABLE group_invitations
    ADD COLUMN IF NOT EXISTS invited_mobile VARCHAR(20);

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'group_invitations'
          AND column_name = 'invited_phone_number'
    ) THEN
        EXECUTE $sql$
            UPDATE group_invitations
            SET invited_mobile = btrim(invited_phone_number::text)
            WHERE invited_mobile IS NULL
              AND NULLIF(btrim(invited_phone_number::text), '') IS NOT NULL
              AND length(btrim(invited_phone_number::text)) <= 20
        $sql$;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'group_invitations'
          AND column_name = 'invited_phone'
    ) THEN
        EXECUTE $sql$
            UPDATE group_invitations
            SET invited_mobile = btrim(invited_phone::text)
            WHERE invited_mobile IS NULL
              AND NULLIF(btrim(invited_phone::text), '') IS NOT NULL
              AND length(btrim(invited_phone::text)) <= 20
        $sql$;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'group_invitations'
          AND column_name = 'invited_email'
    ) THEN
        EXECUTE $sql$
            UPDATE group_invitations
            SET invited_mobile = btrim(invited_email::text)
            WHERE invited_mobile IS NULL
              AND btrim(invited_email::text) ~ '^\+[1-9][0-9]{7,14}$'
        $sql$;
    END IF;
END $$;

UPDATE group_invitations
SET status = 'EXPIRED'
WHERE status = 'PENDING'
  AND (invited_mobile IS NULL OR btrim(invited_mobile) = '');

UPDATE group_invitations
SET invited_mobile = ''
WHERE invited_mobile IS NULL;

ALTER TABLE group_invitations
    ALTER COLUMN invited_mobile SET NOT NULL;

DROP INDEX IF EXISTS idx_group_invitations_mobile_status;
CREATE INDEX idx_group_invitations_mobile_status
    ON group_invitations (invited_mobile, status);
