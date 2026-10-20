package com.snaf.snaf_app.modules.admin.services.impl;

import com.snaf.snaf_app.modules.admin.dto.response.AdminUserDetailResponse;
import com.snaf.snaf_app.modules.admin.dto.response.AdminUserResponse;
import com.snaf.snaf_app.modules.admin.repository.AdminAccountRepository;
import com.snaf.snaf_app.modules.admin.repository.AdminStatsRepository;
import com.snaf.snaf_app.modules.admin.services.AdminUserService;
import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.entity.Role;
import com.snaf.snaf_app.modules.auth.enums.AccountStatus;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.auth.services.RefreshTokenService;
import com.snaf.snaf_app.modules.billing.dto.response.AdminPaymentOrderResponse;
import com.snaf.snaf_app.modules.billing.repository.PaymentOrderRepository;
import com.snaf.snaf_app.modules.review.services.ReviewService;
import com.snaf.snaf_app.modules.subscription.enums.Plan;
import com.snaf.snaf_app.modules.subscription.services.EntitlementService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.response.PageResponse;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Quản lý user cho admin: tìm kiếm, xem chi tiết, khóa/mở khóa.
 *
 * Khóa = status LOCKED + thu hồi mọi refresh token → login/refresh đều bị chặn. Access token đang
 * có vẫn dùng được tới khi hết hạn (tối đa access-token-ttl = 5 phút) vì JWT filter không đọc DB.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserServiceImpl implements AdminUserService {

    private static final int MAX_PAGE_SIZE = 100;

    private final AdminAccountRepository adminAccountRepository;
    private final AccountRepository accountRepository;
    private final AdminStatsRepository statsRepository;
    private final PaymentOrderRepository orderRepository;
    private final EntitlementService entitlementService;
    private final ReviewService reviewService;
    private final RefreshTokenService refreshTokenService;

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AdminUserResponse> search(String q, String status, String plan, int page, int size) {
        LocalDateTime nowVn = nowVn();
        Page<Account> accounts = adminAccountRepository.search(parseStatuses(status), toLike(q), parsePlan(plan),
                nowVn, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE)));

        List<UUID> ids = accounts.getContent().stream().map(Account::getId).toList();
        Map<UUID, LocalDateTime> proEnds = statsRepository.proEndsByAccount(ids, nowVn);
        Map<UUID, AdminStatsRepository.PaidTotals> paid = statsRepository.paidTotalsByAccount(ids);
        return PageResponse.of(accounts.map(a -> toResponse(a, proEnds.get(a.getId()), paid.get(a.getId()))));
    }

    @Override
    @Transactional(readOnly = true)
    public AdminUserDetailResponse getDetail(UUID accountId) {
        Account account = accountRepository.findWithRolesById(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));
        return AdminUserDetailResponse.builder()
                .user(toResponse(account))
                .dob(account.getDob())
                .gender(account.getGender())
                .roles(account.getRoles().stream().map(Role::getName).collect(Collectors.toSet()))
                .emailVerifiedAt(account.getEmailVerifiedAt())
                .entitlements(entitlementService.getEntitlements(accountId))
                .recentOrders(orderRepository.findTop20ByAccountIdOrderByCreatedAtDesc(accountId).stream()
                        .map(o -> AdminPaymentOrderResponse.builder()
                                .id(o.getId())
                                .orderCode(o.getOrderCode())
                                .accountId(o.getAccountId())
                                .email(account.getEmail())
                                .fullName(account.getFullName())
                                .cycle(o.getCycle())
                                .amount(o.getAmount())
                                .days(o.getDays())
                                .status(o.getStatus())
                                .createdAt(o.getCreatedAt())
                                .expiresAt(o.getExpiresAt())
                                .paidAt(o.getPaidAt())
                                .canceledAt(o.getCanceledAt())
                                .sepayTransactionId(o.getSepayTransactionId())
                                .build())
                        .toList())
                .review(reviewService.getMine(accountId))
                .build();
    }

    @Override
    @Transactional
    public AdminUserResponse lock(UUID accountId, UUID adminId) {
        if (accountId.equals(adminId)) {
            throw new ApiException(ErrorCode.CANNOT_LOCK_SELF);
        }
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));
        if (account.getStatus() != AccountStatus.LOCKED) {
            account.setStatus(AccountStatus.LOCKED);
            refreshTokenService.revokeAllForAccount(accountId);
            log.info("Admin {} khóa account {} ({})", adminId, accountId, account.getEmail());
        }
        return toResponse(account);
    }

    @Override
    @Transactional
    public AdminUserResponse unlock(UUID accountId, UUID adminId) {
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));
        if (account.getStatus() == AccountStatus.LOCKED) {
            // Account chưa từng xác thực email (đăng ký thường, chưa nhập OTP) → trả về UNVERIFIED.
            boolean verified = account.getEmailVerifiedAt() != null || account.getGoogleId() != null;
            account.setStatus(verified ? AccountStatus.ACTIVE : AccountStatus.UNVERIFIED);
            log.info("Admin {} mở khóa account {} ({}) → {}", adminId, accountId, account.getEmail(),
                    account.getStatus());
        }
        return toResponse(account);
    }

    private AdminUserResponse toResponse(Account account) {
        List<UUID> ids = List.of(account.getId());
        return toResponse(account, statsRepository.proEndsByAccount(ids, nowVn()).get(account.getId()),
                statsRepository.paidTotalsByAccount(ids).get(account.getId()));
    }

    private static AdminUserResponse toResponse(Account a, LocalDateTime proEndsAt,
                                                AdminStatsRepository.PaidTotals paid) {
        return AdminUserResponse.builder()
                .id(a.getId())
                .email(a.getEmail())
                .fullName(a.getFullName())
                .status(a.getStatus())
                .google(a.getGoogleId() != null)
                .createdAt(a.getCreatedAt())
                .plan(proEndsAt != null ? Plan.PRO : Plan.FREE)
                .proExpiresAt(proEndsAt)
                .paidOrders(paid != null ? paid.orders() : 0)
                .totalPaid(paid != null ? paid.amount() : 0)
                .build();
    }

    private static Set<AccountStatus> parseStatuses(String raw) {
        if (raw == null || raw.isBlank()) {
            return EnumSet.allOf(AccountStatus.class);
        }
        try {
            return Arrays.stream(raw.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(s -> AccountStatus.valueOf(s.toUpperCase(Locale.ROOT)))
                    .collect(Collectors.toCollection(() -> EnumSet.noneOf(AccountStatus.class)));
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "status không hợp lệ: " + raw);
        }
    }

    private static String parsePlan(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String plan = raw.trim().toUpperCase(Locale.ROOT);
        if (!plan.equals("PRO") && !plan.equals("FREE")) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "plan phải là PRO hoặc FREE");
        }
        return plan;
    }

    private static String toLike(String q) {
        return q == null || q.isBlank() ? "" : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
    }

    private static LocalDateTime nowVn() {
        return LocalDateTime.now(DateUtils.VN_ZONE);
    }
}
