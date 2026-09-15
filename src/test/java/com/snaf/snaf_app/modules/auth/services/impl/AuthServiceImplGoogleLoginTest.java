package com.snaf.snaf_app.modules.auth.services.impl;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.snaf.snaf_app.modules.auth.dto.request.GoogleLoginRequest;
import com.snaf.snaf_app.modules.auth.dto.response.TokenResponse;
import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.entity.Role;
import com.snaf.snaf_app.modules.auth.enums.AccountStatus;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.auth.repository.RoleRepository;
import com.snaf.snaf_app.modules.auth.services.AuthService;
import com.snaf.snaf_app.modules.auth.services.LoginAttemptService;
import com.snaf.snaf_app.modules.auth.services.OtpService;
import com.snaf.snaf_app.modules.auth.services.RefreshTokenService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.security.GoogleTokenService;
import com.snaf.snaf_app.shared.infrastructure.security.JwtService;
import com.snaf.snaf_app.shared.infrastructure.security.TokenBlacklistService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit test cho AuthServiceImpl.loginWithGoogle: bao phủ mọi kịch bản liên kết
 * account theo email (account mới / đã tồn tại ACTIVE-UNVERIFIED-LOCKED / xung đột
 * google_id) — KHÔNG cần DB/Redis thật, mọi dependency đều mock.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplGoogleLoginTest {

    private static final String GOOGLE_ID = "google-sub-123";

    @Mock private AccountRepository accountRepository;
    @Mock private RoleRepository roleRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private OtpService otpService;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private JwtService jwtService;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private TokenBlacklistService tokenBlacklistService;
    @Mock private GoogleTokenService googleTokenService;
    @Mock private LoginAttemptService loginAttemptService;

    @InjectMocks
    private AuthServiceImpl authService;

    private GoogleLoginRequest request;

    @BeforeEach
    void setUp() {
        request = GoogleLoginRequest.builder().idToken("raw-google-id-token").build();
    }

    private GoogleIdToken.Payload payload(String email, String name) {
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.setEmail(email);
        payload.setSubject(GOOGLE_ID);
        payload.setEmailVerified(true);
        if (name != null) {
            payload.set("name", name);
        }
        return payload;
    }

    private Role userRole() {
        return Role.builder().id(UUID.randomUUID()).name("USER").build();
    }

    private void stubIssueTokens() {
        when(jwtService.generateAccessToken(any())).thenReturn("access-token");
        when(jwtService.getAccessTokenTtl()).thenReturn(300L);
        when(refreshTokenService.issue(any())).thenReturn("refresh-token");
    }

    // a. Email hoàn toàn mới → tạo account mới ACTIVE, role USER, googleId, emailVerifiedAt, password ngẫu nhiên đã mã hoá
    @Test
    void loginWithGoogle_newEmail_createsActiveAccountAndReturnsTokens() {
        when(googleTokenService.verify(request.getIdToken())).thenReturn(payload("new.user@gmail.com", "New User"));
        when(accountRepository.findWithRolesByEmail("new.user@gmail.com")).thenReturn(Optional.empty());
        when(accountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.empty());
        when(roleRepository.findByName("USER")).thenReturn(Optional.of(userRole()));
        when(passwordEncoder.encode(anyString())).thenReturn("encoded-random-password");
        // B8: nhánh tạo account mới dùng saveAndFlush (không phải save) để DataIntegrityViolationException
        // từ race điều kiện unique index ném ra ngay trong try, xem AuthServiceImpl.loginWithGoogle javadoc.
        when(accountRepository.saveAndFlush(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
        stubIssueTokens();

        TokenResponse result = authService.loginWithGoogle(request);

        assertThat(result.getAccessToken()).isEqualTo("access-token");
        assertThat(result.getRefreshToken()).isEqualTo("refresh-token");

        ArgumentCaptor<Account> captor = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).saveAndFlush(captor.capture());
        Account saved = captor.getValue();
        assertThat(saved.getEmail()).isEqualTo("new.user@gmail.com");
        assertThat(saved.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(saved.getGoogleId()).isEqualTo(GOOGLE_ID);
        assertThat(saved.getEmailVerifiedAt()).isNotNull();
        assertThat(saved.getPasswordHash()).isEqualTo("encoded-random-password");
        assertThat(saved.getFullName()).isEqualTo("New User");
        assertThat(saved.getRoles()).extracting(Role::getName).containsExactly("USER");
    }

    // b. Account thường (email/password) đã ACTIVE → đăng nhập, chỉ gắn googleId, KHÔNG đổi password, không tạo account mới.
    //    Khác với account UNVERIFIED (xem test d): account ACTIVE đã tự chứng minh chủ quyền email
    //    qua OTP từ trước, nên KHÔNG có gì để "chiếm" — password/OTP không được đụng tới.
    @Test
    void loginWithGoogle_existingActivePasswordAccount_linksGoogleIdWithoutTouchingPassword() {
        Account existing = Account.builder()
                .id(UUID.randomUUID())
                .email("user@gmail.com")
                .passwordHash("original-bcrypt-hash")
                .status(AccountStatus.ACTIVE)
                .roles(Set.of(userRole()))
                .build();

        when(googleTokenService.verify(request.getIdToken())).thenReturn(payload("user@gmail.com", "User Name"));
        when(accountRepository.findWithRolesByEmail("user@gmail.com")).thenReturn(Optional.of(existing));
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
        stubIssueTokens();

        TokenResponse result = authService.loginWithGoogle(request);

        assertThat(result.getAccessToken()).isEqualTo("access-token");
        assertThat(existing.getPasswordHash()).isEqualTo("original-bcrypt-hash");
        assertThat(existing.getGoogleId()).isEqualTo(GOOGLE_ID);
        assertThat(existing.getStatus()).isEqualTo(AccountStatus.ACTIVE);

        verify(accountRepository, times(1)).save(any(Account.class));
        verify(accountRepository, never()).findByGoogleId(any());
        verify(roleRepository, never()).findByName(any());
        verify(passwordEncoder, never()).encode(any());
        verify(otpService, never()).invalidate(any(), any());
    }

    // c. Email Google khác hoa/thường + khoảng trắng vẫn khớp account cũ (chuẩn hoá y hệt login thường)
    @Test
    void loginWithGoogle_emailDiffersInCaseAndWhitespace_stillMatchesExistingAccount() {
        Account existing = Account.builder()
                .id(UUID.randomUUID())
                .email("user@gmail.com")
                .passwordHash("original-bcrypt-hash")
                .status(AccountStatus.ACTIVE)
                .roles(Set.of(userRole()))
                .build();

        when(googleTokenService.verify(request.getIdToken())).thenReturn(payload("  User@Gmail.com  ", null));
        when(accountRepository.findWithRolesByEmail("user@gmail.com")).thenReturn(Optional.of(existing));
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
        stubIssueTokens();

        authService.loginWithGoogle(request);

        verify(accountRepository).findWithRolesByEmail(eq("user@gmail.com"));
        assertThat(existing.getGoogleId()).isEqualTo(GOOGLE_ID);
    }

    // d. Account UNVERIFIED (đăng ký thường, chưa nhập OTP) → Google xác thực hộ, account được kích hoạt.
    //    Chặn pre-account-takeover: password đặt trước khi email được xác thực KHÔNG được giữ lại
    //    (attacker có thể đã đăng ký sẵn bằng email nạn nhân, chờ nạn nhân "kích hoạt hộ" qua Google
    //    rồi login lại bằng password attacker tự đặt) → phải bị thay bằng password ngẫu nhiên mới,
    //    và OTP "register" đang chờ (nếu có) phải bị vô hiệu hóa.
    @Test
    void loginWithGoogle_existingUnverifiedAccount_rotatesPasswordInvalidatesOtpAndBecomesActive() {
        Account existing = Account.builder()
                .id(UUID.randomUUID())
                .email("user@gmail.com")
                .passwordHash("original-bcrypt-hash") // có thể do attacker đặt lúc đăng ký giả mạo
                .status(AccountStatus.UNVERIFIED)
                .roles(Set.of(userRole()))
                .build();
        assertThat(existing.getEmailVerifiedAt()).isNull();

        when(googleTokenService.verify(request.getIdToken())).thenReturn(payload("user@gmail.com", "Real User"));
        when(accountRepository.findWithRolesByEmail("user@gmail.com")).thenReturn(Optional.of(existing));
        when(passwordEncoder.encode(anyString())).thenReturn("new-random-encoded-password");
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
        stubIssueTokens();

        TokenResponse result = authService.loginWithGoogle(request);

        assertThat(result.getAccessToken()).isEqualTo("access-token");
        assertThat(existing.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(existing.getEmailVerifiedAt()).isNotNull();

        // Password cũ (đặt trước khi email được xác thực) KHÔNG được giữ lại — phải đổi sang
        // mật khẩu ngẫu nhiên mới, không dùng lại giá trị nào của attacker.
        assertThat(existing.getPasswordHash())
                .isEqualTo("new-random-encoded-password")
                .isNotEqualTo("original-bcrypt-hash");

        // fullName lúc đăng ký giả mạo cũng không đáng tin → ưu tiên tên Google đã xác thực
        assertThat(existing.getFullName()).isEqualTo("Real User");

        // OTP "register" đang chờ (nếu attacker/victim từng thấy) phải bị vô hiệu hóa
        verify(otpService).invalidate(AuthService.OTP_TYPE_REGISTER, "user@gmail.com");

        // GHI CHÚ: không có gì để "revoke all refresh token" ở đây — RefreshTokenService hiện
        // không index token theo accountId (chỉ theo hash/family), và login()/refresh() đều
        // chặn account UNVERIFIED (validateActive) nên KHÔNG thể tồn tại refresh token hợp lệ
        // nào cho account này trước khi tới đây. Xác nhận rõ ràng: refreshTokenService chỉ được
        // gọi đúng 1 lần để issue token MỚI, không có lệnh revoke nào (không có gì để revoke).
        verify(refreshTokenService, times(1)).issue(existing.getId());
        verify(refreshTokenService, never()).revoke(any());
    }

    // e. Account LOCKED → chặn như login thường, không cấp token
    @Test
    void loginWithGoogle_existingLockedAccount_throwsAccountLocked() {
        Account existing = Account.builder()
                .id(UUID.randomUUID())
                .email("user@gmail.com")
                .passwordHash("original-bcrypt-hash")
                .status(AccountStatus.LOCKED)
                .roles(Set.of(userRole()))
                .build();

        when(googleTokenService.verify(request.getIdToken())).thenReturn(payload("user@gmail.com", null));
        when(accountRepository.findWithRolesByEmail("user@gmail.com")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> authService.loginWithGoogle(request))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_LOCKED);

        verify(accountRepository, never()).save(any());
        verifyNoInteractions(jwtService);
        verifyNoInteractions(refreshTokenService);
    }

    // f. Account đã liên kết đúng google_id từ trước → đăng nhập bình thường, không có gì đổi
    @Test
    void loginWithGoogle_accountAlreadyLinkedToSameGoogleId_logsInWithoutChanges() {
        Account existing = Account.builder()
                .id(UUID.randomUUID())
                .email("user@gmail.com")
                .passwordHash("original-bcrypt-hash")
                .status(AccountStatus.ACTIVE)
                .googleId(GOOGLE_ID)
                .roles(Set.of(userRole()))
                .build();

        when(googleTokenService.verify(request.getIdToken())).thenReturn(payload("user@gmail.com", null));
        when(accountRepository.findWithRolesByEmail("user@gmail.com")).thenReturn(Optional.of(existing));
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
        stubIssueTokens();

        authService.loginWithGoogle(request);

        assertThat(existing.getGoogleId()).isEqualTo(GOOGLE_ID);
        assertThat(existing.getPasswordHash()).isEqualTo("original-bcrypt-hash");
        assertThat(existing.getStatus()).isEqualTo(AccountStatus.ACTIVE);
    }

    // g. Token Google không hợp lệ → GoogleTokenService throw, không đụng gì tới repository/token issuing
    @Test
    void loginWithGoogle_invalidGoogleToken_propagatesErrorWithoutTouchingRepositories() {
        when(googleTokenService.verify(request.getIdToken()))
                .thenThrow(new ApiException(ErrorCode.GOOGLE_TOKEN_INVALID));

        assertThatThrownBy(() -> authService.loginWithGoogle(request))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOOGLE_TOKEN_INVALID);

        verifyNoInteractions(accountRepository);
        verifyNoInteractions(roleRepository);
        verifyNoInteractions(jwtService);
        verifyNoInteractions(refreshTokenService);
    }

    // h. google_id đã thuộc về 1 account khác (vd user đổi email chính trên Google) → không được
    //    tạo account mới trùng google_id (sẽ vi phạm unique index) — phải chặn bằng lỗi rõ ràng
    @Test
    void loginWithGoogle_googleIdAlreadyLinkedToDifferentAccount_throwsConflictInsteadOfCreatingDuplicate() {
        Account otherAccount = Account.builder()
                .id(UUID.randomUUID())
                .email("old.email@gmail.com")
                .passwordHash("hash")
                .status(AccountStatus.ACTIVE)
                .googleId(GOOGLE_ID)
                .roles(Set.of(userRole()))
                .build();

        when(googleTokenService.verify(request.getIdToken())).thenReturn(payload("new.email@gmail.com", null));
        when(accountRepository.findWithRolesByEmail("new.email@gmail.com")).thenReturn(Optional.empty());
        when(accountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(otherAccount));

        assertThatThrownBy(() -> authService.loginWithGoogle(request))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOOGLE_ACCOUNT_CONFLICT);

        verify(accountRepository, never()).save(any());
        verifyNoInteractions(roleRepository);
        verifyNoInteractions(jwtService);
        verifyNoInteractions(refreshTokenService);
    }

    // i. B8: race điều kiện lúc tạo account mới — request khác vừa insert cùng email mới GIỮA lúc
    // findWithRolesByEmail (thấy rỗng) và saveAndFlush (insert) của request này. saveAndFlush phải
    // ném DataIntegrityViolationException (unique index accounts(LOWER(email))); thay vì để lộ ra
    // thành 500, phải tra lại theo email 1 lần: thấy account của request thắng cuộc thì đăng nhập
    // (liên kết Google) vào NÓ, không tạo trùng.
    @Test
    void loginWithGoogle_raceOnNewAccountInsert_retriesLookupAndLogsIntoWinnerAccount() {
        Account winnerAccount = Account.builder()
                .id(UUID.randomUUID())
                .email("new.user@gmail.com")
                .passwordHash("winner-hash")
                .status(AccountStatus.ACTIVE)
                .roles(Set.of(userRole()))
                .build();

        when(googleTokenService.verify(request.getIdToken())).thenReturn(payload("new.user@gmail.com", "New User"));
        // Lần đầu tra không thấy (chưa có account) — request kia insert xong TRƯỚC saveAndFlush của mình
        when(accountRepository.findWithRolesByEmail("new.user@gmail.com"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winnerAccount));
        when(accountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.empty());
        when(roleRepository.findByName("USER")).thenReturn(Optional.of(userRole()));
        when(passwordEncoder.encode(anyString())).thenReturn("encoded-random-password");
        when(accountRepository.saveAndFlush(any(Account.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint uq_accounts_email"));
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
        stubIssueTokens();

        TokenResponse result = authService.loginWithGoogle(request);

        assertThat(result.getAccessToken()).isEqualTo("access-token");
        assertThat(winnerAccount.getGoogleId()).isEqualTo(GOOGLE_ID);

        verify(accountRepository, times(2)).findWithRolesByEmail("new.user@gmail.com");
        verify(accountRepository).saveAndFlush(any(Account.class));
        verify(accountRepository).save(winnerAccount);
    }

    // j. B8: race điều kiện lúc tạo account mới nhưng tra lại lần 2 VẪN không thấy (constraint
    // thực chất là google_id, hoặc race hiếm gặp khác) — phải báo lỗi rõ ràng, không phải 500.
    @Test
    void loginWithGoogle_raceOnNewAccountInsert_secondLookupStillMissing_throwsAccountExists() {
        when(googleTokenService.verify(request.getIdToken())).thenReturn(payload("new.user@gmail.com", null));
        when(accountRepository.findWithRolesByEmail("new.user@gmail.com")).thenReturn(Optional.empty());
        when(accountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.empty());
        when(roleRepository.findByName("USER")).thenReturn(Optional.of(userRole()));
        when(passwordEncoder.encode(anyString())).thenReturn("encoded-random-password");
        when(accountRepository.saveAndFlush(any(Account.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint"));

        assertThatThrownBy(() -> authService.loginWithGoogle(request))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_EXISTS);

        verify(accountRepository, never()).save(any());
        verifyNoInteractions(jwtService);
        verifyNoInteractions(refreshTokenService);
    }
}
