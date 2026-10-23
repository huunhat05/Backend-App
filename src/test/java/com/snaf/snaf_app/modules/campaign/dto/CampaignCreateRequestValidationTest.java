package com.snaf.snaf_app.modules.campaign.dto;

import com.snaf.snaf_app.modules.campaign.dto.request.CampaignCreateRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class CampaignCreateRequestValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private boolean slugValid(String slug) {
        CampaignCreateRequest r = CampaignCreateRequest.builder().slug(slug).name("Tên").build();
        return validator.validateProperty(r, "slug").isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "tet-sale-2026", "a1b", "promo-1-2-3"})
    void slug_valid(String slug) {
        assertThat(slugValid(slug)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "Tet-Sale", "-abc", "abc-", "a--b", "has space", "dấu-tiếng-việt", "under_score", "a/b"})
    void slug_invalid(String slug) {
        assertThat(slugValid(slug)).isFalse();
    }

    @Test
    void slug_blankOrNull_invalid() {
        assertThat(slugValid(null)).isFalse();
        assertThat(slugValid("")).isFalse();
    }

    @Test
    void slug_longerThan40_invalid() {
        assertThat(slugValid("a".repeat(40))).isTrue();
        assertThat(slugValid("a".repeat(41))).isFalse();
    }

    @Test
    void destinationUrl_onlyHttpOrHttps() {
        CampaignCreateRequest ok = CampaignCreateRequest.builder().slug("abc").name("n").destinationUrl("https://x.y/z?a=1").build();
        CampaignCreateRequest empty = CampaignCreateRequest.builder().slug("abc").name("n").build();
        CampaignCreateRequest bad = CampaignCreateRequest.builder().slug("abc").name("n").destinationUrl("javascript:alert(1)").build();
        assertThat(validator.validate(ok)).isEmpty();
        assertThat(validator.validate(empty)).isEmpty();
        assertThat(validator.validate(bad)).isNotEmpty();
    }
}
