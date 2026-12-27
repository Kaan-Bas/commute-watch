CREATE TABLE commutewatch.users (
    id uuid PRIMARY KEY,
    first_name varchar(80) NOT NULL CHECK (btrim(first_name) <> ''),
    last_name varchar(80) NOT NULL CHECK (btrim(last_name) <> ''),
    email varchar(254) NOT NULL UNIQUE CHECK (email = lower(btrim(email)) AND email <> ''),
    password_hash varchar(255) NOT NULL,
    role varchar(16) NOT NULL CHECK (role IN ('USER', 'ADMIN')),
    status varchar(16) NOT NULL CHECK (status IN ('ACTIVE', 'DISABLED')),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL
);
