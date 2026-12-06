package de.frauas.girokonto.savings;

import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;

// gleichverteilt zwischen −3 % und +5 %
@Component
public class RandomPriceChange implements PriceChange {

    static final double MIN = -0.03;
    static final double MAX = 0.05;

    @Override
    public double next() {
        return ThreadLocalRandom.current().nextDouble(MIN, MAX);
    }
}
