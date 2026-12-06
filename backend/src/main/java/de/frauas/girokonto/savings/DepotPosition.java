package de.frauas.girokonto.savings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;

// Fondsanteile eines Sparplans, eine Zeile je Plan und Fonds
@Entity
@Table(name = "depot_position")
@IdClass(DepotPosition.Key.class)
public class DepotPosition {

    public record Key(Long planId, String fundCode) implements Serializable {
        public Key() {
            this(null, null);
        }
    }

    @Id
    @Column(name = "plan_id")
    private Long planId;

    @Id
    @Column(name = "fund_code")
    private String fundCode;

    @Column(nullable = false, precision = 18, scale = 6)
    private BigDecimal units = BigDecimal.ZERO;

    @Column(name = "invested_cents", nullable = false)
    private long investedCents;

    protected DepotPosition() {
        // für JPA
    }

    public DepotPosition(Long planId, String fundCode) {
        this.planId = planId;
        this.fundCode = fundCode;
    }

    public Long getPlanId() { return planId; }
    public String getFundCode() { return fundCode; }
    public BigDecimal getUnits() { return units; }
    public long getInvestedCents() { return investedCents; }

    // Kauf: Anteile = Betrag / Kurs, auf 4 Nachkommastellen gerundet
    public BigDecimal buy(long cents, long priceCents) {
        BigDecimal bought = BigDecimal.valueOf(cents).divide(BigDecimal.valueOf(priceCents), 4, RoundingMode.HALF_UP);
        units = units.add(bought);
        investedCents += cents;
        return bought;
    }

    // Wert = Anteile × Kurs, auf Cent gerundet
    public long valueCents(long priceCents) {
        return units.multiply(BigDecimal.valueOf(priceCents)).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    // Verkauf beim Auflösen: alles raus
    public void sellAll() {
        units = BigDecimal.ZERO;
        investedCents = 0;
    }
}
