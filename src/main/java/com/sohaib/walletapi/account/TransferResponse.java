package com.sohaib.walletapi.account;

public record TransferResponse(long fromAccountId, long toAccountId, long amount) {}
