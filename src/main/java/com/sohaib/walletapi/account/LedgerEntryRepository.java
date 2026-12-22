package com.sohaib.walletapi.account;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
class LedgerEntryRepository {
    private final EntityManager entities;

    LedgerEntryRepository(EntityManager entities) {
        this.entities = entities;
    }

    void append(Account account, LedgerEntryType type, long amountPaise, UUID transactionId) {
        entities.persist(new LedgerEntry(account, type, amountPaise, transactionId));
    }

    List<LedgerEntry> findByAccountId(long accountId) {
        return entities.createQuery("""
                        select e from LedgerEntry e
                         where e.account.id = :accountId
                         order by e.id
                        """, LedgerEntry.class)
                .setParameter("accountId", accountId)
                .getResultList();
    }

    List<Account> findAccountsWithUnledgeredBalance() {
        return entities.createQuery("""
                        select a from Account a
                         where a.balancePaise > 0
                           and not exists (
                               select e.id from LedgerEntry e where e.account = a
                           )
                        """, Account.class)
                .getResultList();
    }
}
