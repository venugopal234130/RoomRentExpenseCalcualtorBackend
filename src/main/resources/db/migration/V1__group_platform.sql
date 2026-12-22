CREATE TABLE IF NOT EXISTS app_users (
    phone_number VARCHAR(20) PRIMARY KEY,
    role VARCHAR(16) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    last_login_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS otp_challenges (
    id BIGSERIAL PRIMARY KEY,
    phone_number VARCHAR(20) NOT NULL,
    otp_hash TEXT NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    failed_attempts INTEGER NOT NULL DEFAULT 0,
    consumed BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE IF NOT EXISTS expenses (
    id UUID PRIMARY KEY,
    owner_phone VARCHAR(20) NOT NULL,
    category VARCHAR(40) NOT NULL,
    title VARCHAR(80) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    expense_date DATE NOT NULL,
    paid_by VARCHAR(50) NOT NULL,
    split_among INTEGER NOT NULL,
    payment_mode VARCHAR(30) NOT NULL,
    status VARCHAR(30) NOT NULL,
    notes VARCHAR(300) NOT NULL DEFAULT '',
    receipt_name VARCHAR(255),
    receipt_size BIGINT,
    receipt_type VARCHAR(100),
    receipt_data BYTEA,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS shared_receipts (
    id UUID PRIMARY KEY,
    sender_phone VARCHAR(20) NOT NULL,
    recipient_phone VARCHAR(20) NOT NULL,
    total_amount NUMERIC(12, 2) NOT NULL,
    split_share_amount NUMERIC(12, 2) NOT NULL,
    expense_count INTEGER NOT NULL,
    note VARCHAR(200) NOT NULL DEFAULT '',
    file_name VARCHAR(160) NOT NULL,
    pdf_data BYTEA NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

ALTER TABLE app_users ADD COLUMN IF NOT EXISTS id UUID;
UPDATE app_users SET id = gen_random_uuid() WHERE id IS NULL;
ALTER TABLE app_users ALTER COLUMN id SET DEFAULT gen_random_uuid();
ALTER TABLE app_users ALTER COLUMN id SET NOT NULL;
DO $$
DECLARE
    app_users_primary_key TEXT;
BEGIN
    SELECT conname
    INTO app_users_primary_key
    FROM pg_constraint
    WHERE conrelid = 'app_users'::regclass AND contype = 'p';

    IF app_users_primary_key IS NOT NULL THEN
        EXECUTE format('ALTER TABLE app_users DROP CONSTRAINT %I', app_users_primary_key);
    END IF;

    ALTER TABLE app_users ADD CONSTRAINT app_users_pkey PRIMARY KEY (id);
END $$;
CREATE UNIQUE INDEX IF NOT EXISTS uq_app_users_phone_number ON app_users (phone_number);

CREATE TABLE IF NOT EXISTS expense_groups (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(500) NOT NULL DEFAULT '',
    group_type VARCHAR(16) NOT NULL,
    address VARCHAR(300),
    created_by UUID,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_groups_creator FOREIGN KEY (created_by) REFERENCES app_users (id)
);
ALTER TABLE expense_groups
    ADD COLUMN IF NOT EXISTS description VARCHAR(500) NOT NULL DEFAULT '';
ALTER TABLE expense_groups
    ADD COLUMN IF NOT EXISTS address VARCHAR(300);
ALTER TABLE expense_groups
    ADD COLUMN IF NOT EXISTS created_by UUID;
ALTER TABLE expense_groups
    ADD COLUMN IF NOT EXISTS status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE expense_groups
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'expense_groups'
          AND column_name = 'created_by_phone'
    ) THEN
        EXECUTE 'ALTER TABLE expense_groups ALTER COLUMN created_by_phone SET DEFAULT ' || quote_literal('');
        EXECUTE $sql$
            UPDATE expense_groups AS g
            SET created_by = u.id
            FROM app_users AS u
            WHERE g.created_by IS NULL
              AND g.created_by_phone = u.phone_number
        $sql$;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'expense_groups'
          AND column_name = 'member_phones'
    ) THEN
        EXECUTE 'ALTER TABLE expense_groups ALTER COLUMN member_phones SET DEFAULT ' || quote_literal('');
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS group_members (
    id UUID PRIMARY KEY,
    group_id UUID NOT NULL REFERENCES expense_groups (id),
    user_id UUID NOT NULL REFERENCES app_users (id),
    role VARCHAR(16) NOT NULL,
    membership_status VARCHAR(16) NOT NULL,
    joined_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_group_member UNIQUE (group_id, user_id)
);

INSERT INTO group_members (
    id, group_id, user_id, role, membership_status, joined_at, created_at
)
SELECT
    gen_random_uuid(), g.id, g.created_by, 'ADMIN', 'ACTIVE', g.created_at, g.created_at
FROM expense_groups AS g
WHERE g.created_by IS NOT NULL
ON CONFLICT (group_id, user_id) DO NOTHING;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'expense_groups'
          AND column_name = 'member_phones'
    ) THEN
        EXECUTE $sql$
            INSERT INTO group_members (
                id, group_id, user_id, role, membership_status, joined_at, created_at
            )
            SELECT
                gen_random_uuid(),
                g.id,
                u.id,
                CASE WHEN u.id = g.created_by THEN 'ADMIN' ELSE 'MEMBER' END,
                'ACTIVE',
                g.created_at,
                g.created_at
            FROM expense_groups AS g
            CROSS JOIN LATERAL regexp_split_to_table(g.member_phones, '[,;]') AS member_phone(phone)
            JOIN app_users AS u ON u.phone_number = btrim(member_phone.phone, ' []"')
            WHERE btrim(member_phone.phone, ' []"') <> ''
            ON CONFLICT (group_id, user_id) DO NOTHING
        $sql$;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS group_invitations (
    id UUID PRIMARY KEY,
    group_id UUID NOT NULL REFERENCES expense_groups (id),
    invited_by UUID NOT NULL REFERENCES app_users (id),
    invited_mobile VARCHAR(20) NOT NULL,
    invitation_token_hash VARCHAR(64) NOT NULL UNIQUE,
    status VARCHAR(16) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    accepted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL
);

ALTER TABLE expenses ADD COLUMN IF NOT EXISTS group_id UUID;
ALTER TABLE expenses ADD COLUMN IF NOT EXISTS created_by_user_id UUID;
ALTER TABLE expenses ADD COLUMN IF NOT EXISTS paid_by_user_id UUID;
ALTER TABLE expenses ADD COLUMN IF NOT EXISTS split_type VARCHAR(16);

ALTER TABLE shared_receipts ADD COLUMN IF NOT EXISTS group_id UUID;

DO $$
DECLARE
    legacy_group_id CONSTANT UUID := '00000000-0000-0000-0000-000000000001';
    legacy_creator UUID;
BEGIN
    IF EXISTS (SELECT 1 FROM app_users) OR
       EXISTS (SELECT 1 FROM expenses) OR
       EXISTS (SELECT 1 FROM shared_receipts) THEN
        SELECT id
        INTO legacy_creator
        FROM app_users
        ORDER BY CASE WHEN role = 'ADMIN' THEN 0 ELSE 1 END, created_at
        LIMIT 1;

        INSERT INTO expense_groups (
            id, name, description, group_type, address, created_by, status, created_at, updated_at
        )
        VALUES (
            legacy_group_id, 'Legacy Flat',
            'Migrated expenses from the original single-flat FlatWallet workspace.',
            'FLAT', NULL, legacy_creator, 'ACTIVE', NOW(), NOW()
        )
        ON CONFLICT (id) DO NOTHING;

        INSERT INTO group_members (
            id, group_id, user_id, role, membership_status, joined_at, created_at
        )
        SELECT
            gen_random_uuid(), legacy_group_id, id,
            CASE WHEN role = 'ADMIN' THEN 'ADMIN' ELSE 'MEMBER' END,
            'ACTIVE', created_at, NOW()
        FROM app_users
        ON CONFLICT (group_id, user_id) DO NOTHING;

        UPDATE expenses e
        SET group_id = legacy_group_id,
            created_by_user_id = u.id,
            split_type = 'LEGACY'
        FROM app_users u
        WHERE e.owner_phone = u.phone_number
          AND e.group_id IS NULL;

        UPDATE expenses
        SET group_id = legacy_group_id,
            split_type = 'LEGACY'
        WHERE group_id IS NULL;

        UPDATE shared_receipts
        SET group_id = legacy_group_id
        WHERE group_id IS NULL;
    END IF;
END $$;

ALTER TABLE expenses ALTER COLUMN group_id SET NOT NULL;
ALTER TABLE expenses ALTER COLUMN split_type SET DEFAULT 'EQUAL';
ALTER TABLE expenses ALTER COLUMN split_type SET NOT NULL;
ALTER TABLE expenses
    ADD CONSTRAINT fk_expenses_group FOREIGN KEY (group_id) REFERENCES expense_groups (id);
ALTER TABLE expenses
    ADD CONSTRAINT fk_expenses_creator FOREIGN KEY (created_by_user_id) REFERENCES app_users (id);
ALTER TABLE expenses
    ADD CONSTRAINT fk_expenses_payer FOREIGN KEY (paid_by_user_id) REFERENCES app_users (id);
ALTER TABLE shared_receipts
    ADD CONSTRAINT fk_shared_receipts_group FOREIGN KEY (group_id) REFERENCES expense_groups (id);

CREATE TABLE IF NOT EXISTS expense_splits (
    id UUID PRIMARY KEY,
    group_id UUID NOT NULL REFERENCES expense_groups (id),
    expense_id UUID NOT NULL REFERENCES expenses (id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES app_users (id),
    share_amount NUMERIC(12, 2) NOT NULL CHECK (share_amount >= 0),
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_expense_split_user UNIQUE (expense_id, user_id)
);

CREATE TABLE IF NOT EXISTS settlements (
    id UUID PRIMARY KEY,
    group_id UUID NOT NULL REFERENCES expense_groups (id),
    paid_by UUID NOT NULL REFERENCES app_users (id),
    paid_to UUID NOT NULL REFERENCES app_users (id),
    amount NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    description VARCHAR(300) NOT NULL DEFAULT '',
    status VARCHAR(16) NOT NULL,
    settled_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_settlement_distinct_members CHECK (paid_by <> paid_to)
);

CREATE INDEX IF NOT EXISTS idx_otp_phone ON otp_challenges (phone_number);
CREATE INDEX IF NOT EXISTS idx_expenses_owner_phone ON expenses (owner_phone);
CREATE INDEX IF NOT EXISTS idx_expenses_group_date ON expenses (group_id, expense_date DESC, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_group_members_user_status ON group_members (user_id, membership_status);
CREATE INDEX IF NOT EXISTS idx_group_invitations_mobile_status ON group_invitations (invited_mobile, status);
CREATE INDEX IF NOT EXISTS idx_expense_splits_group_user ON expense_splits (group_id, user_id);
CREATE INDEX IF NOT EXISTS idx_settlements_group_status ON settlements (group_id, status);
CREATE INDEX IF NOT EXISTS idx_shared_receipts_recipient ON shared_receipts (recipient_phone);
CREATE INDEX IF NOT EXISTS idx_shared_receipts_group ON shared_receipts (group_id);
