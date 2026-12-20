ALTER TABLE business_settings ALTER COLUMN business_name SET DEFAULT 'Mahadev RO';

UPDATE business_settings
SET business_name = 'Mahadev RO', updated_at = now()
WHERE business_name = 'AquaRent';

UPDATE message_template
SET body = 'Hello {customer}, your Mahadev RO bill {reference} has {amount} due on {date}.'
WHERE kind = 'RENT_DUE' AND locale = 'en'
  AND body = 'Hello {customer}, your AquaRent bill {reference} has {amount} due on {date}.';
