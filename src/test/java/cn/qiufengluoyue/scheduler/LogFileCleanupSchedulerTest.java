package cn.qiufengluoyue.scheduler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogFileCleanupSchedulerTest {

    @Test
    void deletesExpiredRolledArchivesWhilePreservingActiveAndRecentLogs(@TempDir Path tempDir) throws Exception {
        Path activeLog = tempDir.resolve("qq-message.log");
        Path recentArchive = tempDir.resolve("qq-message.log.2026-12-15.0.gz");
        Path expiredArchive = tempDir.resolve("qq-message.log.2026-11-01.0.gz");

        Files.writeString(activeLog, "active");
        Files.writeString(recentArchive, "recent");
        Files.writeString(expiredArchive, "expired");

        Instant now = Instant.now();
        // 即使活动日志最后修改时间很早，也绝不能被误删
        Files.setLastModifiedTime(activeLog, FileTime.from(now.minus(Duration.ofDays(60))));
        Files.setLastModifiedTime(recentArchive, FileTime.from(now.minus(Duration.ofDays(10))));
        Files.setLastModifiedTime(expiredArchive, FileTime.from(now.minus(Duration.ofDays(40))));

        LogFileCleanupScheduler cleaner = new LogFileCleanupScheduler(activeLog.toString());
        int deleted = cleaner.cleanupExpiredArchives(now.minus(Duration.ofDays(30)));

        assertEquals(1, deleted);
        assertTrue(Files.exists(activeLog));
        assertTrue(Files.exists(recentArchive));
        assertFalse(Files.exists(expiredArchive));
    }
}
