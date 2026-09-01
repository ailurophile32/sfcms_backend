package com.liangyu.system.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;

/**
 * RCA 归档到知识库的保存请求。
 *
 * 功能职责：承载 RCA 编辑页弹窗提交的标题、摘要和标签。
 * 输入：已保存 RCA 的稳定主键，以及用户确认后的知识库展示字段。
 * 输出：服务层按最新 RCA 表单生成或更新唯一知识文档。
 * 约束：正文和 RCA 主字段由服务端最新 RCA 快照生成，客户端不能覆盖。
 */
@Data
public class SfKnowledgeRcaArchiveRequest
{
    @NotNull(message = "关联 RCA 不能为空")
    private Long rcaReportId;

    @NotBlank(message = "知识库文档标题不能为空")
    @Size(max = 200, message = "知识库文档标题长度不能超过200个字符")
    private String title;

    @Size(max = 64, message = "NCR/不符合项编号长度不能超过64个字符")
    private String ncrNo;

    @NotBlank(message = "摘要不能为空")
    @Size(max = 2000, message = "摘要长度不能超过2000个字符")
    private String summary;

    @Size(max = 20, message = "每篇文档最多维护20个标签")
    private List<@Size(max = 30, message = "单个标签长度不能超过30个字符") String> tags;
}
