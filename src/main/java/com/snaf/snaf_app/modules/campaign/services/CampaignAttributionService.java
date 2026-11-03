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

    /**
     * Gán chiến dịch cho account ĐÃ TỒN TẠI khi đăng nhập (first-touch, không bao giờ ghi đè).
     * Chỉ khi account chưa có chiến dịch VÀ attribution khớp một chiến dịch mới thay đổi account
     * (campaign/platform/clickId, utm thô, acqViaLogin=true, acqAttributedAt=now UTC) và trả true;
     * ngược lại không đổi gì và trả false. Không ném lỗi. Caller chịu trách nhiệm lưu account.
     */
    boolean applyOnLogin(Account account, AttributionRequest attribution);
}
