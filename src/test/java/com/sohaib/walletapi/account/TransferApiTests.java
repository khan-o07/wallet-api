package com.sohaib.walletapi.account;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class TransferApiTests {
    @Autowired MockMvc mvc;
    @Autowired AccountService accounts;
    @Autowired LedgerEntryRepository ledger;

    @Test
    void transfersInBothDirectionsIncludingTheFullBalance() throws Exception {
        long first = accountWith(100);
        long second = accountWith(5);
        transfer(first, second, "100")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fromAccountId").value(first))
                .andExpect(jsonPath("$.toAccountId").value(second))
                .andExpect(jsonPath("$.amount").value(100));
        assertBalance(first, 0);
        assertBalance(second, 105);

        transfer(second, first, "40").andExpect(status().isOk());
        assertBalance(first, 40);
        assertBalance(second, 65);
    }

    @Test
    void duplicateJsonFieldsCannotChangeAmountsOrRecipients() throws Exception {
        long from = accountWith(100);
        long to = accountWith(20);
        long other = accountWith(10);
        mvc.perform(post("/accounts/{id}/deposits", from).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1,\"amount\":90}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        mvc.perform(post("/transfers").contentType(MediaType.APPLICATION_JSON).content("""
                        {"fromAccountId":%d,"toAccountId":%d,"amount":1,"amount":90}
                        """.formatted(from, to)))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/transfers").contentType(MediaType.APPLICATION_JSON).content("""
                        {"fromAccountId":%d,"toAccountId":%d,"toAccountId":%d,"amount":10}
                        """.formatted(from, to, other)))
                .andExpect(status().isBadRequest());
        assertBalance(from, 100);
        assertBalance(to, 20);
        assertBalance(other, 10);
    }

    @Test
    void insufficientFundsLeaveBothBalancesUnchanged() throws Exception {
        long from = accountWith(75);
        long to = accountWith(20);
        transfer(from, to, "76")
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.message").value("Insufficient balance"))
                .andExpect(jsonPath("$.path").value("/transfers"));
        assertBalance(from, 75);
        assertBalance(to, 20);
    }

    @Test
    void parallelTransfersInBothDirectionsPreserveMoney() throws Exception {
        long first = accountWith(1000);
        long second = accountWith(1000);
        List<Callable<Integer>> requests = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            requests.add(() -> transferStatus(first, second, "3"));
            requests.add(() -> transferStatus(second, first, "2"));
        }

        List<Integer> statuses = runConcurrently(requests);

        assertEquals(200, Collections.frequency(statuses, 200));
        assertBalances(first, second, 900, 1100);
        assertLedgerMatchesBalances(first, second);
    }

    @Test
    void concurrentRequestsCannotSpendTheSamePaiseTwice() throws Exception {
        long from = accountWith(5);
        long to = accountWith(10);

        List<Integer> statuses = runConcurrently(Collections.nCopies(40, () -> transferStatus(from, to, "1")));

        assertEquals(5, Collections.frequency(statuses, 200));
        assertEquals(35, Collections.frequency(statuses, 422));
        assertBalances(from, to, 0, 15);
        assertLedgerMatchesBalances(from, to);
    }

    @Test
    void creditOverflowRollsBackTheDebit() throws Exception {
        long to = accountWith(Long.MAX_VALUE);
        long from = accountWith(10);
        transfer(from, to, "1")
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.message").value("Balance would overflow"));
        assertBalance(from, 10);
        assertBalance(to, Long.MAX_VALUE);
    }

    @Test
    void rejectsSameAndMissingAccounts() throws Exception {
        long id = accountWith(10);
        transfer(id, id, "5").andExpect(status().isBadRequest());
        transfer(id, Long.MAX_VALUE, "5").andExpect(status().isNotFound());
        transfer(Long.MAX_VALUE, id, "5").andExpect(status().isNotFound());
        assertBalance(id, 10);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.5", "9223372036854775808"})
    void rejectsInvalidAmounts(String amount) throws Exception {
        long from = accountWith(10);
        long to = accountWith(20);
        transfer(from, to, amount)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").isNotEmpty());
        assertBalance(from, 10);
        assertBalance(to, 20);
    }

    @Test
    void missingTransferFieldsAreRejectedWithoutChangingBalances() throws Exception {
        long from = accountWith(100);
        long to = accountWith(20);

        mvc.perform(post("/transfers").contentType(MediaType.APPLICATION_JSON).content("""
                        {"fromAccountId":%d,"toAccountId":%d}
                        """.formatted(from, to)))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/transfers").contentType(MediaType.APPLICATION_JSON).content("""
                        {"toAccountId":%d,"amount":10}
                        """.formatted(to)))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/transfers").contentType(MediaType.APPLICATION_JSON).content("""
                        {"fromAccountId":%d,"amount":10}
                        """.formatted(from)))
                .andExpect(status().isBadRequest());

        assertBalances(from, to, 100, 20);
    }

    private long accountWith(long balance) {
        long id = accounts.create("Mina").id();
        accounts.deposit(id, balance);
        return id;
    }

    private ResultActions transfer(long from, long to, String amount) throws Exception {
        return mvc.perform(post("/transfers").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountId":%d,"toAccountId":%d,"amount":%s}
                        """.formatted(from, to, amount)));
    }

    private int transferStatus(long from, long to, String amount) throws Exception {
        return transfer(from, to, amount).andReturn().getResponse().getStatus();
    }

    private List<Integer> runConcurrently(List<Callable<Integer>> requests) throws Exception {
        int workers = 8;
        CyclicBarrier start = new CyclicBarrier(workers);
        List<Callable<Integer>> tasks = new ArrayList<>(requests);
        // Make the first eight requests start together, alternating directions when applicable.
        for (int i = 0; i < workers; i++) {
            Callable<Integer> request = requests.get(i);
            tasks.set(i, () -> {
                start.await(10, TimeUnit.SECONDS);
                return request.call();
            });
        }

        try (var pool = Executors.newFixedThreadPool(workers)) {
            List<Integer> statuses = new ArrayList<>();
            for (var result : pool.invokeAll(tasks, 45, TimeUnit.SECONDS)) {
                statuses.add(result.get());
            }
            return statuses;
        }
    }

    private void assertBalances(long first, long second, long expectedFirst, long expectedSecond) {
        long firstBalance = accounts.get(first).balancePaise();
        long secondBalance = accounts.get(second).balancePaise();
        assertTrue(firstBalance >= 0 && secondBalance >= 0, "Neither account may be overdrawn");
        assertEquals(expectedFirst + expectedSecond, firstBalance + secondBalance, "Total money");
        assertEquals(expectedFirst, firstBalance);
        assertEquals(expectedSecond, secondBalance);
    }

    private void assertBalance(long id, long expected) {
        assertEquals(expected, accounts.get(id).balancePaise());
    }

    private void assertLedgerMatchesBalances(long... accountIds) {
        for (long accountId : accountIds) {
            long ledgerBalance = ledger.findByAccountId(accountId).stream()
                    .mapToLong(LedgerEntry::getAmountPaise)
                    .reduce(0, Math::addExact);
            assertEquals(accounts.get(accountId).balancePaise(), ledgerBalance);
        }
    }
}
