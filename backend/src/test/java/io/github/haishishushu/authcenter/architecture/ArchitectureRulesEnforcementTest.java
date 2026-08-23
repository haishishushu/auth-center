package io.github.haishishushu.authcenter.architecture;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.EvaluationResult;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 使用故意违规的测试夹具证明架构规则确实能够发现错误依赖。
 */
class ArchitectureRulesEnforcementTest {

    /** 验证 Controller 直接依赖 Mapper 时会产生 ArchUnit 违规报告。 */
    @Test
    void shouldDetectControllerDependingOnMapper() {
        EvaluationResult result = ArchitectureRulesTest.CONTROLLERS_MUST_NOT_DEPEND_ON_MAPPERS
                .evaluate(new ClassFileImporter().importPackages("example.architecture"));

        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getFailureReport().toString())
                .contains("BadController", "BadMapper");
    }
}
