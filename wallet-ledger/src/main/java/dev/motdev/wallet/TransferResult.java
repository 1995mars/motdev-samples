package dev.motdev.wallet;

import java.util.UUID;

public record TransferResult(UUID transferId, String status) {}
