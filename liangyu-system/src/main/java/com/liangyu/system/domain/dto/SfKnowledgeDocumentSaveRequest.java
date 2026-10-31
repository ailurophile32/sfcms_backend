package com.liangyu.system.domain.dto;

import com.liangyu.common.annotation.BusinessText;
import com.liangyu.common.enums.BusinessTextMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import lombok.Data;

/**
 * 知识文档统一保存请求。
 *
 * 功能职责：承载元数据、正文、标签和附件引用的一次原子业务保存。
 * 输入：知识文档新增或编辑抽屉提交的数据。
 * 输出：Service 创建当前态并追加一条完整修订。
 * 约束：编辑时 expectedRevisionNo 必须与服务端当前修订一致。
 */
@Data
public class SfKnowledgeDocumentSaveRequest
{
    private Long documentId;
    private Integer expectedRevisionNo;

    @NotBlank(message = "文档标题不能为空")
    @Size(max = 200, message = "文档标题长度不能超过200个字符")
    private String title;

    @NotBlank(message = "文档类型不能为空")
    private String documentTypeValue;

    @NotBlank(message = "业务版本号不能为空")
    @Size(max = 50, message = "业务版本号长度不能超过50个字符")
    private String businessVersion;

    private Long deptId;
    private String deptName;

    private LocalDate publishDate;

    @NotBlank(message = "摘要不能为空")
    @Size(max = 2000, message = "摘要长度不能超过2000个字符")
    private String summary;

    @Size(max = 200000, message = "正文长度不能超过200000个字符")
    @BusinessText(BusinessTextMode.RAW)
    private String content;

    @Size(max = 100, message = "产品类型长度不能超过100个字符")
    private String productType;
    @Size(max = 100, message = "工序名称长度不能超过100个字符")
    private String planProcess;
    @Size(max = 100, message = "项目工号长度不能超过100个字符")
    private String jobNo;
    @Size(max = 100, message = "见证点长度不能超过100个字符")
    private String witnessPoint;
    @Size(max = 100, message = "工区长度不能超过100个字符")
    private String workArea;
    @Size(max = 200, message = "部件名称长度不能超过200个字符")
    private String componentName;

    /** RCA 案例的稳定来源标识；普通文档必须为空。 */
    private Long rcaReportId;

    private List<String> tags;
    private List<Long> attachmentIds;

    @Size(max = 500, message = "修改说明长度不能超过500个字符")
    private String changeNote;
}
