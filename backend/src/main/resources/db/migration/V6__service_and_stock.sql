CREATE TABLE service_record (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id BIGINT NOT NULL REFERENCES customer,
    machine_id BIGINT NOT NULL REFERENCES machine,
    category VARCHAR(30) NOT NULL,
    scheduled_on DATE NOT NULL,
    completed_on DATE,
    status VARCHAR(15) NOT NULL DEFAULT 'SCHEDULED' CHECK (status IN ('PENDING','SCHEDULED','IN_PROGRESS','COMPLETED','CANCELLED')),
    expense NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (expense >= 0),
    customer_charge NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (customer_charge >= 0),
    tds_before INTEGER CHECK (tds_before >= 0),
    tds_after INTEGER CHECK (tds_after >= 0),
    notes VARCHAR(1000) NOT NULL DEFAULT '',
    next_service_on DATE,
    completion_key UUID UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((status = 'COMPLETED') = (completed_on IS NOT NULL)),
    CHECK (next_service_on IS NULL OR completed_on IS NULL OR next_service_on > completed_on)
);
CREATE INDEX service_status_date ON service_record(status, scheduled_on);
CREATE INDEX service_machine_idx ON service_record(machine_id, id DESC);
CREATE INDEX service_customer_idx ON service_record(customer_id, id DESC);

CREATE TABLE complaint (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id BIGINT NOT NULL REFERENCES customer,
    machine_id BIGINT NOT NULL REFERENCES machine,
    category VARCHAR(30) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    reported_on DATE NOT NULL,
    priority VARCHAR(8) NOT NULL CHECK (priority IN ('LOW','NORMAL','HIGH','URGENT')),
    status VARCHAR(15) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','IN_PROGRESS','RESOLVED')),
    resolution VARCHAR(1000) NOT NULL DEFAULT '',
    resolved_on DATE,
    service_id BIGINT UNIQUE REFERENCES service_record,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((status = 'RESOLVED') = (resolved_on IS NOT NULL))
);
CREATE INDEX complaint_status_date ON complaint(status, reported_on);

CREATE TABLE spare_part (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code VARCHAR(32) GENERATED ALWAYS AS ('PART-' || lpad(id::text, greatest(4, length(id::text)), '0')) STORED UNIQUE,
    name VARCHAR(120) NOT NULL,
    category VARCHAR(30) NOT NULL,
    quantity INTEGER NOT NULL DEFAULT 0 CHECK (quantity >= 0),
    unit VARCHAR(24) NOT NULL,
    unit_cost NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (unit_cost >= 0),
    minimum_quantity INTEGER NOT NULL CHECK (minimum_quantity >= 0),
    supplier VARCHAR(160) NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE stock_transaction (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    part_id BIGINT NOT NULL REFERENCES spare_part,
    service_id BIGINT REFERENCES service_record,
    entry_type VARCHAR(12) NOT NULL CHECK (entry_type IN ('PURCHASE','USAGE','DAMAGE','CORRECTION')),
    quantity INTEGER NOT NULL CHECK (quantity <> 0),
    unit_cost NUMERIC(12,2) NOT NULL CHECK (unit_cost >= 0),
    occurred_on DATE NOT NULL,
    reason VARCHAR(500) NOT NULL,
    idempotency_key UUID UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (entry_type <> 'PURCHASE' OR quantity > 0),
    CHECK (entry_type NOT IN ('USAGE','DAMAGE') OR quantity < 0),
    UNIQUE (service_id, part_id)
);
CREATE INDEX stock_part_date ON stock_transaction(part_id, occurred_on, id);

CREATE TABLE expense_category (
    code VARCHAR(32) PRIMARY KEY,
    capital BOOLEAN NOT NULL
);
INSERT INTO expense_category(code, capital) VALUES
    ('MACHINE_PURCHASE', true), ('FILTERS', false), ('PARTS', false), ('REPAIR', false),
    ('INSTALLATION', false), ('TRANSPORT', false), ('FUEL', false), ('EQUIPMENT', true),
    ('MARKETING', false), ('OTHER', false);

CREATE TABLE expense (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    category VARCHAR(32) NOT NULL REFERENCES expense_category,
    amount NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    occurred_on DATE NOT NULL,
    description VARCHAR(500) NOT NULL,
    machine_id BIGINT REFERENCES machine,
    service_id BIGINT UNIQUE REFERENCES service_record,
    stock_transaction_id BIGINT UNIQUE REFERENCES stock_transaction,
    supplier VARCHAR(160) NOT NULL DEFAULT '',
    idempotency_key UUID UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (service_id IS NULL OR stock_transaction_id IS NULL)
);
CREATE INDEX expense_date_category ON expense(occurred_on, category);

CREATE TABLE expense_revision (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    expense_id BIGINT NOT NULL REFERENCES expense,
    previous_data JSONB NOT NULL,
    reason VARCHAR(500) NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE notification_read (
    notification_key VARCHAR(70) PRIMARY KEY,
    read_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
