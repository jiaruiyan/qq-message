-- ======================================================================
-- v0.0.3 群成员本地缓存表（降低 QQ 开放平台 /v2/groups/{group_openid}/members 接口频次消耗）
-- ======================================================================
CREATE TABLE IF NOT EXISTS `bot_group_member`
(
    `id`            INT          NOT NULL AUTO_INCREMENT COMMENT '主键 id',
    `bot_id`        INT          NOT NULL COMMENT '机器人 id，对应 bot_config.id',
    `group_openid`  VARCHAR(64)  NOT NULL COMMENT '群 openid',
    `member_openid` VARCHAR(64)  NOT NULL COMMENT '群成员 member_openid',
    `username`      VARCHAR(100)          DEFAULT NULL COMMENT '成员昵称快照',
    `member_role`   VARCHAR(32)           DEFAULT NULL COMMENT '群角色',
    `is_bot`        TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否机器人：1-是 0-否',
    `source`        VARCHAR(20)  NOT NULL DEFAULT 'SYNC' COMMENT '数据来源：SYNC-主动拉取 MESSAGE-发言顺带记录',
    `sync_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最近一次同步时间',
    `create_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_bot_group_member` (`bot_id`, `group_openid`, `member_openid`),
    KEY `idx_bot_group` (`bot_id`, `group_openid`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT '机器人所在群成员缓存表';
