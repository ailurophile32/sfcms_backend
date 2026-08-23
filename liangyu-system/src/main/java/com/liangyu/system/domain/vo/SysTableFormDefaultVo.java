package com.liangyu.system.domain.vo;

import java.util.Map;
import lombok.Data;

/**
 * 表单字段系统默认稀疏覆盖响应。
 *
 * 功能职责：向一期实施人员返回新增、编辑阶段的系统表单覆盖。
 * 输入：经过注册过滤的表单默认持久化记录。
 * 输出：稳定字段标识及安全反序列化后的附加属性。
 * 约束：不暴露主键和审计字段，空属性继续继承代码默认。
 */
@Data
public class SysTableFormDefaultVo
{
    private String columnKey;
    private String addVisible;
    private Integer addOrder;
    private String addRequired;
    private String addRegionKey;
    private String addComponent;
    private Map<String, Object> addProps;
    private String editVisible;
    private Integer editOrder;
    private String editRequired;
    private String editRegionKey;
    private String editComponent;
    private Map<String, Object> editProps;
}
