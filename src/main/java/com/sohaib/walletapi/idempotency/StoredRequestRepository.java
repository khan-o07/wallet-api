package com.sohaib.walletapi.idempotency;

import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
class StoredRequestRepository {
    private final EntityManager entities;
    private final JdbcTemplate jdbc;

    StoredRequestRepository(EntityManager entities, JdbcTemplate jdbc) {
        this.entities = entities;
        this.jdbc = jdbc;
    }

    Optional<StoredRequest> findByRequestKey(String key) {
        return Optional.ofNullable(entities.createQuery(
                        "select r from StoredRequest r where r.requestKey = :key", StoredRequest.class)
                .setParameter("key", key)
                .getSingleResultOrNull());
    }

    StoredRequest claim(String key, String identity) {
        // Use the same transaction, but keep expected key collisions out of Hibernate's SQL error logs.
        jdbc.update("""
                insert into idempotency_requests (request_key, request_identity, response_status)
                values (?, ?, 0)
                """, key, identity);
        return findByRequestKey(key).orElseThrow();
    }
}
