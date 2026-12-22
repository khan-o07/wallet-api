package com.sohaib.walletapi.account;

import java.time.Instant;
import java.util.UUID;

public record TransactionResponse(
        long id,
        long accountId,
        String type,
        long amountPaise,
        UUID transactionId,
        Instant createdAt) {

    static TransactionResponse from(LedgerEntry entry) {
        return new TransactionResponse(
                entry.getId(),
                entry.getAccount().getId(),
                entry.getType().name(),
                entry.getAmountPaise(),
                entry.getTransactionId(),
                entry.getCreatedAt());
    }
}
