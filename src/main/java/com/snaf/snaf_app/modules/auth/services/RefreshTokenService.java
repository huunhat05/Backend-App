package com.snaf.snaf_app.modules.auth.services;

import java.util.UUID;

public interface RefreshTokenService {

    /** Kết quả rotate: accountId của chủ token + refresh token mới (cùng family với token cũ). */
    record RotatedToken(UUID accountId, String newToken) {}

    /**
     * Phát hành refresh token mới cho account (dùng khi login):
     * tạo family mới, sinh token ngẫu nhiên, lưu SHA-256 hash vào Redis (TTL 30 ngày).
     * 1 family = 1 phiên đăng nhập; các token sinh ra từ refresh đều thuộc cùng family.
     *
     * @return raw token trả về cho client (Redis chỉ giữ hash, không giữ raw)
     */
    String issue(UUID accountId);

    /**
     * Rotate refresh token (dùng khi refresh):
     * - Token đang sống → đánh dấu "đã dùng", cấp token mới cùng family
     * - Token "đã dùng" bị dùng lại → phát hiện bị trộm, revoke toàn bộ family
     *   (cả attacker lẫn user thật đều phải đăng nhập lại) → throw TOKEN_INVALID
     * - Token không tồn tại (sai / hết hạn) → throw TOKEN_INVALID
     */
    RotatedToken rotate(String rawToken);

    /**
     * Tra accountId của chủ refresh token ĐANG SỐNG mà KHÔNG rotate/consume/revoke (chỉ đọc).
     * Token lạ / hết hạn / đã dùng / sai định dạng → Optional.empty() (không ném, không phát hiện replay).
     */
    java.util.Optional<UUID> peekAccountId(String rawToken);

    /**
     * Thu hồi refresh token và toàn bộ family của nó (dùng khi logout).
     * Idempotent — token không tồn tại cũng không lỗi.
     */
    void revoke(String rawToken);

    /**
     * Thu hồi TOÀN BỘ refresh-token family (mọi thiết bị/phiên đăng nhập) đang sống của 1
     * account — dùng khi reset-password (B2/B3): mật khẩu bị lộ/đổi thì mọi session cũ phải
     * chết theo, không chỉ riêng session hiện tại. Dựa trên chỉ mục
     * {@code refreshToken:account:<accountId>} (tập hợp familyId), được cập nhật mỗi khi
     * issue/rotate/revoke — token đã phát hành TRƯỚC KHI tính năng này triển khai sẽ KHÔNG có
     * trong chỉ mục (do chưa từng được ghi vào đó lúc issue), nên revokeAllForAccount sẽ không
     * thấy và không revoke được — chấp nhận được vì access token chỉ sống tối đa 5 phút và các
     * refresh token đó vẫn tự hết hạn sau 14 ngày như bình thường; chỉ ảnh hưởng 1 lần duy nhất
     * lúc mới deploy tính năng, không phải lỗ hổng vĩnh viễn.
     * Idempotent — không có session nào cũng không lỗi.
     */
    void revokeAllForAccount(UUID accountId);
}
