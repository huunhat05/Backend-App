package com.snaf.snaf_app.modules.campaign.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** PUT /api/v1/admin/campaigns/{id} — slug bất biến nên không có trong body. archived null = giữ nguyên. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CampaignUpdateRequest {

    @NotBlank(message = "Tên chiến dịch không được để trống")
    @Size(max = 120, message = "Tên chiến dịch tối đa 120 ký tự")
    private String name;

    @Size(max = 500, message = "URL đích tối đa 500 ký tự")
    @Pattern(regexp = "^(https?://\\S+)?$", message = "URL đích phải bắt đầu bằng http:// hoặc https://")
    private String destinationUrl;

    @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
    private String note;

    private Boolean archived;
}
