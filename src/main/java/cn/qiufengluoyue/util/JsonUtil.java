package cn.qiufengluoyue.util;

import cn.qiufengluoyue.dto.NotificationTarget;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONException;
import com.alibaba.fastjson2.JSONObject;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 内部 JSON 读写工具（fastjson2）
 * <p>
 * 只服务于两处：一是「库里那几列存的是 JSON 字符串」—— task 的 server_ip_list / map_name_list /
 * notification_list 都是文本列，接口出入参给的是结构化对象，转换集中在这里；
 * 二是 QQ 开放平台返回报文的解析（{@link #readObject(String)}）。
 * </p>
 * <p>
 * 注意 Web 层的响应序列化没有换：<b>接口出参仍然由 Spring Boot 自带的 Jackson 负责</b>
 * （没注册 fastjson2 的 HttpMessageConverter），所以 {@code Result} 的结构、{@code LocalDateTime}
 * 的 ISO 格式都和前端现在的解析方式一致。这里换成 fastjson2 只是把项目自己手写的那部分 JSON 收发收拢到一个库上。
 * </p>
 * <p>
 * fastjson2 的两个默认行为和这里的需求正好对得上：绑定对象时未知字段直接忽略（QQ 随时可能加字段，不该因此报错），
 * 序列化时不写值为 null 的字段（少存点没用的空字段，读回来还是 null，不影响业务）。
 * </p>
 *
 * @author YJR
 */
public final class JsonUtil {

    private JsonUtil() {
    }

    /**
     * 解析外部报文。空串、{@code "null"} 都返回<b>空对象</b>而不是 null，
     * 调用方统一用 {@code isEmpty()} 或 {@code getXxx} 取不到值时判空，不用到处写 null 判断。
     *
     * @throws JSONException 内容不是 JSON 对象时抛出（QQ 回 HTML 错误页、纯文本 502 都走这里），由调用方翻成业务提示
     */
    public static JSONObject readObject(String json) {
        if (!StringUtils.hasText(json)) {
            return new JSONObject();
        }
        JSONObject parsed = JSON.parseObject(json);
        return parsed == null ? new JSONObject() : parsed;
    }

    /**
     * 序列化成文本；null 按空串处理，方便直接往 NOT NULL 的文本列里塞
     */
    public static String write(Object value) {
        return value == null ? "" : JSON.toJSONString(value);
    }

    /**
     * 读列表列。库里正常存 JSON 数组；万一遇到历史的手工文本（一行一个或逗号分隔）就按分隔符拆开，
     * 解析不了的（比如 {@code "[oops"} 这种半截 JSON）也退回分隔符，一条脏数据不该把整个列表接口打成 500。
     */
    public static List<String> readStringList(String stored) {
        if (!StringUtils.hasText(stored)) {
            return new ArrayList<>();
        }
        String text = stored.trim();
        if (text.startsWith("[")) {
            try {
                List<String> parsed = JSON.parseArray(text, String.class);
                if (parsed != null) {
                    return new ArrayList<>(parsed);
                }
            } catch (JSONException | ClassCastException e) {
                // 元素不是字符串（比如存成了对象数组）也一并退回分隔符拆分，大不了显示得丑一点
            }
        }
        List<String> legacy = new ArrayList<>();
        Arrays.stream(text.split("[\r\n,，]+"))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .forEach(legacy::add);
        return legacy;
    }

    /**
     * 读通知列：不是 JSON 数组（历史数据或手工填的）就当没配，返回空列表
     */
    public static List<NotificationTarget> readTargets(String stored) {
        if (!StringUtils.hasText(stored)) {
            return new ArrayList<>();
        }
        String text = stored.trim();
        if (!text.startsWith("[")) {
            return new ArrayList<>();
        }
        try {
            List<NotificationTarget> parsed = JSON.parseArray(text, NotificationTarget.class);
            return parsed == null ? new ArrayList<>() : parsed;
        } catch (JSONException | ClassCastException e) {
            return new ArrayList<>();
        }
    }

    /**
     * 读整数列表列（如绑定的服务器组 id 列表）；空值或非法 JSON 返回空列表
     */
    public static List<Integer> readIntList(String stored) {
        if (!StringUtils.hasText(stored)) {
            return new ArrayList<>();
        }
        String text = stored.trim();
        if (!text.startsWith("[")) {
            return new ArrayList<>();
        }
        try {
            List<Integer> parsed = JSON.parseArray(text, Integer.class);
            if (parsed == null) {
                return new ArrayList<>();
            }
            List<Integer> cleaned = new ArrayList<>(parsed.size());
            for (Integer item : parsed) {
                if (item != null) {
                    cleaned.add(item);
                }
            }
            return cleaned;
        } catch (JSONException | ClassCastException e) {
            return new ArrayList<>();
        }
    }
}
