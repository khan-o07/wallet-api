package com.sohaib.walletapi.account;

import com.sohaib.walletapi.idempotency.IdempotencyService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TransferController {
    private final AccountService service;
    private final IdempotencyService idempotency;

    public TransferController(AccountService service, IdempotencyService idempotency) {
        this.service = service;
        this.idempotency = idempotency;
    }

    @PostMapping("/transfers")
    public ResponseEntity<byte[]> transfer(
            @RequestHeader HttpHeaders headers,
            @Valid @RequestBody AccountRequests.Transfer request) {
        String identity = "transfer/" + request.fromAccountId() + "/" + request.toAccountId() + "/" + request.amount();
        return idempotency.execute(headers.getOrEmpty("Idempotency-Key"), identity,
                () -> service.transfer(request.fromAccountId(), request.toAccountId(), request.amount()));
    }
}
