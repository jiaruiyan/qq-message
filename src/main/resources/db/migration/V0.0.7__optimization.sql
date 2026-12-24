-- ======================================================================
-- v0.0.7 系统优化：密钥列扩容、用户启停状态、地图 COS 域名快照、任务执行状态
-- ======================================================================

-- 1. 密钥列扩容，兼容 AES-GCM 加密密文（ENC:v1:...）
ALTER TABLE `bot_config`
    MODIFY COLUMN `app_secret` VARCHAR(255) NOT NULL COMMENT '机器人 AppSecret（AES-GCM 加密存储）';

ALTER TABLE `user_config`
    MODIFY COLUMN `cos_secret_id` VARCHAR(255) DEFAULT NULL COMMENT '腾讯云 COS SecretId（AES-GCM 加密存储）',
    MODIFY COLUMN `cos_secret_key` VARCHAR(255) DEFAULT NULL COMMENT '腾讯云 COS SecretKey（AES-GCM 加密存储）',
    MODIFY COLUMN `steam_api_key` VARCHAR(255) DEFAULT NULL COMMENT 'Steam Web API Key（AES-GCM 加密存储）';

-- 2. 用户表增加启停状态
ALTER TABLE `user`
    ADD COLUMN `enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否启用：1-启用 0-禁用' AFTER `is_admin`;

-- 3. 地图表记录上传图片的用户 id，展示与推送时动态读取该用户的最新 COS 访问域名
ALTER TABLE `map_info`
    ADD COLUMN `upload_user_id` INT DEFAULT NULL COMMENT '上传图片的用户 id，对应 user.id' AFTER `image_key`;

-- 4. 定时任务表记录最近一次查服状态与提示
ALTER TABLE `task`
    ADD COLUMN `last_run_time` DATETIME DEFAULT NULL COMMENT '最近一次执行时间' AFTER `notification_list`,
    ADD COLUMN `last_run_status` VARCHAR(20) DEFAULT NULL COMMENT '最近一次执行状态：SUCCESS / WARN / ERROR' AFTER `last_run_time`,
    ADD COLUMN `last_run_msg` VARCHAR(500) DEFAULT NULL COMMENT '最近一次执行结果说明' AFTER `last_run_status`;
