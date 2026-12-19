package cn.qiufengluoyue.common;

import lombok.Getter;

/**
 * 业务异常：由服务层主动抛出
 * <p>
 * 全局异常处理器把它翻译成 HTTP 200 + 响应体 {@code code}（默认 400），
 * 异常信息直接作为前端可读的提示文案。
 * </p>
 *
 * @author YJR
 */
@Getter
public class BizException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * 业务状态码，写入响应体 code
     */
    private final int code;

    public BizException(String message) {
        this(ResultCode.BIZ_ERROR, message);
    }

    public BizException(String message, Throwable cause) {
        super(message, cause);
        this.code = ResultCode.BIZ_ERROR.getCode();
    }

    public BizException(ResultCode resultCode, String message) {
        super(message);
        this.code = resultCode.getCode();
    }
}
