CREATE TABLE record_attachment (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    record_type VARCHAR(12) NOT NULL CHECK (record_type IN ('MACHINE','SERVICE','EXPENSE','LOGO')),
    record_id BIGINT NOT NULL CHECK (record_id > 0),
    media_type VARCHAR(32) NOT NULL CHECK (media_type IN ('image/png','application/pdf')),
    data BYTEA NOT NULL CHECK (octet_length(data) BETWEEN 1 AND 6291456),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX attachment_record_idx ON record_attachment(record_type, record_id, id DESC);

CREATE TABLE message_template (
    kind VARCHAR(25) NOT NULL,
    locale VARCHAR(2) NOT NULL CHECK (locale IN ('en','gu')),
    body VARCHAR(700) NOT NULL,
    PRIMARY KEY (kind, locale)
);
INSERT INTO message_template (kind, locale, body) VALUES
    ('RENT_DUE','en','Hello {customer}, your AquaRent bill {reference} has {amount} due on {date}.'),
    ('RENT_DUE','gu','નમસ્તે {customer}, તમારા બિલ {reference} માટે {amount} ની ચુકવણી {date} સુધી કરશો.'),
    ('RENT_OVERDUE','en','Hello {customer}, the payment of {amount} for bill {reference} was due on {date}. Please contact us if you have a question.'),
    ('RENT_OVERDUE','gu','નમસ્તે {customer}, બિલ {reference} માટે {amount} ની ચુકવણીની તારીખ {date} હતી. પ્રશ્ન હોય તો અમારો સંપર્ક કરશો.'),
    ('PAYMENT_CONFIRMATION','en','Hello {customer}, we received {amount}. Your receipt number is {reference}. Thank you.'),
    ('PAYMENT_CONFIRMATION','gu','નમસ્તે {customer}, અમને {amount} મળ્યા છે. તમારી રસીદનો નંબર {reference} છે. આભાર.'),
    ('SERVICE_REMINDER','en','Hello {customer}, we are planning RO service {reference} on {date}. Please let us know if this suits you.'),
    ('SERVICE_REMINDER','gu','નમસ્તે {customer}, RO સર્વિસ {reference} ની તારીખ {date} છે. આ તારીખ અનુકૂળ હોય તો જણાવશો.'),
    ('SERVICE_COMPLETION','en','Hello {customer}, RO service {reference} was completed on {date}.'),
    ('SERVICE_COMPLETION','gu','નમસ્તે {customer}, RO સર્વિસ {reference} તારીખ {date} ના રોજ પૂર્ણ થઈ.'),
    ('RENTAL_CANCELLATION','en','Hello {customer}, rental agreement {reference} ended on {date}. Please contact us if you have any questions about the settlement.'),
    ('RENTAL_CANCELLATION','gu','નમસ્તે {customer}, ભાડા કરાર {reference} તારીખ {date} ના રોજ સમાપ્ત થયો. હિસાબ અંગે પ્રશ્ન હોય તો અમારો સંપર્ક કરશો.');

ALTER TABLE business_settings
    ADD COLUMN rent_reminders BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN service_reminders BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN stock_reminders BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN complaint_reminders BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE backup_event (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    status VARCHAR(12) NOT NULL CHECK (status IN ('SUCCESS','FAILED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
