-- ======================================================================
-- v0.0.1 初始化建表脚本（MySQL 8，由 Flyway 启动时自动执行）
-- ======================================================================

-- 1. 用户表
CREATE TABLE IF NOT EXISTS `user`
(
    `id`          INT          NOT NULL AUTO_INCREMENT COMMENT '主键，同时作为 Sa-Token 的 loginId',
    `account`     VARCHAR(64)  NOT NULL COMMENT '登录账号',
    `password`    VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码哈希，禁止存明文',
    `is_admin`    TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否管理员：1-admin 角色，0-仅 user 角色',
    `name`        VARCHAR(64)           DEFAULT NULL COMMENT '昵称',
    `qq`          VARCHAR(32)           DEFAULT NULL COMMENT 'QQ 号码',
    `phone`       VARCHAR(32)           DEFAULT NULL COMMENT '手机号',
    `create_time` DATETIME              DEFAULT NULL COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_account` (`account`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT '用户表';

-- 2. QQ 机器人配置表
CREATE TABLE IF NOT EXISTS `bot_config`
(
    `id`             INT          NOT NULL AUTO_INCREMENT COMMENT '机器人 id',
    `name`           VARCHAR(100) NOT NULL COMMENT '机器人名字',
    `del`            TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否删除：0-未删除 1-已删除',
    `app_id`         VARCHAR(60)  NOT NULL COMMENT '机器人 AppId，未删除记录内唯一',
    `app_secret`     VARCHAR(60)  NOT NULL COMMENT '机器人 AppSecret',
    `remark`         VARCHAR(300)          DEFAULT NULL COMMENT '备注',
    `create_user_id` INT          NOT NULL COMMENT '创建人员 id，对应 user.id',
    `create_time`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_app_id` (`app_id`),
    KEY `idx_name` (`name`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT '机器人配置表';

-- 3. 机器人所在群（群现状）表
CREATE TABLE IF NOT EXISTS `bot_group`
(
    `id`               INT          NOT NULL AUTO_INCREMENT COMMENT '主键 id',
    `bot_id`           INT          NOT NULL COMMENT '机器人 id，对应 bot_config.id',
    `group_openid`     VARCHAR(64)  NOT NULL COMMENT '群 openid（group_openid），不是群号',
    `group_name`       VARCHAR(100)          DEFAULT NULL COMMENT '群名快照',
    `member_count`     INT                   DEFAULT NULL COMMENT '群成员数快照',
    `status`           TINYINT      NOT NULL DEFAULT 1 COMMENT '机器人与群的关系：1-在群 0-已退群',
    `join_time`        DATETIME              DEFAULT NULL COMMENT '入群时间',
    `quit_time`        DATETIME              DEFAULT NULL COMMENT '退群时间',
    `op_member_openid` VARCHAR(64)           DEFAULT NULL COMMENT '最近一次加群/退群操作成员 openid',
    `msg_receive`      TINYINT               DEFAULT NULL COMMENT '群消息接收开关：1-开启 0-关闭 null-未知',
    `source`           VARCHAR(20)  NOT NULL DEFAULT 'EVENT' COMMENT '数据来源：EVENT / MESSAGE / REFRESH',
    `info_sync_time`   DATETIME              DEFAULT NULL COMMENT '最后一次同步群信息时间',
    `last_event_type`  VARCHAR(40)           DEFAULT NULL COMMENT '最后一次事件类型',
    `last_event_id`    VARCHAR(64)           DEFAULT NULL COMMENT '最后一次事件 id',
    `create_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '首次记录时间',
    `update_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_bot_group_openid` (`bot_id`, `group_openid`),
    KEY `idx_group_openid` (`group_openid`),
    KEY `idx_bot_status` (`bot_id`, `status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT '机器人所在群（群现状）表';

-- 4. 地图信息表（全局字典，仅管理员维护）
CREATE TABLE IF NOT EXISTS `map_info`
(
    `id`           INT          NOT NULL AUTO_INCREMENT COMMENT '主键 id',
    `name`         VARCHAR(100) NOT NULL COMMENT '地图名称（展示名，如 沙漠 2）',
    `english_name` VARCHAR(100) NOT NULL COMMENT '地图英文名称（如 de_dust2），同一游戏内唯一',
    `image_key`    VARCHAR(512) NOT NULL COMMENT '地图图片 COS 对象 key',
    `game_type`    INT          NOT NULL COMMENT '所属游戏，取值与 task.game_type 一致（cs2:1）',
    `create_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_game_english` (`game_type`, `english_name`),
    KEY `idx_game_type` (`game_type`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT '地图信息（全局字典，仅管理员维护）';

-- 5. 定时任务表
CREATE TABLE IF NOT EXISTS `task`
(
    `id`                INT          NOT NULL AUTO_INCREMENT COMMENT '任务 id',
    `name`              VARCHAR(200) NOT NULL COMMENT '任务名字',
    `enable`            TINYINT(1)   NOT NULL COMMENT '是否启用',
    `corn`              VARCHAR(20)  NOT NULL COMMENT '定时任务执行时间表达式',
    `create_user_id`    INT          NOT NULL COMMENT '创建用户 id，对应 user.id',
    `game_type`         INT          NOT NULL COMMENT '所属游戏：cs2 = 1',
    `server_ip_list`    TEXT         NOT NULL COMMENT '需要查询的 ip 列表（JSON 数组）',
    `map_name_list`     TEXT         NOT NULL COMMENT '需要查询游戏对应的地图英文名列表（JSON 数组）',
    `bot_id`            INT          NOT NULL COMMENT '绑定机器人 id，对应 bot_config.id',
    `notification_list` LONGTEXT     NOT NULL COMMENT '通知配置（JSON 数组）',
    `create_time`       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `del`               TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否删除：0-未删除 1-已删除',
    PRIMARY KEY (`id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT '定时任务表';

-- 6. 任务推送去重状态表（按任务 + 服务器 + 群记录当前地图）
CREATE TABLE IF NOT EXISTS `task_push_state`
(
    `id`             INT          NOT NULL AUTO_INCREMENT COMMENT '主键 id',
    `task_id`        INT          NOT NULL COMMENT '关联定时任务 task.id',
    `server_addr`    VARCHAR(200) NOT NULL COMMENT '服务器地址（ip:port）',
    `group_openid`   VARCHAR(64)  NOT NULL COMMENT '推送群 openid',
    `last_map`       VARCHAR(100) NOT NULL COMMENT '最近一次观测到的地图英文名',
    `last_push_map`  VARCHAR(100) NULL     DEFAULT NULL COMMENT '最近一次实际触发推送的地图英文名',
    `last_push_time` DATETIME     NULL     DEFAULT NULL COMMENT '最近一次实际触发推送的时间',
    `update_time`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_task_server_group` (`task_id`, `server_addr`, `group_openid`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT '任务推送去重状态（按任务 + 服务器 + 群记录当前地图）';
