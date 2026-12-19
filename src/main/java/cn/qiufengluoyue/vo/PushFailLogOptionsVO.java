package cn.qiufengluoyue.vo;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.ToString;

import java.util.List;

/**
 * 推送失败日志页的筛选项候选集合
 *
 * @author YJR
 */
@Getter
@ToString
@AllArgsConstructor
public class PushFailLogOptionsVO {

    /**
     * 人员下拉选项（仅管理员返回，非管理员返回空列表）
     */
    private final List<UserOption> users;

    /**
     * 机器人下拉选项（按登录人权限收口，含日志中出现过的已删除机器人快照）
     */
    private final List<BotOption> bots;

    /**
     * 任务下拉选项（按登录人权限收口，含日志中出现过的已删除任务快照）
     */
    private final List<TaskOption> tasks;

    @Getter
    @ToString
    @AllArgsConstructor
    public static class UserOption {
        private final Integer id;
        private final String account;
        private final String name;
    }

    @Getter
    @ToString
    @AllArgsConstructor
    public static class BotOption {
        private final Integer id;
        private final String name;
        private final String appId;
        private final Integer createUserId;
        private final boolean deleted;
    }

    @Getter
    @ToString
    @AllArgsConstructor
    public static class TaskOption {
        private final Integer id;
        private final String name;
        private final Integer botId;
        private final Integer createUserId;
        private final boolean deleted;
    }
}
