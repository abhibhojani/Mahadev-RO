ALTER TABLE bill DROP CONSTRAINT bill_rental_id_period_start_key;
CREATE UNIQUE INDEX one_live_bill_per_period ON bill(rental_id, period_start) WHERE cancelled_on IS NULL;
ALTER TABLE bill ADD COLUMN supersedes_id BIGINT UNIQUE REFERENCES bill;
ALTER TABLE bill ADD COLUMN correction_reason VARCHAR(500) NOT NULL DEFAULT '';

CREATE OR REPLACE VIEW bill_balance AS
SELECT b.id, b.number, b.rental_id, b.customer_id, b.period_start, b.period_end, b.generated_on, b.due_on,
    b.rent, b.additional, b.discount, b.tax, b.total, b.previous_outstanding, b.snapshot,
    b.cancelled_on, b.cancellation_reason, b.created_at,
    coalesce(ledger.paid, 0) AS paid, coalesce(credit.amount, 0) AS credited,
    CASE WHEN cancelled_on IS NULL THEN total - coalesce(credit.amount, 0) - coalesce(ledger.paid, 0)
        ELSE 0 END AS remaining,
    CASE WHEN cancelled_on IS NOT NULL THEN 'CANCELLED'
         WHEN total = coalesce(credit.amount, 0) + coalesce(ledger.paid, 0) THEN 'PAID'
         WHEN coalesce(ledger.paid, 0) > 0 THEN 'PARTIALLY_PAID'
         ELSE 'UNPAID' END AS status,
    b.supersedes_id, b.correction_reason
FROM bill b
LEFT JOIN (SELECT bill_id, sum(amount) AS paid FROM payment_allocation GROUP BY bill_id) ledger ON ledger.bill_id = b.id
LEFT JOIN bill_credit credit ON credit.bill_id = b.id;

ALTER TABLE machine ADD COLUMN service_interval_days INTEGER CHECK (service_interval_days BETWEEN 1 AND 3650);
