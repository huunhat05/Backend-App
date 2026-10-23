package com.snaf.snaf_app.modules.campaign.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** POST /api/v1/admin/campaigns — destinationUrl bỏ trống thì dùng LANDING_URL. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CampaignCreateRequest {

    @NotBlank(message = "Slug không được để trống")
    @Size(min = 3, max = 40, message = "Slug phải từ 3 đến 40 ký tự")
    @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$",
            message = "Slug chỉ gồm chữ thường, số và dấu gạch ngang (không bắt đầu/kết thúc/lặp dấu gạch)")
    private String slug;

    @NotBlank(message = "Tên chiến dịch không được để trống")
    @Size(max = 120, message = "Tên chiến dịch tối đa 120 ký tự")
    private String name;

    @Size(max = 500, message = "URL đích tối đa 500 ký tự")
    @Pattern(regexp = "^(https?://\\S+)?$", message = "URL đích phải bắt đầu bằng http:// hoặc https://")
    private String destinationUrl;

    @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
    private String note;
}
