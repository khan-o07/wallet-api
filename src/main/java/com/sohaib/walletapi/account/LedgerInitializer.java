package com.sohaib.walletapi.account;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
class LedgerInitializer implements ApplicationRunner {
    private final AccountService accounts;

    LedgerInitializer(AccountService accounts) {
        this.accounts = accounts;
    }

    @Override
    public void run(ApplicationArguments args) {
        accounts.recordOpeningBalances();
    }
}
