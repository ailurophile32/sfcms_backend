package com.liangyu.system.service.impl;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.system.domain.SfDqtUploadRecord;
import com.liangyu.system.mapper.SfDqtUploadRecordMapper;
import com.liangyu.system.service.ISfDqtUploadRecordService;

/**
 * 电气通上传记录服务实现。
 *
 * 功能职责：登记和维护 CMS 手工上传的电气通来源记录，并实时派生待处理提醒数量。
 * 输入：来源文本、唯一主文档元数据及当前用户身份。
 * 输出：待处理记录、详情和计数。
 * 约束：不把来源项目名称解释为正式项目，不产生流程任务或自动关联。
 */
@Service
public class SfDqtUploadRecordServiceImpl implements ISfDqtUploadRecordService
{
    private static final int PENDING = 0;

    private static final Set<String> ALLOWED_EXTENSIONS =
            Set.of("doc", "docx", "pdf", "bmp", "gif", "jpg", "jpeg", "png");

    @Autowired
    private SfDqtUploadRecordMapper uploadRecordMapper;

    /**
     * 查询上传记录列表。
     * 输入：普通搜索、处理状态、当前用户和处理权限。
     * 输出：未删除记录及当前用户编辑能力。
     * 约束：列表可见范围不因当前用户是否处理专员而缩小。
     */
    @Override
    public List<SfDqtUploadRecord> selectUploadRecordList(SfDqtUploadRecord record, Long currentUserId,
            boolean handler)
    {
        List<SfDqtUploadRecord> rows = uploadRecordMapper.selectUploadRecordList(record);
        rows.forEach(item -> fillCanEdit(item, currentUserId, handler));
        return rows;
    }

    /**
     * 查询上传记录详情。
     * 输入：上传记录主键、当前用户和处理权限。
     * 输出：来源原文、主文档与编辑能力。
     * 约束：已删除或不存在记录不可读取。
     */
    @Override
    public SfDqtUploadRecord selectUploadRecordById(Long uploadId, Long currentUserId, boolean handler)
    {
        SfDqtUploadRecord record = uploadRecordMapper.selectUploadRecordById(uploadId);
        if (record == null)
        {
            throw new ServiceException("电气通上传记录不存在");
        }
        fillCanEdit(record, currentUserId, handler);
        return record;
    }

    /**
     * 新增待处理记录。
     * 输入：来源表单及服务端登录用户快照。
     * 输出：数据库影响行数。
     * 约束：客户端不得指定主键、状态或上传人。
     */
    @Override
    @Transactional
    public int addPending(SfDqtUploadRecord record, Long currentUserId, String username, String uploaderName)
    {
        if (record == null)
        {
            throw new ServiceException("电气通上传记录不能为空");
        }
        if (record.getUploadId() != null)
        {
            throw new ServiceException("新增上传记录不能携带记录ID");
        }
        if (currentUserId == null || StringUtils.isBlank(username))
        {
            throw new ServiceException("当前登录用户无效");
        }
        normalizeAndValidate(record);
        record.setProcessStatus(PENDING);
        record.setUploaderUserId(currentUserId);
        record.setUploaderName(StringUtils.defaultIfBlank(StringUtils.trim(uploaderName), username));
        record.setCreateBy(username);
        record.setUpdateBy(username);
        record.setRevision(0);
        record.setDelFlag("0");
        return uploadRecordMapper.insertUploadRecord(record);
    }

    /**
     * 修改待处理记录。
     * 输入：来源表单、当前用户及处理权限。
     * 输出：数据库影响行数。
     * 约束：仅上传人或处理专员可编辑，已处理记录只读，并校验版本冲突。
     */
    @Override
    @Transactional
    public int updatePending(SfDqtUploadRecord record, Long currentUserId, String username, boolean handler)
    {
        if (record == null || record.getUploadId() == null)
        {
            throw new ServiceException("修改上传记录必须提供记录ID");
        }
        if (currentUserId == null || StringUtils.isBlank(username))
        {
            throw new ServiceException("当前登录用户无效");
        }
        SfDqtUploadRecord existing = uploadRecordMapper.selectUploadRecordByIdForUpdate(record.getUploadId());
        if (existing == null)
        {
            throw new ServiceException("电气通上传记录不存在");
        }
        if (!Objects.equals(existing.getProcessStatus(), PENDING))
        {
            throw new ServiceException("已处理的电气通上传记录不允许修改");
        }
        if (!handler && !Objects.equals(existing.getUploaderUserId(), currentUserId))
        {
            throw new ServiceException("仅上传人或处理专员可以编辑待处理记录");
        }
        if (record.getRevision() == null || !Objects.equals(existing.getRevision(), record.getRevision()))
        {
            throw new ServiceException("电气通上传记录已被更新，请刷新后重试");
        }
        normalizeAndValidate(record);
        record.setProcessStatus(existing.getProcessStatus());
        record.setUploaderUserId(existing.getUploaderUserId());
        record.setUploaderName(existing.getUploaderName());
        record.setCreateBy(existing.getCreateBy());
        record.setUpdateBy(username);
        record.setRevision(existing.getRevision() + 1);
        return uploadRecordMapper.updateUploadRecord(record);
    }

