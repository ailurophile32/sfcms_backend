package com.liangyu.system.domain.vo;

import java.util.List;
import java.util.Map;
import lombok.Data;

/**
 * 单张已注册表格的深度配置元数据。
 *
 * 功能职责：返回列表列、表单区域和新增/编辑字段的代码允许范围。
 * 输入：后端静态显式注册定义。
 * 输出：稳定标识、代码默认和受限白名单，不暴露可执行表达式。
 * 约束：白名单级表格只返回columnKey，并明确标记列表元数据不完整。
 */
@Data
public class SysTableRegistrationDetailVo
{
    private String tableName;
    private String menuName;
    private boolean listMetadataComplete;
    private boolean supportsAddForm;
    private boolean supportsEditForm;
    private List<ListColumnVo> listColumns;
    private List<FormRegionVo> regions;
    private List<FormFieldVo> addFields;
    private List<FormFieldVo> editFields;

    /** 已注册列表业务列的代码元数据。 */
    @Data
    public static class ListColumnVo
    {
        private String columnKey;
        private String codeDisplayName;
        private Integer defaultWidth;
        private Boolean defaultVisible;
        private Integer defaultOrder;
        private String defaultPosition;
        private Boolean userCustomizable;
    }

    /** 已注册表单区域及其允许阶段。 */
    @Data
    public static class FormRegionVo
    {
        private String regionKey;
        private String regionName;
        private int order;
        private List<String> supportedStages;
    }

    /** 已注册表单字段的代码约束和白名单。 */
    @Data
    public static class FormFieldVo
    {
        private String columnKey;
        private String displayName;
        private boolean visible;
        private int order;
        private boolean codeRequired;
        private boolean readOnly;
        private String regionKey;
        private String defaultComponent;
        private List<String> allowedComponents;
        private Map<String, List<String>> allowedProperties;
    }
}
