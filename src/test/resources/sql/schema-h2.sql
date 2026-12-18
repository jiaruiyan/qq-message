-- H2 内存库建表脚本，仅用于自动化测试（src/test/resources）
-- 与 docs/sql/user_mysql.sql 保持同一份字段定义，区别是用 H2 的 MySQL 兼容模式语法
CREATE TABLE IF NOT EXISTS user
(
    id          INT AUTO_INCREMENT PRIMARY KEY,
    account     VARCHAR(64) NOT NULL,
    -- BCrypt 哈希固定 60 字符，这里给到 100 留余量
    password    VARCHAR(100) NOT NULL,
    is_admin    TINYINT        NOT NULL DEFAULT 0,
    name        VARCHAR(64),
    qq          VARCHAR(32),
    phone       VARCHAR(32),
    create_time TIMESTAMP,
    CONSTRAINT uk_account UNIQUE (account)
);
