package cn.qiufengluoyue.service;

import cn.qiufengluoyue.vo.QqGroupVO;
import cn.qiufengluoyue.vo.QqMemberVO;

import java.util.List;

/**
 * QQ 机器人开放平台（api.bot.qq.com）的调用出口
 * <p>
 * 只负责「取运行对象、把报文翻译成对象、把错误码翻译成人话」，不掺业务规则。
 * 调用方只给机器人 id：Application、QGBot、access_token 都在 {@code bot/QqBotRuntimeManager}
 * 维护的运行对象里，一台机器人一套，改配置和删配置会同步停掉或重建它。AppSecret 只在运行对象内存里，不出现在任何出参。
 * </p>
 *
 * @author YJR
 */
public interface QqBotApiService {

    /**
     * 取群基本信息，用来验证一个 group_openid 对这个机器人是否可用
     *
     * @throws cn.qiufengluoyue.common.BizException 机器人不存在、凭证不可用或 QQ 返回错误码时抛出，message 已翻译
     */
    QqGroupVO groupInfo(Integer botId, String groupOpenid);

    /**
     * 取群成员列表，内部按 next_cursor 翻页直到凑够 limit
     *
     * @param limit 最多取多少条，接口单页 30 条
     */
    List<QqMemberVO> groupMembers(Integer botId, String groupOpenid, int limit);

    /**
     * 往群里发一条文本消息（msg_type=0），@ 人靠正文里的 {@code <qqbot-at-user id="..." />} 标签
     */
    String sendGroupText(Integer botId, String groupOpenid, String content);

    /**
     * 往群里发一条图文消息（msg_type=7）；imageUrl 为空或上传失败时自动降级为纯文本
     */
    String sendGroupMedia(Integer botId, String groupOpenid, String content, String imageUrl);

    /**
     * 往群里发一条原生 Markdown 消息（msg_type=2）；失败时自动降级为图文消息
     */
    String sendGroupMarkdown(Integer botId, String groupOpenid, String markdownContent,
                             String fallbackPlainContent, String imageUrl);
}
