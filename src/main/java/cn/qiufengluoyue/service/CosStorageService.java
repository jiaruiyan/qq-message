package cn.qiufengluoyue.service;

import cn.qiufengluoyue.vo.MapImageUploadVO;

/**
 * <p>
 * 对象存储（腾讯云 COS）服务类
 * </p>
 * <p>
 * 只做前端直传所需的预签名，文件内容不经过应用服务器。
 * </p>
 *
 * @author 索尔
 */
public interface CosStorageService {

    /**
     * 给一张地图图片签发预签名 PUT（使用当前登录用户的 COS 配置）
     *
     * @param fileName    原始文件名，用来取扩展名
     * @param contentType 浏览器给的文件类型，必须是 image/*
     */
    MapImageUploadVO signUpload(String fileName, String contentType);

    /**
     * 根据对象 key 拼接当前可访问的图片地址；未配置 base-url 或 key 为空时返回空串
     */
    String accessUrlOf(String key);

    /**
     * 按指定用户的 COS 配置拼接可访问的图片地址（后台任务等无登录态场景使用）
     */
    String accessUrlOf(Integer userId, String key);
}
