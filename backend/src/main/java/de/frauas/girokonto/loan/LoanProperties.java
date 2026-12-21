package de.frauas.girokonto.loan;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

// app.loan in application.yml: Zinssatz (% p. a.) und Name der Bank auf dem Angebot
@ConfigurationProperties(prefix = "app.loan")
public record LoanProperties(BigDecimal interestRate, String bankName) {
}
