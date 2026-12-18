-- ======================================================================
-- v0.0.4 初始化默认管理员账号（admin / admin）
-- 仅在账号不存在时插入，已存在则跳过
-- ======================================================================

INSERT IGNORE INTO `user` (`account`, `password`, `is_admin`, `name`, `create_time`)
VALUES ('admin', '$2a$10$sUsq2seRY23B2EKo9/WgV.EROS4XtEZfjG9YkiPsmadSIAVg8e1Du', 1, '管理员', NOW());
