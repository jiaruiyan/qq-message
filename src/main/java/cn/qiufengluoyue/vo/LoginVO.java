package cn.qiufengluoyue.vo;

import lombok.Getter;
import lombok.ToString;

/**
 * 登录成功返回体
 *
 * @author YJR
 */
@Getter
@ToString
public class LoginVO {

    /**
     * 请求头名称，前端后续要把 token 放进这个头里
     * 与 sa-token.token-name 配置一致
     */
    private final String tokenName;

    /**
     * token 值，后续请求通过请求头携带
     */
    private final String tokenValue;

    /**
     * 登录用户信息
     */
    private final LoginUserVO user;

    /**
     * 是否仍在使用默认初始密码（admin / admin），用于前端提示尽快改密
     */
    private final boolean needChangePassword;

    public LoginVO(String tokenName, String tokenValue, LoginUserVO user) {
        this(tokenName, tokenValue, user, false);
    }

    public LoginVO(String tokenName, String tokenValue, LoginUserVO user, boolean needChangePassword) {
        this.tokenName = tokenName;
        this.tokenValue = tokenValue;
        this.user = user;
        this.needChangePassword = needChangePassword;
    }
}
