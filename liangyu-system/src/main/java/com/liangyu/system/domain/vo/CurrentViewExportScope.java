package com.liangyu.system.domain.vo;

import com.fasterxml.jackson.annotation.JsonCreator;

/** 当前视图导出范围。 */
public enum CurrentViewExportScope
{
    ALL,
    SELECTED;

    /**
     * 将请求范围转换为受控枚举，非法值留给业务校验返回统一参数错误。
     *
     * @param value 请求范围
     * @return 匹配范围或 null
     */
    @JsonCreator
    public static CurrentViewExportScope fromValue(String value)
    {
        if (value == null || value.isBlank())
        {
            return null;
        }
        for (CurrentViewExportScope scope : values())
        {
            if (scope.name().equalsIgnoreCase(value.trim()))
            {
                return scope;
            }
        }
        return null;
    }
}
