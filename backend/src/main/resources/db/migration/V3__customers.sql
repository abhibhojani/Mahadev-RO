CREATE TABLE customer (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code VARCHAR(32) GENERATED ALWAYS AS ('CUS-' || lpad(id::text, greatest(4, length(id::text)), '0')) STORED UNIQUE,
    full_name VARCHAR(120) NOT NULL CHECK (btrim(full_name) <> ''),
    mobile VARCHAR(14) NOT NULL,
    alternate_mobile VARCHAR(14) NOT NULL DEFAULT '',
    house VARCHAR(60) NOT NULL DEFAULT '',
    building VARCHAR(120) NOT NULL DEFAULT '',
    street VARCHAR(160) NOT NULL DEFAULT '',
    area VARCHAR(100) NOT NULL DEFAULT '',
    city VARCHAR(100) NOT NULL DEFAULT '',
    pin_code VARCHAR(6) NOT NULL DEFAULT '',
    notes VARCHAR(1000) NOT NULL DEFAULT '',
    registration_date DATE NOT NULL,
    status VARCHAR(12) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE', 'ARCHIVED'))
);

CREATE INDEX customer_recent_idx ON customer (id DESC);
