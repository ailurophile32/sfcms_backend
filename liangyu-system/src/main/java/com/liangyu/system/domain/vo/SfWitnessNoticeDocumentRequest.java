package com.liangyu.system.domain.vo;

import com.liangyu.system.domain.SfWitnessNotice;
import java.util.Map;

/** 只读生成请求：别名独立于实体及保存参数，仅用于本次文件展示。 */
public class SfWitnessNoticeDocumentRequest extends SfWitnessNotice
{
    private Map<String, String> documentAliases;

    public Map<String, String> getDocumentAliases() { return documentAliases; }

    public void setDocumentAliases(Map<String, String> documentAliases) { this.documentAliases = documentAliases; }
}
