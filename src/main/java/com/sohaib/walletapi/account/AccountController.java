package com.sohaib.walletapi.account;

import com.sohaib.walletapi.idempotency.IdempotencyService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/accounts")
public class AccountController {
    private final AccountService service;
    private final IdempotencyService idempotency;

    public AccountController(AccountService service, IdempotencyService idempotency) {
        this.service = service;
        this.idempotency = idempotency;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse create(@Valid @RequestBody AccountRequests.CreateAccount request) {
        return service.create(request.ownerName());
    }

    @GetMapping("/{id}/balance")
    public AccountResponse balance(@PathVariable long id) {
        return service.get(id);
    }

    @GetMapping("/{id}/transactions")
    public List<TransactionResponse> transactions(@PathVariable long id,
            @RequestParam(required = false) Long afterId,
            @RequestParam(required = false) Integer limit) {
        return service.getTransactions(id, afterId, limit);
    }

    @PostMapping("/{id}/deposits")
    public ResponseEntity<byte[]> deposit(@PathVariable long id,
            @RequestHeader HttpHeaders headers,
            @Valid @RequestBody AccountRequests.Deposit request) {
        String identity = "deposit/" + id + "/" + request.amount();
        return idempotency.execute(headers.getOrEmpty("Idempotency-Key"), identity,
                () -> service.deposit(id, request.amount()));
    }
}
