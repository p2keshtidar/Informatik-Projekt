package de.frauas.girokonto.loan;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// §3.4 Annuität ohne Datenbank
class LoanCalculatorTest {

    @Test
    void bekannteRate() {
        // 10.000 € · 6 % · 24 Monate → 443,21 € (Standard-Annuitätenformel)
        assertEquals(44_321, LoanCalculator.monthlyRate(1_000_000, new BigDecimal("6"), 24));
    }

    @Test
    void tilgungErgibtGenauDieSumme() {
        List<LoanCalculator.Installment> plan = LoanCalculator.plan(1_234_567, new BigDecimal("5.49"), 37);
        assertEquals(37, plan.size());
        assertEquals(1_234_567, plan.stream().mapToLong(LoanCalculator.Installment::principalCents).sum());
    }

    @Test
    void alleRatenGleichBisAufDieLetzte() {
        long rate = LoanCalculator.monthlyRate(500_000, new BigDecimal("6.99"), 12);
        List<LoanCalculator.Installment> plan = LoanCalculator.plan(500_000, new BigDecimal("6.99"), 12);
        for (int i = 0; i < 11; i++) {
            assertEquals(rate, plan.get(i).totalCents());
        }
        assertTrue(Math.abs(plan.get(11).totalCents() - rate) <= 2, "letzte Rate gleicht nur Rundungscents aus");
    }

    @Test
    void zinsSinktTilgungSteigt() {
        List<LoanCalculator.Installment> plan = LoanCalculator.plan(2_000_000, new BigDecimal("4"), 24);
        assertTrue(plan.get(0).interestCents() > plan.get(23).interestCents());
        assertTrue(plan.get(0).principalCents() < plan.get(22).principalCents());
    }

    @Test
    void nullZinsTeiltEinfach() {
        assertEquals(10_000, LoanCalculator.monthlyRate(120_000, BigDecimal.ZERO, 12));
        assertEquals(0, LoanCalculator.totalInterest(120_000, BigDecimal.ZERO, 12));
    }
}
