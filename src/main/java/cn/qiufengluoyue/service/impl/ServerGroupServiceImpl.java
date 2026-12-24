package cn.qiufengluoyue.service.impl;

import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.common.ResultCode;
import cn.qiufengluoyue.dto.ServerGroupRequest;
import cn.qiufengluoyue.dto.ServerTarget;
import cn.qiufengluoyue.mapper.ServerGroupMapper;
import cn.qiufengluoyue.po.ServerGroup;
import cn.qiufengluoyue.service.ServerGroupService;
import cn.qiufengluoyue.util.JsonUtil;
import cn.qiufengluoyue.util.ServerAddrUtil;
import cn.qiufengluoyue.vo.PageResult;
import cn.qiufengluoyue.vo.ServerGroupVO;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * <p>
 * 服务器组配置 服务实现类
 * </p>
 *
 * @author 索尔
 */
@Service
public class ServerGroupServiceImpl extends ServiceImpl<ServerGroupMapper, ServerGroup> implements ServerGroupService {

    private static final long MAX_PAGE_SIZE = 100L;
    private static final long DEFAULT_PAGE_SIZE = 10L;

    private static final int NAME_MAX_LENGTH = 100;
    private static final int REMARK_MAX_LENGTH = 300;
    private static final int IP_ITEM_MAX_LENGTH = 200;
    private static final int IP_MAX_ITEMS = 50;

    @Override
    public PageResult<ServerGroupVO> pageQuery(String keyword, long current, long size,
                                               Integer currentUserId, boolean admin) {
        long pageCurrent = Math.max(current, 1L);
        long pageSize = size < 1L ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        String text = keyword == null ? "" : keyword.trim();

        Page<ServerGroup> page = lambdaQuery()
                .eq(!admin, ServerGroup::getCreateUserId, currentUserId)
                .like(StringUtils.hasText(text), ServerGroup::getName, text)
                .orderByDesc(ServerGroup::getId)
                .page(new Page<>(pageCurrent, pageSize));

        return PageResult.of(page.convert(ServerGroupVO::new));
    }

    @Override
    public List<ServerGroupVO> options(Integer currentUserId, boolean admin) {
        return lambdaQuery()
                .eq(!admin, ServerGroup::getCreateUserId, currentUserId)
                .orderByDesc(ServerGroup::getId)
                .list()
                .stream()
                .map(ServerGroupVO::new)
                .toList();
    }

    @Override
    public ServerGroupVO create(ServerGroupRequest request, Integer currentUserId) {
        LocalDateTime now = LocalDateTime.now();
        ServerGroup group = new ServerGroup()
                .setName(requireName(request.getName()))
                .setServerIpList(JsonUtil.write(requireIpList(request.getServerIpList())))
                .setRemark(optionalRemark(request.getRemark()))
                .setCreateUserId(currentUserId)
                .setCreateTime(now)
                .setUpdateTime(now);
        save(group);
        return new ServerGroupVO(group);
    }

    @Override
    public ServerGroupVO update(ServerGroupRequest request, Integer currentUserId, boolean admin) {
        if (request.getId() == null) {
            throw new BizException("缺少服务器组 id");
        }
        ServerGroup exists = getById(request.getId());
        if (exists == null) {
            throw new BizException("服务器组不存在");
        }
        checkEditable(exists, currentUserId, admin);

        lambdaUpdate()
                .set(ServerGroup::getName, requireName(request.getName()))
                .set(ServerGroup::getServerIpList, JsonUtil.write(requireIpList(request.getServerIpList())))
                .set(ServerGroup::getRemark, optionalRemark(request.getRemark()))
                .set(ServerGroup::getUpdateTime, LocalDateTime.now())
                .eq(ServerGroup::getId, exists.getId())
                .update();

        return new ServerGroupVO(getById(exists.getId()));
    }

    @Override
    public void remove(Integer id, Integer currentUserId, boolean admin) {
        if (id == null) {
            throw new BizException("缺少服务器组 id");
        }
        ServerGroup exists = getById(id);
        if (exists == null) {
            throw new BizException("服务器组不存在");
        }
        checkEditable(exists, currentUserId, admin);
        removeById(id);
    }

    private void checkEditable(ServerGroup group, Integer currentUserId, boolean admin) {
        if (admin) {
            return;
        }
        if (!Objects.equals(group.getCreateUserId(), currentUserId)) {
            throw new BizException(ResultCode.FORBIDDEN, "只能操作自己创建的服务器组");
        }
    }

    private String requireName(String name) {
        String trimmed = name == null ? "" : name.trim();
        if (!StringUtils.hasText(trimmed)) {
            throw new BizException("请输入服务器组名称");
        }
        if (trimmed.length() > NAME_MAX_LENGTH) {
            throw new BizException("服务器组名称不能超过 " + NAME_MAX_LENGTH + " 个字符");
        }
        return trimmed;
    }

    private String optionalRemark(String remark) {
        if (!StringUtils.hasText(remark)) {
            return null;
        }
        String trimmed = remark.trim();
        if (trimmed.length() > REMARK_MAX_LENGTH) {
            throw new BizException("备注不能超过 " + REMARK_MAX_LENGTH + " 个字符");
        }
        return trimmed;
    }

    private List<ServerTarget> requireIpList(List<ServerTarget> items) {
        if (items == null || items.isEmpty()) {
            throw new BizException("服务器地址列表至少填一条");
        }
        Map<String, ServerTarget> distinct = new LinkedHashMap<>();
        for (ServerTarget item : items) {
            String rawAddr = item == null ? "" : item.getAddr();
            String trimmed = rawAddr == null ? "" : rawAddr.trim();
            if (!StringUtils.hasText(trimmed)) {
                throw new BizException("服务器地址列表里有空的输入项");
            }
            if (trimmed.length() > IP_ITEM_MAX_LENGTH) {
                throw new BizException("每条服务器地址不能超过 " + IP_ITEM_MAX_LENGTH + " 个字符");
            }
            String normalized = ServerAddrUtil.requireIpPort(trimmed);
            String mode = ServerTarget.parseValidModeOrNull(item.getQueryMode());
            if (mode == null) {
                throw new BizException("服务器地址「" + normalized + "」的查询模式不合法");
            }
            String key = normalized.toLowerCase(Locale.ROOT);
            distinct.putIfAbsent(key, new ServerTarget(normalized, mode));
        }
        if (distinct.size() > IP_MAX_ITEMS) {
            throw new BizException("服务器地址列表最多 " + IP_MAX_ITEMS + " 条");
        }
        return new ArrayList<>(distinct.values());
    }
}
