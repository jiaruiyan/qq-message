-- ======================================================================
-- v0.0.2 新增服务器组配置表，并在任务表增加绑定的服务器组 id 列表
-- ======================================================================
CREATE TABLE IF NOT EXISTS `server_group`
(
    `id`             INT          NOT NULL AUTO_INCREMENT COMMENT '主键 id',
    `name`           VARCHAR(100) NOT NULL COMMENT '服务器组名称',
    `server_ip_list` TEXT         NOT NULL COMMENT '组内服务器 IP 列表（JSON 数组）',
    `remark`         VARCHAR(300)          DEFAULT NULL COMMENT '备注',
    `create_user_id` INT          NOT NULL COMMENT '创建用户 id，对应 user.id',
    `create_time`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_create_user` (`create_user_id`),
    KEY `idx_name` (`name`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT '服务器组配置表';

ALTER TABLE `task`
    ADD COLUMN `server_group_id_list` TEXT NULL COMMENT '绑定的服务器组 id 列表（JSON 数组）' AFTER `server_ip_list`;
