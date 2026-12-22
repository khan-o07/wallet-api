package com.sohaib.walletapi.account;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@SpringBootTest
@AutoConfigureMockMvc
class AccountApiTests {
    @Autowired MockMvc mvc;
    @Autowired AccountService accounts;

    @Test
    void createsAccountReadsBalanceAndDeposits() throws Exception {
        String response = mvc.perform(post("/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerName\":\"Mina\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ownerName", is("Mina")))
                .andExpect(jsonPath("$.balancePaise", is(0)))
                .andReturn().getResponse().getContentAsString();
        Matcher idMatch = Pattern.compile("\\\"id\\\":(\\d+)").matcher(response);
        if (!idMatch.find()) throw new AssertionError("Account response did not include an ID: " + response);
        long id = Long.parseLong(idMatch.group(1));

        mvc.perform(post("/accounts/{id}/deposits", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1250}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.balancePaise", is(1250)));
        mvc.perform(get("/accounts/{id}/balance", id))
                .andExpect(status().isOk()).andExpect(jsonPath("$.balancePaise", is(1250)));
    }

    @Test
    void ownerNameMustFitTheDatabaseColumn() throws Exception {
        mvc.perform(post("/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerName\":\"" + "a".repeat(255) + "\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerName\":\"" + "a".repeat(256) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value("/accounts"))
                .andExpect(jsonPath("$.trace").doesNotExist());
    }

    @Test
    void invalidPathIdsReturnTheCommonErrorWithoutATrace() throws Exception {
        mvc.perform(get("/accounts/wrong/balance"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.path").value("/accounts/wrong/balance"))
                .andExpect(jsonPath("$.trace").doesNotExist());
        mvc.perform(post("/accounts/9223372036854775808/deposits").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.trace").doesNotExist());
    }

    @Test
    void rejectsInvalidDepositWithCommonErrorShape() throws Exception {
        mvc.perform(post("/accounts/1/deposits").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.path", is("/accounts/1/deposits")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.5", "9223372036854775808"})
    void rejectsInvalidDepositAmountsWithoutChangingBalance(String amount) throws Exception {
        long id = accounts.create("Mina").id();
        mvc.perform(post("/accounts/{id}/deposits", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":" + amount + "}"))
                .andExpect(status().isBadRequest());
        assertEquals(0, accounts.get(id).balancePaise());
    }

    @Test
    void missingDepositAmountIsRejected() throws Exception {
        long id = accounts.create("Mina").id();
        mvc.perform(post("/accounts/{id}/deposits", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
        assertEquals(0, accounts.get(id).balancePaise());
    }

    @Test
    void depositOverflowDoesNotChangeBalance() throws Exception {
        long id = accounts.create("Mina").id();
        accounts.deposit(id, Long.MAX_VALUE);
        mvc.perform(post("/accounts/{id}/deposits", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1}"))
                .andExpect(status().is(422));
        assertEquals(Long.MAX_VALUE, accounts.get(id).balancePaise());
    }

    @Test
    void unknownAccountReturnsNotFoundWithCommonErrorShape() throws Exception {
        mvc.perform(get("/accounts/987654/balance"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status", is(404)))
                .andExpect(jsonPath("$.path", is("/accounts/987654/balance")));
    }
}
