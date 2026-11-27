package dev.motdev.wallet;

import dev.motdev.wallet.TransferErrors.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

@Service
public class TransferService {

    private final JdbcTemplate jdbc;

    public TransferService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record Account(long id, long ownerId, String currency) {}

    @Transactional // READ COMMITTED, the PostgreSQL default
    public TransferResult transfer(long customerId, String idemKey, TransferRequest req) {
        req.validate();
        String hash = req.fingerprint();

        // 1. Claim the key in the SAME transaction that moves the money.
        int claimed = jdbc.update("""
                INSERT INTO idempotency_keys (customer_id, operation, idem_key, request_hash)
                VALUES (?, 'TRANSFER', ?, ?)
                ON CONFLICT (customer_id, operation, idem_key) DO NOTHING
                """, customerId, idemKey, hash);
        if (claimed == 0) {
            return replay(customerId, idemKey, hash);
        }

        // 2. Lock both accounts in a stable order (lowest id first) to avoid deadlocks.
        Account first = lockAccount(Math.min(req.fromAccountId(), req.toAccountId()));
        Account second = lockAccount(Math.max(req.fromAccountId(), req.toAccountId()));
        Account from = first.id() == req.fromAccountId() ? first : second;
        Account to = (from == first) ? second : first;

        if (from.ownerId() != customerId) throw new NotAccountOwner();
        if (!from.currency().equals(req.currency()) || !to.currency().equals(req.currency())) {
            throw new CurrencyMismatch();
        }

        // 3. Conditional debit: the WHERE clause is the invariant, checked by the database.
        int debited = jdbc.update("""
                UPDATE accounts SET balance_minor = balance_minor - ?
                WHERE id = ? AND balance_minor >= ?
                """, req.amountMinor(), from.id(), req.amountMinor());
        if (debited != 1) throw new InsufficientFunds();
        jdbc.update("UPDATE accounts SET balance_minor = balance_minor + ? WHERE id = ?",
                req.amountMinor(), to.id());

        // 4. The business transaction plus ledger lines that sum to zero per currency.
        UUID transferId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO transfers (id, from_account_id, to_account_id, amount_minor, currency, status)
                VALUES (?, ?, ?, ?, ?, 'COMPLETED')
                """, transferId, from.id(), to.id(), req.amountMinor(), req.currency());
        jdbc.update("""
                INSERT INTO ledger_entries (transfer_id, account_id, amount_minor, currency)
                VALUES (?, ?, ?, ?), (?, ?, ?, ?)
                """, transferId, from.id(), -req.amountMinor(), req.currency(),
                     transferId, to.id(), req.amountMinor(), req.currency());

        // 5. Bind the key to its result and queue the event, all before COMMIT.
        jdbc.update("""
                UPDATE idempotency_keys SET transfer_id = ?
                WHERE customer_id = ? AND operation = 'TRANSFER' AND idem_key = ?
                """, transferId, customerId, idemKey);
        jdbc.update("""
                INSERT INTO outbox (aggregate_id, event_type, payload)
                VALUES (?, 'TransferCompleted', ?::jsonb)
                """, transferId, "{\"transferId\":\"" + transferId + "\"}");

        return new TransferResult(transferId, "COMPLETED");
    }

    private Account lockAccount(long id) {
        return jdbc.queryForObject(
                "SELECT id, owner_id, currency FROM accounts WHERE id = ? FOR UPDATE",
                (rs, n) -> new Account(rs.getLong("id"), rs.getLong("owner_id"), rs.getString("currency")),
                id);
    }

    private TransferResult replay(long customerId, String idemKey, String hash) {
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT k.request_hash, t.id, t.status
                FROM idempotency_keys k
                JOIN transfers t ON t.id = k.transfer_id
                WHERE k.customer_id = ? AND k.operation = 'TRANSFER' AND k.idem_key = ?
                """, customerId, idemKey);
        if (!hash.equals(row.get("request_hash"))) throw new IdempotencyKeyReused();
        return new TransferResult((UUID) row.get("id"), (String) row.get("status"));
    }
}
