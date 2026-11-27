package dev.motdev.flashsale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.LongPredicate;
import java.util.stream.LongStream;

import static dev.motdev.flashsale.RedisReservations.Result.RESERVED;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class FlashSaleTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    @ServiceConnection(name = "redis")
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static final long PHONE = 1;
    static final int STOCK = 100;
    static final int BUYERS = 400;

    @Autowired NaiveCheckout naive;
    @Autowired ConditionalCheckout conditional;
    @Autowired RedisReservations reservations;
    @Autowired StringRedisTemplate redisTemplate;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void openSale() {
        jdbc.execute("TRUNCATE orders, products");
        jdbc.update("INSERT INTO products (id, stock) VALUES (?, ?)", PHONE, STOCK);
        reservations.open(PHONE, STOCK);
    }

    /** Release all buyers at the same instant and count how many attempts returned true. */
    static int race(List<Long> users, LongPredicate attempt) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(64);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> results = users.stream().map(user -> pool.submit(() -> {
                start.await();
                try {
                    return attempt.test(user);
                } catch (RuntimeException rejected) {
                    return false;
                }
            })).toList();
            start.countDown();
            int ok = 0;
            for (Future<Boolean> r : results) if (r.get(60, TimeUnit.SECONDS)) ok++;
            return ok;
        } finally {
            pool.shutdownNow();
        }
    }

    static List<Long> buyers(int n) {
        return LongStream.rangeClosed(1, n).boxed().toList();
    }

    int orders() {
        return jdbc.queryForObject("SELECT count(*) FROM orders WHERE product_id = ?", Integer.class, PHONE);
    }

    int stock() {
        return jdbc.queryForObject("SELECT stock FROM products WHERE id = ?", Integer.class, PHONE);
    }

    @Test
    void readThenWriteOversells() throws Exception {
        int sold = race(buyers(BUYERS), user -> naive.buy(PHONE, user));

        System.out.printf("naive: %d orders for %d units, stock column says %d%n", orders(), STOCK, stock());
        assertThat(sold).isEqualTo(orders());
        assertThat(orders()).isGreaterThan(STOCK);           // oversold
        assertThat(STOCK - stock()).isLessThan(orders());     // and the stock column no longer adds up
    }

    @Test
    void conditionalUpdateSellsExactlyTheStock() throws Exception {
        int sold = race(buyers(BUYERS), user -> conditional.buy(PHONE, user));

        assertThat(sold).isEqualTo(STOCK);
        assertThat(orders()).isEqualTo(STOCK);
        assertThat(stock()).isZero();
    }

    @Test
    void oneUserTwentyTabsGetsOneUnit() throws Exception {
        List<Long> sameUser = LongStream.range(0, 20).mapToObj(i -> 7L).toList();

        int sold = race(sameUser, user -> conditional.buy(PHONE, user));

        assertThat(sold).isEqualTo(1);
        assertThat(orders()).isEqualTo(1);
        assertThat(stock()).isEqualTo(STOCK - 1); // the rejected attempts rolled their decrement back
    }

    @Test
    void redisGatesAndTheDatabaseDecides() throws Exception {
        ConcurrentLinkedQueue<Long> holders = new ConcurrentLinkedQueue<>();
        int reserved = race(buyers(BUYERS), user -> {
            boolean ok = reservations.reserve(PHONE, user, Duration.ofMinutes(5)) == RESERVED;
            if (ok) holders.add(user);
            return ok;
        });
        assertThat(reserved).isEqualTo(STOCK);
        assertThat(reservations.stock(PHONE)).isZero();

        // Only users holding a reservation reach the database. They pay, then we record the order.
        int paid = race(List.copyOf(holders), user -> {
            boolean ok = conditional.buy(PHONE, user);
            if (ok) reservations.complete(PHONE, user);
            return ok;
        });
        assertThat(paid).isEqualTo(STOCK);
        assertThat(orders()).isEqualTo(STOCK);
    }

    @Test
    void expiredHoldsGoBackOnSale() {
        MutableClock clock = new MutableClock();
        RedisReservations timed = new RedisReservations(redisTemplate, clock);
        timed.open(PHONE, 10);
        for (long user = 1; user <= 10; user++) assertThat(timed.reserve(PHONE, user, Duration.ofMinutes(5))).isEqualTo(RESERVED);
        assertThat(timed.stock(PHONE)).isZero();

        clock.advance(Duration.ofMinutes(4));
        assertThat(timed.releaseExpired(PHONE, 100)).isZero();

        clock.advance(Duration.ofMinutes(2));
        assertThat(timed.releaseExpired(PHONE, 100)).isEqualTo(10);
        assertThat(timed.stock(PHONE)).isEqualTo(10);
    }

    @Test
    void redisLosingWritesCannotOversell() throws Exception {
        int paid = race(buyers(STOCK), user -> reservations.reserve(PHONE, user, Duration.ofMinutes(5)) == RESERVED
                && conditional.buy(PHONE, user));
        assertThat(paid).isEqualTo(STOCK);

        // Failover: the replica that took over missed the last five decrements.
        redisTemplate.opsForValue().set("{p:" + PHONE + "}:stock", "5");

        List<Long> late = LongStream.rangeClosed(1001, 1005).boxed().toList();
        int reservedAgain = race(late, user -> reservations.reserve(PHONE, user, Duration.ofMinutes(5)) == RESERVED);
        int paidAgain = race(late, user -> conditional.buy(PHONE, user));

        assertThat(reservedAgain).isEqualTo(5); // Redis made five promises it cannot keep
        assertThat(paidAgain).isZero();         // the database refuses all of them
        assertThat(orders()).isEqualTo(STOCK);
    }

    static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-11-27T12:00:00Z");
        void advance(Duration d) { now = now.plus(d); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
