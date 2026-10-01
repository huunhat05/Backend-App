package com.snaf.snaf_app.modules.billing.util;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VietQrPayloadTest {

    @Test
    void crc16_ccittFalse_knownVector() {
        // Vector chuẩn CRC-16/CCITT-FALSE: "123456789" → 0x29B1
        assertThat(VietQrPayload.crc16Hex("123456789")).isEqualTo("29B1");
    }

    @Test
    void build_hasExpectedTlvStructure_andValidCrc() {
        String qr = VietQrPayload.build("970415", "113366668888", 69000, "SEVQR SNAFABCD2345");

        Map<String, String> top = parseTlv(qr);
        assertThat(top.keySet()).containsExactly("00", "01", "38", "53", "54", "58", "62", "63");
        assertThat(top.get("00")).isEqualTo("01");
        assertThat(top.get("01")).isEqualTo("12");
        assertThat(top.get("53")).isEqualTo("704");
        assertThat(top.get("54")).isEqualTo("69000");
        assertThat(top.get("58")).isEqualTo("VN");

        Map<String, String> merchant = parseTlv(top.get("38"));
        assertThat(merchant.get("00")).isEqualTo("A000000727");
        assertThat(merchant.get("02")).isEqualTo("QRIBFTTA");
        Map<String, String> consumer = parseTlv(merchant.get("01"));
        assertThat(consumer.get("00")).isEqualTo("970415");
        assertThat(consumer.get("01")).isEqualTo("113366668888");

        assertThat(parseTlv(top.get("62")).get("08")).isEqualTo("SEVQR SNAFABCD2345");

        // CRC tính trên toàn chuỗi kể cả "6304", 4 hex hoa ở cuối
        assertThat(qr).matches(".*6304[0-9A-F]{4}$");
        String body = qr.substring(0, qr.length() - 4);
        assertThat(qr.substring(qr.length() - 4)).isEqualTo(VietQrPayload.crc16Hex(body));
    }

    @Test
    void build_rejectsInvalidInput() {
        assertThatThrownBy(() -> VietQrPayload.build("970415", "123", 0, "x"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VietQrPayload.build("", "123", 1000, "x"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void orderCodes_generateAndExtract() {
        String code = OrderCodes.generate();
        assertThat(code).matches("SNAF[A-HJKMNP-Z2-9]{8}");

        assertThat(OrderCodes.extractCandidates("MBVCB.123.SEVQR " + code + ".CT tu ABC"))
                .containsExactly(code);
        // Ngân hàng viết thường + chèn khoảng trắng/gạch giữa mã
        String mangled = "sevqr snaf-" + code.substring(4, 8).toLowerCase() + " " + code.substring(8).toLowerCase();
        assertThat(OrderCodes.extractCandidates(mangled)).contains(code);
        assertThat(OrderCodes.extractCandidates(null)).isEmpty();
        assertThat(OrderCodes.extractCandidates("chuyen tien an trua")).isEmpty();
    }

    /** Parse 1 tầng TLV EMVCo (ID 2 + LEN 2 + VALUE). */
    private static Map<String, String> parseTlv(String s) {
        Map<String, String> out = new LinkedHashMap<>();
        int i = 0;
        while (i < s.length()) {
            String id = s.substring(i, i + 2);
            int len = Integer.parseInt(s.substring(i + 2, i + 4));
            out.put(id, s.substring(i + 4, i + 4 + len));
            i += 4 + len;
        }
        return out;
    }
}
