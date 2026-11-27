package dev.motdev.inbox;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@Testcontainers
class IdempotentConsumerTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired NaiveHandler naive;
    @Autowired InboxHandler inbox;
    @Autowired DedupeFirstHandler dedupeFirst;
    @Autowired FaultInjector faults;
    @Autowired JdbcTemplate jdbc;

    static final long ALICE = 42;
    static final OrderPaid PAID = new OrderPaid("order-1001-paid", ALICE, 50);

    @BeforeEach
    void reset() {
        jdbc.execute("TRUNCATE inbox, loyalty_points");
        dedupeFirst.reset();
    }

    long points() {
        return jdbc.queryForList("SELECT points FROM loyalty_points WHERE user_id = ?", Long.class, ALICE)
                .stream().findFirst().orElse(0L);
    }

    /** At-least-once delivery: the same message arrives several times, some of them concurrently. */
    static void deliver(int times, Consumer<OrderPaid> handler) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(times);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> done = new ArrayList<>();
        for (int i = 0; i < times; i++) done.add(pool.submit(() -> {
            start.await();
            handler.accept(PAID);
            return null;
        }));
        start.countDown();
        for (Future<?> f : done) f.get(30, TimeUnit.SECONDS);
        pool.shutdown();
    }

    @Test
    void naiveConsumerCreditsEveryRedelivery() throws Exception {
        deliver(5, naive::handle);
        assertThat(points()).isEqualTo(250); // five deliveries, five credits
    }

    @Test
    void inboxConsumerCreditsOnceUnderConcurrentRedelivery() throws Exception {
        deliver(5, inbox::handle);
        assertThat(points()).isEqualTo(50);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM inbox", Integer.class)).isEqualTo(1);
    }

    @Test
    void crashBeforeCommitLeavesNothingAndTheRetryApplies() {
        faults.failNext();
        assertThatThrownBy(() -> inbox.handle(PAID)).hasMessageContaining("simulated crash");
        assertThat(points()).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM inbox", Integer.class)).isZero();

        assertThat(inbox.handle(PAID)).isTrue();  // broker redelivers, effect applied once
        assertThat(inbox.handle(PAID)).isFalse(); // and any later duplicate is skipped
        assertThat(points()).isEqualTo(50);
    }

    @Test
    void dedupeOutsideTheTransactionLosesTheMessage() {
        faults.failNext();
        assertThatThrownBy(() -> dedupeFirst.handle(PAID)).hasMessageContaining("simulated crash");

        dedupeFirst.handle(PAID); // the redelivery is treated as a duplicate
        assertThat(points()).isZero(); // the customer never gets the points
    }
}
