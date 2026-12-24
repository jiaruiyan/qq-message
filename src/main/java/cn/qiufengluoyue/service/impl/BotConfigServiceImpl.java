package cn.qiufengluoyue.service.impl;

import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.common.ResultCode;
import cn.qiufengluoyue.bot.QqBotRuntime;
import cn.qiufengluoyue.bot.QqBotRuntimeManager;
import cn.qiufengluoyue.dto.BotConfigRequest;
import cn.qiufengluoyue.mapper.BotConfigMapper;
import cn.qiufengluoyue.po.BotConfig;
import cn.qiufengluoyue.service.BotConfigService;
import cn.qiufengluoyue.service.SecretCryptoService;
import cn.qiufengluoyue.vo.BotConfigVO;
import cn.qiufengluoyue.vo.BotInstanceVO;
import cn.qiufengluoyue.vo.PageResult;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * <p>
 * 机器人配置 服务实现类
 * </p>
 * <p>
 * 除了增删改查，这一层还负责机器人运行对象的生命周期：配置存好就启动运行对象，
 * 凭证变了就停掉旧的重新建，配置删除就把整套 Application 一起停掉（运行对象在
 * {@code bot/QqBotRuntimeManager} 里，服务只触发它）。
 * </p>
 *
 * @author YJR
 */
@Service
@RequiredArgsConstructor
public class BotConfigServiceImpl extends ServiceImpl<BotConfigMapper, BotConfig> implements BotConfigService {

    /**
     * 机器人实例注册表；它只依赖 mapper，不会和这个服务互相绕住
     */
    private final QqBotRuntimeManager runtimeManager;

    private final SecretCryptoService secretCryptoService;

    /**
     * 单页最大条数，避免前端传个巨大的 size 把表拖出来
     */
    private static final long MAX_PAGE_SIZE = 100L;

    /**
     * 兜底页大小：size 传 0 或负数时按默认值走，MP 的 size=0 会查出空列表、负数则不分页
     */
    private static final long DEFAULT_PAGE_SIZE = 10L;

    /**
     * 与 bot_config 建表语句的列长度保持一致；超长直接 400，别让 MySQL 抛 truncation 变成 500
     */
    private static final int NAME_MAX_LENGTH = 100;

    private static final int APP_ID_MAX_LENGTH = 60;

    private static final int APP_SECRET_MAX_LENGTH = 60;

    private static final int REMARK_MAX_LENGTH = 300;

    @Override
    public PageResult<BotConfigVO> pageQuery(Integer id, String name, long current, long size,
                                             Integer currentUserId, boolean admin) {
        long pageCurrent = Math.max(current, 1L);
        long pageSize = size < 1L ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        String nameKeyword = name == null ? "" : name.trim();

        Page<BotConfig> page = lambdaQuery()
                // 非管理员的可见范围直接钉在自己创建的记录上，越权的 id/name 查询自然查不到东西
                .eq(!admin, BotConfig::getCreateUserId, currentUserId)
                .eq(id != null, BotConfig::getId, id)
                .like(StringUtils.hasText(nameKeyword), BotConfig::getName, nameKeyword)
                .orderByDesc(BotConfig::getId)
                .page(new Page<>(pageCurrent, pageSize));

        return PageResult.of(page.convert(BotConfigVO::new));
    }

    @Override
    public BotConfigVO create(BotConfigRequest request, Integer createUserId) {
        BotConfig botConfig = new BotConfig()
                .setName(requireName(request.getName()))
                .setAppId(requireAppId(request.getAppId()))
                .setAppSecret(secretCryptoService.encrypt(requireAppSecret(request.getAppSecret())))
                .setRemark(trimRemark(request.getRemark()))
                .setCreateUserId(createUserId)
                .setCreateTime(LocalDateTime.now())
                .setDel(false);
        checkAppIdUnique(botConfig.getAppId(), null);
        save(botConfig);
        // 配置落库就给它起运行对象；连不上也只是标成"未就绪"，不把保存打断
        runtimeManager.syncOnSaved(botConfig);
        return new BotConfigVO(botConfig);
    }

