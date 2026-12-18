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

    public LoginVO(String tokenName, String tokenValue, LoginUserVO user) {
        this.tokenName = tokenName;
        this.tokenValue = tokenValue;
        this.user = user;
    }
}
