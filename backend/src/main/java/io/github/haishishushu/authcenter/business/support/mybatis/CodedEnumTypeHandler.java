package io.github.haishishushu.authcenter.business.support.mybatis;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/**
 * 基于 {@link CodedStatus} 的通用枚举 TypeHandler：按稳定数字码存取，
 * 不依赖枚举声明顺序；未实现契约的枚举在初始化时立即失败。
 */
public class CodedEnumTypeHandler<E extends Enum<E>> extends BaseTypeHandler<E> {

    private final Class<E> type;
    private final Map<Integer, E> constantsByCode;

    public CodedEnumTypeHandler(Class<E> type) {
        this.type = type;
        if (!CodedStatus.class.isAssignableFrom(type)) {
            throw new IllegalStateException(
                    "枚举 " + type.getName() + " 未实现 CodedStatus，禁止使用数字码 TypeHandler");
        }
        Map<Integer, E> byCode = new HashMap<>();
        for (E constant : type.getEnumConstants()) {
            int code = ((CodedStatus) constant).code();
            E previous = byCode.put(code, constant);
            if (previous != null) {
                throw new IllegalStateException(
                        "枚举 " + type.getName() + " 存在重复数字码 " + code);
            }
        }
        this.constantsByCode = Map.copyOf(byCode);
    }

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, E parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setInt(i, ((CodedStatus) parameter).code());
    }

    @Override
    public E getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return readCode(rs.getInt(columnName), rs.wasNull());
    }

    @Override
    public E getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return readCode(rs.getInt(columnIndex), rs.wasNull());
    }

    @Override
    public E getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return readCode(cs.getInt(columnIndex), cs.wasNull());
    }

    private E readCode(int code, boolean wasNull) {
        if (wasNull) {
            return null;
        }
        E constant = constantsByCode.get(code);
        if (constant == null) {
            throw new IllegalStateException(
                    "数据库返回未定义数字码 " + code + "，无法映射为 " + type.getName());
        }
        return constant;
    }
}
