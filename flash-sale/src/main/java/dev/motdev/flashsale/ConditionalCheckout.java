package dev.motdev.flashsale;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The database checks the invariant: the WHERE clause decides, Java only reads the row count. */
@Service
public class ConditionalCheckout implements Checkout {

    private final JdbcTemplate jdbc;

    public ConditionalCheckout(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public boolean buy(long productId, long userId) {
        int updated = jdbc.update("UPDATE products SET stock = stock - 1 WHERE id = ? AND stock > 0", productId);
        if (updated == 0) return false; // sold out

        try {
            jdbc.update("INSERT INTO orders (product_id, user_id) VALUES (?, ?)", productId, userId);
        } catch (DuplicateKeyException alreadyBought) {
            // Throwing rolls back the decrement above, so the unit goes back on sale.
            throw new AlreadyPurchased();
        }
        return true;
    }

    public static class AlreadyPurchased extends RuntimeException {
        public AlreadyPurchased() {
            super("This user already bought this product", null, false, false);
        }
    }
}
