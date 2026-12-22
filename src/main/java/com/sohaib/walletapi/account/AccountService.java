package com.sohaib.walletapi.account;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccountService {
    private final AccountRepository accounts;

    public AccountService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @Transactional
    public AccountResponse create(String ownerName) {
        return AccountResponse.from(accounts.save(new Account(ownerName.trim())));
    }

    @Transactional(readOnly = true)
    public AccountResponse get(long id) {
        return AccountResponse.from(findAccount(id));
    }

    @Transactional
    public AccountResponse deposit(long id, long amount) {
        requirePositive(amount);
        Account account = lockAccount(id);
        credit(account, amount);
        return AccountResponse.from(account);
    }

    @Transactional
    public TransferResponse transfer(long fromAccountId, long toAccountId, long amount) {
        requirePositive(amount);
        if (fromAccountId == toAccountId) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Accounts must be different");
        }

        // Acquire both write locks in the same order even when the sender has the higher ID.
        Account first = lockAccount(Math.min(fromAccountId, toAccountId));
        Account second = lockAccount(Math.max(fromAccountId, toAccountId));
        Account recipient = toAccountId < fromAccountId ? first : second;

        if (accounts.debitIfSufficient(fromAccountId, amount) != 1) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Insufficient balance");
        }
        credit(recipient, amount);
        return new TransferResponse(fromAccountId, toAccountId, amount);
    }

    private Account lockAccount(long id) {
        return accounts.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
    }

    private void requirePositive(long amount) {
        if (amount <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Amount must be positive");
        }
    }

    private void credit(Account account, long amount) {
        try {
            account.setBalancePaise(Math.addExact(account.getBalancePaise(), amount));
        } catch (ArithmeticException exception) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Balance would overflow");
        }
    }

    private Account findAccount(long id) {
        return accounts.findById(id).orElseThrow(() -> notFound(id));
    }

    private ResponseStatusException notFound(long id) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Account " + id + " not found");
    }
}
