package cn.qiufengluoyue.service;

import cn.qiufengluoyue.dto.BotConfigRequest;
import cn.qiufengluoyue.po.BotConfig;
import cn.qiufengluoyue.vo.BotConfigVO;
import cn.qiufengluoyue.vo.BotInstanceVO;
import cn.qiufengluoyue.vo.PageResult;
import com.baomidou.mybatisplus.spring.service.IService;

import java.util.List;

/**
 * <p>
 * 机器人配置 服务类
 * </p>
 *
 * @author YJR
 */
public interface BotConfigService extends IService<BotConfig> {

    /**
     * 分页查询
     * <p>
     * 数据范围按登录人收口：管理员看全部，普通用户只看自己创建的（{@code create_user_id}）。
     * </p>
     *
     * @param id              机器人 id，精确匹配，null 表示不限
     * @param name            机器人名字，模糊匹配，空串表示不限
     * @param current         页码，从 1 开始
     * @param size            每页条数
     * @param currentUserId   当前登录用户 id，普通用户用它做归属过滤
     * @param admin           是否管理员
     */
    PageResult<BotConfigVO> pageQuery(Integer id, String name, long current, long size, Integer currentUserId, boolean admin);

    /**
     * 新增机器人配置，并给这台机器人建一个运行期实例（凭证变了才重建，见 {@code QqBotRuntimeManager}）
     *
     * @param createUserId 创建人（当前登录用户）
     */
    BotConfigVO create(BotConfigRequest request, Integer createUserId);

    /**
     * 按 id 修改机器人配置；非管理员只能改自己创建的。
     * AppId/AppSecret 变了会换新实例并重新取凭证，只改名字备注时原实例和原 token 都不动。
     *
     * @param currentUserId 当前登录用户 id
     * @param admin         是否管理员
     */
    BotConfigVO update(BotConfigRequest request, Integer currentUserId, boolean admin);

    /**
     * 按 id 逻辑删除，并清掉这台机器人的实例（手上的 access_token 跟着丢）；
     * 非管理员只能删自己创建的
     *
     * @param currentUserId 当前登录用户 id
     * @param admin         是否管理员
     */
    void remove(Integer id, Integer currentUserId, boolean admin);

    /**
     * 实例状态列表，可见范围和列表一样：管理员看全部，普通用户只看自己创建的机器人
     *
     * @param currentUserId 当前登录用户 id
     * @param admin         是否管理员
     */
    List<BotInstanceVO> instanceStates(Integer currentUserId, boolean admin);

    /**
     * 手动重建实例并立刻取一次凭证，用来在改完密钥、或者 QQ 那边刚恢复之后把状态刷回"就绪"
     *
     * @param currentUserId 当前登录用户 id
     * @param admin         是否管理员
     */
    BotInstanceVO reloadInstance(Integer id, Integer currentUserId, boolean admin);
}
