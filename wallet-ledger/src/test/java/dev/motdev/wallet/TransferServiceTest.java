package dev.motdev.wallet;

import dev.motdev.wallet.TransferErrors.IdempotencyKeyReused;
import dev.motdev.wallet.TransferErrors.InsufficientFunds;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.*;
import java.util.concurrent.*;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@Testcontainers
class TransferServiceTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired TransferService service;
    @Autowired JdbcTemplate jdbc;

    static final long SYSTEM = 1, ALICE = 10, BOB = 20;
    static final long ALICE_ID = 42, BOB_ID = 43;

    @BeforeEach
    void seed() {
        jdbc.execute("TRUNCATE outbox, idempotency_keys, ledger_entries, transfers, accounts");
        jdbc.update("INSERT INTO accounts (id, owner_id, kind, currency) VALUES (?, 0, 'SYSTEM', 'USD'), (?, ?, 'CUSTOMER', 'USD'), (?, ?, 'CUSTOMER', 'USD')",
                SYSTEM, ALICE, ALICE_ID, BOB, BOB_ID);
        deposit(ALICE, 100_000);
        deposit(BOB, 100_000);
    }

    /** Funding goes through the ledger too, so balances are always derivable from entries. */
    private void deposit(long account, long amount) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO transfers (id, from_account_id, to_account_id, amount_minor, currency, status) VALUES (?, ?, ?, ?, 'USD', 'COMPLETED')",
                id, SYSTEM, account, amount);
        jdbc.update("INSERT INTO ledger_entries (transfer_id, account_id, amount_minor, currency) VALUES (?, ?, ?, 'USD'), (?, ?, ?, 'USD')",
                id, SYSTEM, -amount, id, account, amount);
        jdbc.update("UPDATE accounts SET balance_minor = balance_minor - ? WHERE id = ?", amount, SYSTEM);
        jdbc.update("UPDATE accounts SET balance_minor = balance_minor + ? WHERE id = ?", amount, account);
    }

    private long balance(long account) {
        return jdbc.queryForObject("SELECT balance_minor FROM accounts WHERE id = ?", Long.class, account);
    }

    private void assertBooksBalance() {
        List<Map<String, Object>> unbalanced = jdbc.queryForList("""
                SELECT transfer_id, currency, SUM(amount_minor) AS net
                FROM ledger_entries
                GROUP BY transfer_id, currency
                HAVING SUM(amount_minor) <> 0
                """);
        List<Map<String, Object>> drifted = jdbc.queryForList("""
                SELECT a.id, a.balance_minor, COALESCE(SUM(e.amount_minor), 0) AS ledger_sum
                FROM accounts a
                LEFT JOIN ledger_entries e ON e.account_id = a.id
                GROUP BY a.id, a.balance_minor
                HAVING a.balance_minor <> COALESCE(SUM(e.amount_minor), 0)
                """);
        assertThat(unbalanced).isEmpty();
        assertThat(drifted).isEmpty();
    }

    @Test
    void sameKeyFromTenThreadsMovesMoneyOnce() throws Exception {
        var req = new TransferRequest(ALICE, BOB, 5_000, "USD");
        Set<UUID> ids = ConcurrentHashMap.newKeySet();
        try (ExecutorService pool = Executors.newFixedThreadPool(10)) {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Object>> futures = IntStream.range(0, 10)
                    .mapToObj(i -> pool.submit((Callable<Object>) () -> {
                        start.await();
                        ids.add(service.transfer(ALICE_ID, "key-abc", req).transferId());
                        return null;
                    }))
                    .toList();
            start.countDown();
            for (Future<?> f : futures) f.get(30, TimeUnit.SECONDS);
        }
        assertThat(ids).hasSize(1);
        assertThat(balance(ALICE)).isEqualTo(95_000);
        assertThat(balance(BOB)).isEqualTo(105_000);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger_entries WHERE transfer_id = ?", Long.class, ids.iterator().next()))
                .isEqualTo(2);
        assertBooksBalance();
    }

    @Test
    void retryAfterCommitReturnsOriginalResult() {
        var req = new TransferRequest(ALICE, BOB, 1_000, "USD");
        TransferResult first = service.transfer(ALICE_ID, "retry-1", req);
        TransferResult retry = service.transfer(ALICE_ID, "retry-1", req); // client timed out, sends again
        assertThat(retry).isEqualTo(first);
        assertThat(balance(ALICE)).isEqualTo(99_000);
    }

    @Test
    void sameKeyDifferentPayloadIsRejected() {
        service.transfer(ALICE_ID, "k-1", new TransferRequest(ALICE, BOB, 1_000, "USD"));
        assertThatThrownBy(() -> service.transfer(ALICE_ID, "k-1", new TransferRequest(ALICE, BOB, 9_000, "USD")))
                .isInstanceOf(IdempotencyKeyReused.class);
        assertThat(balance(ALICE)).isEqualTo(99_000);
    }

    @Test
    void insufficientFundsRollsBackEverythingIncludingTheKey() {
        assertThatThrownBy(() -> service.transfer(ALICE_ID, "big", new TransferRequest(ALICE, BOB, 500_000, "USD")))
                .isInstanceOf(InsufficientFunds.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM idempotency_keys", Long.class)).isZero();
        assertThat(balance(ALICE)).isEqualTo(100_000);
    }

    @Test
    void opposingTransfersDoNotDeadlockAndBooksStayBalanced() throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(16)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                boolean aliceToBob = i % 2 == 0;
                String key = "x-" + i;
                futures.add(pool.submit(() -> aliceToBob
                        ? service.transfer(ALICE_ID, key, new TransferRequest(ALICE, BOB, 100, "USD"))
                        : service.transfer(BOB_ID, key, new TransferRequest(BOB, ALICE, 100, "USD"))));
            }
            for (Future<?> f : futures) f.get(60, TimeUnit.SECONDS);
        }
        assertThat(balance(ALICE)).isEqualTo(100_000);
        assertThat(balance(BOB)).isEqualTo(100_000);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox", Long.class)).isEqualTo(200);
        assertBooksBalance();
    }
}
