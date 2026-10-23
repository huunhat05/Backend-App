package com.snaf.snaf_app.modules.campaign.services;

import com.snaf.snaf_app.modules.campaign.enums.CampaignPlatform;
import com.snaf.snaf_app.modules.campaign.repository.CampaignTrackingRepository;
import com.snaf.snaf_app.modules.campaign.repository.CampaignTrackingRepository.LinkTarget;
import com.snaf.snaf_app.modules.campaign.services.impl.CampaignRedirectServiceImpl;
import com.snaf.snaf_app.modules.campaign.util.UserAgentParser;
import com.snaf.snaf_app.modules.campaign.util.VisitorHasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CampaignRedirectServiceImplTest {

    private static final String LANDING = "https://snaf-home.pages.dev/";
    private static final String UA = "Mozilla/5.0 (Linux; Android 14) Chrome/124 Mobile Safari/537.36";

    @Mock private CampaignTrackingRepository trackingRepository;
    @Mock private CampaignClickRecorder clickRecorder;
    @Spy private VisitorHasher visitorHasher = new VisitorHasher("", "snaf-test-jwt-secret-min-32-bytes-long-xxxx");

    @InjectMocks
    private CampaignRedirectServiceImpl service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "landingUrl", LANDING);
    }

    private LinkTarget target(boolean archived) {
        return new LinkTarget(UUID.randomUUID(), UUID.randomUUID(), CampaignPlatform.FACEBOOK, "tet-sale",
                "https://snaf-home.pages.dev/?lang=vi", archived);
    }

    @Test
    void resolveRedirect_validCode_buildsUrlAndRecordsClick() {
        LinkTarget t = target(false);
        when(trackingRepository.findLinkByCode("tet-sale-fb")).thenReturn(Optional.of(t));

        String url = service.resolveRedirect("TET-SALE-FB", "1.2.3.4", UA, true);

        assertThat(url).startsWith("https://snaf-home.pages.dev/?lang=vi&utm_source=facebook&utm_medium=social&utm_campaign=tet-sale&sc=");
        verify(clickRecorder).record(any(UUID.class), eq(t.linkId()), anyString(), any(UserAgentParser.Info.class));
    }

    @Test
    void resolveRedirect_sameClickIdInUrlAsRecorded() {
        when(trackingRepository.findLinkByCode("tet-sale-fb")).thenReturn(Optional.of(target(false)));
        ArgumentCaptor<UUID> captor = ArgumentCaptor.forClass(UUID.class);

        String url = service.resolveRedirect("tet-sale-fb", "1.2.3.4", UA, true);

        verify(clickRecorder).record(captor.capture(), any(), anyString(), any());
        assertThat(url).endsWith("sc=" + captor.getValue());
    }

    @Test
    void resolveRedirect_headRequest_doesNotRecord() {
        when(trackingRepository.findLinkByCode("tet-sale-fb")).thenReturn(Optional.of(target(false)));

        String url = service.resolveRedirect("tet-sale-fb", "1.2.3.4", UA, false);

        assertThat(url).contains("utm_campaign=tet-sale");
        verifyNoInteractions(clickRecorder);
    }

    @Test
    void resolveRedirect_unknownCode_goesToLanding() {
        when(trackingRepository.findLinkByCode("nope-fb")).thenReturn(Optional.empty());

        assertThat(service.resolveRedirect("nope-fb", "1.2.3.4", UA, true)).isEqualTo(LANDING);
        verifyNoInteractions(clickRecorder);
    }

    @Test
    void resolveRedirect_archivedCampaign_goesToLandingWithoutRecording() {
        when(trackingRepository.findLinkByCode("tet-sale-fb")).thenReturn(Optional.of(target(true)));

        assertThat(service.resolveRedirect("tet-sale-fb", "1.2.3.4", UA, true)).isEqualTo(LANDING);
        verifyNoInteractions(clickRecorder);
    }

    @Test
    void resolveRedirect_garbageCode_neverTouchesDb() {
        assertThat(service.resolveRedirect("../etc/passwd", "1.2.3.4", UA, true)).isEqualTo(LANDING);
        assertThat(service.resolveRedirect("a".repeat(200), "1.2.3.4", UA, true)).isEqualTo(LANDING);
        assertThat(service.resolveRedirect(" ", "1.2.3.4", UA, true)).isEqualTo(LANDING);
        verify(trackingRepository, never()).findLinkByCode(anyString());
    }

    @Test
    void resolveRedirect_dbFailure_goesToLandingInsteadOfError() {
        when(trackingRepository.findLinkByCode("tet-sale-fb")).thenThrow(new RuntimeException("db down"));

        assertThat(service.resolveRedirect("tet-sale-fb", "1.2.3.4", UA, true)).isEqualTo(LANDING);
    }
}
