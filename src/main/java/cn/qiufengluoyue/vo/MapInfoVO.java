package cn.qiufengluoyue.vo;

import cn.qiufengluoyue.po.MapInfo;
import lombok.Getter;
import lombok.ToString;

import java.time.LocalDateTime;

/**
 * 地图信息出参
 *
 * @author 索尔
 */
@Getter
@ToString
public class MapInfoVO {

    private final Integer id;

    private final String name;

    private final String englishName;

    private final String imageKey;

    private final String imageUrl;

    private final Integer gameType;

    private final LocalDateTime createTime;

    private final LocalDateTime updateTime;

    public MapInfoVO(MapInfo mapInfo, String imageUrl) {
        this.id = mapInfo.getId();
        this.name = mapInfo.getName();
        this.englishName = mapInfo.getEnglishName();
        this.imageKey = mapInfo.getImageKey();
        this.imageUrl = imageUrl;
        this.gameType = mapInfo.getGameType();
        this.createTime = mapInfo.getCreateTime();
        this.updateTime = mapInfo.getUpdateTime();
    }
}
