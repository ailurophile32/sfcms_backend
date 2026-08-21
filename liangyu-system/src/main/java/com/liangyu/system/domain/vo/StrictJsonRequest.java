package com.liangyu.system.domain.vo;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * 局部严格 JSON 请求基类。
 *
 * 功能职责：收集新接口 DTO 未声明的 JSON 字段，供业务入口返回明确参数错误。
 * 输入：Jackson 反序列化过程中遇到的未知字段名称和值。
 * 输出：带对象路径的未知字段集合。
 * 约束：只由显式继承的请求 DTO 使用，不修改全系统 Jackson 配置。
 */
public abstract class StrictJsonRequest implements Serializable
{
    private static final long serialVersionUID = 1L;

    @JsonIgnore
    private final Set<String> unknownFields = new LinkedHashSet<>();

    /**
     * 收集当前对象未声明的 JSON 字段。
     *
     * @param fieldName 未声明字段名称
     * @param value 未声明字段值，仅用于完成反序列化，不参与业务处理
     */
    @JsonAnySetter
    public void captureUnknownField(String fieldName, Object value)
    {
        if (fieldName != null && !fieldName.isBlank())
        {
            unknownFields.add(fieldName);
        }
    }

    /**
     * 返回带对象路径的未知字段。
     *
     * @param path 当前对象在请求中的路径
     * @return 未知字段路径集合
     */
    public List<String> unknownFieldPaths(String path)
    {
        List<String> paths = new ArrayList<>();
        for (String field : unknownFields)
        {
            paths.add(path == null || path.isBlank() ? field : path + "." + field);
        }
        return paths;
    }
}
