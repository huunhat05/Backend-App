package com.snaf.snaf_app.modules.admin.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * GET /api/v1/admin/dashboard/subscribers.
 *
 * Số "hiện tại" (activePro, activePaying, activeGifted, everPaid, expiringSoon) tính tại lúc gọi API;
 * số "trong kỳ" (newPayingUsers, renewalOrders, churnedUsers) theo [from, to] lịch VN.
 * activeGifted = đang Pro nhưng chưa từng trả tiền (admin tặng).
 * churnedUsers = user từng trả tiền, hạn Pro cuối cùng rơi vào kỳ và chưa gia hạn.
 * conversionRate = everPaid / activatedUsers (%).
 */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class DashboardSubscribersResponse {

    private LocalDate from;
    private LocalDate to;

    private long activePro;
    private long activePaying;
    private long activeGifted;

    private long activatedUsers;
    private long everPaid;
    private BigDecimal conversionRate;

    private long newPayingUsers;
    private long renewalOrders;
    private long churnedUsers;

    private int expiringWithinDays;
    private long expiringSoon;
}
