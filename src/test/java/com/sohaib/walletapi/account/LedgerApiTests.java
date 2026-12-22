package com.sohaib.walletapi.account;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class LedgerApiTests {
    @Autowired MockMvc mvc;
    @Autowired AccountService accounts;
    @Autowired LedgerEntryRepository ledger;
    @Autowired JdbcTemplate jdbc;

    @Test
    void depositsAndTransfersAppendEntriesThatSumToEachBalance() throws Exception {
        long first = accountWith(500);
        long second = accountWith(40);

        mvc.perform(post("/accounts/{id}/deposits", first).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":25}"))
                .andExpect(status().isOk());
        mvc.perform(post("/transfers").contentType(MediaType.APPLICATION_JSON).content("""
                        {"fromAccountId":%d,"toAccountId":%d,"amount":100}
                        """.formatted(first, second)))
                .andExpect(status().isOk());
        mvc.perform(post("/transfers").contentType(MediaType.APPLICATION_JSON).content("""
                        {"fromAccountId":%d,"toAccountId":%d,"amount":10}
                        """.formatted(second, first)))
                .andExpect(status().isOk());

        assertLedgerMatchesBalance(first);
        assertLedgerMatchesBalance(second);
        assertEquals(List.of(500L, 25L, -100L, 10L), amounts(first));

        LedgerEntry transferOut = ledger.findByAccountId(first).get(2);
        LedgerEntry transferIn = ledger.findByAccountId(second).get(1);
        assertEquals(LedgerEntryType.TRANSFER_OUT, transferOut.getType());
        assertEquals(LedgerEntryType.TRANSFER_IN, transferIn.getType());
        assertEquals(transferOut.getTransactionId(), transferIn.getTransactionId());

        mvc.perform(get("/accounts/{id}/transactions", first))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].accountId").value(first))
                .andExpect(jsonPath("$[0].type").value("DEPOSIT"))
                .andExpect(jsonPath("$[0].amountPaise").value(500))
                .andExpect(jsonPath("$[0].transactionId").isNotEmpty())
                .andExpect(jsonPath("$[0].createdAt").isNotEmpty());
    }

    @Test
    void failedTransferDoesNotAppendLedgerEntries() throws Exception {
        long from = accountWith(5);
        long to = accountWith(10);
        int fromEntries = ledger.findByAccountId(from).size();
        int toEntries = ledger.findByAccountId(to).size();

        mvc.perform(post("/transfers").contentType(MediaType.APPLICATION_JSON).content("""
                        {"fromAccountId":%d,"toAccountId":%d,"amount":6}
                        """.formatted(from, to)))
                .andExpect(status().is(422));

        assertEquals(fromEntries, ledger.findByAccountId(from).size());
        assertEquals(toEntries, ledger.findByAccountId(to).size());
        assertLedgerMatchesBalance(from);
        assertLedgerMatchesBalance(to);
    }

    @Test
    void unknownAccountHasNoTransactionHistory() throws Exception {
        mvc.perform(get("/accounts/{id}/transactions", Long.MAX_VALUE))
                .andExpect(status().isNotFound());
    }

    @Test
    void existingBalancesAreRecordedOnceAsOpeningEntries() {
        long id = accounts.create("Legacy").id();
        jdbc.update("update accounts set balance_paise = ? where id = ?", 75, id);

        accounts.recordOpeningBalances();
        accounts.recordOpeningBalances();

        List<LedgerEntry> entries = ledger.findByAccountId(id);
        assertEquals(1, entries.size());
        assertEquals(LedgerEntryType.OPENING_BALANCE, entries.getFirst().getType());
        assertEquals(75, entries.getFirst().getAmountPaise());
        assertNotNull(entries.getFirst().getCreatedAt());
        assertLedgerMatchesBalance(id);
    }

    private long accountWith(long balance) {
        long id = accounts.create("Mina").id();
        if (balance > 0) {
            accounts.deposit(id, balance);
        }
        return id;
    }

    private List<Long> amounts(long accountId) {
        return ledger.findByAccountId(accountId).stream()
                .map(LedgerEntry::getAmountPaise)
                .toList();
    }

    private void assertLedgerMatchesBalance(long accountId) {
        long ledgerBalance = ledger.findByAccountId(accountId).stream()
                .mapToLong(LedgerEntry::getAmountPaise)
                .reduce(0, Math::addExact);
        assertEquals(accounts.get(accountId).balancePaise(), ledgerBalance);
    }
}
