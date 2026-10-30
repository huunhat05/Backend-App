package com.snaf.snaf_app.modules.nutrition.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.Optional;
import java.util.UUID;

/** All operations use the caller's transaction and connection. */
@Repository
@RequiredArgsConstructor
public class MealIdempotencyRepository {
    private final JdbcTemplate jdbc;
    public record Replay(String requestPayload, String responsePayload) {}

    public void lock(UUID accountId, String key) {
        // Hash collisions only serialize unrelated requests; replay lookup uses the full identity.
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> {},
                "meal-idempotency:" + accountId + ":" + key);
    }

    public Optional<Replay> find(UUID accountId, String key) {
        return jdbc.query("SELECT request_payload, response_payload FROM meal_idempotency "
                        + "WHERE account_id = ? AND idempotency_key = ?",
                (rs, row) -> new Replay(rs.getString(1), rs.getString(2)), accountId, key)
                .stream().findFirst();
    }

    public void insert(UUID accountId, String key, String payload, String response) {
        jdbc.update("INSERT INTO meal_idempotency "
                        + "(account_id, idempotency_key, request_payload, response_payload) VALUES (?, ?, ?, ?)",
                accountId, key, payload, response);
    }
}