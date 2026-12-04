package de.frauas.girokonto.config;

import de.frauas.girokonto.sim.SimClock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.time.Clock;

@Configuration
public class ClockConfig {

    // Eine zentrale Uhr für alle: die Simulationsuhr (echte Zeit + vorgespulte Tage, siehe SimClock)
    @Bean
    @Primary
    public SimClock clock() {
        return new SimClock(Clock.systemUTC());
    }

    // Echte Zeit, nur für die Anmeldung (Token-Ablauf). Sonst wären nach "Monat vorspulen"
    // alle Nutzer abgemeldet, weil ihre Tokens in der Simulationszeit abgelaufen wären.
    @Bean
    public Clock realClock() {
        return Clock.systemUTC();
    }
}
