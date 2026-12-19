-- ======================================================================
-- v0.0.5 推送失败日志表（记录定时任务与测试推送的失败详情，支持按人员/机器人/任务筛选）
-- ======================================================================
CREATE TABLE IF NOT EXISTS `push_fail_log`
(
    `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键 id',
    `create_user_id` INT          NOT NULL COMMENT '所属人员 id，对应 user.id',
    `bot_id`         INT          NOT NULL COMMENT '关联机器人 id，对应 bot_config.id',
    `bot_name`       VARCHAR(100)          DEFAULT NULL COMMENT '推送时机器人名称快照',
    `task_id`        INT                   DEFAULT NULL COMMENT '关联定时任务 id，对应 task.id（未绑定任务的测试推送为空）',
    `task_name`      VARCHAR(200)          DEFAULT NULL COMMENT '推送时任务名称快照',
    `push_type`      VARCHAR(20)  NOT NULL DEFAULT 'TASK' COMMENT '推送类型：TASK-定时推送 TEST-测试推送',
    `group_openid`   VARCHAR(64)  NOT NULL COMMENT '目标群 openid',
    `group_name`     VARCHAR(100)          DEFAULT NULL COMMENT '目标群名称快照',
    `server_addr`    VARCHAR(200)          DEFAULT NULL COMMENT '服务器地址（ip:port）',
    `server_name`    VARCHAR(200)          DEFAULT NULL COMMENT '服务器名称快照',
    `map_name`       VARCHAR(100)          DEFAULT NULL COMMENT '触发推送的地图英文名',
    `error_msg`      TEXT         NOT NULL COMMENT '失败原因详情',
    `create_time`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '失败时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_time` (`create_user_id`, `create_time`),
    KEY `idx_bot_time` (`bot_id`, `create_time`),
    KEY `idx_task_time` (`task_id`, `create_time`),
    KEY `idx_create_time` (`create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT '推送失败日志表';
