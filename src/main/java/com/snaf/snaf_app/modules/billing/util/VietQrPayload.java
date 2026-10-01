package com.snaf.snaf_app.modules.billing.util;

import java.nio.charset.StandardCharsets;

/**
 * Sinh chuỗi VietQR (chuẩn NAPAS, EMVCo Merchant-Presented QR) cho chuyển khoản nhanh 24/7
 * tới 1 tài khoản ngân hàng. Mọi app ngân hàng VN quét được chuỗi này.
 *
 * Cấu trúc (mỗi field = ID 2 số + độ dài 2 số + giá trị):
 *   00=01 | 01=12 (QR động, có số tiền) |
 *   38 = { 00=A000000727 (GUID NAPAS), 01 = { 00=BIN, 01=số tài khoản }, 02=QRIBFTTA } |
 *   53=704 (VND) | 54=số tiền | 58=VN | 62 = { 08=nội dung CK } | 63=CRC16 (4 hex hoa)
 * CRC16-CCITT (poly 0x1021, init 0xFFFF) tính trên toàn chuỗi, kể cả "6304".
 */
public final class VietQrPayload {

    private static final String NAPAS_GUID = "A000000727";
    private static final String SERVICE_TRANSFER_TO_ACCOUNT = "QRIBFTTA";

    private VietQrPayload() {
    }

    /**
     * @param bankBin       NAPAS BIN 6 số của ngân hàng nhận (vd 970415)
     * @param accountNumber số tài khoản nhận
     * @param amount        số tiền VND (> 0)
     * @param note          nội dung chuyển khoản (ASCII, tối đa 99 ký tự)
     */
    public static String build(String bankBin, String accountNumber, long amount, String note) {
        if (bankBin == null || bankBin.isBlank() || accountNumber == null || accountNumber.isBlank()) {
            throw new IllegalArgumentException("Thiếu BIN hoặc số tài khoản");
        }
        if (amount <= 0) {
            throw new IllegalArgumentException("Số tiền phải > 0");
        }
        String consumer = field("00", bankBin.trim()) + field("01", accountNumber.trim());
        String merchantAccount = field("00", NAPAS_GUID)
                + field("01", consumer)
                + field("02", SERVICE_TRANSFER_TO_ACCOUNT);

        StringBuilder sb = new StringBuilder()
                .append(field("00", "01"))
                .append(field("01", "12"))
                .append(field("38", merchantAccount))
                .append(field("53", "704"))
                .append(field("54", Long.toString(amount)))
                .append(field("58", "VN"));
        if (note != null && !note.isBlank()) {
            sb.append(field("62", field("08", note.trim())));
        }
        sb.append("6304");
        return sb.append(crc16Hex(sb.toString())).toString();
    }

    /** ID + độ dài 2 số + giá trị. Giá trị EMVCo tối đa 99 ký tự. */
    static String field(String id, String value) {
        int len = value.length();
        if (len > 99) {
            throw new IllegalArgumentException("Field " + id + " dài quá 99 ký tự");
        }
        return id + (len < 10 ? "0" : "") + len + value;
    }

    /** CRC16-CCITT-FALSE (poly 0x1021, init 0xFFFF, không reflect, không xorout) → 4 hex hoa. */
    public static String crc16Hex(String data) {
        int crc = 0xFFFF;
        for (byte b : data.getBytes(StandardCharsets.UTF_8)) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) {
                crc = (crc & 0x8000) != 0 ? (crc << 1) ^ 0x1021 : crc << 1;
                crc &= 0xFFFF;
            }
        }
        return String.format("%04X", crc);
    }
}
