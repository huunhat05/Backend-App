package com.snaf.snaf_app.shared.infrastructure.ai;

/**
 * BẢNG CHUẨN món ăn Việt Nam/quốc tế phổ biến (tên | khẩu phần hệ số 1 | kcal | protein/fat/carbs
 * gram) — dùng chung cho prompt phân tích ảnh (GeminiFoodAnalysisService) VÀ prompt gợi ý món
 * còn thiếu (NutritionSuggestionService), để 2 tính năng nhất quán số liệu với nhau.
 */
public final class VietnameseFoodReferenceTable {

    private VietnameseFoodReferenceTable() {
    }

    public static final String TABLE = """
            Phở bò | 1 tô 500g | 450 | P25 F12 C60
            Phở gà | 1 tô 500g | 400 | P25 F8 C58
            Bún bò Huế | 1 tô 550g | 500 | P28 F15 C62
            Bún riêu cua | 1 tô 500g | 420 | P20 F12 C58
            Bún chả | 1 phần 450g | 560 | P25 F22 C65
            Bún thịt nướng | 1 tô 400g | 510 | P22 F18 C65
            Hủ tiếu Nam Vang | 1 tô 500g | 430 | P24 F10 C60
            Mì Quảng | 1 tô 450g | 480 | P25 F15 C60
            Bánh canh cua | 1 tô 500g | 460 | P22 F12 C65
            Cháo thịt/cháo lòng | 1 tô 400g | 300 | P15 F8 C42
            Cơm tấm sườn bì chả | 1 dĩa 400g | 650 | P32 F22 C80
            Cơm gà | 1 dĩa 400g | 650 | P35 F25 C72
            Cơm chiên dương châu | 1 dĩa 350g | 540 | P15 F18 C80
            Cơm văn phòng (cơm + 1 món mặn + rau) | 1 phần 450g | 600 | P28 F18 C80
            Cơm trắng | 1 chén 150g | 200 | P4 F0 C45
            Bánh mì thịt | 1 ổ 200g | 440 | P18 F16 C55
            Bánh mì ốp la | 1 phần 220g | 420 | P18 F18 C45
            Xôi mặn | 1 gói 250g | 480 | P15 F15 C70
            Bánh cuốn | 1 dĩa 300g | 340 | P12 F8 C55
            Bánh xèo | 1 cái 200g | 410 | P12 F22 C40
            Gỏi cuốn | 1 cuốn 70g | 70 | P5 F1 C10
            Chả giò chiên | 1 cuốn 40g | 100 | P4 F6 C8
            Thịt kho trứng | 1 phần 200g | 390 | P25 F28 C8
            Cá kho tộ | 1 phần 150g | 240 | P25 F12 C8
            Canh chua cá | 1 chén 300g | 120 | P12 F3 C12
            Rau muống xào tỏi | 1 dĩa 150g | 120 | P4 F8 C8
            Gà rán | 1 miếng 150g | 350 | P25 F22 C12
            Trứng luộc | 1 quả 50g | 70 | P6 F5 C1
            Trứng ốp la | 1 quả 50g | 90 | P6 F7 C0
            Cà phê sữa đá | 1 ly 200ml | 120 | P2 F3 C20
            Cà phê đen đá | 1 ly 200ml | 30 | P0 F0 C7
            Trà sữa trân châu | 1 ly 500ml | 370 | P4 F10 C65
            Nước mía | 1 ly 300ml | 180 | P0 F0 C45
            Sinh tố bơ | 1 ly 350ml | 360 | P4 F18 C45
            Chè (đậu/thập cẩm) | 1 ly 300g | 310 | P6 F6 C58
            Nước ngọt có ga | 1 lon 330ml | 140 | P0 F0 C35
            Pizza | 1 lát 110g | 280 | P12 F11 C33
            Hamburger bò | 1 cái 220g | 520 | P28 F25 C45
            Khoai tây chiên | 1 phần 110g | 330 | P4 F16 C42
            Mì Ý sốt bò bằm | 1 dĩa 350g | 540 | P25 F18 C70
            Bít tết bò | 1 miếng 200g | 470 | P50 F30 C0
            Ức gà nướng | 1 miếng 150g | 240 | P45 F6 C0
            Cá hồi áp chảo | 1 miếng 150g | 300 | P33 F19 C0
            Salad rau trộn dầu giấm | 1 dĩa 200g | 150 | P3 F11 C10
            Salad gà Caesar | 1 dĩa 300g | 440 | P30 F28 C18
            Sandwich gà | 1 cái 200g | 390 | P22 F14 C45
            Bánh mì nướng phết bơ | 1 lát 35g | 130 | P3 F5 C18
            Yến mạch nấu sữa | 1 chén 250g | 300 | P10 F7 C50
            Bánh sừng bò (croissant) | 1 cái 60g | 240 | P5 F13 C26
            Cappuccino/latte | 1 ly 350ml | 140 | P8 F6 C14
            Sữa chua | 1 hộp 100g | 100 | P4 F3 C15
            Chuối | 1 quả 120g | 110 | P1 F0 C27
            Táo | 1 quả 180g | 95 | P0 F0 C25
            """;
}
