package de.frauas.girokonto.config;

import de.frauas.girokonto.loan.LoanProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({SecurityProperties.Mail.class, SecurityProperties.Login.class,
        SecurityProperties.Token.class, SecurityProperties.Card.class,
        SecurityProperties.Transfer.class, LoanProperties.class})
public class PropertiesConfig {
}
