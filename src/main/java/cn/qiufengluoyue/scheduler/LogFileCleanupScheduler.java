package cn.qiufengluoyue.scheduler;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.Instant;

/**
 * 应用历史日志文件月度兜底清理任务
 * <p>
 * 配合 Logback 的 {@code max-history=30} 滚动策略使用：
 * 每月 1 日凌晨 03:10 自动扫描日志目录，清理超过 30 天的历史归档日志文件（如 {@code qq-message.log.*.gz}），
 * 防止容器曾跨天停机导致 Logback 滑动窗口遗漏孤儿归档文件。绝不触碰当前正在写入的活动日志文件。
 * </p>
 */
@Slf4j
@Component
public class LogFileCleanupScheduler {

    private static final Duration RETENTION = Duration.ofDays(30);

    private final String logFilePath;

    public LogFileCleanupScheduler(@Value("${logging.file.name:logs/qq-message.log}") String logFilePath) {
        this.logFilePath = logFilePath;
    }

    /**
     * 每月 1 日凌晨 03:10 执行一次历史归档日志清理
     */
    @Scheduled(cron = "0 10 3 1 * ?")
    public void cleanupMonthly() {
        int deleted = cleanupExpiredArchives(Instant.now().minus(RETENTION));
        if (deleted > 0) {
            log.info("月度日志文件清理完成，共删除 {} 个超过 30 天的历史归档日志文件", deleted);
        }
    }

    int cleanupExpiredArchives(Instant cutoff) {
        if (!StringUtils.hasText(logFilePath)) {
            return 0;
        }
        Path activeFile = Paths.get(logFilePath.trim()).toAbsolutePath().normalize();
        Path logDir = activeFile.getParent();
        if (logDir == null || !Files.isDirectory(logDir)) {
            return 0;
        }
        String activeName = activeFile.getFileName().toString();
        String rolledPrefix = activeName + ".";

        int deletedCount = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(logDir)) {
            for (Path entry : stream) {
                if (!Files.isRegularFile(entry)) {
                    continue;
                }
                Path normalized = entry.toAbsolutePath().normalize();
                if (normalized.equals(activeFile)) {
                    // 跳过当前正在写入的活动日志文件，避免影响已打开的文件句柄
                    continue;
                }
                String fileName = normalized.getFileName().toString();
                if (!fileName.startsWith(rolledPrefix) && !fileName.endsWith(".gz")) {
                    continue;
                }
                try {
                    Instant lastModified = Files.getLastModifiedTime(normalized).toInstant();
                    if (lastModified.isBefore(cutoff)) {
                        Files.deleteIfExists(normalized);
                        deletedCount++;
                    }
                } catch (IOException e) {
                    log.warn("清理历史日志文件失败: file={}, reason={}", normalized, e.getMessage());
                }
            }
        } catch (IOException e) {
            log.warn("扫描日志目录清理历史归档失败: dir={}, reason={}", logDir, e.getMessage());
        }
        return deletedCount;
    }
}
