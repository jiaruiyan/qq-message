package cn.qiufengluoyue.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.dto.MapInfoRequest;
import cn.qiufengluoyue.mapper.MapInfoMapper;
import cn.qiufengluoyue.po.MapInfo;
import cn.qiufengluoyue.service.CosStorageService;
import cn.qiufengluoyue.service.MapInfoService;
import cn.qiufengluoyue.vo.MapInfoVO;
import cn.qiufengluoyue.vo.PageResult;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * <p>
 * 地图信息 服务实现类
 * </p>
 *
 * @author 索尔
 */
@Service
public class MapInfoServiceImpl extends ServiceImpl<MapInfoMapper, MapInfo> implements MapInfoService {

    /**
     * 单页最大条数，避免前端传个巨大的 size 把表拖出来
     */
    private static final long MAX_PAGE_SIZE = 100L;

    /**
     * 兜底页大小：size 传 0 或负数时按默认值走
     */
    private static final long DEFAULT_PAGE_SIZE = 10L;

    /**
     * 与 map_info 建表语句的列长度保持一致；超长直接 400，别让 MySQL 抛 truncation 变成 500
     */
    private static final int NAME_MAX_LENGTH = 100;

    private static final int ENGLISH_NAME_MAX_LENGTH = 100;

    private static final int IMAGE_KEY_MAX_LENGTH = 512;

    private final CosStorageService cosStorageService;

    public MapInfoServiceImpl(CosStorageService cosStorageService) {
        this.cosStorageService = cosStorageService;
    }

    @Override
    public PageResult<MapInfoVO> pageQuery(String keyword, Integer gameType, long current, long size) {
        long pageCurrent = Math.max(current, 1L);
        long pageSize = size < 1L ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        String text = keyword == null ? "" : keyword.trim();
        boolean hasKeyword = StringUtils.hasText(text);

        Page<MapInfo> page = lambdaQuery()
                .eq(gameType != null, MapInfo::getGameType, gameType)
                // 关键词同时匹配中文名和英文名，管理员搜索时不用先想清楚要搜哪个
                .and(hasKeyword, wrapper -> wrapper
                        .like(MapInfo::getName, text)
                        .or()
                        .like(MapInfo::getEnglishName, text))
                .orderByDesc(MapInfo::getId)
                .page(new Page<>(pageCurrent, pageSize));

        return PageResult.of(page.convert(this::toVO));
    }

    @Override
    public List<MapInfoVO> options(Integer gameType) {
        return lambdaQuery()
                .eq(gameType != null, MapInfo::getGameType, gameType)
                .orderByAsc(MapInfo::getGameType)
                .orderByAsc(MapInfo::getName)
                .list()
                .stream()
                .map(this::toVO)
                .toList();
    }

    @Override
    public MapInfoVO create(MapInfoRequest request) {
        String imageKey = optionalImageKey(request.getImageKey());
        Integer uploadUserId = StringUtils.hasText(imageKey) && StpUtil.isLogin()
                ? StpUtil.getLoginIdAsInt()
                : null;
        MapInfo mapInfo = new MapInfo()
                .setName(requireText(request.getName(), NAME_MAX_LENGTH, "地图名称"))
                .setEnglishName(requireText(request.getEnglishName(), ENGLISH_NAME_MAX_LENGTH, "地图英文名称"))
                .setImageKey(imageKey)
                .setUploadUserId(uploadUserId)
                .setGameType(requireGameType(request.getGameType()))
                .setCreateTime(LocalDateTime.now())
                .setUpdateTime(LocalDateTime.now());
        checkEnglishNameUnique(mapInfo.getGameType(), mapInfo.getEnglishName(), null);
        save(mapInfo);
        return toVO(mapInfo);
    }

    @Override
    public MapInfoVO update(MapInfoRequest request) {
        if (request.getId() == null) {
            throw new BizException("缺少地图 id");
        }
        MapInfo exists = getById(request.getId());
        if (exists == null) {
            throw new BizException("地图不存在或已被删除");
        }

        Integer gameType = requireGameType(request.getGameType());
        String englishName = requireText(request.getEnglishName(), ENGLISH_NAME_MAX_LENGTH, "地图英文名称");
        checkEnglishNameUnique(gameType, englishName, exists.getId());

        String imageKey = optionalImageKey(request.getImageKey());
        Integer uploadUserId;
        if (!StringUtils.hasText(imageKey)) {
            uploadUserId = null;
        } else if (imageKey.equals(exists.getImageKey()) && exists.getUploadUserId() != null) {
            uploadUserId = exists.getUploadUserId();
        } else {
            uploadUserId = StpUtil.isLogin() ? StpUtil.getLoginIdAsInt() : null;
        }

        lambdaUpdate()
                .set(MapInfo::getName, requireText(request.getName(), NAME_MAX_LENGTH, "地图名称"))
                .set(MapInfo::getEnglishName, englishName)
                .set(MapInfo::getImageKey, imageKey)
                .set(MapInfo::getUploadUserId, uploadUserId)
                .set(MapInfo::getGameType, gameType)
                .eq(MapInfo::getId, exists.getId())
                .update();

        return toVO(getById(exists.getId()));
    }

    @Override
    public void remove(Integer id) {
        if (id == null) {
            throw new BizException("缺少地图 id");
        }
        if (getById(id) == null) {
            throw new BizException("地图不存在或已被删除");
        }
        // 没有逻辑删除列，这里就是物理删行；任务里的地图名是字符串快照，不会跟着断
        removeById(id);
    }

    /**
     * 同一游戏下英文名唯一；修改时排除自己。库里的唯一索引是最后一道兜底
     */
    private void checkEnglishNameUnique(Integer gameType, String englishName, Integer selfId) {
        boolean duplicated = lambdaQuery()
                .eq(MapInfo::getGameType, gameType)
                .eq(MapInfo::getEnglishName, englishName)
                .ne(selfId != null, MapInfo::getId, selfId)
                .count() > 0;
        if (duplicated) {
            throw new BizException("该游戏下已有英文名为「" + englishName + "」的地图");
        }
    }

    private String requireText(String value, int maxLength, String label) {
        String trimmed = value == null ? "" : value.trim();
        if (!StringUtils.hasText(trimmed)) {
            throw new BizException("请填写" + label);
        }
        if (trimmed.length() > maxLength) {
            throw new BizException(label + "不能超过 " + maxLength + " 个字符");
        }
        return trimmed;
    }

    private MapInfoVO toVO(MapInfo mapInfo) {
        String imageUrl = cosStorageService.accessUrlOf(mapInfo.getUploadUserId(), mapInfo.getImageKey());
        return new MapInfoVO(mapInfo, imageUrl);
    }

    private String optionalImageKey(String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() > IMAGE_KEY_MAX_LENGTH) {
            throw new BizException("地图图片 key 不能超过 " + IMAGE_KEY_MAX_LENGTH + " 个字符");
        }
        // 数据库只存相对对象 key，不存完整 URL 或带路径穿越的输入
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")
                || trimmed.startsWith("/") || trimmed.contains("..")) {
            throw new BizException("地图图片 key 不合法，请重新上传");
        }
        return trimmed;
    }

    private Integer requireGameType(Integer gameType) {
        if (gameType == null) {
            throw new BizException("请选择所属游戏");
        }
        return gameType;
    }
}
