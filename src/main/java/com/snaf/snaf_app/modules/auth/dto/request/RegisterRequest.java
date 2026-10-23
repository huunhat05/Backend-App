package com.snaf.snaf_app.modules.auth.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RegisterRequest {

    @NotBlank(message = "Email không được để trống")
    @Email(message = "Email không hợp lệ")
    @Size(max = 255, message = "Email tối đa 255 ký tự")
    private String email;

    @NotBlank(message = "Mật khẩu không được để trống")
    @Size(min = 8, max = 64, message = "Mật khẩu phải từ 8 đến 64 ký tự")
    // Đồng bộ với ResetPasswordRequest.newPassword (B6) — trước đây register không có
    // ràng buộc độ phức tạp nên user có thể đăng ký bằng mật khẩu yếu (vd "aaaaaaaa")
    // nhưng lại không thể đặt lại về đúng giá trị đó qua reset-password.
    @Pattern(
            regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).+$",
            message = "Mật khẩu phải chứa ít nhất một chữ hoa, một chữ thường và một chữ số"
    )
    private String password;

    @Size(max = 100, message = "Họ tên tối đa 100 ký tự")
    private String fullName;

    @Past(message = "Ngày sinh phải là ngày trong quá khứ")
    private LocalDate dob;

    @Pattern(regexp = "MALE|FEMALE|OTHER", message = "Giới tính không hợp lệ (MALE, FEMALE hoặc OTHER)")
    private String gender;

    /** Nguồn đăng ký (UTM/clickId) — tuỳ chọn, dữ liệu rác bị bỏ qua, không làm hỏng đăng ký. */
    private AttributionRequest attribution;
}
