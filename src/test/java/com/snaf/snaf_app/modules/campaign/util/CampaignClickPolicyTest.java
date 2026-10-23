package com.snaf.snaf_app.modules.campaign.util;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class CampaignClickPolicyTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 23, 10, 0);

    @Test
    void isCounted_bot_neverCounted() {
        assertThat(CampaignClickPolicy.isCounted(true, null, NOW)).isFalse();
        assertThat(CampaignClickPolicy.isCounted(true, NOW.minusHours(5), NOW)).isFalse();
    }

    @Test
    void isCounted_firstHit_isCounted() {
        assertThat(CampaignClickPolicy.isCounted(false, null, NOW)).isTrue();
    }

    @Test
    void isCounted_sameVisitorWithin30Minutes_isNotCounted() {
        assertThat(CampaignClickPolicy.isCounted(false, NOW.minusMinutes(1), NOW)).isFalse();
        assertThat(CampaignClickPolicy.isCounted(false, NOW.minusMinutes(29), NOW)).isFalse();
    }

    @Test
    void isCounted_after30Minutes_isCountedAgain() {
        assertThat(CampaignClickPolicy.isCounted(false, NOW.minusMinutes(30), NOW)).isTrue();
        assertThat(CampaignClickPolicy.isCounted(false, NOW.minusMinutes(31), NOW)).isTrue();
    }

    @Test
    void visitorHash_isStableAndDoesNotContainRawIp() {
        VisitorHasher hasher = new VisitorHasher("", "snaf-test-jwt-secret-min-32-bytes-long-xxxx");
        LocalDate day = LocalDate.of(2026, 10, 23);
        String h1 = hasher.hash("1.2.3.4", "UA", day);
        assertThat(h1).hasSize(64).doesNotContain("1.2.3.4");
        assertThat(hasher.hash("1.2.3.4", "UA", day)).isEqualTo(h1);
        assertThat(hasher.hash("1.2.3.5", "UA", day)).isNotEqualTo(h1);
        assertThat(hasher.hash("1.2.3.4", "UA", day.plusDays(1))).isNotEqualTo(h1);
        // Secret cấu hình riêng thì khác secret dẫn xuất từ JWT
        assertThat(new VisitorHasher("other", "snaf-test-jwt-secret-min-32-bytes-long-xxxx").hash("1.2.3.4", "UA", day))
                .isNotEqualTo(h1);
    }
}
