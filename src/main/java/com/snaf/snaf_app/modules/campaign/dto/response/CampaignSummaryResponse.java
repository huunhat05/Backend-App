package com.snaf.snaf_app.modules.campaign.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/** Phần tử của GET /api/v1/admin/campaigns — số liệu trong khoảng from/to; revenue là VND. */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CampaignSummaryResponse {

    private UUID id;
    private String slug;
    private String name;
    private String destinationUrl;
    private String note;
    private boolean archived;
    private LocalDateTime createdAt;

    private long clicks;
    private long uniqueVisitors;
    private long signups;
    /** Account cũ được gán chiến dịch lúc đăng nhập trong kỳ (không tính vào signups). */
    private long returningUsers;
    private long proBuyers;
    private long revenue;
}
