package com.liangyu.system.mapper;

import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SfWorkContactAttachmentReceipt;

/** 工作联系单附件上传回执数据访问。 */
public interface SfWorkContactAttachmentReceiptMapper
{
    /** 新增当前用户上传的附件回执。 */
    int insertReceipt(SfWorkContactAttachmentReceipt receipt);

    /** 按回执和上传用户读取附件，跨用户引用必须查询不到。 */
    SfWorkContactAttachmentReceipt selectOwnedReceipt(@Param("receiptId") Long receiptId,
            @Param("uploaderUserId") Long uploaderUserId);
}
