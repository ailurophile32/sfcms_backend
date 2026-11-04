package com.liangyu.system.service.impl;

import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.utils.WorkflowNodeActions;
import com.liangyu.system.utils.QualityReleasePackingList;

import com.liangyu.common.utils.poi.CurrentViewExcelExporter.Column;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.system.domain.vo.SfQualityMonitorReleaseCurrentViewExportRequest;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import java.io.ByteArrayInputStream;
import java.util.HashSet;
import java.util.Set;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.liangyu.system.domain.SfQualityMonitorRelease;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.utils.WorkflowHistoryRoundSupport;
import com.liangyu.system.utils.WorkflowBusinessFormAudit;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.vo.SfQualityMonitorReleaseExportVo;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.QualityMonitorReleaseStage;
import com.liangyu.system.enums.QualityMonitorReleaseStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import com.liangyu.system.mapper.SfQualityMonitorReleaseMapper;
import com.liangyu.system.service.ISfQualityMonitorReleaseService;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysWorkflowConfigService;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** 质量监装放行实现：按节点校验业务表单，并将流转委托通用流程服务。 */
@Service
public class SfQualityMonitorReleaseServiceImpl implements ISfQualityMonitorReleaseService
{
    @Autowired
    private QualityReleaseOwnerPolicy qualityReleaseOwnerPolicy;
    @Autowired
    private SfSupervisionAgreementMapper agreementMapper;

    /** 精确匹配未删除台账；历史重复数据必须明确报错，不能随意带出其中一条。 */
    @Override
    public JSONObject selectAgreementFields(String jobNo)
    {
        String normalized = QualityReleasePackingList.jobNo(jobNo);
        if (normalized.length() > 100) throw new ServiceException("工号长度不能超过100个字符");
        JSONObject fields = JSONObject.of("projectName", "", "contractNo", "", "purchasePackageNo", "");
        if (normalized.isEmpty()) return fields;
        List<SfSupervisionAgreement> rows = agreementMapper.selectSupervisionAgreementsByJobNo(normalized);
        if (rows.size() > 1) throw new ServiceException("工号匹配到多条监造协议台账，请先核对台账数据");
        if (!rows.isEmpty())
        {
            SfSupervisionAgreement agreement = rows.get(0);
            fields.put("projectName", trim(agreement.getProjectName()));
            fields.put("contractNo", trim(agreement.getContractNo()));
            fields.put("purchasePackageNo", trim(agreement.getPurchasePackageNo()));
        }
        return fields;
    }

    @Override
    public JSONObject parsePackingList(MultipartFile file)
    {
        return QualityReleasePackingList.upload(file);
    }

    /** 初始化只写明细和解析事实，既不提交任务，也不覆盖已初始化的用户编辑。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease initializePackingList(Long releaseId, String operName, Long userId)
    {
        SfQualityMonitorRelease current = requireLockedExisting(releaseId);
        requireCanOperate(current, userId, "解析装箱明细");
        if (isFinished(current) || !SECTION_EXTERNAL_FILES.equals(currentSectionKey(current)))
            throw new ServiceException("仅当前质量放行节点办理人可解析装箱明细");
        JSONObject form = readForm(current.getFormJson());
        JSONObject before = WorkflowBusinessFormAudit.capture(current);
        if (QualityReleasePackingList.initialize(formData(form)))
        {
            current.setFormJson(form.toJSONString());
            current.setUpdateBy(operName);
            if (releaseMapper.updateQualityMonitorRelease(current) <= 0) throw new ServiceException("装箱明细保存失败");
            recordFormChange(before, current, userId, operName, "解析装箱明细");
        }
        return selectQualityMonitorReleaseById(releaseId, userId);
    }

    @Override
    public void exportPackingRowPhotos(Long releaseId, String rowId, List<String> uids, HttpServletResponse response)
    {
        SfQualityMonitorRelease release = requireExisting(releaseId);
        JSONArray rows = arrayField(formData(readForm(release.getFormJson())), "packingListRows");
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            if (rowId.equals(row.getString("rowId")))
            {
                exportPhotoCollection(release, arrayField(row, "photos"), uids, response, "装箱明细照片");
                return;
            }
        }
        throw new ServiceException("装箱明细行不存在或尚未暂存");
    }

    /** 导出前完整校验范围和文件，避免将业务错误作为损坏的 ZIP 下载。 */
    @Override
    public void exportLogisticsPhotos(Long releaseId, List<String> uids, HttpServletResponse response)
    {
        SfQualityMonitorRelease release = requireExisting(releaseId);
        JSONArray photos = arrayField(formData(readForm(release.getFormJson())), "logisticsPhotos");
        exportPhotoCollection(release, photos, uids, response, "物流发起照片");
    }

