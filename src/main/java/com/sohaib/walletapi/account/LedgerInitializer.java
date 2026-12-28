package com.sohaib.walletapi.account;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;

@Component
class LedgerInitializer implements SmartInitializingSingleton {
    private final AccountService accounts;

    LedgerInitializer(AccountService accounts) {
        this.accounts = accounts;
    }

    @Override
    public void afterSingletonsInstantiated() {
        // Complete the legacy backfill before the web server starts accepting writes.
        accounts.recordOpeningBalances();
    }
}
