package com.liangyu.common.core.domain;

import java.util.List;
import lombok.Getter;

/** 服务端生成的数据范围；Mapper 只绑定值，不接受请求中的 SQL 或同形 Map。 */
@Getter
public final class DataScopeCondition
{
    private final boolean unrestricted;
    private final boolean department;
    private final boolean departmentTree;
    private final boolean self;
    private final Long deptId;
    private final Long userId;
    private final List<Long> customRoleIds;

    public DataScopeCondition(boolean unrestricted, boolean department, boolean departmentTree,
            boolean self, Long deptId, Long userId, List<Long> customRoleIds)
    {
        this.unrestricted = unrestricted;
        this.department = department;
        this.departmentTree = departmentTree;
        this.self = self;
        this.deptId = deptId;
        this.userId = userId;
        this.customRoleIds = List.copyOf(customRoleIds);
    }

    public static DataScopeCondition denied()
    {
        return new DataScopeCondition(false, false, false, false, null, null, List.of());
    }

    public static DataScopeCondition unrestricted()
    {
        return new DataScopeCondition(true, false, false, false, null, null, List.of());
    }

    /** 未传范围的内部查询沿用原行为；外来字符串或 Map 一律拒绝。 */
    public static DataScopeCondition from(Object value)
    {
        if (value == null) return null;
        return value instanceof DataScopeCondition condition ? condition : denied();
    }
}
