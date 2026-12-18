#!/bin/sh
set -eu

# 若已显式配置外部数据库连接 URL，则直接启动应用，不启动内置 MySQL
if [ -n "${DB_URL:-}" ]; then
    echo "[entrypoint] 检测到 DB_URL，使用外部数据库，跳过启动内置 MySQL"
    exec java $JAVA_OPTS -jar /app/app.jar
fi

echo "[entrypoint] 未配置 DB_URL，启动内置 MySQL..."

MYSQL_DATADIR="/var/lib/mysql"
MYSQL_RUNDIR="/var/run/mysqld"
MYSQL_SOCKET="${MYSQL_RUNDIR}/mysqld.sock"
MYSQL_PID_FILE="${MYSQL_RUNDIR}/mysqld.pid"
BUILTIN_DB_NAME="qq_message"

mkdir -p "$MYSQL_DATADIR" "$MYSQL_RUNDIR"
chown -R mysql:mysql "$MYSQL_DATADIR" "$MYSQL_RUNDIR"

FIRST_INIT=0
if [ ! -d "${MYSQL_DATADIR}/mysql" ]; then
    FIRST_INIT=1
    echo "[entrypoint] 首次启动，初始化内置 MySQL 数据目录..."
    mysqld --initialize-insecure --user=mysql --datadir="$MYSQL_DATADIR"
fi

mysqld --user=mysql \
    --datadir="$MYSQL_DATADIR" \
    --socket="$MYSQL_SOCKET" \
    --pid-file="$MYSQL_PID_FILE" \
    --character-set-server=utf8mb4 \
    --collation-server=utf8mb4_unicode_ci &
MYSQL_PID=$!

echo "[entrypoint] 等待内置 MySQL 就绪..."
READY=0
i=0
while [ "$i" -lt 60 ]; do
    if mysqladmin ping --socket="$MYSQL_SOCKET" --silent >/dev/null 2>&1; then
        READY=1
        break
    fi
    i=$((i + 1))
    sleep 1
done

if [ "$READY" -ne 1 ]; then
    echo "[entrypoint] 错误：内置 MySQL 启动超时" >&2
    kill -TERM "$MYSQL_PID" >/dev/null 2>&1 || true
    exit 1
fi

# 首次初始化时自动创建 qq_message 数据库及本地 root 账号
if [ "$FIRST_INIT" -eq 1 ]; then
    if [ -n "${DB_PASSWORD:-}" ]; then
        ESCAPED_PWD=$(printf '%s' "$DB_PASSWORD" | sed "s/'/''/g")
        mysql --socket="$MYSQL_SOCKET" -uroot <<EOF
CREATE DATABASE IF NOT EXISTS \`${BUILTIN_DB_NAME}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'root'@'127.0.0.1' IDENTIFIED BY '${ESCAPED_PWD}';
ALTER USER 'root'@'localhost' IDENTIFIED BY '${ESCAPED_PWD}';
GRANT ALL PRIVILEGES ON *.* TO 'root'@'127.0.0.1' WITH GRANT OPTION;
FLUSH PRIVILEGES;
EOF
    else
        mysql --socket="$MYSQL_SOCKET" -uroot <<EOF
CREATE DATABASE IF NOT EXISTS \`${BUILTIN_DB_NAME}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'root'@'127.0.0.1' IDENTIFIED BY '';
GRANT ALL PRIVILEGES ON *.* TO 'root'@'127.0.0.1' WITH GRANT OPTION;
FLUSH PRIVILEGES;
EOF
    fi
else
    # 非首次启动（例如挂载了已有数据卷），确保业务库存在
    if [ -n "${DB_PASSWORD:-}" ]; then
        mysql --socket="$MYSQL_SOCKET" -uroot -p"${DB_PASSWORD}" -e "CREATE DATABASE IF NOT EXISTS \`${BUILTIN_DB_NAME}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;" >/dev/null 2>&1 || true
    else
        mysql --socket="$MYSQL_SOCKET" -uroot -e "CREATE DATABASE IF NOT EXISTS \`${BUILTIN_DB_NAME}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;" >/dev/null 2>&1 || true
    fi
fi

export DB_URL="jdbc:mysql://127.0.0.1:3306/${BUILTIN_DB_NAME}?serverTimezone=Asia/Shanghai&useUnicode=true&characterEncoding=utf-8&nullCatalogMeansCurrent=true&allowPublicKeyRetrieval=true&useSSL=false"
export DB_USERNAME="${DB_USERNAME:-root}"
export DB_PASSWORD="${DB_PASSWORD:-}"

APP_PID=""
shutdown_handler() {
    echo "[entrypoint] 收到退出信号，正在优雅关闭应用与内置 MySQL..."
    if [ -n "$APP_PID" ] && kill -0 "$APP_PID" >/dev/null 2>&1; then
        kill -TERM "$APP_PID"
        wait "$APP_PID" || true
    fi
    if kill -0 "$MYSQL_PID" >/dev/null 2>&1; then
        kill -TERM "$MYSQL_PID"
        wait "$MYSQL_PID" || true
    fi
    exit 0
}
trap shutdown_handler TERM INT

java $JAVA_OPTS -jar /app/app.jar &
APP_PID=$!

wait "$APP_PID"
APP_EXIT=$?
if kill -0 "$MYSQL_PID" >/dev/null 2>&1; then
    kill -TERM "$MYSQL_PID"
    wait "$MYSQL_PID" || true
fi
exit "$APP_EXIT"
