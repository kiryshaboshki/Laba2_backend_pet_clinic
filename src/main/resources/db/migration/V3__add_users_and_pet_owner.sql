CREATE TABLE users (
    id       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username VARCHAR(255) NOT NULL UNIQUE,
    password VARCHAR(255) NOT NULL,
    role     VARCHAR(50)  NOT NULL
);

INSERT INTO users (id, username, password, role)
VALUES ('00000000-0000-0000-0000-000000000001', 'admin', '$2a$10$fVWvOx4IIXyCZxwj2c85BuupRgrBew4kHP3uZ.vGXmxKu5KOzdmUW', 'ADMIN');

ALTER TABLE pets ADD COLUMN owner_id UUID REFERENCES users(id);

UPDATE pets SET owner_id = '00000000-0000-0000-0000-000000000001' WHERE owner_id IS NULL;

ALTER TABLE pets ALTER COLUMN owner_id SET NOT NULL;
