package com.snaf.snaf_app.modules.billing.services;

import com.snaf.snaf_app.modules.billing.dto.request.MatchTransactionRequest;
import com.snaf.snaf_app.modules.billing.dto.request.ResolveTransactionRequest;
import com.snaf.snaf_app.modules.billing.dto.response.AdminPaymentOrderDetailResponse;
import com.snaf.snaf_app.modules.billing.dto.response.AdminPaymentOrderResponse;
import com.snaf.snaf_app.modules.billing.dto.response.AdminPaymentTransactionResponse;
import com.snaf.snaf_app.shared.common.response.PageResponse;

import java.util.List;
import java.util.UUID;

/** Nghiệp vụ cho /api/v1/admin/payments (chỉ ADMIN — xem AdminPaymentController). */
public interface AdminPaymentService {

    PageResponse<AdminPaymentOrderResponse> getOrders(String status, String rawFrom, String rawTo, String q,
                                                      int page, int size);

    AdminPaymentOrderDetailResponse getOrder(String orderCode);

    PageResponse<AdminPaymentTransactionResponse> getTransactions(String status, boolean needsAction,
                                                                  String rawFrom, String rawTo, int page, int size);

    AdminPaymentTransactionResponse getTransaction(UUID id);

    List<AdminPaymentOrderResponse> getMatchCandidates(UUID transactionId);

    AdminPaymentTransactionResponse match(UUID transactionId, UUID adminId, MatchTransactionRequest request);

    AdminPaymentTransactionResponse resolve(UUID transactionId, UUID adminId, ResolveTransactionRequest request);
}
