package example.architecture.badapi;

import example.architecture.badbusiness.BadMapper;

/**
 * 故意直接依赖 Mapper 的错误示例，仅用于证明 ArchUnit 规则有效。
 */
public class BadController {

    /** 该依赖是有意制造的架构违规，不得复制到生产代码。 */
    private final BadMapper badMapper;

    /**
     * @param badMapper 故意越层依赖的数据访问对象
     */
    public BadController(BadMapper badMapper) {
        this.badMapper = badMapper;
    }

    /**
     * @return 故意暴露的违规 Mapper
     */
    public BadMapper getBadMapper() {
        return badMapper;
    }
}
