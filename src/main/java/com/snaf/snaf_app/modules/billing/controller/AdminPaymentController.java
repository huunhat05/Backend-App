package com.snaf.snaf_app.modules.billing.controller;

import com.snaf.snaf_app.modules.billing.dto.request.MatchTransactionRequest;
import com.snaf.snaf_app.modules.billing.dto.request.ResolveTransactionRequest;
import com.snaf.snaf_app.modules.billing.dto.response.AdminPaymentOrderDetailResponse;
import com.snaf.snaf_app.modules.billing.dto.response.AdminPaymentOrderResponse;
import com.snaf.snaf_app.modules.billing.dto.response.AdminPaymentTransactionResponse;
import com.snaf.snaf_app.modules.billing.services.AdminPaymentService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import com.snaf.snaf_app.shared.common.response.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Đối soát thanh toán — CHỈ ADMIN. `from`/`to` là ngày (yyyy-MM-dd, lịch VN), mặc định đầu tháng →
 * hôm nay; riêng /transactions?needsAction=true không truyền ngày thì lấy mọi thời điểm.
 * `status` nhận nhiều giá trị cách nhau dấu phẩy (vd PENDING,EXPIRED). Xem AdminPaymentServiceImpl.
 */
@RestController
@RequestMapping("/api/v1/admin/payments")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminPaymentController {

    private final AdminPaymentService adminPaymentService;

    @GetMapping("/orders")
    public ResponseEntity<ApiResponse<PageResponse<AdminPaymentOrderResponse>>> getOrders(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ok("Lấy danh sách đơn thanh toán thành công.",
                adminPaymentService.getOrders(status, from, to, q, page, size));
    }

    @GetMapping("/orders/{orderCode}")
    public ResponseEntity<ApiResponse<AdminPaymentOrderDetailResponse>> getOrder(@PathVariable String orderCode) {
        return ok("Lấy chi tiết đơn thanh toán thành công.", adminPaymentService.getOrder(orderCode));
    }

    @GetMapping("/transactions")
    public ResponseEntity<ApiResponse<PageResponse<AdminPaymentTransactionResponse>>> getTransactions(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "false") boolean needsAction,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ok("Lấy danh sách giao dịch thành công.",
                adminPaymentService.getTransactions(status, needsAction, from, to, page, size));
    }

    @GetMapping("/transactions/{id}")
    public ResponseEntity<ApiResponse<AdminPaymentTransactionResponse>> getTransaction(@PathVariable UUID id) {
        return ok("Lấy chi tiết giao dịch thành công.", adminPaymentService.getTransaction(id));
    }

    @GetMapping("/transactions/{id}/candidates")
    public ResponseEntity<ApiResponse<List<AdminPaymentOrderResponse>>> getCandidates(@PathVariable UUID id) {
        return ok("Lấy danh sách đơn gợi ý thành công.", adminPaymentService.getMatchCandidates(id));
    }

    @PostMapping("/transactions/{id}/match")
    public ResponseEntity<ApiResponse<AdminPaymentTransactionResponse>> match(
            @PathVariable UUID id,
            @AuthenticationPrincipal UUID adminId,
            @Valid @RequestBody MatchTransactionRequest request) {
        return ok("Gán giao dịch vào đơn và cấp Pro thành công.", adminPaymentService.match(id, adminId, request));
    }

    @PostMapping("/transactions/{id}/resolve")
    public ResponseEntity<ApiResponse<AdminPaymentTransactionResponse>> resolve(
            @PathVariable UUID id,
            @AuthenticationPrincipal UUID adminId,
            @Valid @RequestBody ResolveTransactionRequest request) {
        return ok("Đã ghi nhận xử lý giao dịch.", adminPaymentService.resolve(id, adminId, request));
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(String message, T result) {
        return ResponseEntity.ok(ApiResponse.<T>builder()
                .message(message)
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }
}
