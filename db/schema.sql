-- ========== 회원 ==========
CREATE TABLE member (
                        member_id     BIGINT AUTO_INCREMENT PRIMARY KEY,
                        email         VARCHAR(100) NULL UNIQUE COMMENT '일반 가입은 필수, 소셜은 없을 수 있음',
                        password      VARCHAR(100) NULL COMMENT 'BCrypt. 소셜 전용 회원은 NULL',
                        nickname      VARCHAR(20)  NOT NULL,
                        kakaopay_link VARCHAR(255) NULL COMMENT '정산 송금 링크',
                        toss_link     VARCHAR(255) NULL,
                        created_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE social_account (
                                social_id        BIGINT AUTO_INCREMENT PRIMARY KEY,
                                member_id        BIGINT NOT NULL,
                                provider         VARCHAR(10)  NOT NULL COMMENT 'kakao, naver, google',
                                provider_user_id VARCHAR(100) NOT NULL,
                                UNIQUE KEY uk_provider (provider, provider_user_id),
                                FOREIGN KEY (member_id) REFERENCES member(member_id) ON DELETE CASCADE
);

-- ========== 장소 ==========
CREATE TABLE place (
                       place_id     BIGINT AUTO_INCREMENT PRIMARY KEY,
                       name         VARCHAR(100) NOT NULL,
                       address      VARCHAR(255) NOT NULL,
                       lat          DECIMAL(10,7) NULL,
                       lng          DECIMAL(10,7) NULL,
                       category     VARCHAR(20) NOT NULL COMMENT '맛집, 카페, 문화·전시, 액티비티, 자연·풍경, 쇼핑',
                       is_indoor    BOOLEAN NOT NULL DEFAULT FALSE,
                       phone        VARCHAR(20),
                       stay_minutes INT COMMENT '예상 체류 시간(분)',
                       UNIQUE KEY uk_place (name, address)
);

-- ========== 여행·일정 ==========
CREATE TABLE trip (
                      trip_id         BIGINT AUTO_INCREMENT PRIMARY KEY,
                      owner_id        BIGINT NOT NULL,
                      title           VARCHAR(100) NOT NULL,
                      destination     VARCHAR(50)  NOT NULL,
                      start_date      DATE NOT NULL,
                      end_date        DATE NOT NULL,
                      companion_type  VARCHAR(10) COMMENT '혼자, 친구, 가족, 연인',
                      companion_count INT NOT NULL DEFAULT 1,
                      budget          INT NOT NULL DEFAULT 0 COMMENT '목표 예산(원)',
                      themes          VARCHAR(100) COMMENT '선호 테마, 쉼표로 구분',
                      status          VARCHAR(10) NOT NULL DEFAULT 'PLANNED' COMMENT 'PLANNED, DONE',
                      created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      FOREIGN KEY (owner_id) REFERENCES member(member_id)
);

CREATE TABLE trip_member (
                             trip_id   BIGINT NOT NULL,
                             member_id BIGINT NOT NULL,
                             role      VARCHAR(10) NOT NULL COMMENT 'OWNER, EDITOR',
                             joined_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                             PRIMARY KEY (trip_id, member_id),
                             FOREIGN KEY (trip_id)   REFERENCES trip(trip_id) ON DELETE CASCADE,
                             FOREIGN KEY (member_id) REFERENCES member(member_id) ON DELETE CASCADE
);

CREATE TABLE trip_invite (
                             token      CHAR(36) PRIMARY KEY COMMENT '초대 코드는 8자, 참여 요청은 R+코드+회원번호 형식',
                             trip_id    BIGINT NOT NULL,
                             expires_at DATETIME NOT NULL,
                             revoked    BOOLEAN NOT NULL DEFAULT FALSE,
                             FOREIGN KEY (trip_id) REFERENCES trip(trip_id) ON DELETE CASCADE
);

CREATE TABLE trip_day (
                          day_id         BIGINT AUTO_INCREMENT PRIMARY KEY,
                          trip_id        BIGINT NOT NULL,
                          day_no         INT NOT NULL,
                          trip_date      DATE NOT NULL,
                          plan_b_applied BOOLEAN NOT NULL DEFAULT FALSE COMMENT 'TRUE면 PLAN_B 일정을 보여 줌',
                          UNIQUE KEY uk_trip_day (trip_id, day_no),
                          FOREIGN KEY (trip_id) REFERENCES trip(trip_id) ON DELETE CASCADE
);

CREATE TABLE trip_place (
                            item_id    BIGINT AUTO_INCREMENT PRIMARY KEY,
                            day_id     BIGINT NOT NULL,
                            place_id   BIGINT NOT NULL,
                            version    VARCHAR(10) NOT NULL DEFAULT 'ORIGINAL' COMMENT 'ORIGINAL, PLAN_B',
                            sort_order INT NOT NULL,
                            start_time TIME,
                            end_time   TIME,
                            est_cost   INT NOT NULL DEFAULT 0,
                            INDEX idx_day_order (day_id, version, sort_order),
                            FOREIGN KEY (day_id)   REFERENCES trip_day(day_id) ON DELETE CASCADE,
                            FOREIGN KEY (place_id) REFERENCES place(place_id)
);

-- ========== 경비·정산 ==========
CREATE TABLE expense (
                         expense_id BIGINT AUTO_INCREMENT PRIMARY KEY,
                         trip_id    BIGINT NOT NULL,
                         payer_id   BIGINT NOT NULL,
                         spent_date DATE NOT NULL,
                         category   VARCHAR(10) NOT NULL COMMENT '식비, 교통, 숙박, 관광, 쇼핑, 기타',
                         amount     INT NOT NULL,
                         store_name VARCHAR(100),
                         memo       VARCHAR(255),
                         created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                         INDEX idx_trip_date (trip_id, spent_date),
                         FOREIGN KEY (trip_id)  REFERENCES trip(trip_id) ON DELETE CASCADE,
                         FOREIGN KEY (payer_id) REFERENCES member(member_id)
);

CREATE TABLE expense_share (
                               expense_id   BIGINT NOT NULL,
                               member_id    BIGINT NOT NULL,
                               share_amount INT NOT NULL,
                               PRIMARY KEY (expense_id, member_id),
                               FOREIGN KEY (expense_id) REFERENCES expense(expense_id) ON DELETE CASCADE,
                               FOREIGN KEY (member_id)  REFERENCES member(member_id)
);

CREATE TABLE settlement (
                            settlement_id  BIGINT AUTO_INCREMENT PRIMARY KEY,
                            trip_id        BIGINT NOT NULL,
                            from_member_id BIGINT NOT NULL COMMENT '보내는 사람',
                            to_member_id   BIGINT NOT NULL COMMENT '받는 사람',
                            amount         INT NOT NULL,
                            is_done        BOOLEAN NOT NULL DEFAULT FALSE,
                            done_at        DATETIME NULL,
                            FOREIGN KEY (trip_id)        REFERENCES trip(trip_id) ON DELETE CASCADE,
                            FOREIGN KEY (from_member_id) REFERENCES member(member_id),
                            FOREIGN KEY (to_member_id)   REFERENCES member(member_id)
);

-- ========== 캐시 ==========
CREATE TABLE place_review_cache (
                                    place_id   BIGINT PRIMARY KEY,
                                    blog_json  JSON NOT NULL COMMENT '블로그 검색 결과 5건',
                                    ai_summary TEXT,
                                    fetched_at DATETIME NOT NULL COMMENT '24시간 지나면 다시 조회',
                                    FOREIGN KEY (place_id) REFERENCES place(place_id) ON DELETE CASCADE
);
