package cn.qiufengluoyue.vo;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.ToString;

/**
 * 一次测试推送到某个群的结果
 * <p>
 * 测试按钮会一次点若干群，任何一个群失败都不该让整次请求变成 500，
 * 所以这里按群逐条返回，前端把成功/失败分别列出来。
 * </p>
 *
 * @author YJR
 */
@Getter
@AllArgsConstructor
@ToString
public class QqPushResultVO {

    /**
     * 推送目标群
     */
    private final String groupOpenid;

    /**
     * 群名快照，方便对着一排结果认群
     */
    private final String groupName;

    /**
     * 是否发送成功
     */
    private final Boolean success;

    /**
     * 成功时 QQ 返回的消息 id
     */
    private final String messageId;

    /**
     * 失败时 QQ 返回的 err_code，0/未定义为 null
     */
    private final Integer errCode;

    /**
     * 给人看的结果说明：成功是「已发送」，失败是被翻译过的错误原因
     */
    private final String message;
}
