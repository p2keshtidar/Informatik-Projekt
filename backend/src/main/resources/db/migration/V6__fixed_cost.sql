-- FA1 Finanzanalyse: monatliche Fixkosten des Nutzers (z. B. Miete, Handy).
-- Nur Planungsdaten für Analyse, Spar-Empfehlung und Kreditprüfung (§3.4 Fixausgaben) –
-- es wird nichts automatisch abgebucht. Beim Löschen des Kontos werden sie entfernt (§1).
CREATE TABLE fixed_cost (
    id            BIGSERIAL    PRIMARY KEY,
    user_id       BIGINT       NOT NULL REFERENCES app_user (id),
    name          VARCHAR(60)  NOT NULL,
    amount_cents  BIGINT       NOT NULL CHECK (amount_cents BETWEEN 1 AND 1000000),
    category      VARCHAR(30)  NOT NULL DEFAULT 'Wohnen',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_fixed_cost_user ON fixed_cost (user_id);
