package dev.motdev.inbox;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Anti-pattern: "have we seen it?" lives outside the effect's transaction (here a Set, in real
 * systems often a Redis SETNX). Marking first and applying second loses the message on a crash.
 */
@Service
public class DedupeFirstHandler {

    private final Set<String> seen = ConcurrentHashMap.newKeySet();
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final FaultInjector faults;

    public DedupeFirstHandler(JdbcTemplate jdbc, TransactionTemplate tx, FaultInjector faults) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.faults = faults;
    }

    public void handle(OrderPaid event) {
        if (!seen.add(event.messageId())) return; // committed immediately, outside the transaction
        tx.executeWithoutResult(status -> {
            Points.credit(jdbc, event);
            faults.afterEffect();
        });
    }

    public void reset() {
        seen.clear();
    }
}
