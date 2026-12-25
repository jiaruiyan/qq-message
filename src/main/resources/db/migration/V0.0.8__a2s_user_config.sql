-- ======================================================================
-- v0.0.8 用户个人配置增加 UDP A2S_INFO 查询超时与重试次数
-- ======================================================================

ALTER TABLE `user_config`
    ADD COLUMN `a2s_timeout_ms`  INT DEFAULT NULL COMMENT 'UDP A2S_INFO 查询超时（毫秒，默认 3000）' AFTER `steam_proxy_port`,
    ADD COLUMN `a2s_retry_count` INT DEFAULT NULL COMMENT 'UDP A2S_INFO 失败重试次数（默认 2）' AFTER `a2s_timeout_ms`;
