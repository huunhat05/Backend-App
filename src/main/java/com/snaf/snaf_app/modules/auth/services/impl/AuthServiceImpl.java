package com.snaf.snaf_app.modules.auth.services.impl;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.snaf.snaf_app.modules.auth.dto.request.AttributionRequest;
import com.snaf.snaf_app.modules.auth.dto.request.ChangePasswordRequest;
import com.snaf.snaf_app.modules.auth.dto.request.ForgotPasswordRequest;
import com.snaf.snaf_app.modules.auth.dto.request.GoogleLoginRequest;
import com.snaf.snaf_app.modules.auth.dto.request.LoginRequest;
import com.snaf.snaf_app.modules.auth.dto.request.RefreshTokenRequest;
import com.snaf.snaf_app.modules.auth.dto.request.RegisterRequest;
import com.snaf.snaf_app.modules.auth.dto.request.ResendOtpRequest;
import com.snaf.snaf_app.modules.auth.dto.request.ResetPasswordRequest;
import com.snaf.snaf_app.modules.auth.dto.request.VerifyOtpRequest;
import com.snaf.snaf_app.modules.auth.dto.response.TokenResponse;
import com.snaf.snaf_app.modules.auth.dto.response.UserResponse;
import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.entity.Role;
import com.snaf.snaf_app.modules.auth.enums.AccountStatus;
import com.snaf.snaf_app.modules.auth.event.OtpEmailEvent;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.auth.repository.RoleRepository;
import com.snaf.snaf_app.modules.auth.services.AuthService;
import com.snaf.snaf_app.modules.auth.services.LoginAttemptService;
import com.snaf.snaf_app.modules.auth.services.OtpService;
import com.snaf.snaf_app.modules.auth.services.RefreshTokenService;
import com.snaf.snaf_app.modules.campaign.services.CampaignAttributionService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.caches.keys.RedisKeys;
import com.snaf.snaf_app.shared.infrastructure.flagsmith.MaintenanceState;
import com.snaf.snaf_app.shared.infrastructure.security.GoogleTokenService;
import com.snaf.snaf_app.shared.infrastructure.security.JwtService;
import com.snaf.snaf_app.shared.infrastructure.security.TokenBlacklistService;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private static final String DEFAULT_ROLE = "USER";
    private static final String ADMIN_ROLE = "ADMIN";
    private static final String BEARER_PREFIX = "Bearer ";

    private final AccountRepository accountRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final OtpService otpService;
    private final ApplicationEventPublisher eventPublisher;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final TokenBlacklistService tokenBlacklistService;
    private final GoogleTokenService googleTokenService;
    private final LoginAttemptService loginAttemptService;
    private final CampaignAttributionService campaignAttributionService;
    private final MaintenanceState maintenanceState;
    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * Đăng ký account mới:
     * 1. Lowercase email (unique index trên LOWER(email))
     * 2. Email đã tồn tại:
     *    - Đã ACTIVE (verify rồi) → báo lỗi ACCOUNT_EXISTS
     *    - LOCKED → báo lỗi ACCOUNT_LOCKED (B12: KHÔNG dùng chung nhánh ACCOUNT_EXISTS với
     *      ACTIVE — về mặt chức năng cả 2 đều chặn đăng ký lại như nhau, nhưng mã lỗi phải
     *      phản ánh đúng lý do để FE/hỗ trợ không hiểu nhầm là "email đã tồn tại bình thường")
     *    - Chưa verify (UNVERIFIED) → cho đăng ký lại: cập nhật password mới
     *      (an toàn vì email chưa verify thì chưa ai "sở hữu" account)
     * 3. Tạo account UNVERIFIED + gán role USER
     * 4. Sinh OTP → Redis → gửi mail xác thực
     *
     * B8: insert account mới dùng saveAndFlush (không phải save) — bắt buộc để
     * DataIntegrityViolationException từ race điều kiện unique index (2 request đăng ký cùng
     * email mới cùng lúc) ném ra NGAY TRONG try này. save() thường (flush trễ tới cuối
     * transaction) sẽ để exception thoát ra ngoài phạm vi try/catch, rơi xuống
     * GlobalExceptionHandler's catch-all Exception → 500 thay vì 409 sạch sẽ.
     */
    @Override
    @Transactional
    public void register(RegisterRequest request) {
        String email = request.getEmail().trim().toLowerCase();

        Account existing = accountRepository.findByEmail(email).orElse(null);
        if (existing != null) {
            if (existing.getStatus() == AccountStatus.LOCKED) {
                throw new ApiException(ErrorCode.ACCOUNT_LOCKED);
            }
            if (existing.getStatus() != AccountStatus.UNVERIFIED) {
                throw new ApiException(ErrorCode.ACCOUNT_EXISTS);
            }

            // Chưa verify → coi như đăng ký lại từ đầu
            existing.setPasswordHash(passwordEncoder.encode(request.getPassword()));
            accountRepository.save(existing);

            sendRegisterOtp(email);
            log.info("Đăng ký lại account chưa xác thực: {}", email);
            return;
        }

        Role userRole = roleRepository.findByName(DEFAULT_ROLE)
                .orElseThrow(() -> new ApiException(ErrorCode.INTERNAL_SERVER_ERROR, "Role USER chưa được seed trong DB"));

        Account account = Account.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .fullName(request.getFullName() != null ? request.getFullName().trim() : null)
                .dob(request.getDob())
                .gender(request.getGender())
                .status(AccountStatus.UNVERIFIED) // set rõ trong code, không dựa vào DB default
                .roles(Set.of(userRole))
                .build();
        // Nguồn đăng ký chỉ ghi khi TẠO account mới (nhánh đăng ký lại account UNVERIFIED ở trên bỏ qua)
        applyAttribution(account, request.getAttribution());

        try {
            accountRepository.saveAndFlush(account);
        } catch (DataIntegrityViolationException ex) {
            // Race: request khác vừa tạo account với cùng email (LOWER(email)) giữa lúc
            // findByEmail ở trên và insert này — thua cuộc thì báo lỗi sạch, không phải 500.
            log.warn("Race điều kiện khi đăng ký account mới cho {}: {}", email, ex.getMessage());
            throw new ApiException(ErrorCode.ACCOUNT_EXISTS);
        }

        sendRegisterOtp(email);
        log.info("Đăng ký account mới: {}", email);
    }

    /**
     * Xác thực email bằng OTP:
     * 1. Tìm account theo email (lowercase)
     * 2. Chặn account đã ACTIVE / bị LOCKED
     * 3. Verify OTP (sai/hết hạn/quá số lần thử → OtpService throw)
     * 4. Đổi status → ACTIVE, ghi nhận thời điểm xác thực
     */
    @Override
    @Transactional
    public void verifyRegisterOtp(VerifyOtpRequest request) {
        String email = request.getEmail().trim().toLowerCase();

        Account account = accountRepository.findByEmail(email)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));

        validateUnverified(account);

        otpService.verifyOtp(OTP_TYPE_REGISTER, email, request.getOtp());

        account.setStatus(AccountStatus.ACTIVE);
        account.setEmailVerifiedAt(LocalDateTime.now());
        accountRepository.save(account);

        log.info("Xác thực email thành công: {}", email);
    }

    /**
     * Gửi lại OTP xác thực email (OTP cũ hết hạn / thất lạc).
     * Không @Transactional: chỉ thao tác Redis + gửi mail, không ghi DB.
     * Rate limit gửi mail do OtpService đảm nhận.
     */
    @Override
    public void resendRegisterOtp(ResendOtpRequest request) {
        String email = request.getEmail().trim().toLowerCase();

        Account account = accountRepository.findByEmail(email)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));

        validateUnverified(account);

        sendRegisterOtp(email);
        log.info("Gửi lại OTP xác thực email: {}", email);
    }

    /**
     * Đăng nhập:
     * 0. Throttle (B5): email đang bị chặn do đăng nhập sai quá nhiều lần gần đây (5 lần / 15
     *    phút, xem LoginAttemptService) → từ chối NGAY, KHÔNG kiểm tra password (kể cả đúng) —
     *    chặn tạm thời qua Redis TTL, KHÔNG set AccountStatus.LOCKED (đó là khoá vĩnh viễn,
     *    khác hẳn throttle tạm thời này, và không có nơi nào trong code set LOCKED cả).
     * 1. Tìm account theo email + so khớp password (sai email hay sai password
     *    đều trả INVALID_CREDENTIALS — không để lộ email nào đã đăng ký, và đều tính là
     *    1 lần "thử sai" như nhau cho bộ đếm throttle — không để kẻ tấn công phân biệt được
     *    email tồn tại hay không qua tốc độ tăng bộ đếm)
     * 2. Chặn account chưa verify / bị khóa
     * 3. Cấp access token (JWT) + refresh token (Redis), reset bộ đếm throttle
     */
    @Override
    public TokenResponse login(LoginRequest request) {
        String email = request.getEmail().trim().toLowerCase();

        if (loginAttemptService.isBlocked(email)) {
            throw new ApiException(ErrorCode.TOO_MANY_LOGIN_ATTEMPTS);
        }

        // findWithRolesByEmail: fetch kèm roles (LAZY) vì sinh JWT cần roles
        Account account = accountRepository.findWithRolesByEmail(email).orElse(null);

        if (account == null || !passwordEncoder.matches(request.getPassword(), account.getPasswordHash())) {
            loginAttemptService.recordFailure(email);
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }

        validateActive(account);
        // Bảo trì: chỉ ADMIN (hoặc mọi user nếu allow_login=true) mới được đăng nhập
        MaintenanceState.Snapshot maintenance = maintenanceState.current();
        if (maintenance.active() && !maintenance.allowLogin()) {
            requireAdminDuringMaintenance(account, maintenance);
        }

        // Đăng nhập thành công thật sự (đúng password + account hợp lệ) → mở lại bộ đếm throttle
        loginAttemptService.resetOnSuccess(email);

        applyLoginAttribution(account, request.getAttribution(), true);

        log.info("Đăng nhập thành công: {}", email);
        return issueTokens(account);
    }

    /**
     * Đăng nhập / đăng ký bằng Google:
     * 1. Verify idToken với Google (chữ ký, audience, issuer, email_verified)
     * 2. Liên kết theo email (lowercase, giống mọi luồng account khác):
     *    - Đã tồn tại + LOCKED → chặn như login thường
     *    - Đã tồn tại + UNVERIFIED → Google đã xác thực email nên kích hoạt luôn (ACTIVE).
     *      QUAN TRỌNG (chặn pre-account-takeover): account UNVERIFIED có thể do KẺ TẤN CÔNG
     *      tạo trước bằng email nạn nhân (đăng ký xong không verify OTP), chờ nạn nhân tự
     *      đăng nhập Google để "kích hoạt hộ" account đó rồi âm thầm login lại bằng password
     *      hắn tự đặt lúc đăng ký. Vì vậy KHÔNG được giữ password cũ khi kích hoạt qua Google:
     *      cấp lại password ngẫu nhiên mới (không trả cho ai) + vô hiệu hóa OTP "register" đang
     *      chờ (nếu có) — chủ quyền email vừa được Google chứng minh, không phải password/OTP cũ.
     *    - Đã tồn tại + ACTIVE → đăng nhập bình thường, KHÔNG đổi password (chủ quyền email đã
     *      được chứng minh từ trước qua OTP lúc verify, không có gì để "chiếm" nữa)
     *    - Chưa tồn tại → tạo account mới ACTIVE, role USER, mật khẩu ngẫu nhiên
     *      (không có ý nghĩa, chỉ để cột password_hash NOT NULL — user không login
     *      bằng password được cho tới khi tự đặt lại qua forgot-password)
     * 3. Gắn/ cập nhật google_id
     * 4. Cấp token giống hệt login thường
     *
     * Xung đột google_id (hiếm, vd user đổi email chính trên Google nên email tra
     * ra không còn khớp account cũ đã liên kết sub này): chặn tạo account mới trùng
     * google_id (vi phạm unique index uq_accounts_google_id) bằng ApiException rõ ràng
     * thay vì để DataIntegrityViolationException rớt xuống thành lỗi 500.
     *
     * B8: nhánh tạo account mới insert bằng saveAndFlush (không phải save, xem lý do ở
     * register()) trong try/catch DataIntegrityViolationException. Nếu bị race (request Google
     * login khác cùng email mới vừa thắng cuộc giữa lúc findWithRolesByEmail/findByGoogleId ở
     * trên và insert này) → tra lại theo email 1 LẦN: thấy thì coi như account đó đã tồn tại,
     * áp dụng logic liên kết Google bình thường rồi đăng nhập vào nó (không tạo account trùng
     * lặp/lỗi); không thấy (constraint là google_id, hoặc race khác hiếm gặp) → báo ACCOUNT_EXISTS
     * thay vì để lộ 500 — chọn ACCOUNT_EXISTS (không phải GOOGLE_ACCOUNT_CONFLICT) vì nguyên nhân
     * thường gặp nhất của race này là 2 người cùng đăng ký email đó gần như đồng thời, tức là
     * xung đột về EMAIL, không phải về google_id.
     *
     * KHÔNG revoke refresh token/session cũ ở đây: RefreshTokenService hiện không có cách
     * tra token theo accountId (Redis chỉ index theo hash/family, không theo account) nên
     * không có gì để "revoke all" — và cũng không cần, vì login()/refresh() đều chặn account
     * UNVERIFIED (validateActive), nên KHÔNG account UNVERIFIED nào từng có thể có refresh
     * token hợp lệ trước khi tới đây. Ghi chú rõ thay vì tự chế thêm cơ chế index theo account.
     */
    @Override
    @Transactional
    public TokenResponse loginWithGoogle(GoogleLoginRequest request) {
        GoogleIdToken.Payload payload = googleTokenService.verify(request.getIdToken());

        String email = payload.getEmail().trim().toLowerCase();
        String googleId = payload.getSubject();
        String name = (String) payload.get("name");
        boolean isNewAccount = false;

        // findWithRolesByEmail: fetch kèm roles (LAZY) vì sinh JWT cần roles
        Account account = accountRepository.findWithRolesByEmail(email).orElse(null);

        if (account == null) {
            if (accountRepository.findByGoogleId(googleId).isPresent()) {
                throw new ApiException(ErrorCode.GOOGLE_ACCOUNT_CONFLICT);
            }

            Role userRole = roleRepository.findByName(DEFAULT_ROLE)
                    .orElseThrow(() -> new ApiException(ErrorCode.INTERNAL_SERVER_ERROR, "Role USER chưa được seed trong DB"));

            Account newAccount = Account.builder()
                    .email(email)
                    .passwordHash(passwordEncoder.encode(generateRandomPassword()))
                    .fullName(name != null ? name.trim() : null)
                    .status(AccountStatus.ACTIVE)
                    .emailVerifiedAt(LocalDateTime.now())
                    .googleId(googleId)
                    .roles(Set.of(userRole))
                    .build();
            // Chỉ account tạo mới mới nhận nguồn đăng ký; account Google đã có sẵn bỏ qua attribution
            applyAttribution(newAccount, request.getAttribution());

            try {
                accountRepository.saveAndFlush(newAccount);
                account = newAccount;
                isNewAccount = true;
            } catch (DataIntegrityViolationException ex) {
                log.warn("Race điều kiện khi tạo account Google mới cho {}: {}", email, ex.getMessage());
                account = accountRepository.findWithRolesByEmail(email).orElse(null);
                if (account == null) {
                    throw new ApiException(ErrorCode.ACCOUNT_EXISTS);
                }
                applyExistingAccountGoogleLink(account, googleId, name);
                accountRepository.save(account);
            }
        } else {
            applyExistingAccountGoogleLink(account, googleId, name);
            applyLoginAttribution(account, request.getAttribution(), false); // caller save ngay sau
            accountRepository.save(account);
        }

        log.info("Đăng nhập Google thành công ({}): {}", isNewAccount ? "tạo account mới" : "account có sẵn", email);
        return issueTokens(account);
    }

    /** Gán nguồn đăng ký cho account mới; mọi lỗi (kể cả service null/DB) chỉ log, không làm hỏng đăng ký. */
    private void applyAttribution(Account account, AttributionRequest attribution) {
        if (attribution == null) {
            return;
        }
        try {
            campaignAttributionService.apply(account, attribution);
        } catch (Exception ex) {
            log.warn("Bỏ qua attribution khi tạo account: {}", ex.getMessage());
        }
    }

    /**
     * Gán chiến dịch cho account CŨ khi đăng nhập (first-touch). Chỉ lưu khi có thay đổi;
     * mọi lỗi chỉ log, không làm hỏng đăng nhập. save=false khi caller tự lưu ngay sau (Google).
     */
    private void applyLoginAttribution(Account account, AttributionRequest attribution, boolean save) {
        if (attribution == null) {
            return;
        }
        try {
            if (campaignAttributionService.applyOnLogin(account, attribution) && save) {
                accountRepository.save(account);
            }
        } catch (Exception ex) {
            log.warn("Bỏ qua attribution khi đăng nhập: {}", ex.getMessage());
        }
    }

    /**
     * Áp dụng logic liên kết Google vào 1 account ĐÃ TỒN TẠI (tìm thấy theo email) — dùng chung
     * cho cả nhánh "account tồn tại từ đầu" lẫn nhánh "tạo mới bị race, tra lại thấy account của
     * request thắng cuộc" (xem B8 trong javadoc loginWithGoogle).
     */
    private void applyExistingAccountGoogleLink(Account account, String googleId, String name) {
        String email = account.getEmail();

        if (account.getStatus() == AccountStatus.LOCKED) {
            throw new ApiException(ErrorCode.ACCOUNT_LOCKED);
        }
        // Google đã xác thực email hộ mình → account UNVERIFIED (đăng ký thường
        // nhưng chưa nhập OTP) được kích hoạt luôn thay vì bắt verify lại.
        if (account.getStatus() == AccountStatus.UNVERIFIED) {
            // Chặn pre-account-takeover (xem javadoc loginWithGoogle): password + OTP đặt trước
            // khi email được xác thực đều có thể do kẻ tấn công kiểm soát → không giữ lại gì cả.
            account.setPasswordHash(passwordEncoder.encode(generateRandomPassword()));
            otpService.invalidate(OTP_TYPE_REGISTER, email);
            // fullName lúc đăng ký (chưa verify) cũng có thể do kẻ tấn công tự đặt tùy ý →
            // ưu tiên ghi đè bằng tên Google (đã xác thực) nếu có; nếu Google không trả tên
            // thì GIỮ NGUYÊN — không có dữ liệu đáng tin hơn để thay thế.
            // dob/gender: KHÔNG đụng tới — Google không cung cấp field tương ứng để đối chiếu,
            // xóa/ghi đè mù quáng không "rõ ràng an toàn" nên để nguyên (ghi chú: vẫn là dữ
            // liệu do kẻ tấn công đặt, chưa được xác thực lại).
            if (name != null) {
                account.setFullName(name.trim());
            }
            account.setStatus(AccountStatus.ACTIVE);
            account.setEmailVerifiedAt(LocalDateTime.now());
        } else if (account.getFullName() == null && name != null) {
            // Account đã ACTIVE từ trước (chủ quyền email đã chứng minh qua OTP) →
            // chỉ điền fullName nếu đang trống, không ghi đè dữ liệu người dùng đã có.
            account.setFullName(name.trim());
        }
        if (account.getGoogleId() == null) {
            account.setGoogleId(googleId);
        } else if (!account.getGoogleId().equals(googleId)) {
            // Email đã verify bởi Google (nguồn xác thực chính) nên vẫn cho đăng nhập,
            // KHÔNG ghi đè google_id cũ — chỉ log để điều tra nếu việc này lặp lại bất thường.
            log.warn("Account {} đăng nhập Google với google_id khác google_id đã lưu (cũ={}, mới={})",
                    email, account.getGoogleId(), googleId);
        }
    }

    /**
     * Sinh mật khẩu ngẫu nhiên (không trả cho user, không dùng để login) cho account
     * tạo qua Google — chỉ để thoả mãn password_hash NOT NULL, không phải bí mật cần bảo vệ kỹ.
     */
    private String generateRandomPassword() {
        byte[] bytes = new byte[24];
        secureRandom.nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    /**
     * Refresh token rotation + reuse detection:
     * 1. Rotate: token cũ chuyển thành "đã dùng", cấp token mới cùng family.
     *    Token "đã dùng" bị dùng lại → coi như bị trộm, RefreshTokenService
     *    revoke toàn bộ family và throw TOKEN_INVALID
     * 2. Kiểm tra account vẫn còn hợp lệ — nếu không thì thu hồi luôn
     *    token vừa cấp (kill cả phiên đăng nhập)
     */
    @Override
    public TokenResponse refresh(RefreshTokenRequest request) {
        // Bảo trì: non-ADMIN bị 503 TRƯỚC khi rotate — refresh token KHÔNG bị tiêu thụ/revoke nên phiên
        // vẫn sống và dùng được sau khi hết bảo trì. Token lạ/hết hạn (peek rỗng) hoặc account không
        // tồn tại → đi tiếp vào rotate để giữ nguyên hành vi/lỗi cũ, không lộ thêm thông tin.
        MaintenanceState.Snapshot maintenance = maintenanceState.current();
        if (maintenance.active()) {
            refreshTokenService.peekAccountId(request.getRefreshToken())
                    .flatMap(accountRepository::findWithRolesById)
                    .ifPresent(account -> requireAdminDuringMaintenance(account, maintenance));
        }

        RefreshTokenService.RotatedToken rotated = refreshTokenService.rotate(request.getRefreshToken());

        try {
            // findWithRolesById: fetch kèm roles (LAZY) vì sinh JWT cần roles
            Account account = accountRepository.findWithRolesById(rotated.accountId())
                    .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));

            validateActive(account);

            log.info("Refresh token thành công: {}", account.getEmail());
            return TokenResponse.builder()
                    .accessToken(jwtService.generateAccessToken(account))
                    .refreshToken(rotated.newToken())
                    .expiresIn(jwtService.getAccessTokenTtl())
                    .build();
        } catch (ApiException ex) {
            // Account bị khóa / không còn tồn tại → token mới vừa cấp cũng phải chết theo
            refreshTokenService.revoke(rotated.newToken());
            throw ex;
        }
    }

    /**
     * Đăng xuất: thu hồi refresh token + toàn bộ family của nó (idempotent),
     * đồng thời blacklist access token đến khi hết hạn — sau logout,
     * access token (kể cả khi đã bị đánh cắp) không còn dùng được.
     */
    @Override
    public void logout(RefreshTokenRequest request, String authorizationHeader) {
        refreshTokenService.revoke(request.getRefreshToken());
        blacklistAccessToken(authorizationHeader);
        log.info("Đăng xuất: refresh token đã thu hồi, access token đã blacklist");
    }

    /**
     * Quên mật khẩu:
     * 1. Lowercase email, tìm account
     * 2. Chỉ sinh & gửi OTP đặt lại mật khẩu khi account tồn tại VÀ đang ACTIVE
     *    (UNVERIFIED/LOCKED hoặc email không tồn tại → bỏ qua âm thầm)
     * 3. Luôn trả về như nhau cho phía controller → chống dò email (user enumeration)
     * Không @Transactional: chỉ thao tác Redis + gửi mail, không ghi DB.
     */
    @Override
    public void forgotPassword(ForgotPasswordRequest request) {
        String email = request.getEmail().trim().toLowerCase();

        Account account = accountRepository.findByEmail(email).orElse(null);
        if (account == null || account.getStatus() != AccountStatus.ACTIVE) {
            // Không lộ việc email có tồn tại / trạng thái account hay không
            log.info("Yêu cầu quên mật khẩu cho email không hợp lệ (bỏ qua âm thầm): {}", email);
            return;
        }

        sendResetPasswordOtp(email);
        log.info("Gửi OTP đặt lại mật khẩu: {}", email);
    }

    /**
     * Đặt lại mật khẩu bằng OTP:
     * 1. Tìm account theo email (lowercase)
     * 2. Account phải ACTIVE (chưa verify / bị khóa → không cho đặt lại)
     * 3. Verify OTP (type reset_password) — sai/hết hạn/quá số lần thử → OtpService throw
     * 4. Mã hóa BCrypt mật khẩu mới và lưu
     * 5. B3/B2: thu hồi TOÀN BỘ refresh-token session hiện có của account (mọi thiết bị) —
     *    mật khẩu vừa đổi (thường vì nghi bị lộ) thì mọi phiên đăng nhập cũ phải chết theo,
     *    không chỉ riêng phiên hiện tại. Access token KHÔNG bị blacklist ở đây — TTL access
     *    token chỉ 5 phút (app.jwt.access-token-ttl) nên chấp nhận được, không cần thiết phải
     *    thu hồi chủ động (khác với logout, vốn không biết access token có bị đánh cắp không).
     *    Refresh token phát hành TRƯỚC KHI tính năng revokeAllForAccount tồn tại sẽ không nằm
     *    trong chỉ mục và KHÔNG bị revoke — xem javadoc RefreshTokenService.revokeAllForAccount.
     */
    @Override
    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        String email = request.getEmail().trim().toLowerCase();

        Account account = accountRepository.findByEmail(email)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));

        validateActive(account);

        otpService.verifyOtp(OTP_TYPE_RESET_PASSWORD, email, request.getOtp());

        account.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        accountRepository.save(account);

        refreshTokenService.revokeAllForAccount(account.getId());

        log.info("Đặt lại mật khẩu thành công, đã thu hồi mọi phiên đăng nhập cũ: {}", email);
    }

    /**
     * Đổi mật khẩu khi đã đăng nhập — xem javadoc AuthService.changePassword().
     */
    @Override
    @Transactional
    public void changePassword(UUID accountId, ChangePasswordRequest request) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));

        if (!passwordEncoder.matches(request.getCurrentPassword(), account.getPasswordHash())) {
            throw new ApiException(ErrorCode.CURRENT_PASSWORD_INCORRECT);
        }

        account.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        accountRepository.save(account);

        refreshTokenService.revokeAllForAccount(account.getId());

        log.info("Đổi mật khẩu thành công, đã thu hồi mọi phiên đăng nhập cũ: {}", account.getEmail());
    }

    /**
     * Lấy thông tin profile của account đang đăng nhập.
     * Dùng findWithRolesById (@EntityGraph) để eager-load roles, tránh LazyInitializationException.
     */
    @Override
    @Transactional(readOnly = true)
    public UserResponse getCurrentUser(UUID accountId) {
        Account account = accountRepository.findWithRolesById(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));

        // Bảo trì: /me chỉ trả cho ADMIN (filter đã cho qua vì chưa biết role)
        MaintenanceState.Snapshot maintenance = maintenanceState.current();
        if (maintenance.active()) {
            requireAdminDuringMaintenance(account, maintenance);
        }

        Set<String> roleNames = account.getRoles().stream()
                .map(Role::getName)
                .collect(Collectors.toSet());

        return UserResponse.builder()
                .id(account.getId())
                .fullName(account.getFullName())
                .email(account.getEmail())
                .status(account.getStatus())
                .roles(roleNames)
                .dob(account.getDob())
                .gender(account.getGender())
                .emailVerifiedAt(account.getEmailVerifiedAt())
                .createdAt(account.getCreatedAt())
                .build();
    }

    /**
     * Blacklist access token lấy từ header Authorization.
     * Header thiếu / token hết hạn / không hợp lệ → bỏ qua (token đã chết
     * thì không còn gì để thu hồi) — không được làm fail luồng logout.
     */
    private void blacklistAccessToken(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith(BEARER_PREFIX)) {
            return;
        }
        try {
            tokenBlacklistService.blacklist(authorizationHeader.substring(BEARER_PREFIX.length()));
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("Bỏ qua blacklist access token khi logout (token hết hạn/không hợp lệ): {}", ex.getMessage());
        }
    }

    /** Cấp cặp access token + refresh token cho account. */
    private TokenResponse issueTokens(Account account) {
        return TokenResponse.builder()
                .accessToken(jwtService.generateAccessToken(account))
                .refreshToken(refreshTokenService.issue(account.getId()))
                .expiresIn(jwtService.getAccessTokenTtl())
                .build();
    }

    /**
     * Đang bảo trì: account không có role ADMIN → 503 MAINTENANCE kèm message từ Flagsmith (nếu có).
     * Caller tự kiểm tra maintenance.active() (và allow_login với login) trước khi gọi.
     */
    private void requireAdminDuringMaintenance(Account account, MaintenanceState.Snapshot maintenance) {
        boolean isAdmin = account.getRoles() != null
                && account.getRoles().stream().anyMatch(r -> ADMIN_ROLE.equals(r.getName()));
        if (isAdmin) {
            return;
        }
        String message = maintenance.message();
        throw (message != null && !message.isBlank())
                ? new ApiException(ErrorCode.MAINTENANCE, message)
                : new ApiException(ErrorCode.MAINTENANCE);
    }

    /** Account phải ACTIVE mới được đăng nhập / refresh token. */
    private void validateActive(Account account) {
        if (account.getStatus() == AccountStatus.UNVERIFIED) {
            throw new ApiException(ErrorCode.ACCOUNT_NOT_VERIFIED);
        }
        if (account.getStatus() == AccountStatus.LOCKED) {
            throw new ApiException(ErrorCode.ACCOUNT_LOCKED);
        }
    }

    /**
     * Sinh OTP đăng ký (đã gồm rate limit — lỗi rate limit throw ngay tại đây
     * để user nhận được response lỗi), rồi publish event gửi mail.
     * Mail được gửi bất đồng bộ SAU KHI transaction commit (OtpEmailListener)
     * — không giữ DB connection trong lúc chờ SMTP.
     */
    private void sendRegisterOtp(String email) {
        String otp = otpService.generateOtp(OTP_TYPE_REGISTER, email);
        eventPublisher.publishEvent(new OtpEmailEvent(email, otp, RedisKeys.TTL_OTP / 60));
    }

    /**
     * Sinh OTP đặt lại mật khẩu (đã gồm rate limit) rồi publish event gửi mail.
     * Dùng chung cơ chế gửi mail bất đồng bộ với OTP đăng ký (OtpEmailListener).
     */
    private void sendResetPasswordOtp(String email) {
        String otp = otpService.generateOtp(OTP_TYPE_RESET_PASSWORD, email);
        eventPublisher.publishEvent(new OtpEmailEvent(email, otp, RedisKeys.TTL_OTP / 60));
    }

    /** Account phải đang UNVERIFIED mới được verify/resend OTP đăng ký. */
    private void validateUnverified(Account account) {
        if (account.getStatus() == AccountStatus.ACTIVE) {
            throw new ApiException(ErrorCode.ACCOUNT_ALREADY_VERIFIED);
        }
        if (account.getStatus() == AccountStatus.LOCKED) {
            throw new ApiException(ErrorCode.ACCOUNT_LOCKED);
        }
    }
}
