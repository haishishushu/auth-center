package io.github.haishishushu.authcenter.architecture;

import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * 自动约束经典 Spring MVC 分层和 api/business 包依赖方向。
 */
@AnalyzeClasses(packages = "io.github.haishishushu.authcenter")
class ArchitectureRulesTest {

    /** API 对外接口包的完整匹配模式，避免误匹配第三方库的 api 包。 */
    private static final String API_PACKAGE = "io.github.haishishushu.authcenter.api..";

    /** 内部业务实现包的完整匹配模式。 */
    private static final String BUSINESS_PACKAGE = "io.github.haishishushu.authcenter.business..";

    /** 持久化 Entity 包的完整匹配模式。 */
    private static final String ENTITY_PACKAGE = "io.github.haishishushu.authcenter.business..entity..";

    /** 内部业务实现不能反向依赖 HTTP 接口层。 */
    @ArchTest
    static final ArchRule BUSINESS_MUST_NOT_DEPEND_ON_API = noClasses()
            .that().resideInAPackage(BUSINESS_PACKAGE)
            .should().dependOnClassesThat().resideInAPackage(API_PACKAGE)
            .allowEmptyShould(true);

    /** Controller 只能调用 Service，不能越层访问 Mapper。 */
    @ArchTest
    static final ArchRule CONTROLLERS_MUST_NOT_DEPEND_ON_MAPPERS = noClasses()
            .that().haveSimpleNameEndingWith("Controller")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("Mapper")
            .allowEmptyShould(true);

    /** Mapper 只负责数据访问，不能调用业务 Service。 */
    @ArchTest
    static final ArchRule MAPPERS_MUST_NOT_DEPEND_ON_SERVICES = noClasses()
            .that().haveSimpleNameEndingWith("Mapper")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("Service")
            .allowEmptyShould(true);

    /** Mapper 不能反向依赖 HTTP Controller。 */
    @ArchTest
    static final ArchRule MAPPERS_MUST_NOT_DEPEND_ON_CONTROLLERS = noClasses()
            .that().haveSimpleNameEndingWith("Mapper")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("Controller")
            .allowEmptyShould(true);

    /** 对外 API 不得直接暴露或依赖持久化 Entity。 */
    @ArchTest
    static final ArchRule API_MUST_NOT_DEPEND_ON_ENTITIES = noClasses()
            .that().resideInAPackage(API_PACKAGE)
            .should().dependOnClassesThat().resideInAPackage(ENTITY_PACKAGE)
            .allowEmptyShould(true);

    /** 所有 Controller 必须归属 api 包。 */
    @ArchTest
    static final ArchRule CONTROLLERS_MUST_RESIDE_IN_API = classes()
            .that().haveSimpleNameEndingWith("Controller")
            .should().resideInAPackage(API_PACKAGE)
            .allowEmptyShould(true);

    /** 所有 Mapper 必须归属 business 包。 */
    @ArchTest
    static final ArchRule MAPPERS_MUST_RESIDE_IN_BUSINESS = classes()
            .that().haveSimpleNameEndingWith("Mapper")
            .should().resideInAPackage(BUSINESS_PACKAGE)
            .allowEmptyShould(true);

    /** 所有 Service 必须归属 business 包。 */
    @ArchTest
    static final ArchRule SERVICES_MUST_RESIDE_IN_BUSINESS = classes()
            .that().haveSimpleNameEndingWith("Service")
            .should().resideInAPackage(BUSINESS_PACKAGE)
            .allowEmptyShould(true);

    /** 所有 Entity 必须归属 business 包。 */
    @ArchTest
    static final ArchRule ENTITIES_MUST_RESIDE_IN_BUSINESS = classes()
            .that().haveSimpleNameEndingWith("Entity")
            .should().resideInAPackage(BUSINESS_PACKAGE)
            .allowEmptyShould(true);
}
