package cn.qiufengluoyue.handler;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.exception.NotRoleException;
import cn.qiufengluoyue.common.BizException;
import cn.qiufengluoyue.common.Result;
import cn.qiufengluoyue.common.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理：把鉴权异常和业务异常翻译成标准响应体
 * <p>
 * 约定：<b>这里列出的所有情况 HTTP 状态码都保持默认的 200</b>，
 * 失败信息只体现在响应体的 {@code code} 里（取值见 {@link ResultCode}），
 * 由前端 {@code util/request.ts} 统一判定并提示。
 * 框架自身的行为不在此处改写，例如未匹配到路由仍是 404、请求方法不符仍是 405。
 * </p>
 *
 * @author YJR
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 未登录 / token 失效 —— body code 401，前端据此跳登录页
     */
    @ExceptionHandler(NotLoginException.class)
    public Result<Void> handleNotLogin(NotLoginException e) {
        log.warn("鉴权失败, type={}, message={}", e.getType(), e.getMessage());
        return Result.fail(ResultCode.UNAUTHORIZED);
    }

    /**
     * 角色不足 —— body code 403
     */
    @ExceptionHandler(NotRoleException.class)
    public Result<Void> handleNotRole(NotRoleException e) {
        log.warn("角色校验失败, role={}", e.getRole());
        return Result.fail(ResultCode.FORBIDDEN);
    }

    /**
     * 权限码不足 —— body code 403
     */
    @ExceptionHandler(NotPermissionException.class)
    public Result<Void> handleNotPermission(NotPermissionException e) {
        log.warn("权限校验失败, permission={}", e.getPermission());
        return Result.fail(ResultCode.FORBIDDEN);
    }

    /**
     * 业务异常（账号密码错误、参数不合法等）—— body code 取异常自带的码，直接把可读提示带给前端
     */
    @ExceptionHandler(BizException.class)
    public Result<Void> handleBiz(BizException e) {
        log.info("业务异常, code={}, message={}", e.getCode(), e.getMessage());
        return Result.fail(e.getCode(), e.getMessage());
    }

    /**
     * 请求体无法解析（JSON 格式错误、编码不合法等）—— body code 400。
     * Spring 默认就是 400，这里只把它搬进响应体，不改变语义。
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<Void> handleNotReadable(HttpMessageNotReadableException e) {
        log.warn("请求体解析失败, message={}", e.getMessage());
        return Result.fail(ResultCode.BIZ_ERROR, "请求参数格式错误");
    }

    /**
     * 请求方法不符（如用 GET 调 POST 接口）—— 属于框架默认行为，
     * 保留 HTTP 405 不改写，只额外给出统一响应体。
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    @ResponseStatus(HttpStatus.METHOD_NOT_ALLOWED)
    public Result<Void> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        log.warn("请求方法不符, message={}", e.getMessage());
        return Result.fail(HttpStatus.METHOD_NOT_ALLOWED.value(), "请求方法不支持");
    }

    /**
     * 路径没匹配到任何接口 —— 同样属于框架默认行为，保留 HTTP 404。
     * 不单独处理的话它会被兜底分支吞成 code 500，看起来像服务出故障了。
     */
    @ExceptionHandler(NoResourceFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Result<Void> handleNoResource(NoResourceFoundException e) {
        log.warn("接口不存在, path={}", e.getResourcePath());
        return Result.fail(HttpStatus.NOT_FOUND.value(), "接口不存在");
    }

    /**
     * 兜底 —— body code 500，不把内部异常信息透出给调用方
     */
    @ExceptionHandler(Exception.class)
    public Result<Void> handleOther(Exception e) {
        log.error("服务异常", e);
        return Result.fail(ResultCode.SERVER_ERROR);
    }
}
