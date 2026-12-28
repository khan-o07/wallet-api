package com.sohaib.walletapi.account;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class AccountService {
    private final AccountRepository accounts;
    private final LedgerEntryRepository ledgerEntries;

    public AccountService(AccountRepository accounts, LedgerEntryRepository ledgerEntries) {
        this.accounts = accounts;
        this.ledgerEntries = ledgerEntries;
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
        ledgerEntries.append(account, LedgerEntryType.DEPOSIT, amount, UUID.randomUUID());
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
        Account sender = fromAccountId < toAccountId ? first : second;
        Account recipient = toAccountId < fromAccountId ? first : second;

        if (accounts.debitIfSufficient(fromAccountId, amount) != 1) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Insufficient balance");
        }
        credit(recipient, amount);
        UUID transactionId = UUID.randomUUID();
        ledgerEntries.append(sender, LedgerEntryType.TRANSFER_OUT, Math.negateExact(amount), transactionId);
        ledgerEntries.append(recipient, LedgerEntryType.TRANSFER_IN, amount, transactionId);
        return new TransferResponse(fromAccountId, toAccountId, amount);
    }

    @Transactional(readOnly = true)
    public List<TransactionResponse> getTransactions(long id, Long afterId, Integer limit) {
        if (afterId != null && afterId < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "afterId must be nonnegative");
        }
        if (limit != null && (limit < 1 || limit > 200)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limit must be between 1 and 200");
        }
        findAccount(id);
        // Preserve the full-history response for clients that omit both parameters.
        int size = limit != null ? limit : (afterId == null ? Integer.MAX_VALUE : 50);
        return ledgerEntries.findByAccountId(id, afterId == null ? 0 : afterId, size).stream()
                .map(TransactionResponse::from)
                .toList();
    }

    @Transactional
    public void recordOpeningBalances() {
        for (long id : ledgerEntries.findUnledgeredAccountIds()) {
            Account account = lockAccount(id);
            // Another initializer may have committed while we waited for the lock.
            if (account.getBalancePaise() == 0 || ledgerEntries.hasEntries(id)) {
                continue;
            }
            ledgerEntries.append(account, LedgerEntryType.OPENING_BALANCE,
                    account.getBalancePaise(), UUID.randomUUID());
        }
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
