package cn.qiufengluoyue.common;

import lombok.Getter;
import lombok.ToString;

/**
 * 统一响应体
 * <p>
 * HTTP 状态码固定为默认的 200（框架自身行为除外），业务结果一律看 {@code code}，
 * 具体取值见 {@link ResultCode}。
 * </p>
 *
 * @param <T> 业务数据类型
 * @author YJR
 */
@Getter
@ToString
public class Result<T> {

    /**
     * 业务状态码，取值见 {@link ResultCode}，与 HTTP 状态码无关
     */
    private final int code;

    /**
     * 提示信息
     */
    private final String msg;

    /**
     * 业务数据
     */
    private final T data;

    private Result(int code, String msg, T data) {
        this.code = code;
        this.msg = msg;
        this.data = data;
    }

    public static <T> Result<T> ok(T data) {
        return new Result<>(ResultCode.OK.getCode(), ResultCode.OK.getMsg(), data);
    }

    public static <T> Result<T> ok() {
        return ok(null);
    }

    /**
     * 失败：使用状态码自带的默认提示
     */
    public static <T> Result<T> fail(ResultCode resultCode) {
        return fail(resultCode, resultCode.getMsg());
    }

    /**
     * 失败：把可读的业务提示带给前端
     */
    public static <T> Result<T> fail(ResultCode resultCode, String msg) {
        return new Result<>(resultCode.getCode(), msg, null);
    }

    /**
     * 失败：直接指定 code，供 {@link BizException} 等自带 code 的场景使用
     */
    public static <T> Result<T> fail(int code, String msg) {
        return new Result<>(code, msg, null);
    }
}
