package com.liangyu.system.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.FileUtils;
import org.apache.commons.io.FilenameUtils;
import com.liangyu.system.domain.SfMonthlyReport;
import com.liangyu.system.domain.SfMonthlyReportStaff;
import com.liangyu.system.mapper.SfMonthlyReportMapper;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 月报管理：一个月份一份月报，人工数据、正文、附件与系统快照分开维护。
 * 系统快照在新建时生成，只有“刷新系统数据”重算；保存人工数据不触碰快照，保证导出与历史一致。
 */
@Service
public class SfMonthlyReportService
{
    /** 来源附件允许的扩展名，与原型“选择文件”一致。 */
    public static final List<String> ATTACHMENT_EXTENSIONS =
            List.of("pdf", "doc", "docx", "xls", "xlsx", "csv", "txt", "png", "jpg", "jpeg");
    static final long ATTACHMENT_MAX_SIZE = 10 * 1024 * 1024L;
    static final int ATTACHMENT_MAX_COUNT = 20;
    static final int STAFF_MAX_ROWS = 100;
    static final int NARRATIVE_MAX_LENGTH = 3000;
    static final int NOTES_MAX_LENGTH = 1000;
    static final int UNIT_NAME_MAX_LENGTH = 80;

    /**
     * 合同与协议指标定义：页面表格、预览与 Word 导出共用；monthField/yearField 为空表示该口径不适用。
     * 来源为业务数据出处说明，随定义下发，前端不另行维护。
     */
    public static final List<Map<String, Object>> CONTRACT_FIELDS = List.of(
            contractField("received", "收到合同信息数", "receivedMonth", "receivedYtd", "份", "订单管理平台"),
            contractField("bid", "投标配合次数", "bidMonth", "bidYtd", "次", "线下记录"),
            contractField("projects", "本月新签项目数", "newProjects", null, "个", "监造协议台账"),
            contractField("agreements", "年累计已签监造协议数", null, "signedYtd", "份", "监造协议台账"));

    private final SfMonthlyReportMapper mapper;
    private final SfStatisticsBoardService boardService;

    public SfMonthlyReportService(SfMonthlyReportMapper mapper, SfStatisticsBoardService boardService)
    {
        this.mapper = mapper;
        this.boardService = boardService;
    }

    private static Map<String, Object> contractField(String key, String name, String monthField, String yearField,
            String unit, String source)
    {
        Map<String, Object> field = new LinkedHashMap<>();
        field.put("key", key);
        field.put("name", name);
        field.put("monthField", monthField);
        field.put("yearField", yearField);
        field.put("unit", unit);
        field.put("source", source);
        return field;
    }

    /** 某年月报列表，按月份倒序；只含轻量字段。 */
    public List<SfMonthlyReport> list(int year)
    {
        if (year < 1900 || year > 9999) throw new ServiceException("请选择有效年份");
        return mapper.selectReportList(year);
    }

    /** 月报详情：人工数据、驻厂人员行、解析后的快照与合同指标定义。 */
    public SfMonthlyReport detail(Long reportId)
    {
        if (reportId == null) throw new ServiceException("月报ID不能为空");
        SfMonthlyReport report = mapper.selectReportById(reportId);
        if (report == null) throw new ServiceException("月报不存在或已删除");
        report.setStaff(mapper.selectStaffByReportId(reportId));
        report.setSnapshot(StringUtils.isBlank(report.getSnapshotJson()) ? null : JSON.parseObject(report.getSnapshotJson()));
        report.setContractFields(CONTRACT_FIELDS);
        return report;
    }

    /**
     * 新建月报并生成系统快照；同月份已有月报时直接返回已有ID，不重复创建。
     * 并发新建由唯一键兜底，冲突时同样返回已有月报。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(Integer year, Integer month, String username)
    {
        if (year == null || month == null || month < 1 || month > 12 || year < 1900)
            throw new ServiceException("请选择有效的报告月份");
        LocalDate today = LocalDate.now();
        if (LocalDate.of(year, month, 1).isAfter(today.withDayOfMonth(1)))
            throw new ServiceException("不能为未来月份创建月报");
        SfMonthlyReport existed = mapper.selectReportByPeriod(year, month);
        if (existed != null) return Map.of("reportId", existed.getReportId(), "created", false);
        SfMonthlyReport report = new SfMonthlyReport();
        report.setReportYear(year);
        report.setReportMonth(month);
        report.setSnapshotJson(JSON.toJSONString(boardService.snapshot(year, month)));
        report.setSnapshotTime(new Date());
        report.setCreateBy(username);
        try
        {
            mapper.insertReport(report);
        }
        catch (DuplicateKeyException exception)
        {
            SfMonthlyReport concurrent = mapper.selectReportByPeriod(year, month);
            if (concurrent == null) throw exception;
            return Map.of("reportId", concurrent.getReportId(), "created", false);
        }
        return Map.of("reportId", report.getReportId(), "created", true);
    }

    /**
     * 保存人工数据、正文、附件与驻厂人员行；允许留空分次保存，拒绝非法数字和年累计小于本月。
     * 人员行按ID比对：新行插入、已有行更新、页面已移除的行逻辑删除。
     */
    @Transactional(rollbackFor = Exception.class)
    public SfMonthlyReport save(SfMonthlyReport input, String username)
    {
        if (input == null || input.getReportId() == null) throw new ServiceException("月报ID不能为空");
        if (input.getRevision() == null) throw new ServiceException("缺少版本号，请刷新后重试");
        SfMonthlyReport existed = mapper.selectReportById(input.getReportId());
        if (existed == null) throw new ServiceException("月报不存在或已删除");
        validate(input);
        input.setAttachmentJson(normalizeAttachments(input.getAttachmentJson()));
        input.setUpdateBy(username);
        if (mapper.updateReport(input) == 0)
            throw new ServiceException("月报已被他人修改，请刷新后再保存");
        syncStaff(input.getReportId(), input.getStaff() == null ? List.of() : input.getStaff(), username);
        return detail(input.getReportId());
    }

