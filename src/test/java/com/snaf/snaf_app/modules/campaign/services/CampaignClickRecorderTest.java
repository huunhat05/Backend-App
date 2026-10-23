package com.snaf.snaf_app.modules.campaign.services;

import com.snaf.snaf_app.modules.campaign.enums.DeviceType;
import com.snaf.snaf_app.modules.campaign.repository.CampaignTrackingRepository;
import com.snaf.snaf_app.modules.campaign.util.UserAgentParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Dedupe 30 phút + bot ở tầng ghi click (policy chi tiết xem CampaignClickPolicyTest). */
@ExtendWith(MockitoExtension.class)
class CampaignClickRecorderTest {

    @Mock private CampaignTrackingRepository trackingRepository;

    @InjectMocks
    private CampaignClickRecorder recorder;

    private final UUID clickId = UUID.randomUUID();
    private final UUID linkId = UUID.randomUUID();
    private final UserAgentParser.Info human = new UserAgentParser.Info(false, DeviceType.ANDROID, true);
    private final UserAgentParser.Info bot = new UserAgentParser.Info(true, DeviceType.OTHER, false);

    @Test
    void record_firstHit_isCounted() {
        when(trackingRepository.findLastCountedClickAt(eq(linkId), eq("h"), any())).thenReturn(Optional.empty());

        recorder.record(clickId, linkId, "h", human);

        verify(trackingRepository).insertClick(eq(clickId), eq(linkId), any(), eq("h"),
                eq(DeviceType.ANDROID), eq(true), eq(false), eq(true));
    }

    @Test
    void record_sameVisitorRecentlyCounted_isNotCounted() {
        when(trackingRepository.findLastCountedClickAt(eq(linkId), eq("h"), any()))
                .thenReturn(Optional.of(LocalDateTime.now(java.time.ZoneOffset.UTC).minusMinutes(5)));

        recorder.record(clickId, linkId, "h", human);

        verify(trackingRepository).insertClick(eq(clickId), eq(linkId), any(), eq("h"),
                eq(DeviceType.ANDROID), eq(true), eq(false), eq(false));
    }

    @Test
    void record_bot_isRecordedButNotCountedAndSkipsDedupeLookup() {
        recorder.record(clickId, linkId, "h", bot);

        verify(trackingRepository, never()).findLastCountedClickAt(any(), anyString(), any());
        verify(trackingRepository).insertClick(eq(clickId), eq(linkId), any(), eq("h"),
                eq(DeviceType.OTHER), eq(false), eq(true), eq(false));
    }

    @Test
    void record_dbFailure_isSwallowed() {
        when(trackingRepository.findLastCountedClickAt(any(), anyString(), any())).thenReturn(Optional.empty());
        doThrow(new RuntimeException("db down")).when(trackingRepository)
                .insertClick(any(), any(), any(), anyString(), any(), org.mockito.ArgumentMatchers.anyBoolean(),
                        org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.anyBoolean());

        assertThatCode(() -> recorder.record(clickId, linkId, "h", human)).doesNotThrowAnyException();
    }
}
