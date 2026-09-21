package com.liangyu.system.mapper;

import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SfWorkContactAttachmentReceipt;

/** 工作联系单附件上传回执数据访问。 */
public interface SfWorkContactAttachmentReceiptMapper
{
    /** 新增当前用户上传的附件回执。 */
    int insertReceipt(SfWorkContactAttachmentReceipt receipt);

    /** 按服务器文件引用读取最近回执（含失效标记），反馈附件允许使用任意上传人的文件。 */
    SfWorkContactAttachmentReceipt selectReceiptByFileName(@Param("fileName") String fileName);

    /** 按回执和上传用户读取附件，跨用户引用必须查询不到。 */
    SfWorkContactAttachmentReceipt selectOwnedReceipt(@Param("receiptId") Long receiptId,
            @Param("uploaderUserId") Long uploaderUserId);
}
