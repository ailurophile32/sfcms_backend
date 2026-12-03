package com.liangyu.system.domain.dto;

import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 独立名称维护的输入与预览；目标由标准模板ID和字段定位，不接收任意目标文本。 */
public final class SfStandardProcessTemplateSync
{
    private SfStandardProcessTemplateSync() { }

    /** 模板四项名称快照，未选字段原样保留。 */
    public record Names(String productType, String componentName, String workArea, String processName) { }
    /** 对应标准字段的一种名称；value是代表标准记录ID，不是字典value。 */
    public record Option(Long value, String label) { }
    /** 一个字段的同名来源及关联模板数，异常只阻断本来源的选择。 */
    public record Source(String source, int templateCount, String blockedReason) { }
    /** 一个独立字段的来源清单与选项，不携带级联或组合条件。 */
    public record Field(String key, String label, List<Source> sources, List<Option> options) { }
    /** 输入版本与四份独立预览，关联模板总数按ID去重。 */
    public record Preview(String version, List<Field> fields,
        int affectedTemplates, List<String> sharedMenus) { }
    /** 用户明确选择的一项叫法修改；服务器从目标记录相应字段读取名称。 */
    public record Mapping(@NotBlank @Pattern(regexp = "productType|componentName|workArea|processName") String field,
        @NotBlank @Size(max = 255) String source, @NotNull Long standardTemplateId) { }
    /** 允许单项提交，不接受旧的整组matches协议。 */
    public record Request(@NotBlank String version,
        @NotNull @Size(min = 1, max = 10000) List<@Valid Mapping> mappings) { }
    public record Conflict(String source, String field, String message) { }
    public record Change(String field, String from, String to, int templateCount) { }
    public record Check(int affectedTemplates, int dictionaryChanges, List<Change> changes,
        List<Conflict> conflicts, List<String> sharedMenus) { }
    public record Result(int updatedTemplates, int renamedDictionaryItems) { }
    public record RowChange(Long templateId, Names names) { }
    public record DictionaryChange(Long dictCode, Long dictId, String label) { }

    /** 包含停用项用于最终重名检查；visible表示见证点模板菜单能否引用该字典类型。 */
    @Data
    public static class Dictionary
    {
        private Long dictCode;
        private Long dictId;
        private String dictType;
        private String dictValue;
        private String dictLabel;
        private String status;
        private String typeStatus;
        private boolean visible;
    }

    @Data
    public static class DictionaryUse
    {
        private Long dictId;
        private Long menuId;
        private String menuName;
    }
}
