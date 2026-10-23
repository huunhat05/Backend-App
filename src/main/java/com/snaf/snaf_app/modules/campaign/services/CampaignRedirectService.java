package com.snaf.snaf_app.modules.campaign.services;

public interface CampaignRedirectService {

    /**
     * Tra link theo code và trả URL để redirect (302). KHÔNG BAO GIỜ ném lỗi: code lạ/đã lưu trữ/lỗi hệ thống
     * đều trả về LANDING_URL. Link hợp lệ thì ghi 1 lượt bấm (async) và gắn utm_* + sc vào URL đích.
     *
     * @param record false (vd HEAD request) thì chỉ dựng URL, không ghi click
     */
    String resolveRedirect(String code, String clientIp, String userAgent, boolean record);
}
