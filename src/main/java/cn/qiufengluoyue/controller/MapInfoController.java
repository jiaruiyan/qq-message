package cn.qiufengluoyue.controller;

import cn.dev33.satoken.stp.StpUtil;
import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.common.Result;
import cn.qiufengluoyue.common.ResultCode;
import cn.qiufengluoyue.common.RoleConstant;
import cn.qiufengluoyue.dto.MapInfoRequest;
import cn.qiufengluoyue.service.CosStorageService;
import cn.qiufengluoyue.service.MapInfoService;
import cn.qiufengluoyue.vo.MapImageUploadVO;
import cn.qiufengluoyue.vo.MapInfoVO;
import cn.qiufengluoyue.vo.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 地图信息接口
 * <p>
 * 查询对登录用户开放（新增任务时要选地图）；增删改和上传签名只有管理员可用，
 * 越权访问返回响应体 code 403。
 * </p>
 *
 * @author 索尔
 */
@RestController
@RequestMapping("/map")
@RequiredArgsConstructor
public class MapInfoController {

    private final MapInfoService mapInfoService;

    private final CosStorageService cosStorageService;

    /**
     * 分页列表，关键词模糊匹配名称和英文名，gameType 精确过滤
     */
    @GetMapping("/page")
    public Result<PageResult<MapInfoVO>> page(@RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) Integer gameType,
                                              @RequestParam(defaultValue = "1") long current,
                                              @RequestParam(defaultValue = "10") long size) {
        return Result.ok(mapInfoService.pageQuery(keyword, gameType, current, size));
    }

    /**
     * 下拉选项：任务表单按所选游戏取
     */
    @GetMapping("/options")
    public Result<List<MapInfoVO>> options(@RequestParam(required = false) Integer gameType) {
        return Result.ok(mapInfoService.options(gameType));
    }

    /**
     * 新增地图
     */
    @PostMapping
    public Result<MapInfoVO> create(@RequestBody MapInfoRequest request) {
        requireAdmin();
        return Result.ok(mapInfoService.create(request));
    }

    /**
     * 按 id 修改地图
     */
    @PutMapping
    public Result<MapInfoVO> update(@RequestBody MapInfoRequest request) {
        requireAdmin();
        return Result.ok(mapInfoService.update(request));
    }

    /**
     * 按 id 删除地图
     */
    @DeleteMapping("/{id}")
    public Result<Void> remove(@PathVariable Integer id) {
        requireAdmin();
        mapInfoService.remove(id);
        return Result.ok();
    }

    /**
     * 签发一张地图图片的预签名 PUT，浏览器拿到后直传 COS
     */
    @PostMapping("/upload-sign")
    public Result<MapImageUploadVO> uploadSign(@RequestParam String fileName,
                                               @RequestParam(required = false) String contentType) {
        requireAdmin();
        return Result.ok(cosStorageService.signUpload(fileName, contentType));
    }

    /**
     * 角色以 Sa-Token 的会话数据为准，和 StpInterfaceImpl 里给 admin 角色加的码一致
     */
    private void requireAdmin() {
        if (!StpUtil.hasRole(RoleConstant.ADMIN)) {
            throw new BizException(ResultCode.FORBIDDEN, "只有管理员可以维护地图信息");
        }
    }
}
