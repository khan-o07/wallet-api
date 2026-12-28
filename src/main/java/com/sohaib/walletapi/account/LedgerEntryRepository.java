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
        return findByAccountId(accountId, 0, Integer.MAX_VALUE);
    }

    List<LedgerEntry> findByAccountId(long accountId, long afterId, int limit) {
        return entities.createQuery("""
                        select e from LedgerEntry e
                         where e.account.id = :accountId and e.id > :afterId
                         order by e.id
                        """, LedgerEntry.class)
                .setParameter("accountId", accountId)
                .setParameter("afterId", afterId)
                .setMaxResults(limit)
                .getResultList();
    }

    boolean hasEntries(long accountId) {
        return !entities.createQuery("select e.id from LedgerEntry e where e.account.id = :id", Long.class)
                .setParameter("id", accountId)
                .setMaxResults(1)
                .getResultList().isEmpty();
    }

    List<Long> findUnledgeredAccountIds() {
        return entities.createQuery("""
                        select a.id from Account a
                         where a.balancePaise > 0
                           and not exists (
                               select e.id from LedgerEntry e where e.account = a
                           )
                         order by a.id
                        """, Long.class)
                .getResultList();
    }
}
