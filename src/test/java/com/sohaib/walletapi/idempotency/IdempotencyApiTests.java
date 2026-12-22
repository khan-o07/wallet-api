package com.sohaib.walletapi.idempotency;

import com.sohaib.walletapi.account.AccountService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class IdempotencyApiTests {
    @Autowired MockMvc mvc;
    @Autowired AccountService accounts;
    @Autowired StoredRequestRepository requests;

    @Test
    void replayReturnsOriginalDepositEvenAfterBalanceChanges() throws Exception {
        long id = accounts.create("Mina").id();
        var original = deposit("original", id, 50);
        assertEquals(50, accounts.get(id).balancePaise());
        assertEquals(200, deposit("another", id, 20).getStatus());

        assertSameSuccess(original, deposit("original", id, 50));
        assertEquals(70, accounts.get(id).balancePaise());
    }

    @Test
    void aSavedKeyCannotChangeAmountAccountOrOperation() throws Exception {
        long first = accounts.create("Mina").id();
        long second = accounts.create("Sam").id();
        var original = deposit("shared", first, 25);

        assertEquals(422, deposit("shared", first, 26).getStatus());
        assertEquals(422, deposit("shared", second, 25).getStatus());
        assertEquals(422, transfer("shared", first, second, 25).getStatus());
        assertSameSuccess(original, deposit("shared", first, 25));
        assertEquals(25, accounts.get(first).balancePaise());
        assertEquals(0, accounts.get(second).balancePaise());
    }

    @Test
    void refusedTransferCanBeRetriedAfterFunding() throws Exception {
        long from = accounts.create("Mina").id();
        long to = accounts.create("Sam").id();
        assertEquals(422, transfer("retry", from, to, 30).getStatus());
        assertTrue(requests.findByRequestKey("retry").isEmpty());

        accounts.deposit(from, 30);
        var original = transfer("retry", from, to, 30);
        assertSameSuccess(original, transfer("retry", from, to, 30));
        assertEquals(422, transfer("retry", to, from, 30).getStatus());
        assertEquals(0, accounts.get(from).balancePaise());
        assertEquals(30, accounts.get(to).balancePaise());
    }

    @Test
    void overflowRollsBackBothDebitAndKey() throws Exception {
        long from = accounts.create("Mina").id();
        long to = accounts.create("Sam").id();
        accounts.deposit(from, 1);
        accounts.deposit(to, Long.MAX_VALUE);
        assertEquals(422, transfer("overflow", from, to, 1).getStatus());
        assertTrue(requests.findByRequestKey("overflow").isEmpty());
        assertEquals(1, accounts.get(from).balancePaise());
        assertEquals(Long.MAX_VALUE, accounts.get(to).balancePaise());
    }

    @Test
    void failedDepositDoesNotReserveItsKey() throws Exception {
        long id = accounts.create("Mina").id();
        assertEquals(404, deposit("missing", Long.MAX_VALUE, 10).getStatus());
        assertTrue(requests.findByRequestKey("missing").isEmpty());
        assertEquals(200, deposit("missing", id, 10).getStatus());
        assertEquals(10, accounts.get(id).balancePaise());
    }

    @Test
    void invalidKeysDoNotChangeBalances() throws Exception {
        long id = accounts.create("Mina").id();
        assertEquals(400, deposit("  ", id, 10).getStatus());
        assertEquals(400, deposit("x".repeat(256), id, 10).getStatus());
        assertEquals(0, accounts.get(id).balancePaise());
    }

    @Test
    void repeatedHeadersCannotTurnARetryIntoASecondPayment() throws Exception {
        long from = accounts.create("Mina").id();
        long to = accounts.create("Sam").id();
        var deposit = deposit("one-deposit", from, 100);
        mvc.perform(post("/accounts/{id}/deposits", from)
                        .header("Idempotency-Key", "one-deposit", "one-deposit")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":100}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        assertEquals(400, deposit("one-deposit, one-deposit", from, 100).getStatus());
        assertSameSuccess(deposit, deposit("one-deposit", from, 100));

        var transfer = transfer("one-transfer", from, to, 10);
        mvc.perform(post("/transfers").header("Idempotency-Key", "one-transfer", "one-transfer")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"fromAccountId":%d,"toAccountId":%d,"amount":10}
                                """.formatted(from, to)))
                .andExpect(status().isBadRequest());
        assertSameSuccess(transfer, transfer("one-transfer", from, to, 10));
        assertEquals(90, accounts.get(from).balancePaise());
        assertEquals(10, accounts.get(to).balancePaise());
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void duplicateClaimDoesNotLogTheKey(CapturedOutput output, @Autowired TransactionTemplate transactions)
            throws Exception {
        long id = accounts.create("Mina").id();
        String key = "private-collision-key";
        var original = deposit(key, id, 15);
        // Force the losing insert even if the concurrent tests happen to run sequentially.
        assertThrows(DuplicateKeyException.class, () -> transactions.executeWithoutResult(
                tx -> requests.claim(key, "deposit/" + id + "/15")));
        assertFalse(output.getAll().contains(key));
        assertSameSuccess(original, deposit(key, id, 15));
        assertEquals(15, accounts.get(id).balancePaise());
    }

    @Test
    void simultaneousDepositsApplyOnce() throws Exception {
        long id = accounts.create("Mina").id();
        var responses = race(() -> deposit("parallel-deposit", id, 70),
                () -> deposit("parallel-deposit", id, 70));
        assertSameSuccess(responses.getFirst(), responses.getLast());
        assertEquals(70, accounts.get(id).balancePaise());
    }

    @Test
    void simultaneousTransfersApplyOnce() throws Exception {
        long from = accounts.create("Mina").id();
        long to = accounts.create("Sam").id();
        accounts.deposit(from, 100);
        var responses = race(() -> transfer("parallel-transfer", from, to, 40),
                () -> transfer("parallel-transfer", from, to, 40));
        assertSameSuccess(responses.getFirst(), responses.getLast());
        assertEquals(60, accounts.get(from).balancePaise());
        assertEquals(40, accounts.get(to).balancePaise());
    }

    @Test
    void simultaneousDifferentRequestsWithOneKeyHaveOneWinner() throws Exception {
        long first = accounts.create("Mina").id();
        long second = accounts.create("Sam").id();
        var responses = race(() -> deposit("conflict", first, 11), () -> deposit("conflict", second, 22));
        assertEquals(List.of(200, 422), responses.stream().map(MockHttpServletResponse::getStatus).sorted().toList());
        boolean firstWon = responses.getFirst().getStatus() == 200;
        assertEquals(firstWon ? 11 : 0, accounts.get(first).balancePaise());
        assertEquals(firstWon ? 0 : 22, accounts.get(second).balancePaise());
    }

    private MockHttpServletResponse deposit(String key, long id, long amount) throws Exception {
        return mvc.perform(post("/accounts/{id}/deposits", id).header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":" + amount + "}"))
                .andReturn().getResponse();
    }

    private MockHttpServletResponse transfer(String key, long from, long to, long amount) throws Exception {
        return mvc.perform(post("/transfers").header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"fromAccountId":%d,"toAccountId":%d,"amount":%d}
                                """.formatted(from, to, amount)))
                .andReturn().getResponse();
    }

    private void assertSameSuccess(MockHttpServletResponse first, MockHttpServletResponse second) {
        assertEquals(200, first.getStatus());
        assertEquals(first.getStatus(), second.getStatus());
        assertTrue(first.getContentAsByteArray().length > 0);
        assertArrayEquals(first.getContentAsByteArray(), second.getContentAsByteArray());
    }

    private List<MockHttpServletResponse> race(Callable<MockHttpServletResponse> first,
                                               Callable<MockHttpServletResponse> second) throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return first.call();
            });
            var two = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return second.call();
            });
            return List.of(one.get(20, TimeUnit.SECONDS), two.get(20, TimeUnit.SECONDS));
        }
    }
}