    /** 实时统计待处理记录，不新建第二套普通通知表。 */
    @Override
    public int countPendingUploadRecords()
    {
        return uploadRecordMapper.countPendingUploadRecords();
    }

    /**
     * 规范化并校验来源文本和唯一主文档。
     * 输入：待保存上传记录。
     * 输出：清理后的来源字段和可信主文档元数据。
     * 约束：来源项目名称只按文本保存，绝不查询项目或联系单。
     */
    private void normalizeAndValidate(SfDqtUploadRecord record)
    {
        record.setExternalSupervisorName(requireText(record.getExternalSupervisorName(), "外部监理名", 100));
        record.setSourceProjectName(requireText(record.getSourceProjectName(), "来源项目名称", 200));
        record.setProblemDescription(requireText(record.getProblemDescription(), "问题说明", 4000));
        record.setRemark(StringUtils.trimToEmpty(record.getRemark()));
        if (record.getRemark().length() > 500)
        {
            throw new ServiceException("备注长度不能超过500个字符");
        }
        record.setMainDocumentJson(normalizeMainDocument(record.getMainDocumentJson()));
    }

    /** 校验必填文本并统一去除首尾空白。 */
    private String requireText(String value, String label, int maxLength)
    {
        String text = StringUtils.trimToEmpty(value);
        if (StringUtils.isBlank(text))
        {
            throw new ServiceException(label + "不能为空");
        }
        if (text.length() > maxLength)
        {
            throw new ServiceException(label + "长度不能超过" + maxLength + "个字符");
        }
        return text;
    }

    /**
     * 校验并缩减主文档元数据。
     * 输入：通用上传接口返回的单文件 JSON。
     * 输出：仅保留名称、系统资源路径和大小的 JSON。
     * 约束：只能是一个 Word、PDF 或图片，且路径必须位于系统上传目录。
     */
    private String normalizeMainDocument(String documentJson)
    {
        if (StringUtils.isBlank(documentJson))
        {
            throw new ServiceException("请上传联系单主文档");
        }
        JSONObject document;
        try
        {
            document = JSON.parseObject(documentJson);
        }
        catch (Exception e)
        {
            throw new ServiceException("联系单主文档数据格式不正确");
        }
        if (document == null)
        {
            throw new ServiceException("联系单主文档数据格式不正确");
        }
        String name = StringUtils.trimToEmpty(document.getString("name"));
        String fileName = StringUtils.trimToEmpty(document.getString("fileName"));
        if (StringUtils.isBlank(name) || name.length() > 255 || StringUtils.isBlank(fileName)
                || !fileName.startsWith("/profile/upload/") || fileName.contains("..") || fileName.contains("\\"))
        {
            throw new ServiceException("联系单主文档信息不合法");
        }
        String nameExtension = FilenameUtils.getExtension(name).toLowerCase(Locale.ROOT);
        String pathExtension = FilenameUtils.getExtension(fileName).toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXTENSIONS.contains(nameExtension) || !Objects.equals(nameExtension, pathExtension))
        {
            throw new ServiceException("联系单主文档仅支持 Word、PDF 或图片");
        }
        long size = resolveMainDocumentSize(fileName);
        if (size > FileUploadUtils.DEFAULT_MAX_SIZE)
        {
            throw new ServiceException("联系单主文档大小不能超过10MB");
        }
        Map<String, Object> normalized = new LinkedHashMap<>();
        normalized.put("name", name);
        normalized.put("fileName", fileName);
        normalized.put("size", size);
        return JSON.toJSONString(normalized);
    }

    /**
     * 根据服务器文件引用读取真实大小。
     * 输入：通用上传接口返回的资源路径。
     * 输出：服务器文件真实字节数。
     * 约束：文件必须位于系统 upload 根目录内、真实存在且为常规文件。
     */
    private long resolveMainDocumentSize(String fileName)
    {
        String relativePath = StringUtils.defaultString(FileUtils.stripPrefix(fileName)).replace('\\', '/');
        while (relativePath.startsWith("/"))
        {
            relativePath = relativePath.substring(1);
        }
        Path profileRoot = Paths.get(LiangYuConfig.getProfile()).toAbsolutePath().normalize();
        Path uploadRoot = Paths.get(LiangYuConfig.getUploadPath()).toAbsolutePath().normalize();
        Path filePath = profileRoot.resolve(relativePath.replace("/", File.separator)).normalize();
        if (!filePath.startsWith(uploadRoot) || !Files.isRegularFile(filePath))
        {
            throw new ServiceException("联系单主文档服务器文件不存在或路径非法");
        }
        try
        {
            return Files.size(filePath);
        }
        catch (Exception e)
        {
            throw new ServiceException("联系单主文档服务器文件无法读取");
        }
    }

    /** 根据待处理状态、上传人和处理权限计算页面编辑能力。 */
    private void fillCanEdit(SfDqtUploadRecord record, Long currentUserId, boolean handler)
    {
        record.setCanEdit(Objects.equals(record.getProcessStatus(), PENDING)
                && (handler || Objects.equals(record.getUploaderUserId(), currentUserId)));
    }
}
