package com.snaf.snaf_app.modules.campaign.services;

import com.snaf.snaf_app.modules.auth.dto.request.AttributionRequest;
import com.snaf.snaf_app.modules.auth.entity.Account;

public interface CampaignAttributionService {

    /**
     * Ghi nguồn đăng ký (first-touch) vào account MỚI TẠO, trước khi lưu. Chỉ gọi khi account được tạo mới.
     * Không bao giờ ném lỗi — attribution hỏng không được làm hỏng đăng ký.
     *
     * Ưu tiên: clickId tra ra click → lấy chiến dịch/nền tảng từ link của click; không có thì
     * campaign (slug) + source (tên nền tảng viết thường) khớp thì dùng cặp đó. utm thô luôn được lưu (trim, ≤100).
     */
    void apply(Account account, AttributionRequest attribution);
}
