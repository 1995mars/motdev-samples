package dev.motdev.wallet;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public record TransferRequest(long fromAccountId, long toAccountId, long amountMinor, String currency) {

    void validate() {
        if (amountMinor <= 0) throw new IllegalArgumentException("amount must be positive");
        if (fromAccountId == toAccountId) throw new IllegalArgumentException("cannot transfer to the same account");
        if (currency == null || currency.length() != 3) throw new IllegalArgumentException("currency must be ISO 4217");
    }

    /** Stable fingerprint of the fields that define the customer's intent. */
    String fingerprint() {
        String canonical = fromAccountId + "|" + toAccountId + "|" + amountMinor + "|" + currency;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
