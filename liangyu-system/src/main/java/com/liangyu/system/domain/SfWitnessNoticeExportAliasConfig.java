package com.liangyu.system.domain;

/** 全局通知单导出别名持久化快照；修改审计由专用 Mapper 写入。 */
public class SfWitnessNoticeExportAliasConfig
{
    private Integer templateType;
    private String aliasesJson;
    private Integer version;

    public Integer getTemplateType() { return templateType; }
    public void setTemplateType(Integer templateType) { this.templateType = templateType; }
    public String getAliasesJson() { return aliasesJson; }
    public void setAliasesJson(String aliasesJson) { this.aliasesJson = aliasesJson; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
}
