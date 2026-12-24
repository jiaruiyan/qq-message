package cn.qiufengluoyue.bot;

import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.dto.NotificationTarget;
import cn.qiufengluoyue.dto.ServerTarget;
import cn.qiufengluoyue.mapper.BotConfigMapper;
import cn.qiufengluoyue.mapper.MapInfoMapper;
import cn.qiufengluoyue.mapper.ServerGroupMapper;
import cn.qiufengluoyue.mapper.TaskMapper;
import cn.qiufengluoyue.po.BotConfig;
import cn.qiufengluoyue.po.Task;
import cn.qiufengluoyue.scheduler.TaskExecutionScheduler;
import cn.qiufengluoyue.service.CosStorageService;
import cn.qiufengluoyue.service.PushFailLogService;
import cn.qiufengluoyue.service.QqBotApiService;
import cn.qiufengluoyue.service.TaskPushStateService;
import cn.qiufengluoyue.service.UserConfigService;
import cn.qiufengluoyue.util.JsonUtil;
import cn.qiufengluoyue.util.ServerAddrUtil;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SteamServerUdpAndAddrTest {

    @Test
    void strictIpPortValidationAcceptsValidAndRejectsInvalidFormats() {
        assertEquals("202.189.10.196:27002", ServerAddrUtil.requireIpPort(" 202.189.10.196:27002 "));
        assertEquals("110.42.9.139:27035", ServerAddrUtil.requireIpPort("110.42.9.139:27035"));
        assertTrue(ServerAddrUtil.isValidIpPort("127.0.0.1:65535"));
        assertTrue(ServerAddrUtil.isValidIpPort("127.0.0.1:1"));

        assertFalse(ServerAddrUtil.isValidIpPort("202.189.10.196"));
        assertFalse(ServerAddrUtil.isValidIpPort("202.189.10.196:"));
        assertFalse(ServerAddrUtil.isValidIpPort("202.189.10.196:0"));
        assertFalse(ServerAddrUtil.isValidIpPort("202.189.10.196:027002"));
        assertFalse(ServerAddrUtil.isValidIpPort("202.189.10.196:65536"));
        assertFalse(ServerAddrUtil.isValidIpPort("256.1.1.1:27015"));
        assertFalse(ServerAddrUtil.isValidIpPort("0.0.0.0:27015"));
        assertFalse(ServerAddrUtil.isValidIpPort("example.com:27015"));

        assertThrows(BizException.class, () -> ServerAddrUtil.requireIpPort("202.189.10.196"));
    }

    @Test
    void queryByUdpHandlesCs2ChallengeHandshakeAndParsesUtf8Fields() throws Exception {
        try (DatagramSocket mockServer = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"))) {
            int port = mockServer.getLocalPort();
            Thread serverThread = new Thread(() -> {
                try {
                    byte[] buf = new byte[512];
                    DatagramPacket req1 = new DatagramPacket(buf, buf.length);
                    mockServer.receive(req1);

                    // 1. 回 0x41 Challenge: 0x11 0x22 0x33 0x44
                    byte[] challengeResp = new byte[]{
                            (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF,
                            0x41, 0x11, 0x22, 0x33, 0x44
                    };
                    mockServer.send(new DatagramPacket(
                            challengeResp, challengeResp.length, req1.getAddress(), req1.getPort()));

                    // 2. 收带 Challenge 的请求并回 0x49 A2S_INFO
                    DatagramPacket req2 = new DatagramPacket(buf, buf.length);
                    mockServer.receive(req2);

                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    out.write(new byte[]{(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x49, 17});
                    writeCString(out, "EXG社区 ZE装备 #8");
                    writeCString(out, "ze_rt4_hessel_valley");
                    writeCString(out, "csgo");
                    writeCString(out, "Counter-Strike 2");
                    out.write(new byte[]{(byte) 0xDA, 0x02}); // AppID 730 little-endian
                    out.write(63); // players
                    out.write(64); // maxPlayers
                    out.write(0);  // bots
                    out.write(new byte[]{'d', 'w', 0, 1}); // dedicated, windows, public, VAC
                    writeCString(out, "1.42.0.2");
                    byte[] infoResp = out.toByteArray();
                    mockServer.send(new DatagramPacket(
                            infoResp, infoResp.length, req2.getAddress(), req2.getPort()));
                } catch (Exception ignored) {
                }
            });
            serverThread.setDaemon(true);
            serverThread.start();

            SteamServerQueryClient client = new SteamServerQueryClient(Mockito.mock(UserConfigService.class));
            String addr = "127.0.0.1:" + port;
            SteamServerQueryClient.QueryResult result = client.queryByUdp(addr, 2000);

            assertNull(result.errorMsg());
            assertEquals(1, result.servers().size());
            SteamServerQueryClient.ServerInfo info = result.servers().getFirst();
            assertEquals(addr, info.addr());
            assertEquals("EXG社区 ZE装备 #8", info.serverName());
            assertEquals("ze_rt4_hessel_valley", info.mapName());
            assertEquals(63, info.players());
            assertEquals(64, info.maxPlayers());
        }
    }

    @Test
    void schedulerQueriesSteamApiOncePerIpAndFallsBackToUdpOnlyForMissingIpPort() {
        TaskMapper taskMapper = mock(TaskMapper.class);
        BotConfigMapper botConfigMapper = mock(BotConfigMapper.class);
        ServerGroupMapper serverGroupMapper = mock(ServerGroupMapper.class);
        MapInfoMapper mapInfoMapper = mock(MapInfoMapper.class);
        CosStorageService cosStorageService = mock(CosStorageService.class);
        SteamServerQueryClient serverQueryClient = mock(SteamServerQueryClient.class);
        TaskPushStateService taskPushStateService = mock(TaskPushStateService.class);
        QqBotApiService qqBotApiService = mock(QqBotApiService.class);
        QqBotRuntimeManager qqBotRuntimeManager = mock(QqBotRuntimeManager.class);
        PushFailLogService pushFailLogService = mock(PushFailLogService.class);

        TaskExecutionScheduler scheduler = new TaskExecutionScheduler(
                taskMapper, botConfigMapper, serverGroupMapper, mapInfoMapper,
                cosStorageService, serverQueryClient, taskPushStateService,
                qqBotApiService, qqBotRuntimeManager, pushFailLogService
        );
        try {
            NotificationTarget target = new NotificationTarget();
            target.setNotificationGroup("GRP_1");
            target.setGroupName("测试群");
            target.setNotification(0);

            // 同一 IP 下两个端口：27001 由 Steam API 返回，27002 未在 Steam API 返回中，需降级走 UDP
            Task task = new Task()
                    .setId(99)
                    .setName("混合查服测试")
                    .setEnable(true)
                    .setCorn("0 0/1 * * * ?")
                    .setCreateUserId(7)
                    .setGameType(1)
                    .setBotId(10)
                    .setServerIpList(JsonUtil.write(List.of("202.189.10.196:27001", "202.189.10.196:27002")))
                    .setMapNameList(JsonUtil.write(List.of("ze_rt4_hessel_valley")))
                    .setNotificationList(JsonUtil.write(List.of(target)));

            when(taskMapper.selectById(99)).thenReturn(task);
            when(botConfigMapper.selectById(10)).thenReturn(new BotConfig().setId(10).setName("Bot"));
            when(qqBotRuntimeManager.ensureStarted(10)).thenReturn(true);

            when(serverQueryClient.queryWithStatus(7, 1, "202.189.10.196")).thenReturn(
                    new SteamServerQueryClient.QueryResult(
                            List.of(new SteamServerQueryClient.ServerInfo(
                                    "202.189.10.196:27001", "ZE #7", "ze_other_map", 40, 64)),
                            null
                    )
            );
            when(serverQueryClient.queryByUdp("202.189.10.196:27002")).thenReturn(
                    new SteamServerQueryClient.QueryResult(
                            List.of(new SteamServerQueryClient.ServerInfo(
                                    "202.189.10.196:27002", "ZE #8", "ze_rt4_hessel_valley", 63, 64)),
                            null
                    )
            );
            when(taskPushStateService.shouldPush(eq(99), eq("202.189.10.196:27001"), eq("GRP_1"), eq("ze_other_map"), any()))
                    .thenReturn(false);
            when(taskPushStateService.shouldPush(eq(99), eq("202.189.10.196:27002"), eq("GRP_1"), eq("ze_rt4_hessel_valley"), any()))
                    .thenReturn(true);
            when(qqBotApiService.sendGroupMarkdown(eq(10), eq("GRP_1"), any(), any(), any())).thenReturn("MSG_1");

            ReflectionTestUtils.invokeMethod(scheduler, "executeTask", 99);

            // 以 IP 为单位只调 1 次 Steam Web API
            verify(serverQueryClient, times(1)).queryWithStatus(7, 1, "202.189.10.196");
            // 27001 已由 Steam API 返回，不调 UDP；27002 缺失，触发 1 次 UDP 查询
            verify(serverQueryClient, never()).queryByUdp("202.189.10.196:27001");
            verify(serverQueryClient, times(1)).queryByUdp("202.189.10.196:27002");
            // 27002 通过 UDP 拿到目标地图并成功推送
            verify(taskPushStateService, times(1))
                    .recordPushed(99, "202.189.10.196:27002", "GRP_1", "ze_rt4_hessel_valley");
        } finally {
            scheduler.shutdown();
        }
    }

    @Test
    void jsonUtilReadsLegacyStringArrayAndAllThreeQueryModes() {
        List<ServerTarget> legacy = JsonUtil.readServerTargets("[\"202.189.10.196:27002\",\"110.42.9.139:27035\"]");
        assertEquals(2, legacy.size());
        assertEquals("202.189.10.196:27002", legacy.get(0).getAddr());
        assertEquals(ServerTarget.MODE_STEAM_THEN_A2S, legacy.get(0).effectiveMode());

        String structuredJson = JsonUtil.write(List.of(
                new ServerTarget("202.189.10.196:27002", ServerTarget.MODE_A2S_ONLY),
                new ServerTarget("1.2.3.4:27015", ServerTarget.MODE_STEAM_ONLY),
                new ServerTarget("1.2.3.4:27016", ServerTarget.MODE_STEAM_THEN_A2S)
        ));
        List<ServerTarget> parsed = JsonUtil.readServerTargets(structuredJson);
        assertEquals(3, parsed.size());
        assertEquals(ServerTarget.MODE_A2S_ONLY, parsed.get(0).effectiveMode());
        assertEquals(ServerTarget.MODE_STEAM_ONLY, parsed.get(1).effectiveMode());
        assertEquals(ServerTarget.MODE_STEAM_THEN_A2S, parsed.get(2).effectiveMode());
    }

    @Test
    void schedulerRespectsSteamOnlyAndA2sOnlyModesStrictly() {
        TaskMapper taskMapper = mock(TaskMapper.class);
        BotConfigMapper botConfigMapper = mock(BotConfigMapper.class);
        ServerGroupMapper serverGroupMapper = mock(ServerGroupMapper.class);
        MapInfoMapper mapInfoMapper = mock(MapInfoMapper.class);
        CosStorageService cosStorageService = mock(CosStorageService.class);
        SteamServerQueryClient serverQueryClient = mock(SteamServerQueryClient.class);
        TaskPushStateService taskPushStateService = mock(TaskPushStateService.class);
        QqBotApiService qqBotApiService = mock(QqBotApiService.class);
        QqBotRuntimeManager qqBotRuntimeManager = mock(QqBotRuntimeManager.class);
        PushFailLogService pushFailLogService = mock(PushFailLogService.class);

        TaskExecutionScheduler scheduler = new TaskExecutionScheduler(
                taskMapper, botConfigMapper, serverGroupMapper, mapInfoMapper,
                cosStorageService, serverQueryClient, taskPushStateService,
                qqBotApiService, qqBotRuntimeManager, pushFailLogService
        );
        try {
            NotificationTarget target = new NotificationTarget();
            target.setNotificationGroup("GRP_1");
            target.setGroupName("测试群");
            target.setNotification(0);

            // 1. 1.2.3.4:27015 配置为 STEAM_ONLY，Steam 返回空时绝不调用 UDP
            // 2. 202.189.10.196:27002 配置为 A2S_ONLY，绝不调用 Steam API，直接调 UDP
            Task task = new Task()
                    .setId(100)
                    .setName("三模式严格分流测试")
                    .setEnable(true)
                    .setCorn("0 0/1 * * * ?")
                    .setCreateUserId(7)
                    .setGameType(1)
                    .setBotId(10)
                    .setServerIpList(JsonUtil.write(List.of(
                            new ServerTarget("1.2.3.4:27015", ServerTarget.MODE_STEAM_ONLY),
                            new ServerTarget("202.189.10.196:27002", ServerTarget.MODE_A2S_ONLY)
                    )))
                    .setMapNameList(JsonUtil.write(List.of("ze_rt4_hessel_valley")))
                    .setNotificationList(JsonUtil.write(List.of(target)));

            when(taskMapper.selectById(100)).thenReturn(task);
            when(botConfigMapper.selectById(10)).thenReturn(new BotConfig().setId(10).setName("Bot"));
            when(qqBotRuntimeManager.ensureStarted(10)).thenReturn(true);
            when(serverQueryClient.queryWithStatus(7, 1, "1.2.3.4")).thenReturn(
                    new SteamServerQueryClient.QueryResult(List.of(), "未查到在线服务器（1.2.3.4）")
            );
            when(serverQueryClient.queryByUdp("202.189.10.196:27002")).thenReturn(
                    new SteamServerQueryClient.QueryResult(
                            List.of(new SteamServerQueryClient.ServerInfo(
                                    "202.189.10.196:27002", "ZE #8", "ze_rt4_hessel_valley", 63, 64)),
                            null
                    )
            );
            when(taskPushStateService.shouldPush(eq(100), eq("202.189.10.196:27002"), eq("GRP_1"), eq("ze_rt4_hessel_valley"), any()))
                    .thenReturn(true);
            when(qqBotApiService.sendGroupMarkdown(eq(10), eq("GRP_1"), any(), any(), any())).thenReturn("MSG_2");

            ReflectionTestUtils.invokeMethod(scheduler, "executeTask", 100);

            // STEAM_ONLY 调了 1.2.3.4 的 Steam API，但未命中时绝不降级调 UDP
            verify(serverQueryClient, times(1)).queryWithStatus(7, 1, "1.2.3.4");
            verify(serverQueryClient, never()).queryByUdp("1.2.3.4:27015");

            // A2S_ONLY 绝不调 202.189.10.196 的 Steam API，直接调 UDP
            verify(serverQueryClient, never()).queryWithStatus(7, 1, "202.189.10.196");
            verify(serverQueryClient, times(1)).queryByUdp("202.189.10.196:27002");

            verify(taskPushStateService, times(1))
                    .recordPushed(100, "202.189.10.196:27002", "GRP_1", "ze_rt4_hessel_valley");
        } finally {
            scheduler.shutdown();
        }
    }

    private static void writeCString(ByteArrayOutputStream out, String text) throws Exception {
        out.write(text.getBytes(StandardCharsets.UTF_8));
        out.write(0);
    }
}
