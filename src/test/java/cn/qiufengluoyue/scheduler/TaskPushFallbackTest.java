package cn.qiufengluoyue.scheduler;

import cn.qiufengluoyue.bot.QqBotRuntime;
import cn.qiufengluoyue.bot.QqBotRuntimeManager;
import cn.qiufengluoyue.bot.SteamServerQueryClient;
import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.dto.NotificationTarget;
import cn.qiufengluoyue.mapper.BotConfigMapper;
import cn.qiufengluoyue.mapper.MapInfoMapper;
import cn.qiufengluoyue.mapper.ServerGroupMapper;
import cn.qiufengluoyue.mapper.TaskMapper;
import cn.qiufengluoyue.po.BotConfig;
import cn.qiufengluoyue.po.Task;
import cn.qiufengluoyue.service.CosStorageService;
import cn.qiufengluoyue.service.PushFailLogService;
import cn.qiufengluoyue.service.QqBotApiService;
import cn.qiufengluoyue.service.TaskPushStateService;
import cn.qiufengluoyue.util.JsonUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskPushFallbackTest {

    @Mock
    private TaskMapper taskMapper;
    @Mock
    private BotConfigMapper botConfigMapper;
    @Mock
    private ServerGroupMapper serverGroupMapper;
    @Mock
    private MapInfoMapper mapInfoMapper;
    @Mock
    private CosStorageService cosStorageService;
    @Mock
    private SteamServerQueryClient serverQueryClient;
    @Mock
    private TaskPushStateService taskPushStateService;
    @Mock
    private QqBotApiService qqBotApiService;
    @Mock
    private QqBotRuntimeManager qqBotRuntimeManager;
    @Mock
    private PushFailLogService pushFailLogService;

    private TaskExecutionScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new TaskExecutionScheduler(
                taskMapper,
                botConfigMapper,
                serverGroupMapper,
                mapInfoMapper,
                cosStorageService,
                serverQueryClient,
                taskPushStateService,
                qqBotApiService,
                qqBotRuntimeManager,
                pushFailLogService
        );
    }

    @AfterEach
    void tearDown() {
        scheduler.shutdown();
    }

    @Test
    void errorClassifiersDistinguishAtEveryoneProactiveAndMarkdownErrors() {
        assertTrue(QqBotRuntime.isAtEveryoneError(
                new BizException("发送群 Markdown 消息失败：没有 @全体成员 权限（code=40034143）")));
        assertTrue(QqBotRuntime.isAtEveryoneError(
                new BizException("发送群消息失败：开发者未授权@全体成员（code=40034144）")));
        assertTrue(QqBotRuntime.isAtEveryoneError(
                new BizException("发送群消息失败：@全体成员次数超限（code=40034142）")));

        assertTrue(QqBotRuntime.isNoProactiveMsgPermission(
                new BizException("发送群 Markdown 消息失败：主动消息发送失败，无权限（code=40034105）")));
        assertTrue(QqBotRuntime.isNoProactiveMsgPermission(
                new BizException("发送群消息失败：群聊主动消息开关未开")));

        // Markdown 模板无权限（304036）既不是 @全体成员 错误，也不是无群主动消息权限，仍允许正常降级图文
        BizException mdDenied = new BizException("发送群 Markdown 消息失败：无 markdown 模板权限（code=304036）");
        assertFalse(QqBotRuntime.isAtEveryoneError(mdDenied));
        assertFalse(QqBotRuntime.isNoProactiveMsgPermission(mdDenied));
    }

    @Test
    void noAtEveryonePermissionDowngradesByRemovingAtEveryoneAndSucceeds() {
        Task task = buildSampleTask();
        when(taskMapper.selectById(1)).thenReturn(task);
        when(botConfigMapper.selectById(10)).thenReturn(new BotConfig().setId(10).setName("Bot1"));
        when(qqBotRuntimeManager.ensureStarted(10)).thenReturn(true);
        when(serverQueryClient.queryWithStatus(eq(1), eq(1), eq("1.2.3.4"))).thenReturn(
                new SteamServerQueryClient.QueryResult(
                        List.of(new SteamServerQueryClient.ServerInfo("1.2.3.4:27015", "ZE 一服", "de_dust2", 32, 64)),
                        null
                )
        );
        when(taskPushStateService.shouldPush(eq(1), eq("1.2.3.4:27015"), eq("GRP_OPENID"), eq("de_dust2"), any()))
                .thenReturn(true);

        // 第一次带 <qqbot-at-everyone /> 报 40034143 无 @全体成员 权限，第二次去掉 @全体成员 降级发送成功
        when(qqBotApiService.sendGroupMarkdown(eq(10), eq("GRP_OPENID"), contains("<qqbot-at-everyone />"), anyString(), any()))
                .thenThrow(new BizException("发送群 Markdown 消息失败：没有 @全体成员 权限（code=40034143）"));
        when(qqBotApiService.sendGroupMarkdown(eq(10), eq("GRP_OPENID"),
                org.mockito.AdditionalMatchers.not(contains("<qqbot-at-everyone />")), anyString(), any()))
                .thenReturn("MSG_OK_1");

        ReflectionTestUtils.invokeMethod(scheduler, "executeTask", 1);

        ArgumentCaptor<String> mdCaptor = ArgumentCaptor.forClass(String.class);
        verify(qqBotApiService, times(2)).sendGroupMarkdown(eq(10), eq("GRP_OPENID"), mdCaptor.capture(), anyString(), any());
        assertTrue(mdCaptor.getAllValues().get(0).contains("<qqbot-at-everyone />"));
        assertFalse(mdCaptor.getAllValues().get(1).contains("<qqbot-at-everyone />"));
        assertTrue(mdCaptor.getAllValues().get(1).contains("<qqbot-at-user id=\"USER_1\" />"));

        verify(taskPushStateService).recordPushed(1, "1.2.3.4:27015", "GRP_OPENID", "de_dust2");
        verify(pushFailLogService, never()).recordTaskFail(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void noProactiveMessagePermissionDoesNotRetryAndRecordsFailureLog() {
        Task task = buildSampleTask();
        when(taskMapper.selectById(1)).thenReturn(task);
        when(botConfigMapper.selectById(10)).thenReturn(new BotConfig().setId(10).setName("Bot1"));
        when(qqBotRuntimeManager.ensureStarted(10)).thenReturn(true);
        when(serverQueryClient.queryWithStatus(eq(1), eq(1), eq("1.2.3.4"))).thenReturn(
                new SteamServerQueryClient.QueryResult(
                        List.of(new SteamServerQueryClient.ServerInfo("1.2.3.4:27015", "ZE 一服", "de_dust2", 32, 64)),
                        null
                )
        );
        when(taskPushStateService.shouldPush(eq(1), eq("1.2.3.4:27015"), eq("GRP_OPENID"), eq("de_dust2"), any()))
                .thenReturn(true);

        when(qqBotApiService.sendGroupMarkdown(anyInt(), anyString(), anyString(), anyString(), any()))
                .thenThrow(new BizException("发送群 Markdown 消息失败：没有群内主动发消息的权限（code=40034105）"));

        ReflectionTestUtils.invokeMethod(scheduler, "executeTask", 1);

        // 只请求 1 次，绝不进行二次降级重推
        verify(qqBotApiService, times(1)).sendGroupMarkdown(anyInt(), anyString(), anyString(), anyString(), any());
        // 写入推送失败日志表
        verify(pushFailLogService, times(1)).recordTaskFail(
                eq(task), eq("Bot1"), any(NotificationTarget.class),
                eq("1.2.3.4:27015"), eq("ZE 一服"), eq("de_dust2"), contains("40034105"));
        // 标记当前地图已跳过，后续轮询不再对该群重复二次推送，且不标记为已推送成功
        verify(taskPushStateService, times(1)).recordSkipOnCurrentMap(1, "1.2.3.4:27015", "GRP_OPENID", "de_dust2");
        verify(taskPushStateService, never()).recordPushed(anyInt(), anyString(), anyString(), anyString());
    }

    private Task buildSampleTask() {
        NotificationTarget target = new NotificationTarget();
        target.setNotificationGroup("GRP_OPENID");
        target.setGroupName("测试群");
        target.setNotification(1);
        target.setNotificationUser(List.of("USER_1"));

        return new Task()
                .setId(1)
                .setName("尘埃2监控")
                .setEnable(true)
                .setCorn("0 0/1 * * * ?")
                .setCreateUserId(1)
                .setGameType(1)
                .setBotId(10)
                .setServerIpList(JsonUtil.write(List.of("1.2.3.4:27015")))
                .setMapNameList(JsonUtil.write(List.of("de_dust2")))
                .setNotificationList(JsonUtil.write(List.of(target)));
    }
}
