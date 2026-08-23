package io.github.haishishushu.authcenter.business.support.mybatis;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.stereotype.Component;

import io.github.haishishushu.authcenter.business.support.context.OperatorContext;

/**
 * 审计字段自动填充：create_by / update_by 只取可信操作者上下文，
 * 未建立上下文的系统任务与匿名场景固定按系统 0 填充。
 * create_time / update_time 由 MySQL 默认值与 ON UPDATE 维护，此处绝不填充。
 */
@Component
public class AuditMetaObjectHandler implements MetaObjectHandler {

    @Override
    public void insertFill(MetaObject metaObject) {
        Long operatorId = OperatorContext.currentOperatorIdOrSystem();
        strictInsertFill(metaObject, "createBy", Long.class, operatorId);
        strictInsertFill(metaObject, "updateBy", Long.class, operatorId);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        strictUpdateFill(metaObject, "updateBy", Long.class, OperatorContext.currentOperatorIdOrSystem());
    }
}
