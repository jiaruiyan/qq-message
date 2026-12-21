-- ======================================================================
-- v0.0.6 用户个人配置表（腾讯云 COS 与 Steam Web API 配置，按 user_id 隔离）
-- ======================================================================

CREATE TABLE IF NOT EXISTS `user_config`
(
    `id`                        INT          NOT NULL AUTO_INCREMENT COMMENT '主键 id',
    `user_id`                   INT          NOT NULL COMMENT '所属用户 id，对应 user.id',
    `cos_bucket`                VARCHAR(128)          DEFAULT NULL COMMENT '腾讯云 COS 存储桶名称',
    `cos_region`                VARCHAR(64)           DEFAULT NULL COMMENT '腾讯云 COS 地域',
    `cos_secret_id`             VARCHAR(128)          DEFAULT NULL COMMENT '腾讯云 COS SecretId（只写不回显）',
    `cos_secret_key`            VARCHAR(128)          DEFAULT NULL COMMENT '腾讯云 COS SecretKey（只写不回显）',
    `cos_base_url`              VARCHAR(255)          DEFAULT NULL COMMENT '腾讯云 COS 公网访问域名',
    `cos_key_prefix`            VARCHAR(128)          DEFAULT NULL COMMENT '腾讯云 COS 对象 key 前缀',
    `cos_upload_expire_seconds` BIGINT                DEFAULT NULL COMMENT '腾讯云 COS 预签名有效期（秒）',
    `steam_api_key`             VARCHAR(128)          DEFAULT NULL COMMENT 'Steam Web API Key（只写不回显）',
    `steam_api_base_url`        VARCHAR(255)          DEFAULT NULL COMMENT 'Steam Web API 基地址',
    `steam_api_timeout_ms`      INT                   DEFAULT NULL COMMENT 'Steam Web API 超时（毫秒）',
    `steam_proxy_host`          VARCHAR(128)          DEFAULT NULL COMMENT 'Steam HTTP 代理主机',
    `steam_proxy_port`          INT                   DEFAULT NULL COMMENT 'Steam HTTP 代理端口',
    `create_time`               DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`               DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_config_user_id` (`user_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT '用户个人配置（腾讯云 COS / Steam Web API）';
