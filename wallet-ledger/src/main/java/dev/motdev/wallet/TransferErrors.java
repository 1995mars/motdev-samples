package dev.motdev.wallet;

public final class TransferErrors {
    private TransferErrors() {}

    public static class InsufficientFunds extends RuntimeException {}
    public static class NotAccountOwner extends RuntimeException {}
    public static class CurrencyMismatch extends RuntimeException {}
    /** Same idempotency key, different payload: a client bug, reject it (e.g. HTTP 422). */
    public static class IdempotencyKeyReused extends RuntimeException {}
}
