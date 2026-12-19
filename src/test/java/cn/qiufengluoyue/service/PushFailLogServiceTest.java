package cn.qiufengluoyue.service;

import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.common.ResultCode;
import cn.qiufengluoyue.dto.NotificationTarget;
import cn.qiufengluoyue.mapper.BotConfigMapper;
import cn.qiufengluoyue.mapper.BotGroupMapper;
import cn.qiufengluoyue.mapper.PushFailLogMapper;
import cn.qiufengluoyue.mapper.TaskMapper;
import cn.qiufengluoyue.mapper.UserMapper;
import cn.qiufengluoyue.po.BotConfig;
import cn.qiufengluoyue.po.BotGroup;
import cn.qiufengluoyue.po.PushFailLog;
import cn.qiufengluoyue.po.Task;
import cn.qiufengluoyue.po.User;
import cn.qiufengluoyue.service.impl.PushFailLogServiceImpl;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.PushFailLogOptionsVO;
import cn.qiufengluoyue.vo.PushFailLogVO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PushFailLogServiceTest {

    @Mock
    private PushFailLogMapper pushFailLogMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private BotConfigMapper botConfigMapper;
    @Mock
    private TaskMapper taskMapper;
    @Mock
    private BotGroupMapper botGroupMapper;

    private PushFailLogServiceImpl service;

    @BeforeAll
    static void initMybatisLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, PushFailLog.class);
        TableInfoHelper.initTableInfo(assistant, User.class);
        TableInfoHelper.initTableInfo(assistant, BotConfig.class);
        TableInfoHelper.initTableInfo(assistant, Task.class);
        TableInfoHelper.initTableInfo(assistant, BotGroup.class);
    }

    @BeforeEach
    void setUp() {
        service = new PushFailLogServiceImpl(userMapper, botConfigMapper, taskMapper, botGroupMapper);
        ReflectionTestUtils.setField(service, "baseMapper", pushFailLogMapper);
    }

    @Test
    void recordTaskFailSavesSnapshotFields() {
        Task task = new Task()
                .setId(12)
                .setName("僵尸逃跑监控")
                .setBotId(5)
                .setCreateUserId(2);
        NotificationTarget target = new NotificationTarget();
        target.setNotificationGroup("GROUP_OPENID_123");
        target.setGroupName("测试群");

        when(pushFailLogMapper.insert(any(PushFailLog.class))).thenReturn(1);

        service.recordTaskFail(task, "测试机器人", target,
                "1.2.3.4:27015", "ZE 一服", "ze_surf", "机器人不在该群内");

        ArgumentCaptor<PushFailLog> captor = ArgumentCaptor.forClass(PushFailLog.class);
        verify(pushFailLogMapper).insert(captor.capture());
        PushFailLog saved = captor.getValue();
        assertEquals(2, saved.getCreateUserId());
        assertEquals(5, saved.getBotId());
        assertEquals("测试机器人", saved.getBotName());
        assertEquals(12, saved.getTaskId());
        assertEquals("僵尸逃跑监控", saved.getTaskName());
        assertEquals(PushFailLog.TYPE_TASK, saved.getPushType());
        assertEquals("GROUP_OPENID_123", saved.getGroupOpenid());
        assertEquals("测试群", saved.getGroupName());
        assertEquals("1.2.3.4:27015", saved.getServerAddr());
        assertEquals("ze_surf", saved.getMapName());
        assertEquals("机器人不在该群内", saved.getErrorMsg());
    }

    @Test
    void nonAdminCannotDeleteOthersLog() {
        PushFailLog log = new PushFailLog().setId(100L).setCreateUserId(1);
        when(pushFailLogMapper.selectById(100L)).thenReturn(log);

        BizException ex = assertThrows(BizException.class, () -> service.remove(100L, 2, false));
        assertEquals(ResultCode.FORBIDDEN.getCode(), ex.getCode());
    }

    @Test
    void adminCanDeleteAnyUsersLog() {
        PushFailLog log = new PushFailLog().setId(100L).setCreateUserId(1);
        when(pushFailLogMapper.selectById(100L)).thenReturn(log);
        when(pushFailLogMapper.deleteById(100L)).thenReturn(1);

        service.remove(100L, 99, true);
        verify(pushFailLogMapper).deleteById(100L);
    }

    @Test
    void filterOptionsExposesUsersOnlyForAdminAndIncludesDeletedSnapshots() {
        when(botConfigMapper.selectList(any())).thenReturn(List.of(
                new BotConfig().setId(3).setName("BotA").setAppId("app1").setCreateUserId(2)
        ));
        when(taskMapper.selectList(any())).thenReturn(List.of(
                new Task().setId(7).setName("TaskA").setBotId(3).setCreateUserId(2)
        ));
        // 模拟一条已删除机器人(id=9)和已删除任务(id=19)的历史日志记录
        when(pushFailLogMapper.selectList(any())).thenReturn(List.of(
                new PushFailLog().setBotId(9).setBotName("OldBot").setTaskId(19).setTaskName("OldTask").setCreateUserId(2)
        ));

        PushFailLogOptionsVO normalOptions = service.filterOptions(2, false);
        assertTrue(normalOptions.getUsers().isEmpty());
        assertEquals(2, normalOptions.getBots().size());
        assertFalse(normalOptions.getBots().get(0).isDeleted());
        assertTrue(normalOptions.getBots().get(1).isDeleted());
        assertEquals(2, normalOptions.getTasks().size());
        assertTrue(normalOptions.getTasks().get(1).isDeleted());

        when(userMapper.selectList(any())).thenReturn(List.of(
                new User().setId(1).setAccount("admin").setName("管理员"),
                new User().setId(2).setAccount("user2").setName("用户二")
        ));
        PushFailLogOptionsVO adminOptions = service.filterOptions(1, true);
        assertEquals(2, adminOptions.getUsers().size());
        assertEquals("admin", adminOptions.getUsers().get(0).getAccount());
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageQueryEnforcesUserScopeForNormalUserAndEnrichesAdminView() {
        when(pushFailLogMapper.selectPage(any(), any())).thenAnswer(inv -> {
            Page<PushFailLog> mockPage = new Page<>(1, 10);
            mockPage.setTotal(1);
            mockPage.setRecords(List.of(
                    new PushFailLog()
                            .setId(55L)
                            .setCreateUserId(2)
                            .setBotId(3)
                            .setBotName("旧机器人名")
                            .setTaskId(7)
                            .setTaskName("旧任务名")
                            .setPushType(PushFailLog.TYPE_TASK)
                            .setGroupOpenid("GRP_1")
                            .setGroupName("一服群")
                            .setErrorMsg("发送失败")
                            .setCreateTime(LocalDateTime.now())
            ));
            return mockPage;
        });
        when(userMapper.selectList(any())).thenReturn(List.of(
                new User().setId(2).setAccount("zhangsan").setName("张三")
        ));
        when(botConfigMapper.selectList(any())).thenReturn(List.of(
                new BotConfig().setId(3).setName("新机器人名")
        ));
        when(taskMapper.selectList(any())).thenReturn(List.of(
                new Task().setId(7).setName("新任务名")
        ));

        PageResult<PushFailLogVO> adminRes = service.pageQuery(2, 3, 7, "task", "失败", 1, 10, 1, true);
        assertEquals(1, adminRes.getTotal());
        PushFailLogVO row = adminRes.getRecords().get(0);
        assertEquals("zhangsan", row.getUserAccount());
        assertEquals("张三", row.getUserName());
        assertEquals("新机器人名", row.getBotName());
        assertEquals("新任务名", row.getTaskName());

        // 非管理员传入别人的 userId=1 时，底层条件必须强制钉在 currentUserId=2 上
        ArgumentCaptor<LambdaQueryWrapper<PushFailLog>> wrapperCaptor =
                ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        service.pageQuery(1, null, null, null, null, 1, 10, 2, false);
        verify(pushFailLogMapper, org.mockito.Mockito.times(2)).selectPage(any(), wrapperCaptor.capture());
        LambdaQueryWrapper<PushFailLog> normalUserWrapper = wrapperCaptor.getAllValues().get(1);
        assertTrue(normalUserWrapper.getCustomSqlSegment().contains("create_user_id"));
        assertEquals(List.of(2), List.copyOf(normalUserWrapper.getParamNameValuePairs().values()));
    }
}
