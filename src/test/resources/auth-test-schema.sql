CREATE TABLE IF NOT EXISTS member (
    member_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    email VARCHAR(100) UNIQUE,
    password VARCHAR(100),
    nickname VARCHAR(20) NOT NULL,
    kakaopay_link VARCHAR(255),
    toss_link VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS social_account (
    social_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    member_id BIGINT NOT NULL,
    provider VARCHAR(10) NOT NULL,
    provider_user_id VARCHAR(100) NOT NULL,
    CONSTRAINT uk_provider UNIQUE (provider, provider_user_id),
    FOREIGN KEY (member_id) REFERENCES member(member_id) ON DELETE CASCADE
);
