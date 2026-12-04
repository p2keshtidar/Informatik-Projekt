-- PHD Kontor – V4: E-Mail-Adresse ändern (§1 Profilverwaltung)
-- Die neue Adresse wird erst übernommen, wenn der Code bestätigt ist, der an sie geschickt wurde.
-- Bis dahin steht sie in pending_email, angemeldet wird weiter mit der alten.

ALTER TABLE app_user
    ADD COLUMN pending_email VARCHAR(255);

ALTER TABLE mail_code DROP CONSTRAINT ck_mail_code_purpose;
ALTER TABLE mail_code ADD CONSTRAINT ck_mail_code_purpose
    CHECK (purpose IN ('VERIFY_EMAIL', 'LOGIN', 'PASSWORD_RESET', 'PASSWORD_CHANGE', 'EMAIL_CHANGE'));
