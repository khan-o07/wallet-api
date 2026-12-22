package com.sohaib.walletapi.account;

public record AccountResponse(long id, String ownerName, long balancePaise) {
    public static AccountResponse from(Account account) {
        return new AccountResponse(account.getId(), account.getOwnerName(), account.getBalancePaise());
    }
}
