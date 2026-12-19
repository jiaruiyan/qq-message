package cn.qiufengluoyue.dto;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import java.util.List;

/**
 * 通知配置的测试推送入参
 * <p>
 * 页面上配好群和 @ 人员后，还没保存也能先试一次，所以这里带的是机器人 id + 一组通知目标，
 * 而不是任务 id：目标内容由前端当前表单原样送过来。
 * </p>
 *
 * @author YJR
 */
@Getter
@Setter
@ToString
public class NotificationTestRequest {

    /**
     * 用哪个机器人的凭证去发；非管理员只能选自己创建的机器人
     */
    private Integer botId;

    /**
     * 编辑已有任务时顺带传入的任务 id（选填，新建任务未保存时为空），用于推送失败日志关联任务
     */
    private Integer taskId;

    /**
     * 要测试的通知目标，一条对应一个群
     */
    private List<NotificationTarget> notificationList;

    /**
     * 测试正文，选填；不填时服务层给一句默认文案
     */
    private String content;
}
