package com.liangyu.system.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 知识库显式搜索计数请求，仅接收关键词，日期和计数增量由服务端决定。
 * 输入去除首尾空白后校验；不保存用户标识或逐次搜索明细。
 */
@Data
public class SfKnowledgeSearchRequest
{
    public static final int MAX_KEYWORD_LENGTH = 100;

    @NotBlank(message = "搜索关键词不能为空")
    @Size(max = MAX_KEYWORD_LENGTH, message = "搜索关键词长度不能超过100个字符")
    private String keyword;

    /** 与主检索沿用相同的首尾空白处理，校验规范化后的实际关键词长度。 */
    public void setKeyword(String keyword)
    {
        this.keyword = keyword == null ? null : keyword.trim();
    }
}
