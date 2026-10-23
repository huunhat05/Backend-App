package com.snaf.snaf_app.modules.auth.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Nguồn đăng ký do client (webapp) gửi kèm register/google login. Mọi field tuỳ chọn và CỐ Ý không
 * ràng buộc validation: dữ liệu rác bị bỏ qua ở CampaignAttributionService, không làm hỏng đăng ký.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AttributionRequest {

    /** UUID của lượt bấm link (tham số `sc`). */
    private String clickId;
    /** utm_source, vd "facebook". */
    private String source;
    private String medium;
    /** utm_campaign = slug chiến dịch. */
    private String campaign;
}
