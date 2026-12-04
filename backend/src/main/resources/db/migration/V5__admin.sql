-- PHD Kontor – V5: Demo-Administrator (§8 Rollen: Administrator darf die Simulationszeit vorspulen)
-- Anmelden: admin@phd-kontor.de / Admin!Kontor2026 (2. Faktor: Code per Mail, in Mailpit)
-- Passwort-Hash = BCrypt (Kostenfaktor 10) von "Admin!Kontor2026". Im Betrieb Passwort sofort ändern!
INSERT INTO app_user (email, password_hash, first_name, last_name, phone, birth_date, role, email_verified_at)
VALUES ('admin@phd-kontor.de', '$2a$10$9EfzscCPecazXZJu82mRxemK5QLzxJZ/CkCyshzaRDtn4MbPexu0a',
        'Admin', 'PHD Kontor', '000000000000', DATE '1990-01-01', 'ADMIN', now())
ON CONFLICT (email) DO NOTHING;
