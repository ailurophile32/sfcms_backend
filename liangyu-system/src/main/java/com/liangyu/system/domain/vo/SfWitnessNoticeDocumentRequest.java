package com.liangyu.system.domain.vo;

import com.liangyu.system.domain.SfWitnessNotice;
import java.util.Map;

/** 只读生成请求：配置版本防止弹窗回显与下载不一致，不进入通知单业务保存。 */
public class SfWitnessNoticeDocumentRequest extends SfWitnessNotice
{
    private Map<String, String> documentAliases;
    private Integer expectedAliasVersion;

    public Integer getExpectedAliasVersion() { return expectedAliasVersion; }
    public void setExpectedAliasVersion(Integer expectedAliasVersion) { this.expectedAliasVersion = expectedAliasVersion; }

    /** 兼容旧请求反序列化；生成入口忽略客户端临时别名，以服务端全局配置为准。 */
    public Map<String, String> getDocumentAliases() { return documentAliases; }

    public void setDocumentAliases(Map<String, String> documentAliases) { this.documentAliases = documentAliases; }
}
