package com.sohaib.walletapi.account;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AccountRequests {
    private AccountRequests() {}

    public record CreateAccount(@NotBlank @Size(max = 255) String ownerName) {}
    public record Deposit(@Min(1) long amount) {}
    public record Transfer(@Min(1) long fromAccountId, @Min(1) long toAccountId, @Min(1) long amount) {}
}
