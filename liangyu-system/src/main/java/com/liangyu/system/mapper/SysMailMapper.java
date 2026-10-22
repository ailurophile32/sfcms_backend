package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysMailAttempt;
import com.liangyu.system.domain.SysMailScanCursor;
import com.liangyu.system.domain.SysMailTask;
import com.liangyu.system.domain.SysMailTemplate;
import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 邮件任务、发送尝试、模板和扫描游标的数据访问。只读写邮件表，不修改任何站内消息表。 */
public interface SysMailMapper
{
    List<SysMailTemplate> selectMailTemplates();

    SysMailTemplate selectMailTemplateByType(@Param("mailType") Integer mailType);

    /** 按版本号乐观锁保存模板；返回 0 表示模板已被他人修改。 */
    int updateMailTemplate(SysMailTemplate template);

    /** 把模板恢复为 default_* 默认值，同样按版本号乐观锁；返回 0 表示模板已被他人修改。 */
    int resetMailTemplate(@Param("mailType") Integer mailType, @Param("version") Integer version,
            @Param("updateBy") String updateBy);

    List<SysMailScanCursor> selectScanCursors();

    /** 首次启用时写入初始水位；已存在的游标保持不变，重复调用无副作用。 */
    int insertScanCursorIfAbsent(@Param("scanType") Integer scanType, @Param("watermarkTime") Date watermarkTime);

    /** 只向后推进水位，防止并发或时钟回拨把水位拉回去导致重复扫描范围变大。 */
    int advanceScanCursor(@Param("scanType") Integer scanType, @Param("watermarkTime") Date watermarkTime);

    /**
     * 批量登记邮件任务；与已有批次重复的行由唯一键忽略。
     * 返回值受 JDBC useAffectedRows 设置影响（默认把重复行也计入），不能当作新增行数使用。
     */
    int insertMailTasks(@Param("tasks") List<SysMailTask> tasks);

    SysMailTask selectMailTaskById(@Param("mailId") Long mailId);

    int insertMailAttempt(SysMailAttempt attempt);

    List<SysMailAttempt> selectMailAttempts(@Param("mailId") Long mailId);
}
