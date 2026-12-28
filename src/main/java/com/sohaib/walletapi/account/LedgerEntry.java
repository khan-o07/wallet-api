package com.sohaib.walletapi.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_entries", indexes =
        @Index(name = "idx_ledger_account_id_entry_id", columnList = "account_id, id"))
class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false, updatable = false)
    private Account account;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 32)
    private LedgerEntryType type;

    @Column(name = "amount_paise", nullable = false, updatable = false)
    private long amountPaise;

    @Column(name = "transaction_id", nullable = false, updatable = false)
    private UUID transactionId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected LedgerEntry() {
    }

    LedgerEntry(Account account, LedgerEntryType type, long amountPaise, UUID transactionId) {
        this.account = account;
        this.type = type;
        this.amountPaise = amountPaise;
        this.transactionId = transactionId;
        this.createdAt = Instant.now();
    }

    Long getId() { return id; }
    Account getAccount() { return account; }
    LedgerEntryType getType() { return type; }
    long getAmountPaise() { return amountPaise; }
    UUID getTransactionId() { return transactionId; }
    Instant getCreatedAt() { return createdAt; }
}