    /** 照片墙共用同一导出实现，范围始终来自服务端业务关联。 */
    private void exportPhotoCollection(SfQualityMonitorRelease release, JSONArray photos, List<String> uids,
            HttpServletResponse response, String label)
    {
        Set<String> selected = uids == null ? null : new HashSet<>(uids);
        if (selected != null && (selected.isEmpty() || selected.contains(null) || selected.contains("")))
            throw new ServiceException("请先选择需要导出的照片");
        List<java.nio.file.Path> files = new ArrayList<>();
        List<String> names = new ArrayList<>();
        Set<String> entryNames = new HashSet<>();
        try
        {
            for (int i = 0; i < photos.size(); i++)
            {
                JSONObject photo = photos.getJSONObject(i);
                if (selected != null && !selected.remove(photo.getString("uid"))) continue;
                java.nio.file.Path path = com.liangyu.common.utils.file.PhotoAttachmentUtils.resolve(photo.getString("fileName"));
                String name = safePhotoExportName(photo.getString("name"));
                String unique = name;
                int suffix = 2;
                while (!entryNames.add(unique.toLowerCase(Locale.ROOT)))
                {
                    int dot = name.lastIndexOf('.');
                    unique = dot > 0 ? name.substring(0, dot) + "_" + suffix++ + name.substring(dot)
                            : name + "_" + suffix++;
                }
                files.add(path);
                names.add(unique);
            }
            if (selected != null && !selected.isEmpty()) throw new ServiceException("所选照片已变更，请刷新后重试");
            if (files.isEmpty()) throw new ServiceException("暂无可导出的现场照片");
            response.setContentType("application/zip");
            com.liangyu.common.utils.file.FileUtils.setAttachmentResponseHeader(response,
                    safePhotoExportName(release.getReleaseNo()) + "_" + label + "_" + DateUtils.dateTimeNow("yyyyMMdd") + ".zip");
            try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(response.getOutputStream(),
                    java.nio.charset.StandardCharsets.UTF_8))
            {
                for (int i = 0; i < files.size(); i++)
                {
                    zip.putNextEntry(new java.util.zip.ZipEntry(names.get(i)));
                    java.nio.file.Files.copy(files.get(i), zip);
                    zip.closeEntry();
                }
            }
        }
        catch (java.io.IOException exception)
        {
            throw new ServiceException("照片打包失败，请重试：" + exception.getMessage());
        }
    }

    /** ZIP 条目保留中文原名，同时移除目录和控制字符。 */
    private String safePhotoExportName(String value)
    {
        String name = trim(value).replaceAll("[\\\\/\\p{Cntrl}:*?\"<>|]", "_");
        return name.isEmpty() || ".".equals(name) || "..".equals(name) ? "现场照片" : name;
    }

    /** 只在照片发生变化时校验真实资源；后续节点不得篡改物流照片。 */
    private String normalizeLogisticsPhotos(SfQualityMonitorRelease old, String incomingJson)
    {
        JSONObject incoming = readForm(incomingJson);
        JSONObject data = formData(incoming);
        JSONArray previous = old == null ? new JSONArray() : arrayField(formData(readForm(old.getFormJson())), "logisticsPhotos");
        // 旧客户端没有新字段时保留服务器照片；显式传 [] 才表示移除全部。
        if (old != null && !data.containsKey("logisticsPhotos"))
        {
            if (!previous.isEmpty()) data.put("logisticsPhotos", previous);
            return incoming.toJSONString();
        }
        JSONArray photos = arrayField(data, "logisticsPhotos");
        if (photos.equals(previous)) return incoming.toJSONString();
        if (old != null && old.getWorkflowInstanceId() != null
                && !SECTION_LOGISTICS_BASIC.equals(currentSectionKey(old)))
            throw new ServiceException("仅物流发起节点可修改现场照片");
        validatePhotoReferences(photos);
        data.put("logisticsPhotos", photos);
        return incoming.toJSONString();
    }

    /** 行照片与现场照片采用相同的原件/缩略图配对规则。 */
    private void validatePhotoReferences(JSONArray photos)
    {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < photos.size(); i++)
        {
            JSONObject photo = photos.getJSONObject(i);
            if (photo == null || trim(photo.getString("uid")).isEmpty() || !ids.add(photo.getString("uid")))
                throw new ServiceException("现场照片标识不合法或重复");
            try
            {
                java.nio.file.Path original = com.liangyu.common.utils.file.PhotoAttachmentUtils.resolve(photo.getString("fileName"));
                java.nio.file.Path thumbnail = com.liangyu.common.utils.file.PhotoAttachmentUtils.resolve(photo.getString("thumbnailFileName"));
                if (!original.getParent().equals(thumbnail.getParent())
                        || !original.getParent().getFileName().toString().equals(photo.getString("uid")))
                    throw new ServiceException("现场照片与缩略图不匹配");
                photo.put("name", original.getFileName().toString());
                photo.put("originalFilename", original.getFileName().toString());
            }
            catch (java.io.IOException exception) { throw new ServiceException("现场照片文件无法读取"); }
        }
    }

    /** 只接受已初始化版本的明细，保留旧客户端未传字段的兼容行为。 */
    private void applyPackingRows(JSONObject data, JSONObject requested)
    {
        if (!requested.containsKey("packingListRows")) return;
        JSONObject file = data.getJSONObject("packingListFile");
        if (file != null && !java.util.Objects.equals(file.getString("uid"), data.getString("packingListInitializedFileUid")))
            throw new ServiceException("请先完成装箱明细初始化后再保存");
        if (!java.util.Objects.equals(data.getString("packingListInitializedFileUid"),
                requested.getString("packingListInitializedFileUid")))
            throw new ServiceException("装箱明细来源已变化，请刷新后重试");
        Object value = requested.get("packingListRows");
        if (!(value instanceof JSONArray rows) || rows.size() > 5000)
            throw new ServiceException("装箱明细格式不正确或超过5000行");
        Set<String> ids = new HashSet<>();
        JSONArray clean = new JSONArray();
        JSONArray oldRows = arrayField(data, "packingListRows");
        Map<String, JSONArray> oldPhotos = new java.util.HashMap<>();
        for (int i = 0; i < oldRows.size(); i++)
            oldPhotos.put(oldRows.getJSONObject(i).getString("rowId"), arrayField(oldRows.getJSONObject(i), "photos"));
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            String id = row == null ? null : row.getString("rowId");
            if (id == null || !id.matches("[a-zA-Z0-9-]{1,64}") || !ids.add(id))
                throw new ServiceException("装箱明细行标识不合法或重复");
            JSONObject item = new JSONObject();
            item.put("rowId", id);
            for (String key : QualityReleasePackingList.ROW_FIELDS)
            {
                Object field = row.get(key);
                if (field != null && !(field instanceof String)) throw new ServiceException("装箱明细字段必须是文本");
                String text = field == null ? "" : field.toString();
                if (text.length() > 500) throw new ServiceException("装箱明细第" + (i + 1) + "行字段长度不能超过500个字符");
                item.put(key, text);
            }
            JSONArray photos = row.containsKey("photos") ? arrayField(row, "photos") : oldPhotos.getOrDefault(id, new JSONArray());
            if (row.containsKey("photos") && !(row.get("photos") instanceof JSONArray))
                throw new ServiceException("装箱明细照片格式不正确");
            if (!photos.equals(oldPhotos.get(id))) validatePhotoReferences(photos);
            item.put("photos", photos);
            clean.add(item);
        }
        data.put("packingListRows", clean);
    }

    @org.springframework.beans.factory.annotation.Autowired
    private SelectedCurrentViewExportSupport currentViewExport;

    /** 使用现有列表查询与显式列白名单导出，范围固定为请求中的记录ID。 */
    @Override
    public void exportCurrentView(HttpServletResponse response, SfQualityMonitorReleaseCurrentViewExportRequest request)
    {
        request.assertNoUnknownFields();
        List<Long> ids = currentViewExport.requireIds(request.getReleaseIds());
        List<Column<SfQualityMonitorRelease>> columns = currentViewExport.columns(request.getView(), "plan-quality-monitor-release", List.of(
            new Column<SfQualityMonitorRelease>("releaseNo", "单据编号", 160, SfQualityMonitorRelease::getReleaseNo),
            new Column<SfQualityMonitorRelease>("projectName", "项目名称", 160, SfQualityMonitorRelease::getProjectName),
            new Column<SfQualityMonitorRelease>("contractNo", "合同号", 160, SfQualityMonitorRelease::getContractNo),
            new Column<SfQualityMonitorRelease>("purchasePackageNo", "采购包号", 160, SfQualityMonitorRelease::getPurchasePackageNo),
            new Column<SfQualityMonitorRelease>("boxNo", "箱号", 160, SfQualityMonitorRelease::getBoxNo),
            new Column<SfQualityMonitorRelease>("supplier", "供应商", 160, SfQualityMonitorRelease::getSupplier),
            new Column<SfQualityMonitorRelease>("releaseConclusion", "放行结论", 160, row -> releaseConclusionLabel(row.getReleaseConclusion())),
            new Column<SfQualityMonitorRelease>("enableMonitor", "监装放行", 160, row -> yesNoLabel(row.getEnableMonitor())),
            new Column<SfQualityMonitorRelease>("updateTime", "更新时间", 160, row -> { java.util.Date date = row.getUpdateTime() == null ? row.getCreateTime() : row.getUpdateTime(); return date == null ? "" : DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", date); }),
            new Column<SfQualityMonitorRelease>("status", "状态", 160, SfQualityMonitorRelease::getStatusLabel),
            new Column<SfQualityMonitorRelease>("manufacturer", "制造商", 180, SfQualityMonitorRelease::getManufacturer),
            new Column<SfQualityMonitorRelease>("monitorStatus", "监造状态", 140, row -> monitorStatusLabel(row.getMonitorStatus())),
            new Column<SfQualityMonitorRelease>("stage", "流程阶段", 140, row -> stageLabel(row.getStage())),
            new Column<SfQualityMonitorRelease>("initiator", "发起人", 130, SfQualityMonitorRelease::getInitiator),
            new Column<SfQualityMonitorRelease>("currentAssigneeName", "当前办理人", 140, SfQualityMonitorRelease::getCurrentAssigneeName),
            new Column<SfQualityMonitorRelease>("createTime", "创建时间", 180,
                row -> row.getCreateTime() == null ? "" : DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", row.getCreateTime())),
            new Column<SfQualityMonitorRelease>("remark", "备注", 240, SfQualityMonitorRelease::getRemark)));
        SfQualityMonitorRelease query = new SfQualityMonitorRelease();
        query.setReleaseIds(ids.toArray(new Long[0]));
        List<SfQualityMonitorRelease> rows = currentViewExport.orderRows(ids, selectQualityMonitorReleaseList(query), SfQualityMonitorRelease::getReleaseId);
        CurrentViewExcelExporter.export(response, rows, columns, "质量监装放行", "质量监装放行.xlsx");
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.liangyu.system.service.impl.SfImportTemplateService importTemplateService;

    /** 导入模板版本，模板表头或结构变化时提升，文件名随之变为 {业务名}导入模板_v{版本}.xlsx。 */
    private static final int IMPORT_TEMPLATE_VERSION = 1;

    private static final Integer FORM_KEY = BusinessFormKey.QUALITY_RELEASE.code();
    private static final int STATUS_DRAFT = QualityMonitorReleaseStatus.DRAFT.getCode();
    private static final int STATUS_PROCESSING = QualityMonitorReleaseStatus.PROCESSING.getCode();
    private static final int STATUS_QUALITY_CLOSED = QualityMonitorReleaseStatus.QUALITY_CLOSED.getCode();
    private static final int STATUS_MONITORING = QualityMonitorReleaseStatus.MONITOR_PROCESSING.getCode();
    private static final int STATUS_MONITOR_CLOSED = QualityMonitorReleaseStatus.MONITOR_CLOSED.getCode();
    private static final int STATUS_TERMINATED = QualityMonitorReleaseStatus.TERMINATED.getCode();
    private static final int STAGE_LOGISTICS_START = QualityMonitorReleaseStage.LOGISTICS_START.getCode();
    private static final int STAGE_COMPLETED = QualityMonitorReleaseStage.COMPLETED.getCode();
    private static final int STAGE_MONITOR_PREPARATION = QualityMonitorReleaseStage.MONITOR_PREPARATION.getCode();
    private static final int STAGE_APPROVAL_CONFIRM = QualityMonitorReleaseStage.APPROVAL_CONFIRM.getCode();
    private static final String NODE_APPROVAL_RELEASE = "APPROVAL_RELEASE";
    private static final String NODE_APPROVAL_CONFIRM = "APPROVAL_CONFIRM";
    private static final String NODE_MONITOR_APPROVAL_RELEASE = "MONITOR_APPROVAL_RELEASE";
    private static final String NODE_MONITOR_APPROVAL_CONFIRM = "MONITOR_APPROVAL_CONFIRM";
    private static final String FIELD_PM_RELEASE_FILES = "pmReleaseFiles";
    private static final String FIELD_MONITOR_CONFIRMATION_FILES = "monitorConfirmationFiles";
    private static final String SECTION_LOGISTICS_BASIC = "logistics_basic";
    private static final String SECTION_PREP_FILES = "prep_files";
    private static final String SECTION_EXTERNAL_FILES = "external_files";
    private static final String SECTION_MONITOR_PREPARATION = "monitor_preparation";
    private static final String SECTION_MONITOR_RETURN = "monitor_return";

    @Autowired
    private SfQualityMonitorReleaseMapper releaseMapper;

    @Autowired
    private ISysWorkflowConfigService workflowConfigService;

    @Autowired
    private SysWorkflowConfigMapper workflowConfigMapper;

    @Autowired
    private ISysFormCodeService formCodeService;

    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Override
    public List<SfQualityMonitorRelease> selectQualityMonitorReleaseList(SfQualityMonitorRelease release)
    {
        normalizeQuery(release);
        List<SfQualityMonitorRelease> rows = releaseMapper.selectQualityMonitorReleaseList(release);
        rows.forEach(row -> row.setStatusLabel(workflowBusinessStatusLabel(row)));
        workflowInstanceService.fillWorkflowListPermissions(FORM_KEY, rows, SecurityUtils.getUserId(),
                SfQualityMonitorRelease::getWorkflowInstanceId, this::isFinished, SfQualityMonitorRelease::setCanOperate);
        return rows;
    }

    @Override
    public List<SfQualityMonitorReleaseExportVo> selectQualityMonitorReleaseExportList(SfQualityMonitorRelease release)
    {
        List<SfQualityMonitorReleaseExportVo> rows = new ArrayList<>();
        for (SfQualityMonitorRelease item : selectQualityMonitorReleaseList(release))
        {
            SfQualityMonitorReleaseExportVo row = new SfQualityMonitorReleaseExportVo();
            row.setReleaseNo(item.getReleaseNo());
            row.setProjectName(item.getProjectName());
            row.setContractNo(item.getContractNo());
            row.setPurchasePackageNo(item.getPurchasePackageNo());
            row.setBoxNo(item.getBoxNo());
            row.setSupplier(item.getSupplier());
            row.setManufacturer(item.getManufacturer());
            row.setInitiator(item.getInitiator());
            row.setReleaseConclusion(releaseConclusionLabel(item.getReleaseConclusion()));
            row.setEnableMonitor(yesNoLabel(item.getEnableMonitor()));
            row.setStatus(item.getStatusLabel());
            row.setUpdateTime(item.getUpdateTime() == null ? item.getCreateTime() : item.getUpdateTime());
            rows.add(row);
        }
        return rows;
    }

    @Override
    public SfQualityMonitorRelease selectQualityMonitorReleaseById(Long releaseId, Long userId)
    {
        SfQualityMonitorRelease release = requireExisting(releaseId);
        if (release.getWorkflowInstanceId() == null) return enrichDetailPermissions(release, userId);
        return workflowInstanceService.withWorkflowReadSnapshot(List.of(release.getWorkflowInstanceId()),
                () -> enrichDetailPermissions(release, userId));
    }

    /** 同次查询补齐流程权限，附件写入只授权当前项目经理填报节点办理人。 */
    private SfQualityMonitorRelease enrichDetailPermissions(SfQualityMonitorRelease release, Long userId)
    {
        enrichWorkflowSummary(release);
        release.setCanOperate(canOperate(release, userId));
        release.setCanUploadNodeAttachment(canUploadNodeAttachment(release, userId));
        release.setCanTerminate(canTerminate(release, userId));
        release.setCanWithdraw(canWithdraw(release, userId));
        return release;
    }

    @Override
    // 历史聚合在本次查询内复用实例读取，保留任务、日志、沟通记录的原有校验。
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public JSONObject selectWorkflowHistory(Long releaseId)
    {
        SfQualityMonitorRelease release = requireExisting(releaseId);
        JSONObject result = new JSONObject();
        JSONArray rounds = new JSONArray();
        result.put("rounds", rounds);
        if (release.getWorkflowInstanceId() == null)
        {
            return result;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(release.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在");
        }
        result.put("instanceStartTime", instance.getCreateTime());
        result.put("instanceEndTime", Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus())
                || Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(instance.getInstanceStatus())
                || Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(instance.getInstanceStatus())
                ? instance.getUpdateTime() : null);
        result.put("logs", workflowInstanceService.selectWorkflowLogsByInstanceId(instance.getInstanceId()));
        result.put("messages", workflowInstanceService.selectWorkflowMessagesByInstanceId(instance.getInstanceId(), null));
        Map<Integer, JSONObject> grouped = new LinkedHashMap<>();
        List<SysWorkflowTask> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                Integer round = task.getNodeRound();
                JSONObject group = grouped.computeIfAbsent(round, key -> workflowRound(task));
                group.getJSONArray("tasks").add(workflowTask(task));
            }
        }
        WorkflowHistoryRoundSupport.applySignModes(grouped.values(), instance, tasks);
        rounds.addAll(grouped.values());
        return result;
    }

    private JSONObject workflowRound(SysWorkflowTask task)
    {
        JSONObject round = new JSONObject();
        round.put("nodeRound", task.getNodeRound());
        round.put("nodeIndex", task.getNodeIndex());
        round.put("nodeCode", task.getNodeCode());
        round.put("nodeName", task.getNodeName());
        round.put("signMode", task.getSignMode());
        round.put("tasks", new JSONArray());
        return round;
    }

    private JSONObject workflowTask(SysWorkflowTask task)
    {
        JSONObject item = new JSONObject();
        item.put("taskId", task.getTaskId());
        item.put("recordType", task.getRecordType());
        item.put("assigneeUserId", task.getAssigneeUserId());
        item.put("assigneeUserName", task.getAssigneeUserName());
        item.put("assigneeRoleId", task.getAssigneeRoleId());
        item.put("assigneeRoleName", task.getAssigneeRoleName());
        item.put("taskStatus", task.getTaskStatus());
        item.put("actionCode", task.getActionCode());
        item.put("opinion", task.getOpinion());
        item.put("toNodeCode", task.getToNodeCode());
        item.put("toNodeName", task.getToNodeName());
        item.put("operateTime", task.getOperateTime());
        item.put("remark", task.getRemark());
        return item;
    }

    @Override
    public JSONObject selectQualityMonitorReleaseOptions(Long userId)
    {
        JSONObject data = new JSONObject();
        data.put("statusOptions", QualityMonitorReleaseStatus.options());
        data.put("terminalStatuses", QualityMonitorReleaseStatus.terminalStatuses());
        data.put("deleteCandidateStatuses", QualityMonitorReleaseStatus.deleteCandidateStatuses());
        data.put("yesNoOptions", optionArray(new Object[][] {
                { "否", 0 },
                { "是", 1 }
        }));
        data.put("monitorStatusOptions", optionArray(new Object[][] {
                { "未开启", 0 },
                { "办理中", 1 },
                { "已关闭", 2 }
        }));
        data.put("releaseConclusionOptions", optionArray(new Object[][] {
                // 保留旧字段的存储值，兼容历史单据、筛选和导入契约。
                { "通过", "合格" },
                { "不通过", "不合格" }
        }));
        data.put("monitorApprovalConclusionOptions", optionArray(new Object[][] {
                { "通过", 1 },
                { "不通过", 0 }
        }));
        JSONArray nodes = new JSONArray();
        boolean workflowEnabled = false;
        try
        {
            nodes = readNodes(workflowInstanceService.ensureEnabledWorkflowSnapshot(FORM_KEY, null).getConfigSnapshot());
            workflowEnabled = true;
        }
        catch (ServiceException ignored)
        {
            // 停用配置仍提供文档结构和筛选选项，不作为流程动作授权事实。
            nodes = readDocumentTemplateNodes();
        }
        data.put("workflowNodes", workflowNodes(nodes, true));
        data.put("stageOptions", stageOptions(nodes));
        data.put("nodeStatusOptions", nodeStatusOptions(nodes));
        data.put("initialCanOperate", workflowEnabled && canStartWorkflow(userId));
        data.put("firstNodeHasAssignees", workflowEnabled && workflowInstanceService.hasFirstNodeAssignees(FORM_KEY));
        return data;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease insertQualityMonitorRelease(SfQualityMonitorRelease release, String operName,
            String initiatorName, Long userId)
    {
        checkBody(release);
        normalize(release);
        // 新草稿只接收物流分区；复制或伪造请求不能预写后续审批、项目经理附件和流程关联。
        JSONObject initialData = formData(readForm(normalizeLogisticsPhotos(null, release.getFormJson())));
        release.setFormJson(JSONObject.of("data", JSONObject.of("logisticsPhotos", arrayField(initialData, "logisticsPhotos"))).toJSONString());
        release.setWorkflowInstanceId(null);
        JSONObject packingForm = readForm(release.getFormJson());
        JSONObject packingData = formData(packingForm);
        JSONObject source = new JSONObject(initialData);
        packingData.remove("packingListFile");
        packingData.remove("packingListParsedJobNo");
        QualityReleasePackingList.resetRows(packingData);
        QualityReleasePackingList.applySource(packingData, source);
        release.setFormJson(packingForm.toJSONString());
        release.setInitiator(resolveInitiatorName(initiatorName, operName));
        if (StringUtils.isEmpty(release.getReleaseNo()))
        {
            release.setReleaseNo(formCodeService.nextCode(FORM_KEY, operName));
        }
        ensureReleaseNoUnique(release);
        release.setStage(STAGE_LOGISTICS_START);
        release.setStatus(STATUS_DRAFT);
        release.setEnableMonitor(0);
        release.setReleaseConclusion(null);
        release.setMonitorStatus(0);
        release.setDelFlag("0");
        release.setCreateBy(operName);
        if (releaseMapper.insertQualityMonitorRelease(release) <= 0)
            throw new ServiceException("质量监装放行未成功写入");
        return selectQualityMonitorReleaseById(release.getReleaseId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateQualityMonitorRelease(SfQualityMonitorRelease release, String operName, Long userId, boolean hasDraftSavePermission)
    {
        checkBody(release);
        SfQualityMonitorRelease old = requireLockedExisting(release.getReleaseId());
        if (isFinished(old))
        {
            throw new ServiceException("质量监装放行已结束，不能修改");
        }
        if (old.getWorkflowInstanceId() != null)
        {
            requireCanOperate(old, userId, "编辑");
        }
        else if (!hasDraftSavePermission)
        {
            throw new ServiceException("当前用户没有草稿编辑权限");
        }
        requireExpectedStage(old, release);
        JSONObject before = old.getWorkflowInstanceId() == null ? null : WorkflowBusinessFormAudit.capture(old);
        applyIncomingNodeFields(old, release);
        normalize(old);
        ensureReleaseNoUnique(old);
        old.setUpdateBy(operName);
        int rows = releaseMapper.updateQualityMonitorRelease(old);
        if (rows > 0 && old.getWorkflowInstanceId() != null) recordFormChange(before,
                requireLockedExisting(old.getReleaseId()), userId, operName, "暂存");
        return rows;
    }

    /** 节点附件先在通用上传接口落文件，再关联当前填报分区；上传不办理流程任务。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease addNodeAttachment(Long releaseId, JSONObject attachment, String operName, Long userId)
    {
        SfQualityMonitorRelease release = requireLockedExisting(releaseId);
        requireNodeAttachmentPermission(release, userId);
        if (attachment == null || trim(attachment.getString("uid")).isEmpty()
                || trim(attachment.getString("fileName")).isEmpty())
        {
            throw new ServiceException("请选择有效附件后重试");
        }
        JSONObject item = new JSONObject();
        for (String key : List.of("uid", "name", "originalFilename", "fileName", "previewFileName", "url", "size", "uploadTime"))
        {
            if (attachment.containsKey(key)) item.put(key, attachment.get(key));
        }
        JSONObject form = readForm(release.getFormJson());
        JSONObject data = formData(form);
        String field = currentNodeAttachmentField(requireWorkflowInstance(release));
        JSONArray files = data.getJSONArray(field);
        if (files == null) files = new JSONArray();
        for (int i = 0; i < files.size(); i++)
        {
            JSONObject old = files.getJSONObject(i);
            if (trim(item.getString("fileName")).equals(trim(old.getString("fileName")))
                    || trim(item.getString("uid")).equals(trim(old.getString("uid"))))
            {
                throw new ServiceException("附件已关联，请刷新后重试");
            }
        }
        files.add(item);
        data.put(field, files);
        release.setFormJson(form.toJSONString());
        release.setUpdateBy(operName);
        if (releaseMapper.updateQualityMonitorRelease(release) <= 0)
        {
            throw new ServiceException("附件关联失败，请重试");
        }
        return selectQualityMonitorReleaseById(releaseId, userId);
    }

    /** 项目经理只能在自己的当前填报节点移除本节点附件。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease removeNodeAttachment(Long releaseId, String uid, String operName, Long userId)
    {
        SfQualityMonitorRelease release = requireLockedExisting(releaseId);
        requireNodeAttachmentPermission(release, userId);
        if (trim(uid).isEmpty()) throw new ServiceException("附件标识不能为空");
        JSONObject form = readForm(release.getFormJson());
        JSONObject data = formData(form);
        String field = currentNodeAttachmentField(requireWorkflowInstance(release));
        JSONArray files = data.getJSONArray(field);
        if (files == null) throw new ServiceException("附件不存在，请刷新后重试");
        JSONArray kept = new JSONArray();
        for (int i = 0; i < files.size(); i++)
        {
            JSONObject item = files.getJSONObject(i);
            if (!trim(uid).equals(trim(item.getString("uid")))) kept.add(item);
        }
        if (kept.size() == files.size()) throw new ServiceException("附件不存在，请刷新后重试");
        data.put(field, kept);
        release.setFormJson(form.toJSONString());
        release.setUpdateBy(operName);
        if (releaseMapper.updateQualityMonitorRelease(release) <= 0)
        {
            throw new ServiceException("附件移除失败，请重试");
        }
        return selectQualityMonitorReleaseById(releaseId, userId);
    }

    @Override
    public SfQualityMonitorRelease copyQualityMonitorRelease(Long releaseId, String operName, String initiatorName,
            Long userId)
    {
        // 只准备前端可编辑草稿，不生成编号、不写库、不产生流程或审计痕迹。
        SfQualityMonitorRelease old = requireExisting(releaseId);
        SfQualityMonitorRelease copy = new SfQualityMonitorRelease();
        copyBusinessFields(copy, old);
        copy.setReleaseNo(null);
        copy.setReleaseConclusion(null);
        copy.setEnableMonitor(0);
        copy.setMonitorStatus(0);
        copy.setFormJson(stripWorkflowData(old.getFormJson()));
        copy.setAttachmentJson(old.getAttachmentJson());
        copy.setRemark(old.getRemark());
        copy.setInitiator(resolveInitiatorName(initiatorName, operName));
        return copy;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease submitQualityMonitorRelease(Long releaseId, SfQualityMonitorRelease incoming,
            String operName, String operatorDisplayName, Long userId, boolean hasDraftSubmitPermission)
    {
        String workflowOpinion = incoming == null ? null : incoming.getWorkflowOpinion();
        List<Long> additionalTargetAssigneeIds = incoming == null ? null : incoming.getAdditionalTargetAssigneeIds();
        // 首次发起必须在业务行锁之前锁定台账，避免与台账保存同步交叉等待。
        String lockedJobNo = qualityReleaseOwnerPolicy.lockBeforeSubmit(requireExisting(releaseId), incoming);
        SfQualityMonitorRelease locked = requireLockedExisting(releaseId);
        String requestedForm = incoming != null && incoming.getFormJson() != null ? incoming.getFormJson() : locked.getFormJson();
        if (lockedJobNo != null && !lockedJobNo.equals(QualityReleaseOwnerPolicy.jobNo(requestedForm)))
            throw new ServiceException("工号已被其他操作修改，请刷新后重新发起");
        // 仍按原节点逐项校验附件、审核结论和办理人；流程同步落库后才写回最终业务状态。
        SfQualityMonitorRelease updated = workflowInstanceService.withLockedWorkflowInstance(FORM_KEY,
                locked.getWorkflowInstanceId(), userId, () -> {
            SfQualityMonitorRelease current = locked;
            requireExpectedStage(current, incoming);
            requireCanOperate(current, userId, "提交/审批", hasDraftSubmitPermission);
            current = saveIncoming(current, incoming, operName, userId, "提交");
            String nodeCode = currentNodeCode(current);
            String sectionKey = currentSectionKey(current);
            if (SECTION_LOGISTICS_BASIC.equals(sectionKey))
            {
                validateLogisticsStart(current);
                SysWorkflowInstance instance = current.getWorkflowInstanceId() == null
                        ? workflowInstanceService.startWorkflowInstance(FORM_KEY, current.getReleaseId(), current.getReleaseNo(), operName)
                        : requireWorkflowInstance(current);
                instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(),
                        instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex(), "submit",
                        userId, operName, workflowOpinion, operName, additionalTargetAssigneeIds);
                applyWorkflow(current, instance);
            }
            else if (SECTION_PREP_FILES.equals(sectionKey))
            {
                validateArrayField(current, "prepFiles", "放行准备资料必须上传");
                advanceCurrentNode(current, userId, operName, workflowOpinion, additionalTargetAssigneeIds);
            }
            else if (SECTION_EXTERNAL_FILES.equals(sectionKey))
            {
                validateArrayField(current, "externalReturnFiles", "现场执行回传文档必须上传");
                stampExternalOperator(current, operatorDisplayName);
                advanceCurrentNode(current, userId, operName, workflowOpinion, additionalTargetAssigneeIds);
            }
            else if (NODE_APPROVAL_RELEASE.equals(nodeCode) || NODE_MONITOR_APPROVAL_RELEASE.equals(nodeCode))
            {
                // 项目经理必须提交填报节点，但附件选填且不要求审批意见。
                advanceCurrentNode(current, userId, operName, workflowOpinion, additionalTargetAssigneeIds);
            }
            else if (NODE_APPROVAL_CONFIRM.equals(nodeCode))
            {
                validateSupervisorApproval(current, workflowOpinion);
                advanceCurrentNode(current, userId, operName, workflowOpinion, additionalTargetAssigneeIds);
            }
            else if (SECTION_MONITOR_PREPARATION.equals(sectionKey))
            {
                validateArrayField(current, "monitorPreparationFiles", "监装准备表单必须上传");
                advanceCurrentNode(current, userId, operName, workflowOpinion, additionalTargetAssigneeIds);
            }
            else if (SECTION_MONITOR_RETURN.equals(sectionKey))
            {
                validateArrayField(current, "monitorReturnFiles", "回传表单必须上传");
                // 只在回传节点提交时要求结论，暂存不受影响。
                requireText(formData(readForm(current.getFormJson())).getString("monitorConclusion"), "装箱监装结论不能为空");
                advanceCurrentNode(current, userId, operName, workflowOpinion, additionalTargetAssigneeIds);
            }
            else if (NODE_MONITOR_APPROVAL_CONFIRM.equals(nodeCode))
            {
                if (formData(readForm(current.getFormJson())).getInteger("monitorApprovalConclusion") == null)
                    throw new ServiceException("结论不能为空");
                validateApprovalOpinion(current, workflowOpinion);
                advanceCurrentNode(current, userId, operName, workflowOpinion, additionalTargetAssigneeIds);
            }
            else
            {
                throw new ServiceException("质量监装放行已结束，不能重复提交");
            }
            current.setUpdateBy(operName);
            return current;
        });
        releaseMapper.updateQualityMonitorRelease(updated);
        return selectQualityMonitorReleaseById(updated.getReleaseId(), userId);
    }

    @Override
    public JSONObject previewQualityMonitorReleaseSubmit(Long releaseId, Long userId, boolean hasDraftSubmitPermission,
            Integer enableMonitor)
    {
        SfQualityMonitorRelease current = requireExisting(releaseId);
        if (isFinished(current))
        {
            throw new ServiceException("质量监装放行已结束，不能继续办理");
        }
        requireCanOperate(current, userId, "提交/审批", hasDraftSubmitPermission);
        requireMonitorChoiceUnlocked(current, enableMonitor == null ? current.getEnableMonitor() : enableMonitor);
        if (enableMonitor != null && !enableMonitor.equals(current.getEnableMonitor())
                && !NODE_APPROVAL_CONFIRM.equals(currentNodeCode(current)))
            throw new ServiceException("仅审批确认节点可修改开启监装放行");
        SysWorkflowInstance instance = current.getWorkflowInstanceId() == null ? null : requireWorkflowInstance(current);
        Integer directEndIndex = instance != null && instance.getCurrentNodeIndex() == STAGE_APPROVAL_CONFIRM - 1
                && !Integer.valueOf(1).equals(enableMonitor == null ? current.getEnableMonitor() : enableMonitor)
                ? STAGE_COMPLETED - 1 : null;
        return workflowInstanceService.previewSubmit(FORM_KEY, current.getReleaseId(), userId, directEndIndex);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease rejectQualityMonitorRelease(Long releaseId, SfQualityMonitorRelease incoming,
            String operName, Long userId)
    {
        String workflowOpinion = incoming == null ? null : incoming.getWorkflowOpinion();
        SfQualityMonitorRelease current = requireLockedExisting(releaseId);
        requireExpectedStage(current, incoming);
        requireCanOperate(current, userId, "退回");
        current = saveIncoming(current, incoming, operName, userId, "退回");
        SysWorkflowInstance active = requireWorkflowInstance(current);
        SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(
                active.getInstanceId(), active.getCurrentNodeIndex(), active.getCurrentNodeIndex() - 1,
                "reject", userId, operName, workflowOpinion, operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        releaseMapper.updateQualityMonitorRelease(current);
        return selectQualityMonitorReleaseById(current.getReleaseId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease rollbackQualityMonitorRelease(Long releaseId, SfQualityMonitorRelease incoming,
            String operName, Long userId)
    {
        String workflowOpinion = incoming == null ? null : incoming.getWorkflowOpinion();
        SfQualityMonitorRelease current = requireLockedExisting(releaseId);
        requireExpectedStage(current, incoming);
        SysWorkflowInstance active = requireWorkflowInstance(current);
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(active.getInstanceStatus()))
        {
            SysWorkflowInstance reopened = workflowInstanceService.reopenCompletedQualityRelease(active.getInstanceId(),
                    userId, operName, workflowOpinion, operName);
            applyWorkflow(current, reopened);
            current.setUpdateBy(operName);
            releaseMapper.updateQualityMonitorRelease(current);
            return selectQualityMonitorReleaseById(current.getReleaseId(), userId);
        }
        requireCanOperate(current, userId, "回退");
        current = saveIncoming(current, incoming, operName, userId, "回退");
        active = requireWorkflowInstance(current);
        SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(
                active.getInstanceId(), active.getCurrentNodeIndex(), incoming == null ? null : incoming.getRollbackTargetNodeCode(),
                userId, operName, workflowOpinion, operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        releaseMapper.updateQualityMonitorRelease(current);
        return selectQualityMonitorReleaseById(current.getReleaseId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease withdrawQualityMonitorRelease(Long releaseId, SfQualityMonitorRelease incoming,
            String operName, Long userId)
    {
        SfQualityMonitorRelease current = requireLockedExisting(releaseId);
        requireExpectedStage(current, incoming);
        SysWorkflowInstance instance = workflowInstanceService.withdrawWorkflowInstance(
                requireInstanceId(current), userId, operName, operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        releaseMapper.updateQualityMonitorRelease(current);
        return selectQualityMonitorReleaseById(current.getReleaseId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfQualityMonitorRelease terminateQualityMonitorRelease(Long releaseId, SfQualityMonitorRelease incoming,
            String operName, Long userId)
    {
        String reason = incoming == null ? null : incoming.getWorkflowOpinion();
        SfQualityMonitorRelease current = requireLockedExisting(releaseId);
        if (current.getWorkflowInstanceId() == null)
        {
            throw new ServiceException("流程实例不存在，不能终止");
        }
        if (isFinished(current))
        {
            throw new ServiceException("质量监装放行已结束，不能终止");
        }
        workflowInstanceService.terminateWorkflowInstance(current.getWorkflowInstanceId(), userId, operName, reason, operName);
        current.setStatus(STATUS_TERMINATED);
        current.setUpdateBy(operName);
        releaseMapper.updateQualityMonitorRelease(current);
        return selectQualityMonitorReleaseById(current.getReleaseId(), userId);
    }

    /** 全文件校验后在独立事务内创建草稿，失败返回原工作簿错误标注且业务零写入。 */
    @Override
    public JSONObject importQualityMonitorReleaseDrafts(MultipartFile file, String operName, Long userId)
    {
        if (file == null || file.isEmpty()) throw new ServiceException("请选择要导入的文件");
        JSONObject result = new JSONObject();
        result.put("total", 0);
        result.put("success", 0);
        JSONArray errors = new JSONArray();
        result.put("errors", errors);
        byte[] bytes = null;
        List<ErrorDetail> details = new ArrayList<>();
        try
        {
            bytes = file.getBytes();
            ExcelUtil<SfQualityMonitorReleaseExportVo> util = new ExcelUtil<>(SfQualityMonitorReleaseExportVo.class);
            List<SfQualityMonitorReleaseExportVo> rows = util.importExcel(new ByteArrayInputStream(bytes));
            result.put("total", rows.size());
            if (rows.isEmpty()) throw new ServiceException("文件中没有可导入的数据");
            List<SfQualityMonitorRelease> drafts = new ArrayList<>();
            Set<String> releaseNos = new HashSet<>();
            for (int i = 0; i < rows.size(); i++)
            {
                try
                {
                    SfQualityMonitorRelease draft = fromImportRow(rows.get(i));
                    normalize(draft);
                    validateBasicFields(draft);
                    ensureReleaseNoUnique(draft);
                    if (draft.getReleaseNo() != null && !releaseNos.add(draft.getReleaseNo()))
                        throw new ServiceException("文件内单据编号重复");
                    drafts.add(draft);
                }
                catch (ServiceException e)
                {
                    int rowNumber = util.getImportedRowNumbers().get(i);
                    errors.add(Map.of("sheetName", util.getImportedSheetName(), "rowNumber", rowNumber, "message", e.getMessage()));
                    details.add(new ErrorDetail(util.getImportedSheetName(), rowNumber, null, e.getMessage()));
                }
            }
            result.put("errorRowCount", errors.size());
            if (errors.isEmpty())
            {
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    for (SfQualityMonitorRelease draft : drafts)
                        insertQualityMonitorRelease(draft, operName, draft.getInitiator(), userId);
                });
                result.put("success", drafts.size());
                result.put("failed", 0);
                return result;
            }
        }
        catch (Exception e)
        {
            String reason = e instanceof ServiceException || e instanceof com.liangyu.common.exception.UtilException
                ? e.getMessage() : "写入失败，本批业务数据已回滚，请重新导入完整文件";
            errors.add(Map.of("message", reason));
            details.add(new ErrorDetail(null, null, null, reason));
        }
        int total = result.getIntValue("total");
        result.put("failed", true);
        result.put("failedCount", total);
        result.put("errorCount", errors.size());
        result.put("message", "导入失败，本批业务数据均未导入，请按错误标注修正后重新导入完整文件");
        try
        {
            result.put("errorFileName", ExcelImportErrorFileUtils.markAndSaveDetails(bytes, file.getOriginalFilename(),
                new ImportSummary(total, 0, total, 0, null), details));
            result.put("errorWorkbookMode", details.stream().anyMatch(item -> item.rowNumber() != null) ? "row_marked" : "file_summary");
        }
        catch (Exception e)
        {
            result.put("errorWorkbookMode", "unavailable");
            result.put("message", errors.isEmpty() ? "文件无法解析，请检查后重新导入" : errors.get(0).toString());
        }
        return result;
    }
    @Override
    public void writeImportTemplate(HttpServletResponse response)
    {
        ExcelUtil<SfQualityMonitorReleaseExportVo> util = new ExcelUtil<>(SfQualityMonitorReleaseExportVo.class);
        util.importTemplateExcel(response, "质量监装放行", "质量监装放行", IMPORT_TEMPLATE_VERSION, workbook -> importTemplateService.decorate(workbook, "release"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteQualityMonitorReleaseByIds(Long[] releaseIds)
    {
        if (releaseIds == null || releaseIds.length == 0)
        {
            throw new ServiceException("请选择要删除的质量监装放行单");
        }
        List<Long> draftWorkflowInstanceIds = new ArrayList<>();
        for (Long releaseId : releaseIds)
        {
            requireDeletableQualityMonitorRelease(requireLockedExisting(releaseId), draftWorkflowInstanceIds);
        }
        deleteDraftWorkflowInstances(draftWorkflowInstanceIds);
        return releaseMapper.deleteQualityMonitorReleaseByIds(releaseIds);
    }

    private void advanceCurrentNode(SfQualityMonitorRelease current, Long userId, String operName, String workflowOpinion,
            List<Long> additionalTargetAssigneeIds)
    {
        SysWorkflowInstance active = requireWorkflowInstance(current);
        Integer directEndIndex = active.getCurrentNodeIndex() != null
                && active.getCurrentNodeIndex() == STAGE_APPROVAL_CONFIRM - 1 && !isMonitorEnabled(current)
                ? STAGE_COMPLETED - 1 : null;
        SysWorkflowInstance instance = workflowInstanceService.advanceWorkflowInstance(
                active.getInstanceId(), active.getCurrentNodeIndex(), "submit", userId, operName, workflowOpinion, operName,
                additionalTargetAssigneeIds, directEndIndex);
        applyWorkflow(current, instance);
    }

    private void applyWorkflow(SfQualityMonitorRelease release, SysWorkflowInstance instance)
    {
        release.setWorkflowInstanceId(instance.getInstanceId());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int stage = index + 1;
        release.setStage(stage);
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus())
                || isWorkflowEndNode(nodes, index))
        {
            release.setStage(STAGE_COMPLETED);
            if (isMonitorEnabled(release))
            {
                release.setStatus(STATUS_MONITOR_CLOSED);
                release.setMonitorStatus(2);
            }
            else
            {
                release.setStatus(STATUS_QUALITY_CLOSED);
                release.setMonitorStatus(0);
            }
        }
        else if (stage <= STAGE_LOGISTICS_START)
        {
            release.setStatus(STATUS_DRAFT);
        }
        else
        {
            release.setStatus(stage >= STAGE_MONITOR_PREPARATION ? STATUS_MONITORING : STATUS_PROCESSING);
            if (isMonitorEnabled(release) && (stage >= STAGE_MONITOR_PREPARATION
                    || release.getMonitorStatus() != null && release.getMonitorStatus() > 0))
            {
                release.setMonitorStatus(1);
            }
        }
    }

    private void enrichWorkflowSummary(SfQualityMonitorRelease release)
    {
        release.setJobNoLocked(release.getSupervisionAgreementId() != null);
        if (release.getSupervisionAgreementId() != null && release.getWorkflowInstanceId() != null)
        {
            var ownerInstance = workflowInstanceService.selectWorkflowInstanceById(release.getWorkflowInstanceId());
            var ownerSnapshot = qualityReleaseOwnerPolicy.snapshot(ownerInstance);
            if (ownerSnapshot != null && Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(ownerInstance.getInstanceStatus())
                    && qualityReleaseOwnerPolicy.effectiveAssignees(ownerSnapshot).isEmpty())
                release.setWorkflowBlockReason(qualityReleaseOwnerPolicy.emptyReason(ownerSnapshot));
        }
        if (release.getWorkflowInstanceId() == null)
        {
            JSONArray nodes = readEnabledNodesOrEmpty();
            release.setWorkflowNodes(workflowNodes(nodes, true));
            enrichWorkflowButtons(release, nodes, 0);
            release.setCanWithdraw(false);
            release.setCompletedAssigneeCount(0);
            release.setTotalAssigneeCount(0);
            return;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(release.getWorkflowInstanceId());
        if (instance == null)
        {
            return;
        }
        release.setCurrentNodeCode(instance.getCurrentNodeCode());
        release.setCurrentNodeName(instance.getCurrentNodeName());
        release.setCurrentNodeType(instance.getCurrentNodeType());
        release.setCurrentAssigneeName(instance.getCurrentAssigneeName());
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        release.setWorkflowNodes(workflowNodes(nodes, false));
        int nodeIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        enrichWorkflowButtons(release, nodes, nodeIndex);
        release.setCompletedAssigneeCount(0);
        release.setTotalAssigneeCount(0);
    }

    private void enrichWorkflowButtons(SfQualityMonitorRelease release, JSONArray nodes, int nodeIndex)
    {
        if (nodeIndex < 0 || nodeIndex >= nodes.size())
        {
            release.setCanReject(false);
            release.setSubmitButtonText("提交");
            return;
        }
        JSONObject node = nodes.getJSONObject(nodeIndex);
        release.setCanReject(WorkflowNodeActions.canReject(nodes, nodeIndex));
        String configured = trim(node.getString("submitButtonText"));
        if (!StringUtils.isEmpty(configured))
        {
            release.setSubmitButtonText(configured);
            return;
        }
        if (nodeIndex + 1 >= nodes.size())
        {
            release.setSubmitButtonText("提交");
            return;
        }
        int nextIndex = nodeIndex == STAGE_APPROVAL_CONFIRM - 1 && !isMonitorEnabled(release)
                ? STAGE_COMPLETED - 1 : nodeIndex + 1;
        JSONObject next = nodes.getJSONObject(nextIndex);
        if (WorkflowNodeType.END == WorkflowNodeType.fromValue(next.get("type")))
        {
            release.setSubmitButtonText("提交");
            return;
        }
        String nextName = trim(next.getString("name"));
        release.setSubmitButtonText(StringUtils.isEmpty(nextName) ? "提交" : "提交至" + nextName);
    }

    private JSONArray readNodes(String configSnapshot)
    {
        JSONObject config = JSON.parseObject(StringUtils.defaultIfEmpty(configSnapshot, "{}"));
        JSONArray nodes = config.getJSONArray("nodes");
        return nodes == null ? new JSONArray() : nodes;
    }

    private String currentSectionKey(SfQualityMonitorRelease release)
    {
        if (release.getWorkflowInstanceId() == null)
        {
            return SECTION_LOGISTICS_BASIC;
        }
        SysWorkflowInstance instance = requireWorkflowInstance(release);
        return nodeSectionKey(readNodes(instance.getConfigSnapshot()), instance.getCurrentNodeIndex());
    }

    private String currentNodeCode(SfQualityMonitorRelease release)
    {
        if (release.getWorkflowInstanceId() == null)
        {
            return "LOGISTICS_START";
        }
        return trim(requireWorkflowInstance(release).getCurrentNodeCode()).toUpperCase(Locale.ROOT);
    }

    private String nodeSectionKey(JSONArray nodes, Integer nodeIndex)
    {
        int index = nodeIndex == null ? 0 : nodeIndex;
        if (index < 0 || index >= nodes.size())
        {
            return "";
        }
        JSONArray sectionKeys = nodes.getJSONObject(index).getJSONArray("sectionKeys");
        if (sectionKeys == null || sectionKeys.isEmpty())
        {
            return "";
        }
        return trim(sectionKeys.getString(0));
    }

    private boolean isWorkflowEndNode(JSONArray nodes, int nodeIndex)
    {
        if (nodeIndex < 0 || nodeIndex >= nodes.size())
        {
            return true;
        }
        return WorkflowNodeType.END == WorkflowNodeType.fromValue(nodes.getJSONObject(nodeIndex).get("type"));
    }

    private JSONArray readEnabledNodesOrEmpty()
    {
        try
        {
            return readNodes(workflowInstanceService.ensureEnabledWorkflowSnapshot(FORM_KEY, null).getConfigSnapshot());
        }
        catch (ServiceException ignored)
        {
            return readDocumentTemplateNodes();
        }
    }

    /** 未启用时只返回后端文档结构，办理权限仍由启用配置和实例任务决定。 */
    private JSONArray readDocumentTemplateNodes()
    {
        SysWorkflowConfig query = new SysWorkflowConfig();
        query.setFormKey(FORM_KEY);
        List<SysWorkflowConfig> configs = workflowConfigMapper.selectWorkflowConfigList(query);
        if (configs != null && !configs.isEmpty()) return readNodes(configs.getFirst().getConfigJson());
        return readNodes(workflowConfigService.buildWorkflowConfigDraft(BusinessFormKey.QUALITY_RELEASE.legacyMenuId()).getConfigJson());
    }

    private JSONArray workflowNodes(JSONArray nodes, boolean draft)
    {
        JSONArray values = new JSONArray();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject source = nodes.getJSONObject(i);
            JSONObject node = new JSONObject();
            node.put("nodeCode", trim(source.getString("nodeCode")).toUpperCase());
            node.put("name", trim(source.getString("name")));
            node.put("type", source.get("type"));
            node.put("role", trim(source.getString("role")));
            // 新草稿即展示真实人员来源；旧实例仍展示其冻结配置，不因升级改变。
            boolean draftOwnerNode = draft && QualityReleaseOwnerPolicy.specialNode(source);
            node.put("assigneeSourceLabel", draftOwnerNode ? QualityReleaseOwnerPolicy.SOURCE_LABEL : source.getString("assigneeSourceLabel"));
            node.put("submitButtonText", trim(source.getString("submitButtonText")));
            node.put("stage", i + 1);
            node.put("sectionKeys", source.get("sectionKeys"));
            node.put("actions", source.get("actions"));
            node.put("allowReject", WorkflowNodeActions.canReject(nodes, i));
            node.put("rollbackRule", source.get("rollbackRule"));
            node.put("signMode", draftOwnerNode ? com.liangyu.system.enums.WorkflowSignMode.OR_SIGN.getCode() : source.get("signMode"));
            node.put("optional", source.get("optional"));
            values.add(node);
        }
        return values;
    }

    private JSONArray stageOptions(JSONArray nodes)
    {
        JSONArray options = new JSONArray();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            JSONObject option = new JSONObject();
            option.put("label", trim(node.getString("name")));
            option.put("value", i + 1);
            options.add(option);
        }
        return options;
    }

    /** 节点状态选项使用稳定编码，标签优先读取当前流程配置并排除技术结束节点。 */
    private JSONArray nodeStatusOptions(JSONArray nodes)
    {
        Map<String, String> configuredLabels = new LinkedHashMap<>();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            configuredLabels.put(trim(node.getString("nodeCode")).toUpperCase(Locale.ROOT),
                    trim(node.getString("name")));
        }
        JSONArray options = new JSONArray();
        for (QualityMonitorReleaseStage stage : QualityMonitorReleaseStage.values())
        {
            if (stage == QualityMonitorReleaseStage.COMPLETED)
            {
                continue;
            }
            String configuredLabel = configuredLabels.get(stage.getNodeCode());
            JSONObject option = new JSONObject();
            option.put("label", StringUtils.isEmpty(configuredLabel) ? stage.getLabel() : configuredLabel);
            option.put("value", stage.getNodeCode());
            options.add(option);
        }
        JSONObject terminated = new JSONObject();
        terminated.put("label", QualityMonitorReleaseStatus.TERMINATED.getLabel());
        terminated.put("value", QualityMonitorReleaseStatus.TERMINATED.name());
        options.add(terminated);
        return options;
    }

    private void validateLogisticsStart(SfQualityMonitorRelease release)
    {
        validateBasicFields(release);
        JSONArray attachments;
        try
        {
            Object attachmentValue = JSON.parse(release.getAttachmentJson());
            attachments = attachmentValue instanceof JSONArray rows ? rows : null;
        }
        catch (RuntimeException ex)
        {
            throw new ServiceException("物流发起附件格式错误，请重新上传");
        }
        if (!hasUploadedAttachment(attachments))
        {
            throw new ServiceException("物流发起附件必须上传");
        }
    }

    private void validateBasicFields(SfQualityMonitorRelease release)
    {
        requireText(release.getProjectName(), "项目名称不能为空");
        requireText(release.getContractNo(), "合同号不能为空");
        requireText(release.getPurchasePackageNo(), "采购包号不能为空");
        requireText(release.getBoxNo(), "箱号不能为空");
        requireText(release.getInitiator(), "发起人不能为空");
    }

    private void validateSupervisorApproval(SfQualityMonitorRelease release, String workflowOpinion)
    {
        requireText(release.getReleaseConclusion(), "放行结论不能为空");
        validateApprovalOpinion(release, workflowOpinion);
    }

    /** 旧结论编码只在展示层翻译；不批量改写历史单据。 */
    private static String releaseConclusionLabel(String value)
    {
        return switch (value == null ? "" : value.trim())
        {
            case "合格" -> "通过";
            case "不合格" -> "不通过";
            default -> value;
        };
    }

    private void validateApprovalOpinion(SfQualityMonitorRelease release, String workflowOpinion)
    {
        requireText(first(workflowOpinion, release.getWorkflowOpinion()), "审核意见不能为空");
    }

    private void validateArrayField(SfQualityMonitorRelease release, String key, String message)
    {
        JSONObject data = formData(readForm(release.getFormJson()));
        if (!hasUploadedAttachment(arrayField(data, key)))
        {
            throw new ServiceException(message);
        }
    }

    private boolean hasUploadedAttachment(JSONArray attachments)
    {
        if (attachments == null)
        {
            return false;
        }
        for (int index = 0; index < attachments.size(); index++)
        {
            Object item = attachments.get(index);
            if (item instanceof JSONObject file && !StringUtils.isEmpty(trim(file.getString("url")))
                    && !StringUtils.isEmpty(trim(file.getString("fileName"))))
            {
                return true;
            }
        }
        return false;
    }

    private JSONArray arrayField(JSONObject data, String key)
    {
        JSONArray rows = data.getJSONArray(key);
        return rows == null ? new JSONArray() : rows;
    }

    private JSONObject readForm(String formJson)
    {
        if (StringUtils.isEmpty(trim(formJson)))
        {
            JSONObject form = new JSONObject();
            form.put("data", new JSONObject());
            return form;
        }
        return JSON.parseObject(formJson);
    }

    private JSONObject formData(JSONObject form)
    {
        JSONObject data = form.getJSONObject("data");
        if (data == null)
        {
            data = new JSONObject();
            form.put("data", data);
        }
        return data;
    }

    private void stampExternalOperator(SfQualityMonitorRelease release, String operatorDisplayName)
    {
        stampFormOperator(release, "externalOperator", operatorDisplayName);
    }

    private void stampFormOperator(SfQualityMonitorRelease release, String key, String operatorDisplayName)
    {
        JSONObject form = readForm(release.getFormJson());
        JSONObject data = formData(form);
        // 经办人必须来自服务端当前办理人，不能信任前端表单里的可编辑文本。
        data.put(key, trimToNull(operatorDisplayName));
        release.setFormJson(form.toJSONString());
    }

    private SfQualityMonitorRelease saveIncoming(SfQualityMonitorRelease current, SfQualityMonitorRelease incoming,
            String operName, Long userId, String source)
    {
        if (incoming == null)
        {
            return current;
        }
        JSONObject before = current.getWorkflowInstanceId() == null ? null : WorkflowBusinessFormAudit.capture(current);
        applyIncomingNodeFields(current, incoming);
        normalize(current);
        current.setUpdateBy(operName);
        if (releaseMapper.updateQualityMonitorRelease(current) <= 0)
            throw new ServiceException("表单保存失败，请刷新后重试");
        SfQualityMonitorRelease saved = requireLockedExisting(current.getReleaseId());
        recordFormChange(before, saved, userId, operName, source);
        return saved;
    }

    /** 只合并当前节点白名单字段；项目经理附件始终通过独立关联接口写入。 */
    private void applyIncomingNodeFields(SfQualityMonitorRelease current, SfQualityMonitorRelease incoming)
    {
        String section = currentSectionKey(current);
        if (current.getSupervisionAgreementId() != null && SECTION_LOGISTICS_BASIC.equals(section)
                && !Objects.equals(QualityReleaseOwnerPolicy.jobNo(current.getFormJson()), QualityReleaseOwnerPolicy.jobNo(incoming.getFormJson())))
            throw new ServiceException("流程发起后不能修改工号，退回首节点也必须保留原工号");
        requireMonitorChoiceUnlocked(current, incoming.getEnableMonitor());
        if (!"monitor_approval".equals(section) && incoming.getEnableMonitor() != null
                && !incoming.getEnableMonitor().equals(current.getEnableMonitor()))
            throw new ServiceException("仅审批确认节点可修改开启监装放行");
        if (SECTION_LOGISTICS_BASIC.equals(section))
        {
            String initiator = current.getInitiator();
            copyBusinessFields(current, incoming);
            current.setInitiator(initiator);
            current.setAttachmentJson(incoming.getAttachmentJson());
            current.setRemark(incoming.getRemark());
        }
        if ("monitor_approval".equals(section))
        {
            String conclusion = trimToNull(incoming.getReleaseConclusion());
            if (conclusion != null && !List.of("合格", "不合格").contains(conclusion))
                throw new ServiceException("结论只能选择通过或不通过");
            current.setReleaseConclusion(conclusion);
            current.setEnableMonitor(defaultInt(incoming.getEnableMonitor(), current.getEnableMonitor()));
        }
        JSONObject persisted = readForm(current.getFormJson());
        JSONObject data = formData(persisted);
        JSONObject requested = formData(readForm(SECTION_LOGISTICS_BASIC.equals(section)
                ? normalizeLogisticsPhotos(current, incoming.getFormJson()) : incoming.getFormJson()));
        if (SECTION_LOGISTICS_BASIC.equals(section)) QualityReleasePackingList.applySource(data, requested);
        if (SECTION_EXTERNAL_FILES.equals(section)) applyPackingRows(data, requested);
        List<String> writable = switch (section)
        {
            case SECTION_LOGISTICS_BASIC -> List.of("logisticsPhotos");
            case SECTION_PREP_FILES -> List.of("prepFiles");
            case SECTION_EXTERNAL_FILES -> List.of("externalReturnFiles");
            case SECTION_MONITOR_PREPARATION -> List.of("monitorPreparationDate", "monitorPreparationFiles");
            case SECTION_MONITOR_RETURN -> List.of("monitorReturnFiles", "monitorConclusion");
            case "monitor_release_approval" -> List.of("monitorApprovalConclusion", "monitorApprovalRemark");
            default -> List.of();
        };
        for (String key : writable)
        {
            if ("monitorApprovalConclusion".equals(key) && requested.containsKey(key))
            {
                // 空值允许暂存；禁止将中文、非法数字或非整型数据写入结论编码。
                Object value = requested.get(key);
                if (value != null && (!(value instanceof Integer code) || (code != 0 && code != 1)))
                    throw new ServiceException("结论只能选择通过或不通过");
            }
            if (requested.get(key) instanceof String text && text.length() > 500)
                throw new ServiceException(key + "长度不能超过500个字符");
            if (requested.containsKey(key)) data.put(key, requested.get(key));
        }
        current.setFormJson(persisted.toJSONString());
    }

    private void copyBusinessFields(SfQualityMonitorRelease target, SfQualityMonitorRelease source)
    {
        target.setProjectName(source.getProjectName());
        target.setContractNo(source.getContractNo());
        target.setPurchasePackageNo(source.getPurchasePackageNo());
        target.setBoxNo(source.getBoxNo());
        target.setSupplier(source.getSupplier());
        target.setManufacturer(source.getManufacturer());
        target.setInitiator(source.getInitiator());
    }

    private String resolveInitiatorName(String initiatorName, String operName)
    {
        String displayName = trimToNull(initiatorName);
        return displayName == null ? trimToNull(operName) : displayName;
    }

    private SfQualityMonitorRelease fromImportRow(SfQualityMonitorReleaseExportVo row)
    {
        String monitor = trim(row.getEnableMonitor());
        if (!monitor.isEmpty() && !List.of("是", "否").contains(monitor))
            throw new ServiceException("监装放行只能填写：是、否；空白按否处理");
        SfQualityMonitorRelease release = new SfQualityMonitorRelease();
        release.setReleaseNo(trimToNull(row.getReleaseNo()));
        release.setProjectName(row.getProjectName());
        release.setContractNo(row.getContractNo());
        release.setPurchasePackageNo(row.getPurchasePackageNo());
        release.setBoxNo(row.getBoxNo());
        release.setSupplier(row.getSupplier());
        release.setManufacturer(row.getManufacturer());
        release.setInitiator(row.getInitiator());
        release.setReleaseConclusion(null);
        release.setEnableMonitor(parseYesNo(row.getEnableMonitor()));
        return release;
    }

    /** 所有业务保存入口统一规范化字段，文本长度在入库前校验。 */
    private void normalize(SfQualityMonitorRelease release)
    {
        if (release.getBoxNo() != null && release.getBoxNo().trim().length() > 120)
            throw new ServiceException("箱号长度不能超过120个字符");
        if (release.getRemark() != null && release.getRemark().length() > 500)
            throw new ServiceException("备注长度不能超过500个字符");
        release.setReleaseNo(trimToNull(release.getReleaseNo()));
        release.setProjectName(trimToNull(release.getProjectName()));
        release.setContractNo(trimToNull(release.getContractNo()));
        release.setPurchasePackageNo(trimToNull(release.getPurchasePackageNo()));
        release.setBoxNo(trimToNull(release.getBoxNo()));
        // 首节点已移除这两个字段，空值使用空字符串兼容旧表的非空约束，已有值继续保留。
        release.setSupplier(trim(release.getSupplier()));
        release.setManufacturer(trim(release.getManufacturer()));
        release.setInitiator(trimToNull(release.getInitiator()));
        release.setReleaseConclusion(trimToNull(release.getReleaseConclusion()));
        release.setEnableMonitor(defaultInt(release.getEnableMonitor(), 0));
        release.setMonitorStatus(defaultInt(release.getMonitorStatus(), 0));
        release.setStatus(defaultInt(release.getStatus(), STATUS_DRAFT));
        release.setStage(defaultInt(release.getStage(), STAGE_LOGISTICS_START));
        release.setFormJson(normalizeFormJson(release.getFormJson()));
        release.setAttachmentJson(StringUtils.isEmpty(trim(release.getAttachmentJson())) ? "[]" : release.getAttachmentJson());
    }

    private String normalizeFormJson(String formJson)
    {
        JSONObject form = readForm(formJson);
        formData(form);
        return form.toJSONString();
    }

    private String stripWorkflowData(String formJson)
    {
        JSONObject form = readForm(formJson);
        JSONObject data = formData(form);
        data.remove("approvalOpinion");
        data.remove("monitorApprovalRemark");
        data.remove("monitorApprovalConclusion");
        QualityReleasePackingList.resetRows(data);
        return form.toJSONString();
    }

    private void normalizeQuery(SfQualityMonitorRelease release)
    {
        if (release == null)
        {
            return;
        }
        validateStatus(release.getStatus());
        release.setProjectName(trimToNull(release.getProjectName()));
        release.setContractNo(trimToNull(release.getContractNo()));
        release.setPurchasePackageNo(trimToNull(release.getPurchasePackageNo()));
        release.setBoxNo(trimToNull(release.getBoxNo()));
        release.setSupplier(trimToNull(release.getSupplier()));
        release.setReleaseConclusion(trimToNull(release.getReleaseConclusion()));
        release.setFilter(trimToNull(release.getFilter()));
        // 新展示文案仍需命中旧结论存储值，保持主搜索和列表展示口径一致。
        release.getParams().put("filterConclusionValues", StringUtils.isEmpty(release.getFilter()) ? List.of()
                : List.of("合格", "不合格").stream()
                        .filter(value -> releaseConclusionLabel(value).contains(release.getFilter())).toList());
        release.getParams().put("filterStatusCodes", QualityMonitorReleaseStatus.matchingCodes(release.getFilter()));
        release.getParams().put("filterStageCodes", QualityMonitorReleaseStage.matchingBusinessCodes(release.getFilter()));
        normalizeNodeStatus(release);
    }

    /** 将节点状态筛选拆为当前节点、草稿阶段和终态状态条件，避免用展示文案参与查询。 */
    private void normalizeNodeStatus(SfQualityMonitorRelease release)
    {
        Map<String, Object> params = release.getParams();
        params.remove("nodeStatusNodeCode");
        params.remove("nodeStatusActiveCodes");
        params.remove("nodeStatusDraftStage");
        params.remove("nodeStatusCodes");
        String nodeStatus = trim(release.getNodeStatus()).toUpperCase(Locale.ROOT);
        if (nodeStatus.isEmpty())
        {
            release.setNodeStatus(null);
            return;
        }
        if (QualityMonitorReleaseStatus.TERMINATED.name().equals(nodeStatus))
        {
            params.put("nodeStatusCodes", List.of(STATUS_TERMINATED));
            release.setNodeStatus(nodeStatus);
            return;
        }
        QualityMonitorReleaseStage stage;
        try
        {
            stage = QualityMonitorReleaseStage.fromNodeCode(nodeStatus);
        }
        catch (IllegalArgumentException exception)
        {
            throw new ServiceException("未知质量监装放行节点状态: " + nodeStatus);
        }
        if (stage == QualityMonitorReleaseStage.COMPLETED)
        {
            throw new ServiceException("技术结束节点不能作为业务状态筛选");
        }
        params.put("nodeStatusNodeCode", stage.getNodeCode());
        params.put("nodeStatusActiveCodes", List.of(STATUS_DRAFT, STATUS_PROCESSING, STATUS_MONITORING));
        if (stage == QualityMonitorReleaseStage.LOGISTICS_START)
        {
            params.put("nodeStatusDraftStage", stage.getCode());
        }
        else if (stage == QualityMonitorReleaseStage.APPROVAL_CONFIRM)
        {
            params.put("nodeStatusCodes", List.of(STATUS_QUALITY_CLOSED));
        }
        else if (stage == QualityMonitorReleaseStage.MONITOR_APPROVAL_CONFIRM)
        {
            params.put("nodeStatusCodes", List.of(STATUS_MONITOR_CLOSED));
        }
        release.setNodeStatus(stage.getNodeCode());
    }

    private void validateStatus(Integer status)
    {
        if (status != null)
        {
            QualityMonitorReleaseStatus.fromCode(status);
        }
    }

    private void ensureReleaseNoUnique(SfQualityMonitorRelease release)
    {
        if (StringUtils.isEmpty(release.getReleaseNo()))
        {
            return;
        }
        SfQualityMonitorRelease existed = releaseMapper.selectQualityMonitorReleaseByNo(release.getReleaseNo());
        if (existed != null && !existed.getReleaseId().equals(release.getReleaseId()))
        {
            throw new ServiceException("单据编号已存在");
        }
    }

    private void requireDeletableQualityMonitorRelease(SfQualityMonitorRelease release,
            List<Long> draftWorkflowInstanceIds)
    {
        Integer status = release.getStatus();
        if (status == null)
        {
            throw new ServiceException("质量监装放行业务状态缺失，不能删除");
        }
        QualityMonitorReleaseStatus.fromCode(status);
        if (Integer.valueOf(STATUS_DRAFT).equals(status))
        {
            if (release.getWorkflowInstanceId() == null)
            {
                return;
            }
            SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(release.getWorkflowInstanceId());
            if (isRunningFirstNode(instance))
            {
                draftWorkflowInstanceIds.add(release.getWorkflowInstanceId());
                return;
            }
        }
        if ((Integer.valueOf(STATUS_QUALITY_CLOSED).equals(status) || Integer.valueOf(STATUS_MONITOR_CLOSED).equals(status))
                && release.getWorkflowInstanceId() != null)
        {
            SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(release.getWorkflowInstanceId());
            if (instance != null && (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus())
                    || Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(instance.getInstanceStatus())))
            {
                return;
            }
        }
        throw new ServiceException("只能删除草稿或已正常关闭的质量监装放行单");
    }

    private void deleteDraftWorkflowInstances(List<Long> workflowInstanceIds)
    {
        if (!workflowInstanceIds.isEmpty())
        {
            workflowInstanceService.deleteWorkflowInstanceByIds(workflowInstanceIds.toArray(Long[]::new));
        }
    }

    private boolean isRunningFirstNode(SysWorkflowInstance instance)
    {
        return instance != null
                && Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                && (instance.getCurrentNodeIndex() == null || instance.getCurrentNodeIndex() <= 0);
    }

    private Long requireInstanceId(SfQualityMonitorRelease release)
    {
        if (release.getWorkflowInstanceId() == null)
        {
            throw new ServiceException("流程实例不存在，请重新发起");
        }
        return release.getWorkflowInstanceId();
    }

    private SysWorkflowInstance requireWorkflowInstance(SfQualityMonitorRelease release)
    {
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(requireInstanceId(release));
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在，请重新发起");
        }
        return instance;
    }

    private SfQualityMonitorRelease requireExisting(Long releaseId)
    {
        if (releaseId == null)
        {
            throw new ServiceException("质量监装放行ID不能为空");
        }
        SfQualityMonitorRelease release = releaseMapper.selectQualityMonitorReleaseById(releaseId);
        if (release == null)
        {
            throw new ServiceException("质量监装放行不存在");
        }
        return release;
    }

    private SfQualityMonitorRelease requireLockedExisting(Long releaseId)
    {
        if (releaseId == null)
        {
            throw new ServiceException("质量监装放行ID不能为空");
        }
        if (qualityReleaseOwnerPolicy != null)
            qualityReleaseOwnerPolicy.lockBoundAgreement(releaseMapper.selectQualityMonitorReleaseById(releaseId));
        SfQualityMonitorRelease release = releaseMapper.selectQualityMonitorReleaseByIdForUpdate(releaseId);
        if (release == null)
        {
            throw new ServiceException("质量监装放行不存在");
        }
        return release;
    }

    private void requireExpectedStage(SfQualityMonitorRelease current, SfQualityMonitorRelease incoming)
    {
        if (incoming != null && incoming.getStage() != null
                && !incoming.getStage().equals(current.getStage()))
        {
            throw new ServiceException("当前任务已办理或节点已流转，请刷新后重试");
        }
    }

    /** 监装节点一旦进入，回退到质量节点也不能取消已经形成的监装分支。 */
    private void requireMonitorChoiceUnlocked(SfQualityMonitorRelease old, Integer requested)
    {
        if (requested != null && requested != 0 && requested != 1)
            throw new ServiceException("开启监装放行只能选择是或否");
        if (old != null && old.getMonitorStatus() != null && old.getMonitorStatus() > 0
                && requested != null && !Integer.valueOf(1).equals(requested))
        {
            throw new ServiceException("监装放行已激活，不能关闭");
        }
    }

    private boolean isFinished(SfQualityMonitorRelease release)
    {
        return release != null && (Integer.valueOf(STATUS_QUALITY_CLOSED).equals(release.getStatus())
                || Integer.valueOf(STATUS_MONITOR_CLOSED).equals(release.getStatus())
                || Integer.valueOf(STATUS_TERMINATED).equals(release.getStatus()));
    }

    private boolean canStartWorkflow(Long userId)
    {
        return canStartWorkflow(userId, false);
    }

    private boolean canStartWorkflow(Long userId, boolean hasDraftSubmitPermission)
    {
        if (userId == null)
        {
            return false;
        }
        return workflowInstanceService.hasFirstNodeAssignees(FORM_KEY)
                ? workflowInstanceService.isFirstNodeAssignee(FORM_KEY, userId)
                : hasDraftSubmitPermission;
    }

    private boolean canOperate(SfQualityMonitorRelease release, Long userId)
    {
        if (isFinished(release))
        {
            return false;
        }
        try
        {
            if (release.getWorkflowInstanceId() == null)
            {
                return canStartWorkflow(userId);
            }
            return workflowInstanceService.isCurrentAssignee(FORM_KEY, release.getWorkflowInstanceId(), userId);
        }
        catch (ServiceException ignored)
        {
            return false;
        }
    }

    /** 上传与移除均要求当前项目经理填报节点的真实办理权限。 */
    private boolean canUploadNodeAttachment(SfQualityMonitorRelease release, Long userId)
    {
        if (release == null || isFinished(release) || release.getWorkflowInstanceId() == null) return false;
        SysWorkflowInstance instance = requireWorkflowInstance(release);
        return Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                && isNodeAttachmentStage(instance) && canOperate(release, userId);
    }

    private void requireNodeAttachmentPermission(SfQualityMonitorRelease release, Long userId)
    {
        if (!canUploadNodeAttachment(release, userId))
            throw new ServiceException("仅当前项目经理填报节点办理人可修改本节点附件");
    }

    private boolean isNodeAttachmentStage(SysWorkflowInstance instance)
    {
        String code = trim(instance.getCurrentNodeCode());
        return NODE_APPROVAL_RELEASE.equals(code) || NODE_MONITOR_APPROVAL_RELEASE.equals(code);
    }

    private String currentNodeAttachmentField(SysWorkflowInstance instance)
    {
        if (NODE_APPROVAL_RELEASE.equals(trim(instance.getCurrentNodeCode()))) return FIELD_PM_RELEASE_FILES;
        if (NODE_MONITOR_APPROVAL_RELEASE.equals(trim(instance.getCurrentNodeCode()))) return FIELD_MONITOR_CONFIRMATION_FILES;
        throw new ServiceException("当前节点不允许关联附件");
    }

    private boolean canTerminate(SfQualityMonitorRelease release, Long userId)
    {
        if (release == null || release.getWorkflowInstanceId() == null)
        {
            return false;
        }
        try
        {
            SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(FORM_KEY, release.getReleaseId());
            return isMiddleWorkflowNode(instance) && workflowInstanceService.isWorkflowManager(FORM_KEY, userId);
        }
        catch (ServiceException ignored)
        {
            return false;
        }
    }

    private boolean canWithdraw(SfQualityMonitorRelease release, Long userId)
    {
        return release != null && release.getWorkflowInstanceId() != null
                && workflowInstanceService.canWithdrawWorkflowInstance(release.getWorkflowInstanceId(), userId);
    }

    private boolean isMiddleWorkflowNode(SysWorkflowInstance instance)
    {
        if (instance == null || instance.getCurrentNodeIndex() == null)
        {
            return false;
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int nodeIndex = instance.getCurrentNodeIndex();
        return nodeIndex > 0 && nodeIndex < nodes.size() - 1;
    }

    private void requireCanOperate(SfQualityMonitorRelease release, Long userId, String operation)
    {
        requireCanOperate(release, userId, operation, false);
    }

    private void requireCanOperate(SfQualityMonitorRelease release, Long userId, String operation,
            boolean hasDraftSubmitPermission)
    {
        if (release.getWorkflowInstanceId() == null)
        {
            if (!canStartWorkflow(userId, hasDraftSubmitPermission))
            {
                throw new ServiceException("当前用户没有办理人权限，不能" + operation);
            }
            return;
        }
        boolean canOperate = workflowInstanceService.isCurrentAssignee(FORM_KEY, release.getWorkflowInstanceId(), userId);
        if (!currentNodeHasAssignees(release) && !canOperate)
        {
            throw new ServiceException("当前流程节点未配置办理人，不能提交");
        }
        if (!canOperate)
        {
            throw new ServiceException("当前用户没有办理人权限，不能" + operation);
        }
    }

    private boolean currentNodeHasAssignees(SfQualityMonitorRelease release)
    {
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(release.getWorkflowInstanceId());
        if (instance == null)
        {
            return true;
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        if (index < 0 || index >= nodes.size())
        {
            return true;
        }
        JSONArray assignees = nodes.getJSONObject(index).getJSONArray("assignees");
        return assignees != null && !assignees.isEmpty();
    }

    private boolean isMonitorEnabled(SfQualityMonitorRelease release)
    {
        return Integer.valueOf(1).equals(release.getEnableMonitor());
    }

    /** 列表业务状态优先使用真实运行节点，正常终态回到最后一个业务关闭节点。 */
    private String workflowBusinessStatusLabel(SfQualityMonitorRelease release)
    {
        if (Integer.valueOf(STATUS_TERMINATED).equals(release.getStatus()))
        {
            return QualityMonitorReleaseStatus.TERMINATED.getLabel();
        }
        if (Integer.valueOf(STATUS_QUALITY_CLOSED).equals(release.getStatus()))
        {
            return QualityMonitorReleaseStage.APPROVAL_CONFIRM.getLabel();
        }
        if (Integer.valueOf(STATUS_MONITOR_CLOSED).equals(release.getStatus()))
        {
            return QualityMonitorReleaseStage.MONITOR_APPROVAL_CONFIRM.getLabel();
        }
        int stageCode = defaultInt(release.getStage(), STAGE_LOGISTICS_START);
        if (stageCode == STAGE_COMPLETED)
        {
            return isMonitorEnabled(release) ? QualityMonitorReleaseStage.MONITOR_APPROVAL_CONFIRM.getLabel()
                    : QualityMonitorReleaseStage.APPROVAL_CONFIRM.getLabel();
        }
        String name = trim(release.getCurrentNodeName());
        return !name.isEmpty() ? name : QualityMonitorReleaseStage.fromCode(stageCode).getLabel();
    }

    private int defaultInt(Integer value, int defaultValue)
    {
        return value == null ? defaultValue : value;
    }

    private Integer parseYesNo(String value)
    {
        String text = trim(value);
        if ("是".equals(text))
        {
            return 1;
        }
        return 0;
    }

    private String yesNoLabel(Integer value)
    {
        return Integer.valueOf(1).equals(value) ? "是" : "否";
    }

    private String monitorStatusLabel(Integer code)
    {
        if (Integer.valueOf(1).equals(code)) return "办理中";
        if (Integer.valueOf(2).equals(code)) return "已关闭";
        return "未开启";
    }

    private String stageLabel(Integer code)
    {
        if (code == null) return "";
        try
        {
            return QualityMonitorReleaseStage.fromCode(code).getLabel();
        }
        catch (IllegalArgumentException e)
        {
            return String.valueOf(code);
        }
    }

    private JSONArray optionArray(Object[][] items)
    {
        JSONArray options = new JSONArray();
        if (items == null)
        {
            return options;
        }
        for (Object[] item : items)
        {
            JSONObject option = new JSONObject();
            option.put("label", item[0]);
            option.put("value", item[1]);
            options.add(option);
        }
        return options;
    }

    private void requireText(String value, String message)
    {
        if (StringUtils.isEmpty(trim(value)))
        {
            throw new ServiceException(message);
        }
    }

    private void checkBody(SfQualityMonitorRelease release)
    {
        if (release == null)
        {
            throw new ServiceException("请求参数不能为空");
        }
    }

    private String first(String... values)
    {
        if (values == null)
        {
            return null;
        }
        for (String value : values)
        {
            String text = trim(value);
            if (!StringUtils.isEmpty(text))
            {
                return text;
            }
        }
        return null;
    }

    private String trimToNull(String value)
    {
        String text = trim(value);
        return StringUtils.isEmpty(text) ? null : text;
    }

    private String trim(String value)
    {
        return value == null ? "" : value.replace('\u00A0', ' ').replace('\u3000', ' ')
                .replace('\u200B', ' ').replace('\uFEFF', ' ').trim();
    }

    /** 在业务保存与流程推进之间追加差异；外层事务失败时业务和审计一起回滚，日志归属原节点。 */
    private void recordFormChange(JSONObject before, SfQualityMonitorRelease current, Long userId, String operName, String source)
    {
        if (current.getWorkflowInstanceId() == null) return;
        workflowInstanceService.recordFormSave(current.getWorkflowInstanceId(), userId, operName, source,
                WorkflowBusinessFormAudit.diff(BusinessFormKey.QUALITY_RELEASE, before, WorkflowBusinessFormAudit.capture(current)));
    }
}
