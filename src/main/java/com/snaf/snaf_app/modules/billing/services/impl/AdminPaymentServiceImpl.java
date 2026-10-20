package com.snaf.snaf_app.modules.billing.services.impl;

import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.billing.dto.request.MatchTransactionRequest;
import com.snaf.snaf_app.modules.billing.dto.request.ResolveTransactionRequest;
import com.snaf.snaf_app.modules.billing.dto.response.AdminPaymentOrderDetailResponse;
import com.snaf.snaf_app.modules.billing.dto.response.AdminPaymentOrderResponse;
import com.snaf.snaf_app.modules.billing.dto.response.AdminPaymentTransactionResponse;
import com.snaf.snaf_app.modules.billing.entity.PaymentOrder;
import com.snaf.snaf_app.modules.billing.entity.PaymentTransaction;
import com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus;
import com.snaf.snaf_app.modules.billing.enums.PaymentResolution;
import com.snaf.snaf_app.modules.billing.enums.PaymentTransactionStatus;
import com.snaf.snaf_app.modules.billing.repository.PaymentOrderRepository;
import com.snaf.snaf_app.modules.billing.repository.PaymentTransactionRepository;
import com.snaf.snaf_app.modules.billing.services.AdminPaymentService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.response.PageResponse;
import com.snaf.snaf_app.shared.common.util.AdminDateRange;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Đối soát thanh toán cho admin: tra cứu đơn/giao dịch, gợi ý đơn khớp, gán tay, đánh dấu hoàn
 * tiền/bỏ qua. Webhook tự động ở SepayPaymentProcessor; ở đây chỉ xử lý các giao dịch có status
 * thuộc PaymentTransactionStatus.NEEDS_ACTION và chưa có resolution.
 *
 * Thứ tự khóa: giao dịch → đơn → account (EntitlementService). Webhook khóa đơn → account và chỉ
 * INSERT giao dịch mới (không khóa giao dịch cũ) nên không tạo vòng deadlock.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminPaymentServiceImpl implements AdminPaymentService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_CANDIDATES = 10;
    /** Gợi ý đơn tạo trong 72h trước lúc tiền về (user có thể chuyển khoản muộn sau khi QR hết hạn). */
    private static final long CANDIDATE_LOOKBACK_HOURS = 72;
    private static final long CANDIDATE_LOOKAHEAD_MINUTES = 10;
    /** Lọc "cần xử lý" không giới hạn ngày khi không truyền from/to — không để sót giao dịch cũ. */
    private static final LocalDateTime ALL_TIME_FROM = LocalDateTime.of(2000, 1, 1, 0, 0);
    private static final LocalDateTime ALL_TIME_TO = LocalDateTime.of(2100, 1, 1, 0, 0);

    private final PaymentOrderRepository orderRepository;
    private final PaymentTransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final SepayPaymentProcessor paymentProcessor;

    // ── Đơn hàng ────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AdminPaymentOrderResponse> getOrders(String status, String rawFrom, String rawTo, String q,
                                                             int page, int size) {
        AdminDateRange range = AdminDateRange.parse(rawFrom, rawTo);
        Page<PaymentOrder> orders = orderRepository.search(parseStatuses(status, PaymentOrderStatus.class),
                range.fromUtc(), range.toUtc(), toLike(q), PageRequest.of(Math.max(page, 0), clampSize(size)));

        Map<UUID, Account> accounts = loadAccounts(orders.getContent().stream().map(PaymentOrder::getAccountId).toList());
        return PageResponse.of(orders.map(o -> toOrderResponse(o, accounts.get(o.getAccountId()), null)));
    }

    @Override
    @Transactional(readOnly = true)
    public AdminPaymentOrderDetailResponse getOrder(String orderCode) {
        PaymentOrder order = orderRepository.findByOrderCode(normalizeCode(orderCode))
                .orElseThrow(() -> new ApiException(ErrorCode.PAYMENT_ORDER_NOT_FOUND));
        List<PaymentTransaction> txs = transactionRepository.findByOrderIdOrderByCreatedAtAsc(order.getId());

        Set<UUID> accountIds = new HashSet<>();
        accountIds.add(order.getAccountId());
        txs.stream().map(PaymentTransaction::getResolvedBy).filter(Objects::nonNull).forEach(accountIds::add);
        Map<UUID, Account> accounts = loadAccounts(accountIds);
        Map<UUID, PaymentOrder> orders = Map.of(order.getId(), order);

        return AdminPaymentOrderDetailResponse.builder()
                .order(toOrderResponse(order, accounts.get(order.getAccountId()), null))
                .transactions(txs.stream().map(t -> toTransactionResponse(t, orders, accounts, false)).toList())
                .build();
    }

    // ── Giao dịch ───────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AdminPaymentTransactionResponse> getTransactions(String status, boolean needsAction,
                                                                         String rawFrom, String rawTo,
                                                                         int page, int size) {
        Collection<PaymentTransactionStatus> statuses = needsAction
                ? intersect(parseStatuses(status, PaymentTransactionStatus.class), PaymentTransactionStatus.NEEDS_ACTION)
                : parseStatuses(status, PaymentTransactionStatus.class);

        LocalDateTime from;
        LocalDateTime to;
        if (needsAction && isBlank(rawFrom) && isBlank(rawTo)) {
            from = ALL_TIME_FROM;
            to = ALL_TIME_TO;
        } else {
            AdminDateRange range = AdminDateRange.parse(rawFrom, rawTo);
            from = range.fromUtc();
            to = range.toUtc();
        }

        Page<PaymentTransaction> txs = statuses.isEmpty()
                ? Page.empty(PageRequest.of(Math.max(page, 0), clampSize(size)))
                : transactionRepository.search(statuses, needsAction, from, to,
                        PageRequest.of(Math.max(page, 0), clampSize(size)));
        return PageResponse.of(toTransactionResponses(txs, false));
    }

    @Override
    @Transactional(readOnly = true)
    public AdminPaymentTransactionResponse getTransaction(UUID id) {
        PaymentTransaction tx = transactionRepository.findById(id)
                .orElseThrow(() -> new ApiException(ErrorCode.PAYMENT_TRANSACTION_NOT_FOUND));
        return toTransactionResponses(List.of(tx), true).getFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdminPaymentOrderResponse> getMatchCandidates(UUID transactionId) {
        PaymentTransaction tx = transactionRepository.findById(transactionId)
                .orElseThrow(() -> new ApiException(ErrorCode.PAYMENT_TRANSACTION_NOT_FOUND));

        // transaction_date là giờ VN do SePay gửi; thiếu thì lấy giờ nhận webhook (UTC).
        LocalDateTime txUtc = tx.getTransactionDate() != null
                ? AdminDateRange.vnToUtc(tx.getTransactionDate())
                : tx.getCreatedAt();
        List<PaymentOrder> candidates = orderRepository.findMatchCandidates(tx.getAmount(),
                txUtc.minusHours(CANDIDATE_LOOKBACK_HOURS), txUtc.plusMinutes(CANDIDATE_LOOKAHEAD_MINUTES),
                PageRequest.of(0, MAX_CANDIDATES));

        Map<UUID, Account> accounts = loadAccounts(candidates.stream().map(PaymentOrder::getAccountId).toList());
        return candidates.stream()
                .map(o -> toOrderResponse(o, accounts.get(o.getAccountId()), tx.getAmount() - o.getAmount()))
                .toList();
    }

    // ── Xử lý tay ───────────────────────────────────────────────

    @Override
    @Transactional
    public AdminPaymentTransactionResponse match(UUID transactionId, UUID adminId, MatchTransactionRequest request) {
        PaymentTransaction tx = lockUnresolved(transactionId);
        // OVERPAID đã cấp Pro rồi → chỉ hoàn phần dư (resolve), không gán thêm đơn.
        if (tx.getStatus() == PaymentTransactionStatus.OVERPAID) {
            throw new ApiException(ErrorCode.TRANSACTION_NOT_RESOLVABLE,
                    "Giao dịch chuyển dư đã được cấp Pro — chỉ có thể đánh dấu hoàn phần dư");
        }

        PaymentOrder order = orderRepository.findByOrderCodeForUpdate(normalizeCode(request.getOrderCode()))
                .orElseThrow(() -> new ApiException(ErrorCode.PAYMENT_ORDER_NOT_FOUND));
        if (order.getStatus() == PaymentOrderStatus.PAID) {
            throw new ApiException(ErrorCode.ORDER_ALREADY_PAID);
        }
        if (tx.getAmount() < order.getAmount() && !request.isAcceptUnderpaid()) {
            throw new ApiException(ErrorCode.UNDERPAID_NOT_ACCEPTED);
        }

        paymentProcessor.settle(order, tx, "Đối soát tay SePay " + nullToEmpty(tx.getReferenceCode())
                + " " + order.getOrderCode());
        if (tx.getAmount() > order.getAmount()) {
            // Chuyển dư so với đơn được gán → chuyển sang OVERPAID và GIỮ trong hàng chờ (resolution
            // null) để admin hoàn phần dư; ghi lại việc gán tay vào note.
            tx.setStatus(PaymentTransactionStatus.OVERPAID);
            tx.setResolutionNote(appendNote(tx.getResolutionNote(),
                    "Admin " + adminId + " gán tay vào đơn " + order.getOrderCode()
                            + (isBlank(request.getNote()) ? "" : ": " + request.getNote().trim())));
        } else {
            markResolved(tx, PaymentResolution.MANUAL_MATCHED, null, adminId, request.getNote());
        }

        log.info("Admin {} gán giao dịch SePay {} ({} VND, {}) vào đơn {} ({} VND) → cấp {} ngày Pro cho account {}",
                adminId, tx.getSepayId(), tx.getAmount(), tx.getStatus(), order.getOrderCode(), order.getAmount(),
                order.getDays(), order.getAccountId());
        return toTransactionResponses(List.of(tx), false).getFirst();
    }

    @Override
    @Transactional
    public AdminPaymentTransactionResponse resolve(UUID transactionId, UUID adminId, ResolveTransactionRequest request) {
        PaymentResolution resolution = parseResolution(request.getResolution());
        PaymentTransaction tx = lockUnresolved(transactionId);

        Long refunded = null;
        if (resolution == PaymentResolution.REFUNDED) {
            // OVERPAID đã cấp Pro → chỉ được hoàn tối đa phần dư (hoàn hết thì phải thu hồi Pro riêng).
            long max = maxRefund(tx);
            refunded = request.getRefundedAmount() != null ? request.getRefundedAmount() : max;
            if (refunded <= 0 || refunded > max) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR,
                        "Số tiền hoàn phải trong khoảng 1 – " + max + " VND");
            }
        } else if (request.getRefundedAmount() != null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "refundedAmount chỉ dùng với REFUNDED");
        }

        markResolved(tx, resolution, refunded, adminId, request.getNote());
        log.info("Admin {} đánh dấu giao dịch SePay {} ({} VND, {}) là {}{}", adminId, tx.getSepayId(),
                tx.getAmount(), tx.getStatus(), resolution, refunded != null ? " " + refunded + " VND" : "");
        return toTransactionResponses(List.of(tx), false).getFirst();
    }

    /** Khóa giao dịch, chỉ cho xử lý giao dịch cần đối soát và chưa có ai xử lý. */
    private PaymentTransaction lockUnresolved(UUID transactionId) {
        PaymentTransaction tx = transactionRepository.findByIdForUpdate(transactionId)
                .orElseThrow(() -> new ApiException(ErrorCode.PAYMENT_TRANSACTION_NOT_FOUND));
        if (tx.getResolution() != null) {
            throw new ApiException(ErrorCode.TRANSACTION_ALREADY_RESOLVED);
        }
        if (!tx.getStatus().needsAction()) {
            throw new ApiException(ErrorCode.TRANSACTION_NOT_RESOLVABLE);
        }
        return tx;
    }

    /** Số tiền hoàn tối đa: OVERPAID → phần dư so với giá đơn (đơn đã cấp Pro); còn lại → toàn bộ. */
    private long maxRefund(PaymentTransaction tx) {
        if (tx.getStatus() == PaymentTransactionStatus.OVERPAID && tx.getOrderId() != null) {
            return orderRepository.findById(tx.getOrderId())
                    .map(o -> tx.getAmount() - o.getAmount())
                    .orElse(tx.getAmount());
        }
        return tx.getAmount();
    }

    private static void markResolved(PaymentTransaction tx, PaymentResolution resolution, Long refundedAmount,
                                     UUID adminId, String note) {
        tx.setResolution(resolution);
        tx.setRefundedAmount(refundedAmount);
        tx.setResolvedBy(adminId);
        tx.setResolvedAt(LocalDateTime.now(DateUtils.VN_ZONE));
        // Giữ note cũ (vd đã gán tay đơn trước khi hoàn phần dư).
        tx.setResolutionNote(appendNote(tx.getResolutionNote(), isBlank(note) ? null : note.trim()));
    }

    /** Nối note, cắt còn 500 ký tự (độ dài cột resolution_note). */
    private static String appendNote(String existing, String note) {
        String result = isBlank(existing) ? note : isBlank(note) ? existing : existing + " | " + note;
        return result == null || result.length() <= 500 ? result : result.substring(0, 500);
    }

    private static PaymentResolution parseResolution(String raw) {
        try {
            PaymentResolution r = PaymentResolution.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            if (r == PaymentResolution.MANUAL_MATCHED) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "Gán đơn dùng POST /transactions/{id}/match");
            }
            return r;
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "resolution phải là REFUNDED hoặc DISMISSED");
        }
    }

    // ── Mapping ─────────────────────────────────────────────────

    private List<AdminPaymentTransactionResponse> toTransactionResponses(List<PaymentTransaction> txs, boolean withRaw) {
        return toTransactionResponses(new PageImpl<>(txs), withRaw).getContent();
    }

    private Page<AdminPaymentTransactionResponse> toTransactionResponses(Page<PaymentTransaction> txs, boolean withRaw) {
        Set<UUID> orderIds = txs.getContent().stream().map(PaymentTransaction::getOrderId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, PaymentOrder> orders = orderRepository.findAllById(orderIds).stream()
                .collect(Collectors.toMap(PaymentOrder::getId, Function.identity()));

        Set<UUID> accountIds = new HashSet<>();
        orders.values().forEach(o -> accountIds.add(o.getAccountId()));
        txs.getContent().stream().map(PaymentTransaction::getResolvedBy).filter(Objects::nonNull).forEach(accountIds::add);
        Map<UUID, Account> accounts = loadAccounts(accountIds);

        return txs.map(t -> toTransactionResponse(t, orders, accounts, withRaw));
    }

    private static AdminPaymentTransactionResponse toTransactionResponse(PaymentTransaction t,
                                                                         Map<UUID, PaymentOrder> orders,
                                                                         Map<UUID, Account> accounts,
                                                                         boolean withRaw) {
        PaymentOrder order = t.getOrderId() != null ? orders.get(t.getOrderId()) : null;
        Account owner = order != null ? accounts.get(order.getAccountId()) : null;
        Account resolver = t.getResolvedBy() != null ? accounts.get(t.getResolvedBy()) : null;
        return AdminPaymentTransactionResponse.builder()
                .id(t.getId())
                .sepayId(t.getSepayId())
                .status(t.getStatus())
                .needsAction(t.getStatus().needsAction() && t.getResolution() == null)
                .amount(t.getAmount())
                .content(t.getContent())
                .gateway(t.getGateway())
                .referenceCode(t.getReferenceCode())
                .transactionDate(t.getTransactionDate())
                .createdAt(t.getCreatedAt())
                .orderId(t.getOrderId())
                .orderCode(order != null ? order.getOrderCode() : null)
                .orderAmount(order != null ? order.getAmount() : null)
                .accountId(order != null ? order.getAccountId() : null)
                .email(owner != null ? owner.getEmail() : null)
                .resolution(t.getResolution())
                .refundedAmount(t.getRefundedAmount())
                .resolvedBy(t.getResolvedBy())
                .resolvedByEmail(resolver != null ? resolver.getEmail() : null)
                .resolvedAt(t.getResolvedAt())
                .resolutionNote(t.getResolutionNote())
                .rawPayload(withRaw ? t.getRawPayload() : null)
                .build();
    }

    private static AdminPaymentOrderResponse toOrderResponse(PaymentOrder o, Account account, Long amountDiff) {
        return AdminPaymentOrderResponse.builder()
                .id(o.getId())
                .orderCode(o.getOrderCode())
                .accountId(o.getAccountId())
                .email(account != null ? account.getEmail() : null)
                .fullName(account != null ? account.getFullName() : null)
                .cycle(o.getCycle())
                .amount(o.getAmount())
                .days(o.getDays())
                .status(o.getStatus())
                .createdAt(o.getCreatedAt())
                .expiresAt(o.getExpiresAt())
                .paidAt(o.getPaidAt())
                .canceledAt(o.getCanceledAt())
                .sepayTransactionId(o.getSepayTransactionId())
                .amountDiff(amountDiff)
                .build();
    }

    // ── Helpers ─────────────────────────────────────────────────

    private Map<UUID, Account> loadAccounts(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return accountRepository.findAllById(new HashSet<>(ids)).stream()
                .collect(Collectors.toMap(Account::getId, Function.identity()));
    }

    /** "PENDING,EXPIRED" → tập enum; rỗng → mọi giá trị. Sai tên → 400. */
    private static <E extends Enum<E>> Set<E> parseStatuses(String raw, Class<E> type) {
        if (isBlank(raw)) {
            return EnumSet.allOf(type);
        }
        try {
            return Arrays.stream(raw.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(s -> Enum.valueOf(type, s.toUpperCase(Locale.ROOT)))
                    .collect(Collectors.toCollection(() -> EnumSet.noneOf(type)));
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "status không hợp lệ: " + raw);
        }
    }

    private static <E extends Enum<E>> Set<E> intersect(Set<E> a, Set<E> b) {
        Set<E> result = new HashSet<>(a);
        result.retainAll(b);
        return result;
    }

    /** q → "%q%" (lowercase); rỗng → "". Không escape %/_ — chỉ là ô tìm kiếm của admin. */
    private static String toLike(String q) {
        return isBlank(q) ? "" : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
    }

    private static String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
    }

    private static int clampSize(int size) {
        return Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
