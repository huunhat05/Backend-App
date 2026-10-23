package com.snaf.snaf_app.modules.campaign.services;

import com.snaf.snaf_app.modules.campaign.dto.request.CampaignCreateRequest;
import com.snaf.snaf_app.modules.campaign.dto.request.CampaignUpdateRequest;
import com.snaf.snaf_app.modules.campaign.dto.response.AcquisitionResponse;
import com.snaf.snaf_app.modules.campaign.dto.response.CampaignDetailResponse;
import com.snaf.snaf_app.modules.campaign.dto.response.CampaignSummaryResponse;

import java.util.List;
import java.util.UUID;

/** Quản lý + thống kê chiến dịch cho admin. `from`/`to` theo AdminDateRange (lịch VN, mặc định tháng này). */
public interface AdminCampaignService {

    List<CampaignSummaryResponse> list(String from, String to, boolean includeArchived);

    /** Tạo chiến dịch kèm đủ 7 link (1 / nền tảng). Slug trùng → CAMPAIGN_SLUG_TAKEN (409). */
    CampaignDetailResponse create(CampaignCreateRequest request);

    /** Sửa tên/URL đích/ghi chú/lưu trữ; slug bất biến. */
    CampaignDetailResponse update(UUID id, CampaignUpdateRequest request);

    CampaignDetailResponse getDetail(UUID id, String from, String to);

    AcquisitionResponse acquisition(String from, String to);
}