    @Override
    public BotConfigVO update(BotConfigRequest request, Integer currentUserId, boolean admin) {
        if (request.getId() == null) {
            throw new BizException("缺少机器人 id");
        }
        BotConfig exists = getById(request.getId());
        if (exists == null) {
            throw new BizException("机器人配置不存在");
        }
        checkEditable(exists, currentUserId, admin);

        String appSecret = requireLength(request.getAppSecret(), APP_SECRET_MAX_LENGTH, "AppSecret", false);
        // secret 不在出参里，前端编辑时拿不到原值，所以留空就代表"不改这列"
        boolean changeSecret = appSecret != null;
        checkAppIdUnique(request.getAppId(), exists.getId());

        lambdaUpdate()
                .set(BotConfig::getName, requireName(request.getName()))
                .set(BotConfig::getAppId, requireAppId(request.getAppId()))
                // 备注允许改成空，所以显式 set，不能用 updateById 的 null 跳过策略
                .set(BotConfig::getRemark, trimRemark(request.getRemark()))
                .set(changeSecret, BotConfig::getAppSecret, changeSecret ? secretCryptoService.encrypt(appSecret) : null)
                .eq(BotConfig::getId, exists.getId())
                .update();

        BotConfig fresh = getById(exists.getId());
        // 凭证改了才重建运行对象，只改名字/备注时不动连接
        runtimeManager.syncOnSaved(fresh);
        return new BotConfigVO(fresh);
    }

    @Override
    public void remove(Integer id, Integer currentUserId, boolean admin) {
        if (id == null) {
            throw new BizException("缺少机器人 id");
        }
        BotConfig exists = getById(id);
        if (exists == null) {
            throw new BizException("机器人配置不存在");
        }
        checkEditable(exists, currentUserId, admin);
        // 实体上标了 @TableLogic，这里是把 del 置为 1，不物理删行
        removeById(id);
        // 行虽然还在库里，但这台机器人不再有运行对象：连接跟着停，页面上的状态也消失
        runtimeManager.unregister(id);
    }

    @Override
    public List<BotInstanceVO> instanceStates(Integer currentUserId, boolean admin) {
        List<BotConfig> bots = lambdaQuery()
                // 可见范围和列表一致：普通用户只看得到自己创建的机器人的实例状态
                .eq(!admin, BotConfig::getCreateUserId, currentUserId)
                .orderByDesc(BotConfig::getId)
                .list();
        return bots.stream()
                // peek 只查注册表，不建对象也不碰网络：状态列表不该因为一次刷新就把 QQ 打一遍
                .map(bot -> new BotInstanceVO(bot, runtimeManager.peek(bot.getId())))
                .toList();
    }

    @Override
    public BotInstanceVO reloadInstance(Integer id, Integer currentUserId, boolean admin) {
        if (id == null) {
            throw new BizException("缺少机器人 id");
        }
        BotConfig exists = getById(id);
        if (exists == null) {
            throw new BizException("机器人配置不存在");
        }
        checkEditable(exists, currentUserId, admin);
        // 强制重连一次：密钥换了、或者 QQ 那边刚恢复过来时用得上。
        // 页面这个动作可以等结果：最多等 15 秒，拿到就绪/失败再回去；网关慢就显示"启动中"
        QqBotRuntime runtime = runtimeManager.register(exists, true);
        runtime.awaitSettled(15_000L);
        return new BotInstanceVO(exists, runtime);
    }

    /**
     * 归属校验：管理员可以改删任意记录，普通用户只能动自己创建的
     */
    private void checkEditable(BotConfig botConfig, Integer currentUserId, boolean admin) {
        if (admin) {
            return;
        }
        if (!Objects.equals(botConfig.getCreateUserId(), currentUserId)) {
            throw new BizException(ResultCode.FORBIDDEN, "只能操作自己创建的机器人配置");
        }
    }

    /**
     * AppId 在未删除的记录里唯一；修改时排除自己
     */
    private void checkAppIdUnique(String appId, Integer selfId) {
        boolean duplicated = lambdaQuery()
                .eq(BotConfig::getAppId, appId)
                .ne(selfId != null, BotConfig::getId, selfId)
                .count() > 0;
        if (duplicated) {
            throw new BizException("该 AppId 已存在");
        }
    }

    private String requireName(String name) {
        return requireLength(name, NAME_MAX_LENGTH, "机器人名字", true);
    }

    private String requireAppId(String appId) {
        return requireLength(appId, APP_ID_MAX_LENGTH, "AppId", true);
    }

    /**
     * app_secret 这列在库里是 NOT NULL，所以必填；想让 secret 可空得先改表
     */
    private String requireAppSecret(String appSecret) {
        return requireLength(appSecret, APP_SECRET_MAX_LENGTH, "AppSecret", true);
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    /**
     * 备注选填但要限长，超长同样会被 MySQL 截断报错
     */
    private String trimRemark(String remark) {
        return requireLength(remark, REMARK_MAX_LENGTH, "备注", false);
    }

    /**
     * @param required 为 true 时空值直接报错，为 false 时空值返回 null
     */
    private String requireLength(String value, int maxLength, String label, boolean required) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            if (required) {
                throw new BizException(label + "不能为空");
            }
            return null;
        }
        // 按字符数而不是字节数限制，列宽是 varchar(n) 存的就是 n 个字符
        if (trimmed.length() > maxLength) {
            throw new BizException(label + "长度不能超过 " + maxLength + " 个字符");
        }
        return trimmed;
    }
}
