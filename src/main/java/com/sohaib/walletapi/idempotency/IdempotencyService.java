package com.sohaib.walletapi.idempotency;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.function.Supplier;

@Service
public class IdempotencyService {
    private final StoredRequestRepository requests;
    private final TransactionTemplate transactions;
    private final ObjectMapper mapper;

    public IdempotencyService(StoredRequestRepository requests, TransactionTemplate transactions, ObjectMapper mapper) {
        this.requests = requests;
        this.transactions = transactions;
        this.mapper = mapper;
    }

    public ResponseEntity<byte[]> execute(List<String> keys, String identity, Supplier<?> operation) {
        if (keys.isEmpty()) {
            return json(HttpStatus.OK.value(), mapper.writeValueAsBytes(operation.get()));
        }
        // A proxy may combine repeated header lines into a single comma-separated value.
        if (keys.size() != 1 || keys.getFirst().contains(",")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide only one Idempotency-Key");
        }
        String key = keys.getFirst();
        if (key.isBlank() || key.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Idempotency-Key must be nonblank and at most 255 characters");
        }

        var existing = requests.findByRequestKey(key);
        if (existing.isPresent()) {
            return replay(existing.get(), identity);
        }

        try {
            return transactions.execute(transaction -> {
                // Claim the unique key before changing money. A failure rolls back both.
                StoredRequest request = requests.claim(key, identity);
                byte[] body = mapper.writeValueAsBytes(operation.get());
                request.complete(HttpStatus.OK.value(), body);
                return json(request.status(), request.body());
            });
        } catch (DuplicateKeyException failure) {
            // A simultaneous insert may have won. Read its result after our transaction rolled back.
            StoredRequest winner = requests.findByRequestKey(key).orElseThrow(() -> failure);
            return replay(winner, identity);
        }
    }

    private ResponseEntity<byte[]> replay(StoredRequest request, String identity) {
        if (!request.matches(identity)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "Idempotency-Key already used for a different request");
        }
        return json(request.status(), request.body());
    }

    private ResponseEntity<byte[]> json(int status, byte[] body) {
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
    }
}
