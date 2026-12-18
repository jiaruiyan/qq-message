package cn.qiufengluoyue.service.impl;

import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.common.ResultCode;
import cn.qiufengluoyue.mapper.BotGroupMapper;
import cn.qiufengluoyue.po.BotConfig;
import cn.qiufengluoyue.po.BotGroup;
import cn.qiufengluoyue.service.BotConfigService;
import cn.qiufengluoyue.service.BotGroupService;
import cn.qiufengluoyue.service.QqBotApiService;
import cn.qiufengluoyue.vo.BotGroupVO;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.QqGroupVO;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * <p>
 * 机器人所在群 服务实现类
 * </p>
 * <p>
 * 核心是 {@link #touch} 这一个「按 (bot_id, group_openid) 找到就改、找不到就插」的动作：
 * 群事件是幂等来源（官方明确同一消息可能重复推送，断线 Resume 还会把漏掉的事件补发一遍），
 * 所以每种事件都只描述"这一次把哪几列改成什么"，插入和更新走同一段代码。
 * </p>
 * <p>
 * 可见范围跟着机器人走：群这一行没有 create_user_id，普通用户能不能看到、能不能刷新，
 * 取决于这行的 bot_id 对应的机器人是不是他创建的。
 * </p>
 *
 * @author YJR
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BotGroupServiceImpl extends ServiceImpl<BotGroupMapper, BotGroup> implements BotGroupService {

    /**
     * 单页最大条数，和 bot-config/task 一个口径
     */
    private static final long MAX_PAGE_SIZE = 100L;

    private static final long DEFAULT_PAGE_SIZE = 10L;

    /**
     * 群名是 QQ 给的，只可能因为超长被截；这里不做人填的校验，只做防御性限长
     */
    private static final int GROUP_NAME_MAX_LENGTH = 100;

    /**
     * 事件体的 openid 列宽
     */
    private static final int OPENID_MAX_LENGTH = 64;

    /**
     * last_event_type 列宽
     */
    private static final int EVENT_TYPE_MAX_LENGTH = 40;

    /**
     * 来源标记取值，与建表脚本的注释一致
     */
    private static final String SOURCE_EVENT = "EVENT";

    private static final String SOURCE_REFRESH = "REFRESH";

    /**
     * 群名和成员数多久没同步就允许再查一次：事件短时间重复推时避免白打接口
     */
    private static final long INFO_SYNC_FRESH_MINUTES = 10L;

    private final BotConfigService botConfigService;

    private final QqBotApiService qqBotApiService;

    @Override
    public PageResult<BotGroupVO> pageQuery(Integer botId, String keyword, Boolean status, long current, long size,
                                           Integer currentUserId, boolean admin) {
        long pageCurrent = Math.max(current, 1L);
        long pageSize = size < 1L ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        String nameKeyword = keyword == null ? "" : keyword.trim();

        List<Integer> visibleBotIds = admin ? null : visibleBotIds(currentUserId);
        if (!admin && visibleBotIds.isEmpty()) {
            // 名下一个机器人都没有，就不用再查群表了
            Page<BotGroupVO> empty = new Page<>(pageCurrent, pageSize);
            empty.setRecords(Collections.emptyList());
            return PageResult.of(empty);
        }
        if (botId != null && !admin && !visibleBotIds.contains(botId)) {
            throw new BizException(ResultCode.FORBIDDEN, "只能查看自己创建的机器人的群");
        }

        IPage<BotGroup> page = lambdaQuery()
                .eq(botId != null, BotGroup::getBotId, botId)
                .like(StringUtils.hasText(nameKeyword), BotGroup::getGroupName, nameKeyword)
                .eq(status != null, BotGroup::getStatus, status)
                // null 表示管理员不限机器人，MP 的 in(false, ...) 不会拼进 SQL
                .in(!admin, BotGroup::getBotId, visibleBotIds)
                .orderByDesc(BotGroup::getId)
                .page(new Page<>(pageCurrent, pageSize));

        Map<Integer, String> botNames = botNames(page.getRecords().stream().map(BotGroup::getBotId).distinct().toList());
        return PageResult.of(page.convert(group -> new BotGroupVO(group, botNames.get(group.getBotId()))));
    }

    @Override
    public List<BotGroupVO> listActive(Integer botId, Integer currentUserId, boolean admin) {
        if (botId == null) {
            throw new BizException("缺少机器人 id");
        }
        requireBotVisible(botId, currentUserId, admin);
        List<BotGroup> groups = lambdaQuery()
                .eq(BotGroup::getBotId, botId)
                .eq(BotGroup::getStatus, true)
                .orderByDesc(BotGroup::getJoinTime)
                .orderByDesc(BotGroup::getId)
                .list();
        String name = botConfigService.getById(botId).getName();
        return groups.stream().map(group -> new BotGroupVO(group, name)).toList();
    }

    @Override
    public BotGroup findByBotAndOpenid(Integer botId, String groupOpenid) {
        if (botId == null || !StringUtils.hasText(groupOpenid)) {
            return null;
        }
        return lambdaQuery()
                .eq(BotGroup::getBotId, botId)
                .eq(BotGroup::getGroupOpenid, groupOpenid.trim())
                .one();
    }

    @Override
    public BotGroup recordJoin(Integer botId, String groupOpenid, String opMemberOpenid, LocalDateTime eventTime,
                               String eventType, String eventId) {
        LocalDateTime joinTime = eventTime == null ? LocalDateTime.now() : eventTime;
        String operator = StringUtils.hasText(opMemberOpenid) ? cut(opMemberOpenid, OPENID_MAX_LENGTH) : null;
        return touch(botId, groupOpenid, SOURCE_EVENT, eventType, eventId, row -> {
            row.setStatus(true);
            row.setJoinTime(joinTime);
            // 重新被拉进群：上一次的退群时间必须清掉，否则页面会同时显示"在群"和一个退群时间
            row.setQuitTime(null);
            if (operator != null) {
                row.setOpMemberOpenid(operator);
            }
        }, update -> {
            update.set(BotGroup::getStatus, true)
                    .set(BotGroup::getJoinTime, joinTime)
                    .set(BotGroup::getQuitTime, null);
            if (operator != null) {
                update.set(BotGroup::getOpMemberOpenid, operator);
            }
        });
    }

    @Override
    public BotGroup recordQuit(Integer botId, String groupOpenid, String opMemberOpenid, LocalDateTime eventTime,
                              String eventType, String eventId) {
        LocalDateTime quitTime = eventTime == null ? LocalDateTime.now() : eventTime;
        String operator = StringUtils.hasText(opMemberOpenid) ? cut(opMemberOpenid, OPENID_MAX_LENGTH) : null;
        return touch(botId, groupOpenid, SOURCE_EVENT, eventType, eventId, row -> {
            row.setStatus(false);
            row.setQuitTime(quitTime);
            if (operator != null) {
                row.setOpMemberOpenid(operator);
            }
        }, update -> {
            update.set(BotGroup::getStatus, false)
                    .set(BotGroup::getQuitTime, quitTime);
            if (operator != null) {
                update.set(BotGroup::getOpMemberOpenid, operator);
            }
        });
    }

    @Override
    public BotGroup recordSeen(Integer botId, String groupOpenid, String source, String eventType, String eventId) {
        // source 只在新建这一行时写；已经存在的行留着它原来的来源，别被后面的消息事件盖掉
        return touch(botId, groupOpenid, StringUtils.hasText(source) ? source : SOURCE_EVENT, eventType, eventId,
                // 消息事件只知道"机器人在这个群里收过 @ 消息"，入群时间未知，只把关系置为在群
                seen -> seen.setStatus(true),
                update -> update.set(BotGroup::getStatus, true));
    }

    @Override
    public BotGroup markMsgReceive(Integer botId, String groupOpenid, boolean receive, String opMemberOpenid,
                                   String eventType, String eventId) {
        String operator = StringUtils.hasText(opMemberOpenid) ? cut(opMemberOpenid, OPENID_MAX_LENGTH) : null;
        return touch(botId, groupOpenid, SOURCE_EVENT, eventType, eventId, row -> {
            row.setMsgReceive(receive);
            if (operator != null) {
                row.setOpMemberOpenid(operator);
            }
        }, update -> {
            update.set(BotGroup::getMsgReceive, receive);
            if (operator != null) {
                update.set(BotGroup::getOpMemberOpenid, operator);
            }
        });
    }

    @Override
    public void syncGroupInfo(Integer botId, String groupOpenid, QqGroupVO info) {
        if (info == null) {
            return;
        }
        BotGroup row = findByBotAndOpenid(botId, groupOpenid);
        if (row == null) {
            log.warn("回查到的群信息没有对应的记录可写，丢弃。botId={}, groupOpenid={}", botId, groupOpenid);
            return;
        }
        boolean changed = lambdaUpdate()
                .set(StringUtils.hasText(info.getGroupName()), BotGroup::getGroupName,
                        cut(info.getGroupName(), GROUP_NAME_MAX_LENGTH))
                .set(info.getMemberCount() != null, BotGroup::getMemberCount, info.getMemberCount())
                // 同步时间一定要推进，哪怕群名没拿到：页面靠这一列区分"查过了但没名字"和"还没查过"
                .set(BotGroup::getInfoSyncTime, LocalDateTime.now())
                .eq(BotGroup::getId, row.getId())
                .update();
        if (!changed) {
            log.debug("群信息没有变化，botId={}, groupOpenid={}", botId, groupOpenid);
        }
    }

    @Override
    public BotGroupVO refresh(Integer id, Integer currentUserId, boolean admin) {
        if (id == null) {
            throw new BizException("缺少群记录 id");
        }
        BotGroup row = getById(id);
        if (row == null) {
            throw new BizException("群记录不存在");
        }
        requireBotVisible(row.getBotId(), currentUserId, admin);
        // 走业务出口打 QQ：机器人被删了、凭证坏了都会在这里翻成 BizException 提示到页面
        QqGroupVO info = qqBotApiService.groupInfo(row.getBotId(), row.getGroupOpenid());
        syncGroupInfo(row.getBotId(), row.getGroupOpenid(), info);
        lambdaUpdate()
                .set(BotGroup::getSource, SOURCE_REFRESH)
                .eq(BotGroup::getId, id)
                .update();
        return new BotGroupVO(getById(id), botName(row.getBotId()));
    }

    // ---------------------------------------------------------------- 内部方法

    /**
     * 按 (bot_id, group_openid) 找到就改、找不到就插
     * <p>
     * 插入用 {@code mutator} 生成整行；更新只写这次事件负责的列（{@code updater}），
     * 不再把回读到的整行原样写回 —— 群事件可能并发到达，整行写回会用旧值覆盖别的列。
     * </p>
     * <p>
     * 撞唯一索引（同一事件被 QQ 重复推送，或两个事件并发进来）时不当失败：
     * 回读那一行再按同样的规则改一次，事件本身是幂等的，多改一次不会改出错。
     * </p>
     *
     * @param sourceIfNew 只有新建这一行时才写 source，已存在的行不覆盖它的来源
     */
    private BotGroup touch(Integer botId, String groupOpenid, String sourceIfNew, String eventType, String eventId,
                           Consumer<BotGroup> mutator, Consumer<LambdaUpdateWrapper<BotGroup>> updater) {
        String openid = requireOpenid(groupOpenid);
        if (botId == null) {
            throw new BizException("缺少机器人 id，无法记录群事件");
        }
        BotGroup row = findByBotAndOpenid(botId, openid);
        if (row == null) {
            row = new BotGroup()
                    .setBotId(botId)
                    .setGroupOpenid(openid)
                    // 默认按"在群"建：这张表的新行只可能来自入群事件或群消息事件
                    .setStatus(true)
                    .setSource(sourceIfNew);
            mutator.accept(row);
            stampEvent(row, eventType, eventId);
            if (saveQuietly(row)) {
                return row;
            }
            // 撞了唯一索引：另一个线程（或 QQ 的重推）已经把这行建好了，回读之后按同样规则改一次
            row = findByBotAndOpenid(botId, openid);
            if (row == null) {
                throw new BizException("群记录写入失败，请稍后重试");
            }
        }
        // 返回值和日志用这次事件的值；落库只更新本次事件负责的列
        mutator.accept(row);
        stampEvent(row, eventType, eventId);
        LambdaUpdateWrapper<BotGroup> wrapper = Wrappers.lambdaUpdate(BotGroup.class)
                .eq(BotGroup::getId, row.getId())
                .set(BotGroup::getLastEventType, row.getLastEventType())
                .set(BotGroup::getLastEventId, row.getLastEventId());
        updater.accept(wrapper);
        if (baseMapper.update(null, wrapper) == 0) {
            log.warn("群记录更新未命中，可能已被删除：botId={}, groupOpenid={}", botId, openid);
        }
        return row;
    }

    /**
     * 记下最后触发这一行的是哪个事件，排查"这个群是什么时候加上的 / 为什么状态不对"时全靠它
     */
    private void stampEvent(BotGroup row, String eventType, String eventId) {
        row.setLastEventType(cut(eventType, EVENT_TYPE_MAX_LENGTH));
        row.setLastEventId(cut(eventId, OPENID_MAX_LENGTH));
    }

    /**
     * 插入并把"撞唯一索引"当成可恢复情况：返回 false 让调用方回读旧行再改
     */
    private boolean saveQuietly(BotGroup row) {
        try {
            return save(row);
        } catch (DuplicateKeyException e) {
            log.debug("群记录并发写入撞了唯一索引，改走更新：botId={}, groupOpenid={}", row.getBotId(), row.getGroupOpenid());
            return false;
        } catch (DataAccessException e) {
            // 其余数据库异常不能吞：连接断了、表不存在这些要冒出去让事件处理打日志
            log.warn("群记录写入失败：botId={}, groupOpenid={}, 原因={}", row.getBotId(), row.getGroupOpenid(), e.getMessage());
            throw new BizException("群记录写入失败，请检查数据库");
        }
    }

    /**
     * 数据范围：群这一行没有归属列，按它挂的机器人判断；
     * 机器人已被删除时管理员仍能看历史（否则这行永远没人能查），普通用户一律 403
     */
    private void requireBotVisible(Integer botId, Integer currentUserId, boolean admin) {
        if (admin) {
            return;
        }
        BotConfig bot = botId == null ? null : botConfigService.getById(botId);
        if (bot == null) {
            throw new BizException(ResultCode.FORBIDDEN, "该群记录所属的机器人不存在或已被删除");
        }
        if (!Objects.equals(bot.getCreateUserId(), currentUserId)) {
            throw new BizException(ResultCode.FORBIDDEN, "只能查看自己创建的机器人的群");
        }
    }

    /**
     * 非管理员可见的机器人 id 列表；一次查询，不让群列表按行回表
     */
    private List<Integer> visibleBotIds(Integer currentUserId) {
        return botConfigService.lambdaQuery()
                .select(BotConfig::getId)
                .eq(BotConfig::getCreateUserId, currentUserId)
                .list()
                .stream()
                .map(BotConfig::getId)
                .toList();
    }

    private Map<Integer, String> botNames(List<Integer> botIds) {
        if (botIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return botConfigService.listByIds(botIds).stream()
                .collect(Collectors.toMap(BotConfig::getId, BotConfig::getName, (first, second) -> first));
    }

    private String botName(Integer botId) {
        if (botId == null) {
            return null;
        }
        BotConfig bot = botConfigService.getById(botId);
        return bot == null ? null : bot.getName();
    }

    /**
     * 事件体里的 openid 是这一行的定位条件，读不出来就别写
     */
    private String requireOpenid(String groupOpenid) {
        if (!StringUtils.hasText(groupOpenid)) {
            throw new BizException("事件里没有 group_openid，无法记录群");
        }
        return cut(groupOpenid.trim(), OPENID_MAX_LENGTH);
    }

    /**
     * QQ 给的字符串按列宽裁一下：宁可少几个字符，也别让 MySQL 报 truncation 变成 500
     */
    private String cut(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
