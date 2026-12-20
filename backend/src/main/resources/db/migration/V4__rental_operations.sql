ALTER TABLE customer ADD COLUMN maps_link VARCHAR(500) NOT NULL DEFAULT '';

CREATE TABLE machine (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code VARCHAR(32) GENERATED ALWAYS AS ('RO-' || lpad(id::text, greatest(4, length(id::text)), '0')) STORED UNIQUE,
    brand VARCHAR(100) NOT NULL,
    model VARCHAR(100) NOT NULL,
    serial_number VARCHAR(100),
    purchase_date DATE,
    purchase_price NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (purchase_price >= 0),
    condition VARCHAR(120) NOT NULL DEFAULT '',
    status VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE' CHECK (status IN ('AVAILABLE','RENTED','MAINTENANCE','DAMAGED','RETIRED')),
    notes VARCHAR(1000) NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX machine_serial_unique ON machine (lower(serial_number)) WHERE serial_number IS NOT NULL;
CREATE INDEX machine_status_idx ON machine (status);

CREATE TABLE rental_agreement (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code VARCHAR(32) GENERATED ALWAYS AS ('AGR-' || lpad(id::text, greatest(4, length(id::text)), '0')) STORED UNIQUE,
    customer_id BIGINT NOT NULL REFERENCES customer,
    machine_id BIGINT NOT NULL REFERENCES machine,
    installation_date DATE NOT NULL,
    start_date DATE NOT NULL CHECK (start_date >= installation_date),
    monthly_rent NUMERIC(12,2) NOT NULL CHECK (monthly_rent > 0),
    security_deposit NUMERIC(12,2) NOT NULL CHECK (security_deposit >= 0),
    billing_model VARCHAR(12) NOT NULL CHECK (billing_model IN ('CALENDAR','ANNIVERSARY')),
    billing_day SMALLINT NOT NULL CHECK (billing_day BETWEEN 1 AND 31),
    due_days SMALLINT NOT NULL CHECK (due_days BETWEEN 0 AND 60),
    month_end_rule VARCHAR(12) NOT NULL DEFAULT 'CLAMP' CHECK (month_end_rule IN ('CLAMP','NEXT_MONTH')),
    prorate BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(12) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','SUSPENDED','TERMINATED')),
    cancellation_date DATE,
    cancellation_reason VARCHAR(500),
    notes VARCHAR(1000) NOT NULL DEFAULT '',
    creation_key UUID UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((status = 'TERMINATED') = (cancellation_date IS NOT NULL AND cancellation_reason IS NOT NULL)),
    CHECK (cancellation_date IS NULL OR cancellation_date >= start_date)
);
CREATE UNIQUE INDEX one_open_rental_per_machine ON rental_agreement (machine_id) WHERE status IN ('ACTIVE','SUSPENDED');
CREATE INDEX rental_customer_idx ON rental_agreement (customer_id, id DESC);

CREATE TABLE rental_pause (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    rental_id BIGINT NOT NULL REFERENCES rental_agreement,
    starts DATE NOT NULL,
    ends DATE CHECK (ends >= starts)
);
CREATE UNIQUE INDEX one_open_pause_per_rental ON rental_pause (rental_id) WHERE ends IS NULL;

CREATE TABLE deposit_transaction (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    rental_id BIGINT NOT NULL REFERENCES rental_agreement,
    entry_type VARCHAR(12) NOT NULL CHECK (entry_type IN ('COLLECTED','REFUNDED','DEDUCTION')),
    amount NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    occurred_on DATE NOT NULL,
    reason VARCHAR(500) NOT NULL,
    idempotency_key UUID NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX deposit_rental_idx ON deposit_transaction (rental_id, id);

CREATE TABLE audit_event (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor VARCHAR(80) NOT NULL,
    event_type VARCHAR(48) NOT NULL,
    record_type VARCHAR(24) NOT NULL,
    record_id BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX audit_record_idx ON audit_event (record_type, record_id, id DESC);
