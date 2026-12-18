package cn.qiufengluoyue.vo;

import lombok.Getter;
import lombok.ToString;

/**
 * 地图图片上传签名出参
 * <p>
 * 前端拿到 {@code uploadUrl} 后直接 PUT 文件到 COS（请求头 Content-Type 用文件类型），
 * 上传成功后把 {@code key} 填进地图的 imageKey 字段，{@code accessUrl} 用于前端即时预览。
 * </p>
 *
 * @author 索尔
 */
@Getter
@ToString
public class MapImageUploadVO {

    /**
     * 预签名 PUT 地址，带签名参数，有效期见配置
     */
    private final String uploadUrl;

    /**
     * 上传成功后的公网访问地址
     */
    private final String accessUrl;

    /**
     * 对象 key，排查问题时可以对着桶里的路径找
     */
    private final String key;

    public MapImageUploadVO(String uploadUrl, String accessUrl, String key) {
        this.uploadUrl = uploadUrl;
        this.accessUrl = accessUrl;
        this.key = key;
    }
}
