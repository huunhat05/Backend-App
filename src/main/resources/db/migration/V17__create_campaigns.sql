-- ============================================================
-- V17: Theo dõi link chiến dịch marketing + gán nguồn đăng ký (attribution)
-- ============================================================

-- 1 dòng = 1 chiến dịch. slug bất biến (đã nằm trong link đã phát hành).
-- id/created_at/updated_at do app gán (BaseEntity), giống các bảng trước.
CREATE TABLE campaigns (
    id               UUID            PRIMARY KEY,
    slug             VARCHAR(40)     NOT NULL,
    name             VARCHAR(120)    NOT NULL,
    destination_url  VARCHAR(500)    NOT NULL,
    note             VARCHAR(500),
    archived         BOOLEAN         NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMP       NOT NULL,
    updated_at       TIMESTAMP,
    CONSTRAINT uq_campaigns_slug UNIQUE (slug),
    CONSTRAINT chk_campaigns_slug CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND char_length(slug) BETWEEN 3 AND 40)
);

-- Mỗi chiến dịch có đủ 7 link (1 link / nền tảng). code = "{slug}-{mã ngắn}" nằm trong URL /l/{code}.
CREATE TABLE campaign_links (
    id           UUID            PRIMARY KEY,
    campaign_id  UUID            NOT NULL,
    platform     VARCHAR(20)     NOT NULL
                     CONSTRAINT chk_campaign_links_platform
                     CHECK (platform IN ('FACEBOOK', 'TIKTOK', 'INSTAGRAM', 'ZALO', 'YOUTUBE', 'GOOGLE', 'OTHER')),
    code         VARCHAR(60)     NOT NULL,
    created_at   TIMESTAMP       NOT NULL,
    updated_at   TIMESTAMP,
    CONSTRAINT uq_campaign_links_code UNIQUE (code),
    CONSTRAINT uq_campaign_links_campaign_platform UNIQUE (campaign_id, platform),
    CONSTRAINT fk_campaign_links_campaign FOREIGN KEY (campaign_id)
        REFERENCES campaigns (id) ON DELETE CASCADE
);

-- 1 dòng = 1 lượt bấm link (kể cả bot, khi đó counted = false). id là UUID ngẫu nhiên, trả về client
-- dưới dạng `sc` (clickId) để gán nguồn lúc đăng ký. visitor_hash = HMAC(IP + UA + muối theo ngày),
-- KHÔNG lưu IP thô. clicked_at là giờ UTC naive.
CREATE TABLE campaign_clicks (
    id            UUID            PRIMARY KEY,
    link_id       UUID            NOT NULL,
    clicked_at    TIMESTAMP       NOT NULL,
    visitor_hash  VARCHAR(64)     NOT NULL,
    device        VARCHAR(10)     NOT NULL
                      CONSTRAINT chk_campaign_clicks_device CHECK (device IN ('ANDROID', 'IOS', 'DESKTOP', 'OTHER')),
    in_app        BOOLEAN         NOT NULL DEFAULT FALSE,
    is_bot        BOOLEAN         NOT NULL DEFAULT FALSE,
    counted       BOOLEAN         NOT NULL DEFAULT TRUE,
    CONSTRAINT fk_campaign_clicks_link FOREIGN KEY (link_id)
        REFERENCES campaign_links (id) ON DELETE CASCADE
);

-- Thống kê theo link + khoảng thời gian.
CREATE INDEX idx_campaign_clicks_link_clicked ON campaign_clicks (link_id, clicked_at);
-- Dedupe 30 phút: cùng visitor bấm cùng link.
CREATE INDEX idx_campaign_clicks_dedupe ON campaign_clicks (link_id, visitor_hash, clicked_at) WHERE counted;

-- Nguồn đăng ký (first-touch, chỉ ghi lúc TẠO account). UTM thô lưu nguyên (đã trim, tối đa 100 ký tự).
ALTER TABLE accounts
    ADD COLUMN acq_campaign_id UUID,
    ADD COLUMN acq_platform    VARCHAR(20),
    ADD COLUMN acq_click_id    UUID,
    ADD COLUMN acq_source      VARCHAR(100),
    ADD COLUMN acq_medium      VARCHAR(100),
    ADD COLUMN acq_campaign    VARCHAR(100),
    ADD CONSTRAINT fk_accounts_acq_campaign FOREIGN KEY (acq_campaign_id)
        REFERENCES campaigns (id) ON DELETE SET NULL;

CREATE INDEX idx_accounts_acq_campaign ON accounts (acq_campaign_id, created_at) WHERE acq_campaign_id IS NOT NULL;
