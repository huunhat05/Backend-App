package com.snaf.snaf_app.modules.campaign.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

/** GET /api/v1/admin/acquisition — theo utm_source thô; account không có nguồn gom vào "organic". */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AcquisitionResponse {

    private List<SourceItem> bySource;

    @Getter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class SourceItem {
        private String source;
        private long signups;
        private long proBuyers;
    }
}
