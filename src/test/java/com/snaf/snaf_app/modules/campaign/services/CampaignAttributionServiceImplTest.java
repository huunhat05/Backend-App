package com.snaf.snaf_app.modules.campaign.services;

import com.snaf.snaf_app.modules.auth.dto.request.AttributionRequest;
import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.campaign.entity.Campaign;
import com.snaf.snaf_app.modules.campaign.enums.CampaignPlatform;
import com.snaf.snaf_app.modules.campaign.repository.CampaignRepository;
import com.snaf.snaf_app.modules.campaign.repository.CampaignTrackingRepository;
import com.snaf.snaf_app.modules.campaign.services.impl.CampaignAttributionServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CampaignAttributionServiceImplTest {

    @Mock private CampaignTrackingRepository trackingRepository;
    @Mock private CampaignRepository campaignRepository;

    @InjectMocks
    private CampaignAttributionServiceImpl service;

    private final UUID clickId = UUID.randomUUID();
    private final UUID campaignIdFromClick = UUID.randomUUID();

    private Account newAccount() {
        return Account.builder().email("a@b.c").passwordHash("x").build();
    }

    private AttributionRequest request(String click, String source, String medium, String campaign) {
        return AttributionRequest.builder().clickId(click).source(source).medium(medium).campaign(campaign).build();
    }

    @Test
    void apply_clickIdResolves_winsOverSlugAndSource() {
        when(trackingRepository.findClickSource(clickId))
                .thenReturn(Optional.of(new CampaignTrackingRepository.ClickSource(campaignIdFromClick, CampaignPlatform.TIKTOK)));
        Account account = newAccount();

        service.apply(account, request(clickId.toString(), "facebook", "social", "other-campaign"));

        assertThat(account.getAcqCampaignId()).isEqualTo(campaignIdFromClick);
        assertThat(account.getAcqPlatform()).isEqualTo("TIKTOK");
        assertThat(account.getAcqClickId()).isEqualTo(clickId);
        // utm thô vẫn được lưu nguyên
        assertThat(account.getAcqSource()).isEqualTo("facebook");
        assertThat(account.getAcqCampaign()).isEqualTo("other-campaign");
        verify(campaignRepository, never()).findBySlug(any());
    }

    @Test
    void apply_clickIdUnknown_fallsBackToSlugAndSource() {
        UUID campaignId = UUID.randomUUID();
        when(trackingRepository.findClickSource(clickId)).thenReturn(Optional.empty());
        when(campaignRepository.findBySlug("tet-sale"))
                .thenReturn(Optional.of(Campaign.builder().id(campaignId).slug("tet-sale").build()));
        Account account = newAccount();

        service.apply(account, request(clickId.toString(), "Facebook", "social", "tet-sale"));

        assertThat(account.getAcqCampaignId()).isEqualTo(campaignId);
        assertThat(account.getAcqPlatform()).isEqualTo("FACEBOOK");
        assertThat(account.getAcqClickId()).isNull();
    }

    @Test
    void apply_noClickId_slugPlusSourceMatches() {
        UUID campaignId = UUID.randomUUID();
        when(campaignRepository.findBySlug("promo"))
                .thenReturn(Optional.of(Campaign.builder().id(campaignId).slug("promo").build()));
        Account account = newAccount();

        service.apply(account, request(null, "zalo", null, "promo"));

        assertThat(account.getAcqCampaignId()).isEqualTo(campaignId);
        assertThat(account.getAcqPlatform()).isEqualTo("ZALO");
        verifyNoInteractions(trackingRepository);
    }

    @Test
    void apply_unknownSourceOrSlug_onlyStoresRawUtm() {
        Account account = newAccount();

        service.apply(account, request("not-a-uuid", "newsletter", "email", "promo"));

        assertThat(account.getAcqCampaignId()).isNull();
        assertThat(account.getAcqPlatform()).isNull();
        assertThat(account.getAcqSource()).isEqualTo("newsletter");
        assertThat(account.getAcqMedium()).isEqualTo("email");
        assertThat(account.getAcqCampaign()).isEqualTo("promo");
        verifyNoInteractions(trackingRepository);
        verify(campaignRepository, never()).findBySlug(any());
    }

    @Test
    void apply_trimsAndCapsRawUtmAt100() {
        Account account = newAccount();

        service.apply(account, request(null, "  " + "x".repeat(150) + "  ", "   ", "campaign"));

        assertThat(account.getAcqSource()).hasSize(100);
        assertThat(account.getAcqMedium()).isNull();
    }

    @Test
    void apply_repositoryFailure_neverThrows() {
        when(trackingRepository.findClickSource(clickId)).thenThrow(new RuntimeException("db down"));
        Account account = newAccount();

        service.apply(account, request(clickId.toString(), "facebook", null, null));

        assertThat(account.getAcqCampaignId()).isNull();
    }

    @Test
    void apply_nullAttribution_doesNothing() {
        Account account = newAccount();
        service.apply(account, null);
        assertThat(account.getAcqSource()).isNull();
        verifyNoInteractions(trackingRepository, campaignRepository);
    }
}
