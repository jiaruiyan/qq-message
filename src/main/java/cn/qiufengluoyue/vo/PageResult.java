package cn.qiufengluoyue.vo;

import com.baomidou.mybatisplus.core.metadata.IPage;
import lombok.Getter;
import lombok.ToString;

import java.util.List;

/**
 * 通用分页出参：只暴露前端要用的四个字段，不把 MyBatis-Plus 的 Page 内部结构透出
 *
 * @param <T> 行数据类型
 * @author YJR
 */
@Getter
@ToString
public class PageResult<T> {

    /**
     * 当前页数据
     */
    private final List<T> records;

    /**
     * 总条数
     */
    private final long total;

    /**
     * 当前页码，从 1 开始
     */
    private final long current;

    /**
     * 每页条数
     */
    private final long size;

    private PageResult(IPage<T> page) {
        this.records = page.getRecords();
        this.total = page.getTotal();
        this.current = page.getCurrent();
        this.size = page.getSize();
    }

    public static <T> PageResult<T> of(IPage<T> page) {
        return new PageResult<>(page);
    }
}
