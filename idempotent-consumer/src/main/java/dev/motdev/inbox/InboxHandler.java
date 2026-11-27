package dev.motdev.inbox;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Idempotent consumer: record the message id and apply the effect in ONE transaction.
 * A duplicate either finds the row (and skips) or waits on the concurrent insert and then skips.
 */
@Service
public class InboxHandler {

    static final String CONSUMER = "loyalty";

    private final JdbcTemplate jdbc;
    private final FaultInjector faults;

    public InboxHandler(JdbcTemplate jdbc, FaultInjector faults) {
        this.jdbc = jdbc;
        this.faults = faults;
    }

    /** @return true if this delivery applied the effect, false if it was a duplicate. */
    @Transactional
    public boolean handle(OrderPaid event) {
        int claimed = jdbc.update("""
                INSERT INTO inbox (consumer, message_id) VALUES (?, ?)
                ON CONFLICT DO NOTHING
                """, CONSUMER, event.messageId());
        if (claimed == 0) return false;

        Points.credit(jdbc, event);
        faults.afterEffect(); // a crash here must undo the inbox row too
        return true;
    }
}
