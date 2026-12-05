package de.frauas.girokonto.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

// Werte aus application.yml (app.mail.*, app.login.*, app.token.*, app.card.* und app.transfer.*)
public final class SecurityProperties {

    private SecurityProperties() {
    }

    @ConfigurationProperties(prefix = "app.mail")
    public record Mail(String from, int codeMinutes, int resendSeconds, int maxAttempts, String codeSecret) {
    }

    @ConfigurationProperties(prefix = "app.login")
    public record Login(int maxFailedAttempts, int lockMinutes) {
    }

    @ConfigurationProperties(prefix = "app.token")
    public record Token(String secret, int accessMinutes, int refreshDays) {
    }

    // Schlüssel für AES-256-GCM (Kartennummer, CVC): 32 Byte als Base64
    @ConfigurationProperties(prefix = "app.card")
    public record Card(String key) {
    }

    // Überweisungen: höchstens so viel pro Tag und Konto (Cent)
    @ConfigurationProperties(prefix = "app.transfer")
    public record Transfer(long dailyLimitCents) {
    }
}
