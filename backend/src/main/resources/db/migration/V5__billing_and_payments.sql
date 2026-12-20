ALTER TABLE business_settings
    ADD COLUMN owner_name VARCHAR(120) NOT NULL DEFAULT '',
    ADD COLUMN mobile VARCHAR(20) NOT NULL DEFAULT '',
    ADD COLUMN email VARCHAR(160) NOT NULL DEFAULT '',
    ADD COLUMN address VARCHAR(500) NOT NULL DEFAULT '',
    ADD COLUMN upi_id VARCHAR(120) NOT NULL DEFAULT '',
    ADD COLUMN payment_instructions VARCHAR(500) NOT NULL DEFAULT '',
    ADD COLUMN invoice_footer VARCHAR(500) NOT NULL DEFAULT '',
    ADD COLUMN invoice_prefix VARCHAR(12) NOT NULL DEFAULT 'INV',
    ADD COLUMN receipt_prefix VARCHAR(12) NOT NULL DEFAULT 'RCT',
    ADD COLUMN tax_label VARCHAR(40) NOT NULL DEFAULT '',
    ADD COLUMN tax_percent NUMERIC(5,2) NOT NULL DEFAULT 0 CHECK (tax_percent BETWEEN 0 AND 100),
    ADD COLUMN default_rent NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (default_rent >= 0),
    ADD COLUMN default_deposit NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (default_deposit >= 0),
    ADD COLUMN default_billing_model VARCHAR(12) NOT NULL DEFAULT 'CALENDAR' CHECK (default_billing_model IN ('CALENDAR','ANNIVERSARY')),
    ADD COLUMN default_billing_day SMALLINT NOT NULL DEFAULT 1 CHECK (default_billing_day BETWEEN 1 AND 31),
    ADD COLUMN default_due_days SMALLINT NOT NULL DEFAULT 7 CHECK (default_due_days BETWEEN 0 AND 60),
    ADD COLUMN automatic_billing BOOLEAN NOT NULL DEFAULT TRUE;

INSERT INTO business_settings (business_name)
SELECT 'AquaRent' WHERE NOT EXISTS (SELECT 1 FROM business_settings);
CREATE UNIQUE INDEX one_business_profile ON business_settings ((true));

CREATE TABLE document_sequence (
    series VARCHAR(30) PRIMARY KEY,
    current_value BIGINT NOT NULL CHECK (current_value > 0)
);

CREATE TABLE bill (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    number VARCHAR(45) NOT NULL UNIQUE,
    rental_id BIGINT NOT NULL REFERENCES rental_agreement,
    customer_id BIGINT NOT NULL REFERENCES customer,
    period_start DATE NOT NULL,
    period_end DATE NOT NULL CHECK (period_end >= period_start),
    generated_on DATE NOT NULL,
    due_on DATE NOT NULL,
    rent NUMERIC(12,2) NOT NULL CHECK (rent >= 0),
    additional NUMERIC(12,2) NOT NULL CHECK (additional >= 0),
    discount NUMERIC(12,2) NOT NULL CHECK (discount BETWEEN 0 AND rent + additional),
    tax NUMERIC(12,2) NOT NULL CHECK (tax >= 0),
    total NUMERIC(14,2) GENERATED ALWAYS AS (rent + additional - discount + tax) STORED,
    previous_outstanding NUMERIC(16,2) NOT NULL CHECK (previous_outstanding >= 0),
    snapshot JSONB NOT NULL,
    cancelled_on DATE,
    cancellation_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (rental_id, period_start)
);
CREATE INDEX bill_customer_due ON bill(customer_id, due_on);

CREATE TABLE payment (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    number VARCHAR(45) NOT NULL UNIQUE,
    customer_id BIGINT NOT NULL REFERENCES customer,
    received_on DATE NOT NULL,
    amount NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    entry_type VARCHAR(12) NOT NULL CHECK (entry_type IN ('RECEIPT','REFUND','REVERSAL')),
    method VARCHAR(12) NOT NULL CHECK (method IN ('CASH','UPI','BANK','OTHER')),
    reference VARCHAR(120) NOT NULL DEFAULT '',
    notes VARCHAR(500) NOT NULL DEFAULT '',
    related_payment_id BIGINT REFERENCES payment,
    idempotency_key UUID NOT NULL UNIQUE,
    request_signature TEXT NOT NULL,
    snapshot JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((entry_type = 'RECEIPT') = (related_payment_id IS NULL))
);
CREATE UNIQUE INDEX one_payment_reversal ON payment(related_payment_id) WHERE entry_type = 'REVERSAL';
CREATE INDEX payment_customer_date ON payment(customer_id, received_on, id);

CREATE TABLE payment_allocation (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    payment_id BIGINT NOT NULL REFERENCES payment,
    event_payment_id BIGINT NOT NULL REFERENCES payment,
    bill_id BIGINT NOT NULL REFERENCES bill,
    amount NUMERIC(12,2) NOT NULL CHECK (amount <> 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX allocation_bill_idx ON payment_allocation(bill_id);
CREATE INDEX allocation_payment_idx ON payment_allocation(payment_id);

CREATE TABLE bill_credit (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    bill_id BIGINT NOT NULL REFERENCES bill UNIQUE,
    amount NUMERIC(14,2) NOT NULL CHECK (amount > 0),
    reason VARCHAR(120) NOT NULL,
    occurred_on DATE NOT NULL
);

CREATE VIEW bill_balance AS
SELECT b.*, coalesce(ledger.paid, 0) AS paid, coalesce(credit.amount, 0) AS credited,
    CASE WHEN cancelled_on IS NULL THEN total - coalesce(credit.amount, 0) - coalesce(ledger.paid, 0)
        ELSE 0 END AS remaining,
    CASE WHEN cancelled_on IS NOT NULL THEN 'CANCELLED'
         WHEN total = coalesce(credit.amount, 0) + coalesce(ledger.paid, 0) THEN 'PAID'
         WHEN coalesce(ledger.paid, 0) > 0 THEN 'PARTIALLY_PAID'
         ELSE 'UNPAID' END AS status
FROM bill b
LEFT JOIN (SELECT bill_id, sum(amount) AS paid FROM payment_allocation GROUP BY bill_id) ledger ON ledger.bill_id = b.id
LEFT JOIN bill_credit credit ON credit.bill_id = b.id;

CREATE VIEW receipt_balance AS
SELECT p.id, p.customer_id, p.received_on,
    p.amount - coalesce(allocated.amount, 0) - coalesce(refunds.amount, 0) AS credit,
    coalesce(refunds.amount, 0) AS refunded
FROM payment p
LEFT JOIN (SELECT payment_id, sum(amount) AS amount FROM payment_allocation GROUP BY payment_id) allocated
    ON allocated.payment_id = p.id
LEFT JOIN (SELECT related_payment_id, sum(amount) AS amount FROM payment WHERE entry_type = 'REFUND'
    GROUP BY related_payment_id) refunds ON refunds.related_payment_id = p.id
WHERE p.entry_type = 'RECEIPT'
    AND NOT EXISTS (SELECT 1 FROM payment reversal WHERE reversal.related_payment_id = p.id AND reversal.entry_type = 'REVERSAL');
