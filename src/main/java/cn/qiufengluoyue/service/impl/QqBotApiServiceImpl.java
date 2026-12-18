package cn.qiufengluoyue.service.impl;

import cn.qiufengluoyue.bot.QqBotRuntime;
import cn.qiufengluoyue.bot.QqBotRuntimeManager;
import cn.qiufengluoyue.service.QqBotApiService;
import cn.qiufengluoyue.vo.QqGroupVO;
import cn.qiufengluoyue.vo.QqMemberVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * QQ 机器人开放平台调用实现
 * <p>
 * 真正的调用都在 {@link QqBotRuntime} 里（simbot 的 QGBot），这一层只负责按机器人 id 找到运行对象；
 * 凭证、token、长连接都由 simbot 自己维护，上层不需要感知。
 * </p>
 *
 * @author YJR
 */
@Service
@RequiredArgsConstructor
public class QqBotApiServiceImpl implements QqBotApiService {

    private final QqBotRuntimeManager runtimeManager;

    @Override
    public QqGroupVO groupInfo(Integer botId, String groupOpenid) {
        return runtimeManager.require(botId).groupInfo(groupOpenid);
    }

    @Override
    public List<QqMemberVO> groupMembers(Integer botId, String groupOpenid, int limit) {
        return runtimeManager.require(botId).groupMembers(groupOpenid, limit);
    }

    @Override
    public String sendGroupText(Integer botId, String groupOpenid, String content) {
        return runtimeManager.require(botId).sendText(groupOpenid, content);
    }

    @Override
    public String sendGroupMedia(Integer botId, String groupOpenid, String content, String imageUrl) {
        return runtimeManager.require(botId).sendGroupMedia(groupOpenid, content, imageUrl);
    }

    @Override
    public String sendGroupMarkdown(Integer botId, String groupOpenid, String markdownContent,
                                    String fallbackPlainContent, String imageUrl) {
        return runtimeManager.require(botId).sendGroupMarkdown(
                groupOpenid, markdownContent, fallbackPlainContent, imageUrl);
    }
}
