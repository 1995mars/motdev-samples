package dev.motdev.flashsale;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read the stock, decide in Java, write the new value back. Looks fine, oversells under load. */
@Service
public class NaiveCheckout implements Checkout {

    private final JdbcTemplate jdbc;

    public NaiveCheckout(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional // READ COMMITTED, the PostgreSQL default
    public boolean buy(long productId, long userId) {
        int stock = jdbc.queryForObject("SELECT stock FROM products WHERE id = ?", Integer.class, productId);
        if (stock <= 0) return false;

        businessRules(); // fraud checks, price lookup, logging: anything between the read and the write

        jdbc.update("UPDATE products SET stock = ? WHERE id = ?", stock - 1, productId);
        jdbc.update("INSERT INTO orders (product_id, user_id) VALUES (?, ?)", productId, userId);
        return true;
    }

    private static void businessRules() {
        try {
            Thread.sleep(2);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
