package com.sohaib.walletapi.idempotency;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

@Entity
@Table(name = "idempotency_requests")
class StoredRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String requestKey;

    @Column(nullable = false)
    private String requestIdentity;

    private int responseStatus;

    @Lob
    private byte[] responseBody;

    protected StoredRequest() {}

    void complete(int status, byte[] body) {
        responseStatus = status;
        responseBody = body;
    }

    boolean matches(String identity) { return requestIdentity.equals(identity); }
    int status() { return responseStatus; }
    byte[] body() { return responseBody; }
}
