package cn.qiufengluoyue.service.impl;

import cn.qiufengluoyue.mapper.BotGroupMemberMapper;
import cn.qiufengluoyue.po.BotGroupMember;
import cn.qiufengluoyue.service.BotGroupMemberService;
import cn.qiufengluoyue.vo.QqMemberVO;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * <p>
 * 机器人所在群成员缓存 服务实现类
 * </p>
 *
 * @author 索尔
 */
@Service
public class BotGroupMemberServiceImpl extends ServiceImpl<BotGroupMemberMapper, BotGroupMember>
        implements BotGroupMemberService {

    private static final String SOURCE_SYNC = "SYNC";

    private static final String SOURCE_MESSAGE = "MESSAGE";

    @Override
    public List<QqMemberVO> listCached(Integer botId, String groupOpenid, int limit) {
        if (botId == null || !StringUtils.hasText(groupOpenid) || limit < 1) {
            return List.of();
        }
        return lambdaQuery()
                .eq(BotGroupMember::getBotId, botId)
                .eq(BotGroupMember::getGroupOpenid, groupOpenid.trim())
                .eq(BotGroupMember::getIsBot, false)
                .orderByAsc(BotGroupMember::getId)
                .last("LIMIT " + limit)
                .list()
                .stream()
                .map(m -> new QqMemberVO(m.getMemberOpenid(), m.getUsername(), m.getMemberRole(), m.getIsBot()))
                .toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncMembers(Integer botId, String groupOpenid, List<QqMemberVO> remoteMembers) {
        if (botId == null || !StringUtils.hasText(groupOpenid) || remoteMembers == null) {
            return;
        }
        String trimmedGroup = groupOpenid.trim();
        LocalDateTime now = LocalDateTime.now();

        List<BotGroupMember> existingList = lambdaQuery()
                .eq(BotGroupMember::getBotId, botId)
                .eq(BotGroupMember::getGroupOpenid, trimmedGroup)
                .list();
        Map<String, BotGroupMember> existingMap = new HashMap<>(existingList.size());
        for (BotGroupMember row : existingList) {
            existingMap.put(row.getMemberOpenid(), row);
        }

        Set<String> seenOpenids = new HashSet<>();
        for (QqMemberVO member : remoteMembers) {
            if (member == null || !StringUtils.hasText(member.getMemberOpenid())) {
                continue;
            }
            String openid = member.getMemberOpenid().trim();
            seenOpenids.add(openid);
            boolean isBot = Boolean.TRUE.equals(member.getBot());

            BotGroupMember current = existingMap.get(openid);
            if (current == null) {
                save(new BotGroupMember()
                        .setBotId(botId)
                        .setGroupOpenid(trimmedGroup)
                        .setMemberOpenid(openid)
                        .setUsername(member.getUsername())
                        .setMemberRole(member.getMemberRole())
                        .setIsBot(isBot)
                        .setSource(SOURCE_SYNC)
                        .setSyncTime(now)
                        .setCreateTime(now)
                        .setUpdateTime(now));
            } else {
                lambdaUpdate()
                        .set(BotGroupMember::getUsername, member.getUsername())
                        .set(BotGroupMember::getMemberRole, member.getMemberRole())
                        .set(BotGroupMember::getIsBot, isBot)
                        .set(BotGroupMember::getSource, SOURCE_SYNC)
                        .set(BotGroupMember::getSyncTime, now)
                        .set(BotGroupMember::getUpdateTime, now)
                        .eq(BotGroupMember::getId, current.getId())
                        .update();
            }
        }

        // 清理已不在群里的历史 SYNC 成员
        List<Integer> staleIds = existingList.stream()
                .filter(row -> SOURCE_SYNC.equals(row.getSource()) && !seenOpenids.contains(row.getMemberOpenid()))
                .map(BotGroupMember::getId)
                .toList();
        if (!staleIds.isEmpty()) {
            removeByIds(staleIds);
        }
    }

    @Override
    public void recordFromMessage(Integer botId, String groupOpenid, String memberOpenid) {
        if (botId == null || !StringUtils.hasText(groupOpenid) || !StringUtils.hasText(memberOpenid)) {
            return;
        }
        String trimmedGroup = groupOpenid.trim();
        String trimmedMember = memberOpenid.trim();
        LocalDateTime now = LocalDateTime.now();
        BotGroupMember existing = lambdaQuery()
                .eq(BotGroupMember::getBotId, botId)
                .eq(BotGroupMember::getGroupOpenid, trimmedGroup)
                .eq(BotGroupMember::getMemberOpenid, trimmedMember)
                .one();
        if (existing != null) {
            lambdaUpdate()
                    .set(BotGroupMember::getUpdateTime, now)
                    .eq(BotGroupMember::getId, existing.getId())
                    .update();
            return;
        }
        try {
            save(new BotGroupMember()
                    .setBotId(botId)
                    .setGroupOpenid(trimmedGroup)
                    .setMemberOpenid(trimmedMember)
                    .setIsBot(false)
                    .setSource(SOURCE_MESSAGE)
                    .setSyncTime(now)
                    .setCreateTime(now)
                    .setUpdateTime(now));
        } catch (DuplicateKeyException ignored) {
            // 并发收到同一成员的 @ 消息时，另一条已落库即可
        }
    }
}
