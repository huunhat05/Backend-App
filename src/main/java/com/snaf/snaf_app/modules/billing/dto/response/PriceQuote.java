package com.snaf.snaf_app.modules.billing.dto.response;

/** Giá áp dụng cho (account, cycle): amount = số tiền phải trả; discountPercent = 0 và promoCode = null khi không giảm. */
public record PriceQuote(long amount, long originalAmount, int discountPercent, String promoCode) {
}
