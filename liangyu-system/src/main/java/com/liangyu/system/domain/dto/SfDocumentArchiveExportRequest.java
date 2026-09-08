package com.liangyu.system.domain.dto;

import com.liangyu.system.domain.SfDocumentArchivePackage;
import lombok.Data;

/** 资料归档清单导出范围请求，支持当前查询或所选资料包两种公共导出口径。 */
@Data
public class SfDocumentArchiveExportRequest
{
    private Long[] ids;
    private SfDocumentArchivePackage query;
}
