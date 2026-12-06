package de.frauas.girokonto.savings;

// Monatliche Kursänderung als Faktor-Anteil, z. B. 0.02 = +2 %. Als eigene Bean, damit Tests feste Werte setzen.
public interface PriceChange {

    double next();
}