    /** 重算系统快照，人工数据、正文与附件保留；版本号不一致时拒绝，避免覆盖他人刚保存的内容。 */
    @Transactional(rollbackFor = Exception.class)
    public SfMonthlyReport refresh(Long reportId, Integer revision, String username)
    {
        SfMonthlyReport existed = detail(reportId);
        if (revision == null) throw new ServiceException("缺少版本号，请刷新后重试");
        String snapshot = JSON.toJSONString(boardService.snapshot(existed.getReportYear(), existed.getReportMonth()));
        if (mapper.updateSnapshot(reportId, snapshot, new Date(), revision, username) == 0)
            throw new ServiceException("月报已被他人修改，请刷新后重试");
        return detail(reportId);
    }

    /** 上传前校验：扩展名白名单与单文件大小，失败返回可读原因。 */
    public void validateAttachmentFile(MultipartFile file)
    {
        if (file == null || file.isEmpty()) throw new ServiceException("请选择要上传的文件");
        String extension = StringUtils.lowerCase(FilenameUtils.getExtension(file.getOriginalFilename()));
        if (!ATTACHMENT_EXTENSIONS.contains(extension))
            throw new ServiceException("仅支持 " + String.join("、", ATTACHMENT_EXTENSIONS) + " 格式的附件");
        if (file.getSize() > ATTACHMENT_MAX_SIZE) throw new ServiceException("单个附件不能超过10MB");
    }

    private static void validate(SfMonthlyReport report)
    {
        Integer[] numbers = { report.getReceivedMonth(), report.getReceivedYtd(), report.getBidMonth(),
                report.getBidYtd(), report.getNewProjects(), report.getSignedYtd(), report.getPendingProjects() };
        for (Integer value : numbers)
            if (value != null && value < 0) throw new ServiceException("合同与协议数量必须为非负整数");
        if (report.getReceivedMonth() != null && report.getReceivedYtd() != null
                && report.getReceivedYtd() < report.getReceivedMonth())
            throw new ServiceException("收到合同信息数：年累计不能小于本月数");
        if (report.getBidMonth() != null && report.getBidYtd() != null && report.getBidYtd() < report.getBidMonth())
            throw new ServiceException("投标配合次数：年累计不能小于本月数");
        checkLength(report.getSummaryText(), NARRATIVE_MAX_LENGTH, "本月工作概述");
        checkLength(report.getIssueText(), NARRATIVE_MAX_LENGTH, "问题与跟踪事项");
        checkLength(report.getNextPlanText(), NARRATIVE_MAX_LENGTH, "下月工作安排");
        checkLength(report.getNotes(), NOTES_MAX_LENGTH, "备注");
        List<SfMonthlyReportStaff> staff = report.getStaff() == null ? List.of() : report.getStaff();
        if (staff.size() > STAFF_MAX_ROWS) throw new ServiceException("驻厂人员最多维护" + STAFF_MAX_ROWS + "个单位");
        Set<String> names = new HashSet<>();
        for (int i = 0; i < staff.size(); i++)
        {
            SfMonthlyReportStaff row = staff.get(i);
            if (row == null) throw new ServiceException("第" + (i + 1) + "行驻厂人员数据格式不正确");
            String name = StringUtils.trimToEmpty(row.getUnitName());
            row.setUnitName(name);
            if (name.length() > UNIT_NAME_MAX_LENGTH)
                throw new ServiceException("第" + (i + 1) + "行监造单位不能超过" + UNIT_NAME_MAX_LENGTH + "个字符");
            if (!name.isEmpty() && !names.add(name))
                throw new ServiceException("监造单位“" + name + "”重复，同一单位请合并为一行");
            for (Integer value : new Integer[] { row.getResidentCount(), row.getTemporaryCount(), row.getAddedCount() })
                if (value != null && value < 0)
                    throw new ServiceException("第" + (i + 1) + "行人数必须为非负整数");
        }
    }

