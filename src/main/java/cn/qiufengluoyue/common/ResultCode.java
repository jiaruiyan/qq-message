package cn.qiufengluoyue.common;

import lombok.Getter;

/**
 * 业务状态码
 * <p>
 * 只出现在响应体的 {@code code} 字段里，<b>不再同步到 HTTP 状态码</b>：
 * 只要请求进到了业务处理链路（含鉴权失败、参数校验失败、兜底异常），
 * HTTP 一律返回默认的 200，由前端读取 body.code 判定结果。
 * 取值沿用 HTTP 语义数字，便于直接读懂，也不需要在网关侧维护额外映射表。
 * </p>
 *
 * @author YJR
 */
@Getter
public enum ResultCode {

    /**
     * 成功
     */
    OK(200, "success"),

    /**
     * 业务校验失败：账号密码错误、参数不合法、账号重复等
     */
    BIZ_ERROR(400, "请求处理失败"),

    /**
     * 未登录 / token 失效，前端据此清本地 token 并跳登录页
     */
    UNAUTHORIZED(401, "未登录或登录已过期"),

    /**
     * 角色或权限码不足
     */
    FORBIDDEN(403, "无此操作权限"),

    /**
     * 未预期异常，不透出内部信息
     */
    SERVER_ERROR(500, "服务异常，请稍后重试");

    /**
     * 业务状态码，写入响应体 code
     */
    private final int code;

    /**
     * 默认提示信息，可被具体异常信息覆盖
     */
    private final String msg;

    ResultCode(int code, String msg) {
        this.code = code;
        this.msg = msg;
    }

    /**
     * 是否为成功码，供调用侧做断言使用
     */
    public boolean isSuccess() {
        return this == OK;
    }
}
