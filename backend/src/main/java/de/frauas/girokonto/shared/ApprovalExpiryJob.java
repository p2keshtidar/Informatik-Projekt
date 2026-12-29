package de.frauas.girokonto.shared;

import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// Abgelaufene Anfragen (7 Tage) alle 10 Minuten auf EXPIRED setzen. Beim Lesen/Abstimmen wird zusätzlich
// geprüft – so stimmt es auch direkt nach einem Zeitsprung der Simulation (§8).
@Component
@EnableScheduling
public class ApprovalExpiryJob {

    private final ApprovalService approvals;

    public ApprovalExpiryJob(ApprovalService approvals) {
        this.approvals = approvals;
    }

    @Scheduled(fixedDelay = 600_000, initialDelay = 60_000)
    public void expire() {
        approvals.expireDue();
    }
}