    private static void checkLength(String value, int max, String label)
    {
        if (value != null && value.length() > max) throw new ServiceException(label + "长度不能超过" + max + "个字符");
    }

    /** 以页面提交的行为准同步人员行；提交了不属于本月报的ID视为非法，不能借此改写其他月报。 */
    private void syncStaff(Long reportId, List<SfMonthlyReportStaff> rows, String username)
    {
        Map<Long, SfMonthlyReportStaff> existing = new LinkedHashMap<>();
        mapper.selectStaffByReportId(reportId).forEach(row -> existing.put(row.getStaffId(), row));
        Set<Long> kept = new HashSet<>();
        for (int i = 0; i < rows.size(); i++)
        {
            SfMonthlyReportStaff row = rows.get(i);
            row.setReportId(reportId);
            row.setSortOrder(i);
            if (row.getStaffId() == null)
            {
                row.setCreateBy(username);
                mapper.insertStaff(row);
            }
            else
            {
                if (!existing.containsKey(row.getStaffId()))
                    throw new ServiceException("驻厂人员行不存在或已删除，请刷新后重试");
                row.setUpdateBy(username);
                mapper.updateStaff(row);
                kept.add(row.getStaffId());
            }
        }
        List<Long> removed = existing.keySet().stream().filter(id -> !kept.contains(id)).toList();
        if (!removed.isEmpty()) mapper.deleteStaffByIds(reportId, removed, username);
    }

    /** 校验附件引用指向上传目录内真实文件，并以服务器文件大小回写，不信任前端上报的大小。 */
    private static String normalizeAttachments(String attachmentJson)
    {
        if (StringUtils.isBlank(attachmentJson)) return null;
        JSONArray attachments;
        try
        {
            attachments = JSON.parseArray(attachmentJson);
        }
        catch (Exception exception)
        {
            throw new ServiceException("来源附件数据格式不正确");
        }
        if (attachments == null || attachments.isEmpty()) return null;
        if (attachments.size() > ATTACHMENT_MAX_COUNT)
            throw new ServiceException("每份月报最多上传" + ATTACHMENT_MAX_COUNT + "个附件");
        for (int i = 0; i < attachments.size(); i++)
        {
            JSONObject attachment = attachments.getJSONObject(i);
            if (attachment == null) throw new ServiceException("第" + (i + 1) + "个附件数据格式不正确");
            String name = StringUtils.defaultIfBlank(attachment.getString("originalFilename"), attachment.getString("name"));
            if (!ATTACHMENT_EXTENSIONS.contains(StringUtils.lowerCase(FilenameUtils.getExtension(name))))
                throw new ServiceException("附件[" + StringUtils.defaultIfBlank(name, "未命名") + "]类型不支持");
            attachment.put("size", attachmentSize(attachment.getString("fileName"), name));
        }
        return attachments.toJSONString();
    }

    private static long attachmentSize(String fileName, String displayName)
    {
        if (StringUtils.isBlank(fileName)) throw new ServiceException("附件[" + displayName + "]缺少服务器文件引用");
        String relative = StringUtils.defaultString(FileUtils.stripPrefix(fileName)).replace('\\', '/');
        while (relative.startsWith("/")) relative = relative.substring(1);
        Path profileRoot = Paths.get(LiangYuConfig.getProfile()).toAbsolutePath().normalize();
        Path uploadRoot = Paths.get(LiangYuConfig.getUploadPath()).toAbsolutePath().normalize();
        Path path = profileRoot.resolve(relative.replace("/", File.separator)).normalize();
        if (!path.startsWith(uploadRoot) || !Files.isRegularFile(path))
            throw new ServiceException("附件[" + displayName + "]服务器文件不存在或路径非法");
        try
        {
            return Files.size(path);
        }
        catch (Exception exception)
        {
            throw new ServiceException("附件[" + displayName + "]服务器文件无法读取");
        }
    }

    /** 方便导出层组装展示用人员合计，空值不按 0 计（任一行未填写时合计为空）。 */
    public static Integer completeSum(List<Integer> values)
    {
        int total = 0;
        for (Integer value : values)
        {
            if (value == null) return null;
            total += value;
        }
        return total;
    }

    /** 人员行合计：[常驻, 临时, 月末合计, 本月新增]；任一行未填写或无行时对应项为空。 */
    public static Integer[] staffTotals(List<SfMonthlyReportStaff> rows)
    {
        if (rows == null || rows.isEmpty()) return new Integer[] { null, null, null, null };
        List<Integer> resident = new ArrayList<>();
        List<Integer> temporary = new ArrayList<>();
        List<Integer> added = new ArrayList<>();
        rows.forEach(row -> {
            resident.add(row.getResidentCount());
            temporary.add(row.getTemporaryCount());
            added.add(row.getAddedCount());
        });
        Integer residentSum = completeSum(resident);
        Integer temporarySum = completeSum(temporary);
        Integer total = residentSum == null || temporarySum == null ? null : residentSum + temporarySum;
        return new Integer[] { residentSum, temporarySum, total, completeSum(added) };
    }
}
