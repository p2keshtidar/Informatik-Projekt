package de.frauas.girokonto.savings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.io.Serializable;

// Ein Kurs je Fonds und Simulationsmonat (period = "JJJJ-MM")
@Entity
@Table(name = "fund_price")
@IdClass(FundPrice.Key.class)
public class FundPrice {

    public record Key(String fundCode, String period) implements Serializable {
        public Key() {
            this(null, null);
        }
    }

    @Id
    @Column(name = "fund_code")
    private String fundCode;

    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 7)
    private String period;

    @Column(name = "price_cents", nullable = false)
    private long priceCents;

    protected FundPrice() {
        // für JPA
    }

    public FundPrice(String fundCode, String period, long priceCents) {
        this.fundCode = fundCode;
        this.period = period;
        this.priceCents = priceCents;
    }

    public String getFundCode() { return fundCode; }
    public String getPeriod() { return period; }
    public long getPriceCents() { return priceCents; }
}
