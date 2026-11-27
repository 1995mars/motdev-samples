package dev.motdev.inbox;

import org.springframework.jdbc.core.JdbcTemplate;

final class Points {
    private Points() {}

    static void credit(JdbcTemplate jdbc, OrderPaid event) {
        jdbc.update("""
                INSERT INTO loyalty_points (user_id, points) VALUES (?, ?)
                ON CONFLICT (user_id) DO UPDATE SET points = loyalty_points.points + EXCLUDED.points
                """, event.userId(), event.points());
    }
}
