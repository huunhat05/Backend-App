package com.snaf.snaf_app.modules.home.services;

import com.snaf.snaf_app.modules.home.dto.response.HomeSummaryResponse;

import java.util.UUID;

public interface HomeService {

    /** `rawDate` = "hôm nay" theo giờ máy client (yyyy-MM-dd); null/rỗng → hôm nay theo giờ VN. */
    HomeSummaryResponse getSummary(UUID accountId, String rawDate);
}
