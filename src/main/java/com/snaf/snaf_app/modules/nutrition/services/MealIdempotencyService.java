package com.snaf.snaf_app.modules.nutrition.services;

import com.snaf.snaf_app.modules.nutrition.dto.request.AddMealItemsRequest;
import com.snaf.snaf_app.modules.nutrition.dto.response.MealResponse;
import com.snaf.snaf_app.modules.nutrition.repository.MealIdempotencyRepository;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import java.util.UUID;
import java.util.regex.Pattern;

/** Atomic account-scoped replay around the existing meal writer. */
@Service
@RequiredArgsConstructor
public class MealIdempotencyService {
    private static final Pattern SAFE_KEY = Pattern.compile("[A-Za-z0-9._:-]{1,128}");
    private final MealService mealService;
    private final MealIdempotencyRepository repository;
    private final ObjectMapper objectMapper;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public MealResponse addMealItems(UUID accountId, AddMealItemsRequest request, String key) {
        if (key == null || !SAFE_KEY.matcher(key).matches()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    "Idempotency-Key must contain 1 to 128 characters from A-Z, a-z, 0-9, ., _, :, -.");
        }
        if (accountId == null) {
            throw new ApiException(ErrorCode.UNAUTHENTICATED);
        }
        // DTO serialization ignores incoming JSON field order and whitespace.
        String payload = objectMapper.writeValueAsString(request);
        repository.lock(accountId, key);
        var replay = repository.find(accountId, key);
        if (replay.isPresent()) {
            if (!objectMapper.readTree(replay.get().requestPayload()).equals(objectMapper.readTree(payload))) {
                throw new ApiException(ErrorCode.IDEMPOTENCY_CONFLICT);
            }
            return objectMapper.readValue(replay.get().responsePayload(), MealResponse.class);
        }
        // The proxied writer joins this transaction. Snapshot/commit failure rolls back both writes.
        MealResponse response = mealService.addMealItems(accountId, request);
        repository.insert(accountId, key, payload, objectMapper.writeValueAsString(response));
        return response;
    }
}