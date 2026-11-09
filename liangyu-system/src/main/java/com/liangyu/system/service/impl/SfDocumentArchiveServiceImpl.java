package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter.Column;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.system.domain.vo.SfDocumentArchiveCurrentViewExportRequest;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDocumentArchiveAttachment;
import com.liangyu.system.domain.SfDocumentArchivePackage;
import com.liangyu.system.domain.SfDocumentArchivePoint;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.vo.SfDocumentArchiveCandidatePlan;
import com.liangyu.system.enums.SfDocumentArchiveAttachmentCategory;
import com.liangyu.system.enums.SfDocumentArchivePackageStatus;
import com.liangyu.system.enums.SfDocumentArchivePointStatus;
import com.liangyu.system.enums.SfDocumentArchiveProjectType;
import com.liangyu.system.mapper.SfDocumentArchiveMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.system.service.ISfDocumentArchiveService;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.utils.OptionSearchUtils;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.DayOfWeek;
import java.time.LocalDate;
import com.liangyu.system.utils.SfDocumentArchiveOrderBy;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.commons.io.FilenameUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * 资料归档管理领域服务实现。
 *
 * 功能职责：从厂内见证计划生成唯一资料包，维护见证点目录、附件专属存储、完成度和交付文件。
 * 约束：新附件必须落入 documentArchive 专属目录，历史资源删除时仍按 profile 内路径清理。
 */
@Service
public class SfDocumentArchiveServiceImpl implements ISfDocumentArchiveService
{
    private static final Logger LOG = LoggerFactory.getLogger(SfDocumentArchiveServiceImpl.class);

    @org.springframework.beans.factory.annotation.Autowired
    private SelectedCurrentViewExportSupport currentViewExport;

    @org.springframework.beans.factory.annotation.Autowired
    private PlatformTransactionManager transactionManager;

    @org.springframework.beans.factory.annotation.Autowired
    private SysUserMapper userMapper;

    /** 使用现有列表查询与显式列白名单导出，范围固定为请求中的记录ID。 */
    @Override
    public void exportCurrentView(HttpServletResponse response, SfDocumentArchiveCurrentViewExportRequest request, String username)
    {
        request.assertNoUnknownFields();
        List<Long> ids = currentViewExport.requireIds(request.getPackageIds());
        List<Column<SfDocumentArchivePackage>> columns = currentViewExport.columns(request.getView(), "knowledge-base-document-archive", List.of(
            new Column<SfDocumentArchivePackage>("jobNo", "工号", 160, SfDocumentArchivePackage::getJobNo),
            new Column<SfDocumentArchivePackage>("projectType", "项目类型", 160, SfDocumentArchivePackage::getProjectTypeLabel),
            new Column<SfDocumentArchivePackage>("projectName", "项目名称", 160, SfDocumentArchivePackage::getProjectName),
            new Column<SfDocumentArchivePackage>("witnessPointSummary", "见证点", 160, SfDocumentArchivePackage::getWitnessPointSummary),
            new Column<SfDocumentArchivePackage>("fileCountText", "资料数", 160, SfDocumentArchivePackage::getFileCountText),
            new Column<SfDocumentArchivePackage>("statusLabel", "状态", 120, SfDocumentArchivePackage::getStatusLabel),
            new Column<SfDocumentArchivePackage>("completionRate", "完成率", 110,
                row -> row.getCompletionRate() == null ? "" : row.getCompletionRate().stripTrailingZeros().toPlainString() + "%"),
            new Column<SfDocumentArchivePackage>("missingItemCount", "缺失资料数", 120, SfDocumentArchivePackage::getMissingItemCount),
            new Column<SfDocumentArchivePackage>("lastUploadTime", "最近上传时间", 170,
                row -> formatCurrentViewDate(row.getLastUploadTime())),
            new Column<SfDocumentArchivePackage>("equipmentType", "设备类型", 140, SfDocumentArchivePackage::getEquipmentType),
            new Column<SfDocumentArchivePackage>("componentName", "部件名称", 180, SfDocumentArchivePackage::getComponentName),
            new Column<SfDocumentArchivePackage>("planDateRange", "计划日期范围", 200, SfDocumentArchivePackage::getPlanDateRange),
            new Column<SfDocumentArchivePackage>("witnessPointCount", "见证点数量", 120, SfDocumentArchivePackage::getWitnessPointCount),
            new Column<SfDocumentArchivePackage>("hPointCount", "H点数量", 100, SfDocumentArchivePackage::getHPointCount),
            new Column<SfDocumentArchivePackage>("wPointCount", "W点数量", 100, SfDocumentArchivePackage::getWPointCount),
            new Column<SfDocumentArchivePackage>("rPointCount", "R点数量", 100, SfDocumentArchivePackage::getRPointCount),
            new Column<SfDocumentArchivePackage>("expectedFileCount", "应有资料数", 120, SfDocumentArchivePackage::getExpectedFileCount),
            new Column<SfDocumentArchivePackage>("uploadedFileCount", "已上传资料数", 130, SfDocumentArchivePackage::getUploadedFileCount),
            new Column<SfDocumentArchivePackage>("lastPackageTime", "最近打包时间", 170,
                row -> formatCurrentViewDate(row.getLastPackageTime())),
            new Column<SfDocumentArchivePackage>("lastExportTime", "最近导出时间", 170,
                row -> formatCurrentViewDate(row.getLastExportTime())),
            new Column<SfDocumentArchivePackage>("deliveredTime", "交付时间", 170,
                row -> formatCurrentViewDate(row.getDeliveredTime())),
            new Column<SfDocumentArchivePackage>("deliveredByName", "交付人", 130, SfDocumentArchivePackage::getDeliveredByName),
            new Column<SfDocumentArchivePackage>("remark", "备注", 240, SfDocumentArchivePackage::getRemark),
            new Column<SfDocumentArchivePackage>("createTime", "创建时间", 170,
                row -> formatCurrentViewDate(row.getCreateTime())),
            new Column<SfDocumentArchivePackage>("updateTime", "更新时间", 170,
                row -> formatCurrentViewDate(row.getUpdateTime()))));
        SfDocumentArchivePackage query = new SfDocumentArchivePackage();
        query.setPackageIds(ids.toArray(new Long[0]));
        List<SfDocumentArchivePackage> rows = currentViewExport.orderRows(ids, selectPackageList(query), SfDocumentArchivePackage::getPackageId);
        updateExportTime(rows, username);
        CurrentViewExcelExporter.export(response, rows, columns, "资料归档清单", "资料归档清单.xlsx");
    }

    private static String formatCurrentViewDate(Date value)
    {
        return value == null ? "" : DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", value);
    }

    private static final int QUERY_BATCH_SIZE = 500;
    private static final String PLAN_PROCESS_DICT = "plan_process";
    private static final String WITNESS_POINT_DICT = "witness_point";
    private static final String ARCHIVE_UPLOAD_DIR = "documentArchive";
    private static final String ARCHIVE_OTHER_FOLDER = "其他资料";
    private static final String ARCHIVE_RESOURCE_PREFIX = "/profile/" + ARCHIVE_UPLOAD_DIR + "/";
    private static final String DUPLICATE_ARCHIVE_ATTACHMENT_MESSAGE = "同一目录下已存在同名资料，请先删除后再上传";
    private static final int PACKAGE_JOB_SEGMENT_LENGTH = 40;
    private static final int POINT_NAME_SEGMENT_LENGTH = 30;

    private static final String[] ALLOWED_EXTENSION_ARRAY = {"doc", "docx", "xls", "xlsx", "ppt", "pptx",
            "pdf", "txt", "csv", "xml", "json", "ofd", "bmp", "gif", "jpg", "jpeg", "png", "rar",
            "zip", "7z", "tar", "gz", "bz2", "mp4", "mov", "avi", "rmvb", "mp3", "wav", "wma",
            "wmv", "mpg", "asf"};
    private static final Set<String> ALLOWED_EXTENSIONS = Arrays.stream(ALLOWED_EXTENSION_ARRAY)
            .collect(Collectors.toUnmodifiableSet());

    private final SfDocumentArchiveMapper archiveMapper;
    private final ISfDictDataService dictDataService;

    public SfDocumentArchiveServiceImpl(SfDocumentArchiveMapper archiveMapper, ISfDictDataService dictDataService)
    {
        this.archiveMapper = archiveMapper;
        this.dictDataService = dictDataService;
    }

    @Override
    public Map<String, Object> selectMeta()
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("projectTypeOptions", SfDocumentArchiveProjectType.options());
        result.put("packageStatusOptions", SfDocumentArchivePackageStatus.options());
        result.put("pointStatusOptions", SfDocumentArchivePointStatus.options());
        result.put("attachmentCategoryOptions", SfDocumentArchiveAttachmentCategory.options());
        result.put("timeRangeOptions", List.of(
                Map.of("value", "year", "label", "今年"),
                Map.of("value", "recent30", "label", "近30天"),
                Map.of("value", "recent90", "label", "近90天")));
        result.put("equipmentTypeOptions", equipmentOptions());
        return result;
    }

    @Override
    public List<SfDocumentArchivePackage> selectPackageList(SfDocumentArchivePackage query)
    {
        normalizeQuery(query);
        List<SfDocumentArchivePackage> list = archiveMapper.selectPackageList(query);
        hydratePointTypeCounts(list);
        list.forEach(this::hydratePackageDisplay);
        return list;
    }

    /**
     * 只聚合本次列表已经命中的资料包，避免分页 count 和主列表查询扫描全部见证点。
     */
    private void hydratePointTypeCounts(List<SfDocumentArchivePackage> packages)
    {
        if (packages == null || packages.isEmpty())
        {
            return;
        }
        packages.forEach(item -> {
            item.setHPointCount(0);
            item.setWPointCount(0);
            item.setRPointCount(0);
        });
        Map<Long, SfDocumentArchivePackage> packageMap = packages.stream()
                .filter(item -> item.getPackageId() != null)
                .collect(Collectors.toMap(SfDocumentArchivePackage::getPackageId, Function.identity(),
                        (left, right) -> left, LinkedHashMap::new));
        List<Long> packageIds = List.copyOf(packageMap.keySet());
        for (int offset = 0; offset < packageIds.size(); offset += QUERY_BATCH_SIZE)
        {
            int end = Math.min(offset + QUERY_BATCH_SIZE, packageIds.size());
            Long[] batchIds = packageIds.subList(offset, end).toArray(Long[]::new);
            for (SfDocumentArchivePackage counts : archiveMapper.selectPointTypeCountsByPackageIds(batchIds))
            {
                SfDocumentArchivePackage target = packageMap.get(counts.getPackageId());
                if (target != null)
                {
                    target.setHPointCount(counts.getHPointCount());
                    target.setWPointCount(counts.getWPointCount());
                    target.setRPointCount(counts.getRPointCount());
                }
            }
        }
    }

    @Override
    public SfDocumentArchivePackage selectPackageById(Long packageId)
    {
        SfDocumentArchivePackage archivePackage = requireActivePackage(packageId);
        List<SfDocumentArchivePoint> points = archiveMapper.selectPointsByPackageId(packageId);
        List<SfDocumentArchiveAttachment> attachments = archiveMapper.selectAttachmentsByPackageId(packageId);
        Map<Long, List<SfDocumentArchiveAttachment>> attachmentMap = attachments.stream()
                .filter(item -> item.getPointId() != null)
                .collect(Collectors.groupingBy(SfDocumentArchiveAttachment::getPointId));
        Map<String, String> witnessPointLabels = witnessPointLabels();
        Map<String, String> planProcessLabels = planProcessLabels();
        points.forEach(point -> {
            hydratePointDisplay(point, witnessPointLabels, planProcessLabels);
            point.setStatusLabel(SfDocumentArchivePointStatus.labelOf(point.getStatus()));
            point.setAttachmentList(attachmentMap.getOrDefault(point.getPointId(), List.of()));
        });
        archivePackage.setHPointCount(countPointType(points, "H"));
        archivePackage.setWPointCount(countPointType(points, "W"));
        archivePackage.setRPointCount(countPointType(points, "R"));
        archivePackage.setPointList(points);
        archivePackage.setOtherAttachments(attachments.stream().filter(item -> item.getPointId() == null).toList());
        hydratePackageDisplay(archivePackage);
        return archivePackage;
    }

    @Override
    public long countCandidatePlans(String filter)
    {
        return archiveMapper.countCandidatePlans(trimToNull(OptionSearchUtils.normalizeFilter(filter)));
    }

    /** 候选查询沿用手写计数的筛选规范，并在分页前应用服务端白名单排序。 */
    @Override
    public List<SfDocumentArchiveCandidatePlan> selectCandidatePlans(String filter, String orderByColumn, String isAsc)
    {
        List<SfDocumentArchiveCandidatePlan> plans = archiveMapper.selectCandidatePlans(
                trimToNull(OptionSearchUtils.normalizeFilter(filter)),
                SfDocumentArchiveOrderBy.resolveCandidateOrderBy(orderByColumn, isAsc));
        plans.forEach(plan -> {
            plan.setProjectTypeLabel(SfDocumentArchiveProjectType.labelOf(plan.getProjectType()));
            plan.setPlanDateRange(dateRange(plan.getPlanStartDate(), plan.getPlanEndDate()));
        });
        return plans;
    }

    /**
     * 按来源计划逐点复制独立附件，主表、目录及附件在同一事务内保存；失败清理本次副本。
     */
    @Override
    @Transactional
    public SfDocumentArchivePackage createFromInternalPlan(Long planId, Long actorId, String username,
            String displayName)
    {
        if (planId == null)
        {
            throw new ServiceException("请选择厂内见证计划工号");
        }
        SfInternalWitnessPlan selectedPlan = archiveMapper.selectInternalPlanSnapshot(planId);
        if (selectedPlan == null)
        {
            throw new ServiceException("来源厂内见证计划不存在或已失效");
        }
        if (archiveMapper.countActivePackageByInternalPlanId(planId) > 0
                || archiveMapper.countActivePackageByJobNo(selectedPlan.getJobNo()) > 0)
        {
            throw new ServiceException("该工号已存在资料包，请勿重复创建");
        }
        List<SfInternalWitnessPlan> sourceRows = archiveMapper.selectInternalPlansByJobNo(selectedPlan.getJobNo());
        if (sourceRows.isEmpty())
        {
            throw new ServiceException("来源厂内见证计划没有可归档见证点");
        }

        SfDocumentArchivePackage archivePackage = buildPackage(selectedPlan, sourceRows, username);
        archiveMapper.insertPackage(archivePackage);
        List<Path> createdPaths = new ArrayList<>();
        registerCreationRollback(createdPaths);
        Map<String, String> witnessPointLabels = witnessPointLabels();
        Map<String, String> planProcessLabels = planProcessLabels();
        for (int index = 0; index < sourceRows.size(); index++)
        {
            SfInternalWitnessPlan source = sourceRows.get(index);
            SfDocumentArchivePoint point = buildPoint(archivePackage.getPackageId(), source, index,
                    username, witnessPointLabels, planProcessLabels);
            archiveMapper.insertPoint(point);
            copyPlanAttachments(archivePackage, point, source, actorId, username, displayName, createdPaths);
            archiveMapper.recalculatePoint(point.getPointId());
        }
        archiveMapper.recalculatePackage(archivePackage.getPackageId());
        return selectPackageById(archivePackage.getPackageId());
    }

    /** 保存前后快照只用于计算本次变化，避免恢复归档端已单独删除的副本。 */
    @Override
    public void afterInternalPlanSaved(Long planId, String beforeJson, String afterJson, boolean created,
            String username)
    {
        if (!created && Objects.equals(beforeJson, afterJson)) return;
        // 不在无事务或回滚场景触发：所有生产调用均位于计划写入事务内。
        if (!TransactionSynchronizationManager.isActualTransactionActive()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization()
        {
            @Override
            public void afterCommit()
            {
                try
                {
                    syncPlanChanges(planId, beforeJson, afterJson, username);
                }
                catch (RuntimeException exception)
                {
                    LOG.warn("计划附件归档联动失败 planId={}, packageId={}, file={}",
                            planId, null, "附件差异解析", exception);
                }
            }
        });
    }

    private void syncPlanChanges(Long planId, String beforeJson, String afterJson, String username)
    {
        SfDocumentArchivePoint point = syncItem(planId, null, "见证点目录",
                () -> ensureSyncPoint(planId, username));
        if (point == null) return;
        Map<String, JSONObject> before = planAttachments(beforeJson, planId, point.getPackageId());
        Map<String, JSONObject> after = planAttachments(afterJson, planId, point.getPackageId());
        for (var entry : before.entrySet())
        {
            if (!after.containsKey(entry.getKey()))
            {
                syncItem(planId, point.getPackageId(), firstNotBlank(entry.getValue().getString("originalFilename"),
                        entry.getValue().getString("name")), () -> {
                    syncRemovedAttachment(point, entry.getKey(), entry.getValue(), username);
                    return null;
                });
            }
        }
        for (var entry : after.entrySet())
        {
            if (!before.containsKey(entry.getKey()))
            {
                syncItem(planId, point.getPackageId(), firstNotBlank(entry.getValue().getString("originalFilename"),
                        entry.getValue().getString("name")), () -> {
                    syncAddedAttachment(point, entry.getKey(), entry.getValue(), username);
                    return null;
                });
            }
        }
    }

    /** 每个文件独立提交，失败不会污染其他文件或已经提交的计划事务。 */
    private <T> T syncItem(Long planId, Long packageId, String fileName, Supplier<T> action)
    {
        try
        {
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);
            transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            return transaction.execute(status -> action.get());
        }
        catch (RuntimeException exception)
        {
            LOG.warn("计划附件归档联动失败 planId={}, packageId={}, file={}", planId, packageId, fileName, exception);
            return null;
        }
    }

    private SfDocumentArchivePoint ensureSyncPoint(Long planId, String username)
    {
        SfInternalWitnessPlan source = archiveMapper.selectInternalPlanSnapshot(planId);
        if (source == null) return null;
        SfDocumentArchivePoint existing = archiveMapper.selectPointByInternalPlanId(planId);
        Long packageId = existing == null ? archiveMapper.selectPackageIdByJobNo(source.getJobNo())
                : existing.getPackageId();
        if (packageId == null) return null;
        lockPackageForArchiveMutation(packageId);
        // 与归档端上传/删除共用资料包锁，锁后重读避免重复建目录。
        existing = archiveMapper.selectPointByInternalPlanId(planId);
        if (existing != null) return existing;
        List<SfDocumentArchivePoint> points = archiveMapper.selectPointsByPackageId(packageId);
        int nextOrder = points.stream().map(SfDocumentArchivePoint::getSortOrder)
                .filter(Objects::nonNull).max(Integer::compareTo).orElse(0);
        SfDocumentArchivePoint point = buildPoint(packageId, source, nextOrder, username,
                witnessPointLabels(), planProcessLabels());
        archiveMapper.insertPoint(point);
        archiveMapper.refreshPackagePlanDates(packageId);
        archiveMapper.recalculatePackage(packageId);
        return point;
    }

    /** 资源路径作为来源键，兼容 fileName 与 URL，禁止按原文件名判断新增/删除。 */
    private Map<String, JSONObject> planAttachments(String json, Long planId, Long packageId)
    {
        Map<String, JSONObject> result = new LinkedHashMap<>();
        if (trimToNull(json) == null) return result;
        Object parsed = JSON.parse(json);
        if (!(parsed instanceof JSONArray items)) throw new ServiceException("附件数据不是有效的列表");
        for (Object value : items)
        {
            try
            {
                if (!(value instanceof JSONObject item)) throw new ServiceException("附件数据异常");
                String resource = sourceStorageName(item);
                result.putIfAbsent(resource, item);
            }
            catch (RuntimeException exception)
            {
                String name = value instanceof JSONObject item
                        ? firstNotBlank(item.getString("originalFilename"), item.getString("name")) : "无效附件项";
                LOG.warn("计划附件归档联动失败 planId={}, packageId={}, file={}", planId, packageId, name, exception);
            }
        }
        return result;
    }

    private String sourceStorageName(JSONObject item)
    {
        try
        {
            Path source = planAttachmentPath(firstNotBlank(item.getString("fileName"), item.getString("url")));
            Path profile = Path.of(LiangYuConfig.getProfile()).toAbsolutePath().normalize();
            String resource = Constants.RESOURCE_PREFIX + "/" + profile.relativize(source).toString().replace('\\', '/');
            if (resource.length() > 255) throw new ServiceException("来源附件资源路径过长");
            return resource;
        }
        catch (IOException exception)
        {
            throw new ServiceException("来源附件路径无法核对：" + exception.getMessage());
        }
    }

    private boolean currentPlanContains(Long planId, Long packageId, String resource)
    {
        SfInternalWitnessPlan current = archiveMapper.selectInternalPlanSnapshot(planId);
        return current != null && planAttachments(current.getAttachmentJson(), planId, packageId).containsKey(resource);
    }

    private void syncAddedAttachment(SfDocumentArchivePoint point, String resource, JSONObject item, String username)
    {
        SfDocumentArchivePackage archivePackage = lockPackageForArchiveMutation(point.getPackageId());
        requirePointInPackage(point.getPackageId(), point.getPointId());
        if (!currentPlanContains(point.getInternalPlanId(), point.getPackageId(), resource)) return;
        String name = firstNotBlank(item.getString("originalFilename"), item.getString("name"));
        for (SfDocumentArchiveAttachment attachment : archiveMapper.selectAttachmentsByPackageId(point.getPackageId()))
        {
            if (!Objects.equals(point.getPointId(), attachment.getPointId())) continue;
            if (resource.equals(attachment.getSourceStorageName())) return;
            if (name.equalsIgnoreCase(attachment.getOriginalName()))
            {
                if (samePlanFile(resource, attachment.getStorageName())) return;
                throw new ServiceException(DUPLICATE_ARCHIVE_ATTACHMENT_MESSAGE);
            }
        }
        SysUser actor = userMapper.selectUserByUserName(username);
        if (actor == null || actor.getUserId() == null) throw new ServiceException("无法确定归档操作人");
        String displayName = firstNotBlank(actor.getNickName(), username);
        List<Path> createdPaths = new ArrayList<>();
        registerCreationRollback(createdPaths);
        SfInternalWitnessPlan source = new SfInternalWitnessPlan();
        source.setPlanId(point.getInternalPlanId());
        source.setAttachmentJson(JSON.toJSONString(List.of(item)));
        copyPlanAttachments(archivePackage, point, source, actor.getUserId(), username, displayName, createdPaths);
        archiveMapper.recalculatePoint(point.getPointId());
        archiveMapper.recalculatePackage(point.getPackageId());
    }

    private void syncRemovedAttachment(SfDocumentArchivePoint point, String resource, JSONObject item, String username)
    {
        lockPackageForArchiveMutation(point.getPackageId());
        requirePointInPackage(point.getPackageId(), point.getPointId());
        if (currentPlanContains(point.getInternalPlanId(), point.getPackageId(), resource)) return;
        List<SfDocumentArchiveAttachment> candidates = archiveMapper.selectAttachmentsByPackageId(point.getPackageId())
                .stream().filter(attachment -> Objects.equals(point.getPointId(), attachment.getPointId())).toList();
        List<SfDocumentArchiveAttachment> matched = candidates.stream()
                .filter(attachment -> resource.equals(attachment.getSourceStorageName())).toList();
        if (matched.isEmpty())
        {
            String name = firstNotBlank(item.getString("originalFilename"), item.getString("name"));
            List<SfDocumentArchiveAttachment> legacy = new ArrayList<>();
            for (SfDocumentArchiveAttachment attachment : candidates)
            {
                if (attachment.getSourceStorageName() == null && name.equalsIgnoreCase(attachment.getOriginalName()))
                {
                    if (!samePlanFile(resource, attachment.getStorageName()))
                        throw new ServiceException("旧归档附件内容不一致，保留副本");
                    legacy.add(attachment);
                }
            }
            matched = legacy;
        }
        for (SfDocumentArchiveAttachment attachment : matched)
        {
            // 历史归档记录也必须指向归档专属目录，绝不沿引用删除计划原件。
            ensureDocumentArchiveResource(attachment.getStorageName());
            if (resource.equals(attachment.getStorageName()))
                throw new ServiceException("归档记录仍引用计划原件，保留文件");
            if (trimToNull(attachment.getPreviewFileName()) != null)
                ensureDocumentArchiveResource(attachment.getPreviewFileName());
            deleteAttachment(attachment.getAttachmentId(), username);
        }
    }

    private boolean samePlanFile(String sourceResource, String archiveResource)
    {
        try
        {
            ensureDocumentArchiveResource(archiveResource);
            return Files.mismatch(planAttachmentPath(sourceResource), planAttachmentPath(archiveResource)) == -1;
        }
        catch (IOException exception)
        {
            throw new ServiceException("附件文件无法核对，保留现有资料：" + exception.getMessage());
        }
    }

    /** 文件不随数据库自动回滚；包括提交失败在内，仅清理本事务实际新建的文件和目录。 */
    private void registerCreationRollback(List<Path> createdPaths)
    {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization()
        {
            @Override
            public void afterCompletion(int status)
            {
                if (status == STATUS_COMMITTED)
                {
                    return;
                }
                for (int index = createdPaths.size() - 1; index >= 0; index--)
                {
                    Path path = createdPaths.get(index);
                    try
                    {
                        Files.deleteIfExists(path);
                    }
                    catch (DirectoryNotEmptyException ignored)
                    {
                        // 共用的归档根目录可能已被其它资料包使用，只清理仍为空的目录。
                    }
                    catch (IOException exception)
                    {
                        LOG.error("资料包创建失败，归档副本清理失败：{}", path, exception);
                    }
                }
            }
        });
    }

    /** 以计划行 ID 对应归档点；附件只能成为独立归档副本，不能引用或删除计划原件。 */
    private void copyPlanAttachments(SfDocumentArchivePackage archivePackage, SfDocumentArchivePoint point,
            SfInternalWitnessPlan source, Long actorId, String username, String displayName, List<Path> createdPaths)
    {
        if (trimToNull(source.getAttachmentJson()) == null)
        {
            return;
        }
        String attachmentName = "附件清单";
        try
        {
            Object parsed = JSON.parse(source.getAttachmentJson());
            if (!(parsed instanceof JSONArray items))
            {
                throw new ServiceException("附件数据不是有效的列表");
            }
            Set<String> names = new HashSet<>();
            for (int index = 0; index < items.size(); index++)
            {
                attachmentName = "第 " + (index + 1) + " 项附件";
                if (!(items.get(index) instanceof JSONObject item))
                {
                    throw new ServiceException("附件数据异常");
                }
                attachmentName = firstNotBlank(item.getString("originalFilename"), item.getString("name"));
                if (attachmentName.isEmpty() || !attachmentName.equals(FilenameUtils.getName(attachmentName))
                        || attachmentName.contains("..")
                        || attachmentName.length() > FileUploadUtils.DEFAULT_FILE_NAME_LENGTH)
                {
                    throw new ServiceException("附件原文件名不合法");
                }
                if (!names.add(attachmentName.toLowerCase(Locale.ROOT)))
                {
                    throw new ServiceException(DUPLICATE_ARCHIVE_ATTACHMENT_MESSAGE);
                }
                Path original = planAttachmentPath(firstNotBlank(item.getString("fileName"), item.getString("url")));
                if (!Files.isRegularFile(original))
                {
                    throw new ServiceException("来源附件原件不存在");
                }
                Path directory = Path.of(archiveUploadDirectory(archivePackage, point)).toAbsolutePath().normalize();
                Path target = directory.resolve(attachmentName).normalize();
                SfDocumentArchiveAttachment request = new SfDocumentArchiveAttachment();
                request.setOriginalName(attachmentName);
                request.setStorageName(archiveResourceName(target));
                request.setMimeType(firstNotBlank(Files.probeContentType(original)));
                SfDocumentArchiveAttachment attachment = buildAttachment(archivePackage.getPackageId(),
                        point.getPointId(), SfDocumentArchiveAttachmentCategory.WITNESS_POINT.getCode(), request,
                        actorId, username, displayName);
                attachment.setSourceStorageName(sourceStorageName(item));
                copyPlanFile(original, target, createdPaths);
                attachment.setFileSize(Files.size(target));
                String previewResource = trimToNull(item.getString("previewFileName"));
                if (previewResource != null)
                {
                    Path preview = planAttachmentPath(previewResource);
                    // 预览为可选副本；历史预览缺失时仍可使用已归档的原件。
                    if (Files.isRegularFile(preview))
                    {
                        Path previewTarget = directory.resolve("_preview").resolve(attachmentName);
                        copyPlanFile(preview, previewTarget, createdPaths);
                        attachment.setPreviewFileName(archiveResourceName(previewTarget));
                    }
                }
                archiveMapper.insertAttachment(attachment);
            }
        }
        catch (IOException | RuntimeException exception)
        {
            throw new ServiceException("来源计划 " + source.getPlanId() + " 的附件「" + attachmentName
                    + "」归档失败：" + exception.getMessage());
        }
    }

    /** 兼容旧附件的 URL 字段，但只解析本地 profile 路径，禁止联网及越界访问（含符号链接）。 */
    private Path planAttachmentPath(String resource) throws IOException
    {
        String normalized = trimToEmpty(resource).replace('\\', '/');
        if (normalized.startsWith("http://") || normalized.startsWith("https://"))
        {
            normalized = URI.create(normalized).getPath();
        }
        if (normalized == null || !normalized.startsWith(Constants.RESOURCE_PREFIX + "/"))
        {
            throw new ServiceException("来源附件路径不合法");
        }
        Path profile = Path.of(LiangYuConfig.getProfile()).toAbsolutePath().normalize();
        Path path = profile.resolve(normalized.substring((Constants.RESOURCE_PREFIX + "/").length())).normalize();
        Path existing = path;
        while (!Files.exists(existing) && existing.getParent() != null)
        {
            existing = existing.getParent();
        }
        if (!path.startsWith(profile) || !existing.toRealPath().startsWith(profile.toRealPath()))
        {
            throw new ServiceException("来源附件路径不在本地存储目录内");
        }
        return path;
    }

    /** 原名和现有归档目录保持一致，不依赖平台路径分隔符生成资源 URL。 */
    private String archiveResourceName(Path target)
    {
        Path profile = Path.of(LiangYuConfig.getProfile()).toAbsolutePath().normalize();
        if (!target.startsWith(profile.resolve(ARCHIVE_UPLOAD_DIR)))
        {
            throw new ServiceException("资料归档附件目录不合法");
        }
        return Constants.RESOURCE_PREFIX + "/" + profile.relativize(target).toString().replace('\\', '/');
    }

    /** 排他创建目标后即记录所有权，流式复制中途失败也能清理残留，绝不覆盖已有文件。 */
    private void copyPlanFile(Path source, Path target, List<Path> createdPaths) throws IOException
    {
        Path profile = Path.of(LiangYuConfig.getProfile()).toRealPath();
        List<Path> missingDirectories = new ArrayList<>();
        Path ancestor = target.getParent();
        while (!Files.exists(ancestor))
        {
            missingDirectories.add(ancestor);
            ancestor = ancestor.getParent();
        }
        if (!ancestor.toRealPath().startsWith(profile))
        {
            throw new ServiceException("资料归档附件目录不在本地存储目录内");
        }
        for (int index = missingDirectories.size() - 1; index >= 0; index--)
        {
            Path directory = missingDirectories.get(index);
            try
            {
                Files.createDirectory(directory);
                createdPaths.add(directory);
            }
            catch (FileAlreadyExistsException exception)
            {
                // 不同工号可能同时首次创建共用根目录，复用合法目录但不将其计为本次资产。
                if (!Files.isDirectory(directory) || !directory.toRealPath().startsWith(profile))
                {
                    throw exception;
                }
            }
        }
        try (var output = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE))
        {
            createdPaths.add(target);
            Files.copy(source, output);
        }
    }

    @Override
    public int updatePackage(Long packageId, SfDocumentArchivePackage request, String username)
    {
        SfDocumentArchivePackage current = requireActivePackage(packageId);
        current.setEquipmentType(trimToNull(request == null ? null : request.getEquipmentType()));
        current.setRemark(trimToNull(request == null ? null : request.getRemark()));
        current.setUpdateBy(username);
        return archiveMapper.updatePackage(current);
    }

    /**
     * 资料包删除按三张业务表同步软删除，释放唯一键并保留历史数据边界。
     */
    @Override
    @Transactional
    public int deletePackages(Long[] packageIds, String username)
    {
        if (packageIds == null || packageIds.length == 0)
        {
            throw new ServiceException("请选择需要删除的资料包");
        }
        lockPackagesForArchiveMutation(packageIds);
        List<SfDocumentArchiveAttachment> attachments = archiveMapper.selectAttachmentsByPackageIds(packageIds);
        archiveMapper.softDeleteAttachmentsByPackageIds(packageIds, username);
        archiveMapper.softDeletePointsByPackageIds(packageIds, username);
        int rows = archiveMapper.softDeletePackages(packageIds, username);
        deleteAttachmentFiles(attachments);
        return rows;
    }

    /**
     * 上传见证点资料时先落入稳定目录，再登记附件元数据并重算完成度。
     */
    @Override
    @Transactional
    public SfDocumentArchiveAttachment uploadPointAttachment(Long packageId, Long pointId, MultipartFile file,
            Long actorId, String username, String displayName)
    {
        SfDocumentArchivePackage archivePackage = requireActivePackage(packageId);
        SfDocumentArchivePoint point = requirePointInPackage(packageId, pointId);
        return uploadArchiveAttachment(archivePackage, point, file, actorId, username, displayName);
    }

    /**
     * 上传其他资料时使用资料包下的“其他资料”目录，目录结构与元数据保持一致。
     */
    @Override
    @Transactional
    public SfDocumentArchiveAttachment uploadOtherAttachment(Long packageId, MultipartFile file, Long actorId,
            String username, String displayName)
    {
        SfDocumentArchivePackage archivePackage = requireActivePackage(packageId);
        return uploadArchiveAttachment(archivePackage, null, file, actorId, username, displayName);
    }

    @Override
    @Transactional
    public SfDocumentArchiveAttachment addPointAttachment(Long packageId, Long pointId,
            SfDocumentArchiveAttachment request, Long actorId, String username, String displayName)
    {
        requirePointInPackage(packageId, pointId);
        lockPackageForArchiveMutation(packageId);
        SfDocumentArchiveAttachment attachment = buildAttachment(packageId, pointId,
                SfDocumentArchiveAttachmentCategory.WITNESS_POINT.getCode(), request, actorId, username, displayName);
        ensureNoDuplicateAttachmentName(packageId, pointId, attachment.getOriginalName());
        archiveMapper.insertAttachment(attachment);
        archiveMapper.recalculatePoint(pointId);
        archiveMapper.recalculatePackage(packageId);
        return archiveMapper.selectAttachmentById(attachment.getAttachmentId());
    }

    @Override
    @Transactional
    public SfDocumentArchiveAttachment addOtherAttachment(Long packageId, SfDocumentArchiveAttachment request,
            Long actorId, String username, String displayName)
    {
        lockPackageForArchiveMutation(packageId);
        SfDocumentArchiveAttachment attachment = buildAttachment(packageId, null,
                SfDocumentArchiveAttachmentCategory.OTHER.getCode(), request, actorId, username, displayName);
        ensureNoDuplicateAttachmentName(packageId, null, attachment.getOriginalName());
        archiveMapper.insertAttachment(attachment);
        archiveMapper.recalculatePackage(packageId);
        return archiveMapper.selectAttachmentById(attachment.getAttachmentId());
    }

    @Override
    @Transactional
    public int deleteAttachment(Long attachmentId, String username)
    {
        SfDocumentArchiveAttachment attachment = archiveMapper.selectAttachmentById(attachmentId);
        if (attachment == null)
        {
            throw new ServiceException("附件记录不存在或已删除");
        }
        lockPackageForArchiveMutation(attachment.getPackageId());
        int rows = archiveMapper.softDeleteAttachment(attachmentId, username);
        if (attachment.getPointId() != null)
        {
            archiveMapper.recalculatePoint(attachment.getPointId());
        }
        archiveMapper.recalculatePackage(attachment.getPackageId());
        deleteAttachmentFiles(List.of(attachment));
        return rows;
    }

    private SfDocumentArchiveAttachment uploadArchiveAttachment(SfDocumentArchivePackage archivePackage,
            SfDocumentArchivePoint point, MultipartFile file, Long actorId, String username, String displayName)
    {
        if (file == null || file.isEmpty())
        {
            throw new ServiceException("请选择需要上传的附件");
        }
        lockPackageForArchiveMutation(archivePackage.getPackageId());
        String originalName = archiveOriginalName(file);
        Long pointId = point == null ? null : point.getPointId();
        ensureNoDuplicateAttachmentName(archivePackage.getPackageId(), pointId, originalName);
        FileUploadUtils.UploadedFile uploadedFile = storeArchiveFile(archivePackage, point, file);
        SfDocumentArchiveAttachment request = new SfDocumentArchiveAttachment();
        request.setOriginalName(originalName);
        request.setStorageName(uploadedFile.getFileName());
        request.setPreviewFileName("");
        request.setMimeType(file.getContentType());
        request.setFileSize(file.getSize());
        try
        {
            if (point == null)
            {
                return addOtherAttachment(archivePackage.getPackageId(), request, actorId, username, displayName);
            }
            return addPointAttachment(archivePackage.getPackageId(), point.getPointId(), request, actorId, username,
                    displayName);
        }
        catch (RuntimeException exception)
        {
            deleteAttachmentFiles(uploadedFile.getFileName(), uploadedFile.getPreviewFileName());
            throw exception;
        }
    }

    private FileUploadUtils.UploadedFile storeArchiveFile(SfDocumentArchivePackage archivePackage,
            SfDocumentArchivePoint point, MultipartFile file)
    {
        try
        {
            return FileUploadUtils.uploadOriginalNameOnly(archiveUploadDirectory(archivePackage, point),
                    file, ALLOWED_EXTENSION_ARRAY, false);
        }
        catch (Exception exception)
        {
            if ("同名文件已存在".equals(exception.getMessage()))
            {
                throw new ServiceException(DUPLICATE_ARCHIVE_ATTACHMENT_MESSAGE);
            }
            throw new ServiceException("资料归档附件上传失败：" + exception.getMessage());
        }
    }

    private String archiveOriginalName(MultipartFile file)
    {
        String originalName = trimToNull(FilenameUtils.getName(file.getOriginalFilename()));
        if (originalName == null)
        {
            throw new ServiceException("附件上传失败，缺少原文件名");
        }
        return originalName;
    }

    /**
     * 资料归档同一目录内必须保持一份同名资料，避免自动改名后目录事实与业务记录不一致。
     */
    private void ensureNoDuplicateAttachmentName(Long packageId, Long pointId, String originalName)
    {
        boolean exists = archiveMapper.selectAttachmentsByPackageId(packageId).stream()
                .anyMatch(attachment -> Objects.equals(attachment.getPointId(), pointId)
                        && originalName.equalsIgnoreCase(trimToEmpty(attachment.getOriginalName())));
        if (exists)
        {
            throw new ServiceException(DUPLICATE_ARCHIVE_ATTACHMENT_MESSAGE);
        }
    }

    @Override
    public void exportPackages(HttpServletResponse response, SfDocumentArchivePackage query, Long[] ids,
            String username)
    {
        SfDocumentArchivePackage exportQuery = query == null ? new SfDocumentArchivePackage() : query;
        if (ids != null && ids.length > 0)
        {
            exportQuery = new SfDocumentArchivePackage();
            exportQuery.setPackageIds(ids);
        }
        List<SfDocumentArchivePackage> list = selectPackageList(exportQuery);
        updateExportTime(list, username);
        ExcelUtil<SfDocumentArchivePackage> util = new ExcelUtil<>(SfDocumentArchivePackage.class);
        util.exportExcel(response, list, "资料归档清单");
    }

    /**
     * 打包下载以资料包清单为最小可追溯交付物，文件存在于当前 profile 时再加入 zip。
     */
    @Override
    public void downloadPackages(HttpServletResponse response, Long[] packageIds, String username)
    {
        if (packageIds == null || packageIds.length == 0)
        {
            throw new ServiceException("请选择需要打包下载的资料包");
        }
        SfDocumentArchivePackage query = new SfDocumentArchivePackage();
        query.setPackageIds(packageIds);
        List<SfDocumentArchivePackage> packages = selectPackageList(query);
        if (packages.isEmpty())
        {
            throw new ServiceException("所选资料包不存在、已删除或无权限下载");
        }
        archiveMapper.updatePackageDownloadTime(packageIds, username, new Date());
        writeZip(response, packages);
    }

    private List<Map<String, Object>> equipmentOptions()
    {
        // 设备类型筛选按资料归档管理原型固定展示，查询值沿用 equipment_type 原始值。
        return List.of(
                Map.of("value", "", "label", "全部设备类型"),
                Map.of("value", "核电主设备", "label", "核电主设备"),
                Map.of("value", "反应堆压力容器", "label", "反应堆压力容器"),
                Map.of("value", "蒸汽发生器", "label", "蒸汽发生器"));
    }

    private void normalizeQuery(SfDocumentArchivePackage query)
    {
        if (query == null)
        {
            return;
        }
        query.setFilter(trimToNull(query.getFilter()));
        query.setEquipmentType(trimToNull(query.getEquipmentType()));
        query.setQuickFilter(trimToNull(query.getQuickFilter()));
        query.setTimeRange(trimToNull(query.getTimeRange()));
        query.setCreateTimeStart(resolveCreateTimeStart(query.getTimeRange(), query.getQuickFilter()));
        query.setCreateTimeEnd(resolveCreateTimeEnd(query.getQuickFilter()));
    }

    private Date resolveCreateTimeStart(String timeRange, String quickFilter)
    {
        LocalDate today = LocalDate.now();
        LocalDate start;
        if ("week".equals(quickFilter))
        {
            start = today.with(DayOfWeek.MONDAY);
        }
        else if ("recent30".equals(timeRange))
        {
            start = today.minusDays(29);
        }
        else if ("recent90".equals(timeRange))
        {
            start = today.minusDays(89);
        }
        else
        {
            start = today.withDayOfYear(1);
        }
        return DateUtils.toDate(start);
    }

    private Date resolveCreateTimeEnd(String quickFilter)
    {
        if (!"week".equals(quickFilter))
        {
            return null;
        }
        // 本周统计使用 [周一 00:00:00, 下周一 00:00:00) 半开区间，避免周日 23:59:59 精度误差。
        return DateUtils.toDate(LocalDate.now().with(DayOfWeek.MONDAY).plusWeeks(1));
    }

    private SfDocumentArchivePackage requireActivePackage(Long packageId)
    {
        if (packageId == null)
        {
            throw new ServiceException("资料包标识不能为空");
        }
        SfDocumentArchivePackage archivePackage = archiveMapper.selectPackageById(packageId);
        if (archivePackage == null)
        {
            throw new ServiceException("资料包不存在、已删除或无权限访问");
        }
        return archivePackage;
    }

    /**
     * 同一资料包的附件写入和完成度重算按主包行串行化，避免多文件或多用户并发上传同时更新目录统计时触发 InnoDB 死锁。
     */
    private SfDocumentArchivePackage lockPackageForArchiveMutation(Long packageId)
    {
        if (packageId == null)
        {
            throw new ServiceException("资料包标识不能为空");
        }
        SfDocumentArchivePackage archivePackage = archiveMapper.selectPackageByIdForUpdate(packageId);
        if (archivePackage == null)
        {
            throw new ServiceException("资料包不存在、已删除或无权限访问");
        }
        return archivePackage;
    }

    /**
     * 批量删除按资料包主键固定顺序加锁，避免多个删除事务因入参顺序不同形成互等。
     */
    private void lockPackagesForArchiveMutation(Long[] packageIds)
    {
        if (Arrays.stream(packageIds).anyMatch(Objects::isNull))
        {
            throw new ServiceException("资料包标识不能为空");
        }
        Arrays.stream(packageIds).distinct().sorted().forEach(this::lockPackageForArchiveMutation);
    }

    private SfDocumentArchivePoint requirePointInPackage(Long packageId, Long pointId)
    {
        requireActivePackage(packageId);
        return archiveMapper.selectPointsByPackageId(packageId).stream()
                .filter(point -> Objects.equals(point.getPointId(), pointId))
                .findFirst()
                .orElseThrow(() -> new ServiceException("见证点目录不存在、已删除或不属于当前资料包"));
    }

    private SfDocumentArchivePackage buildPackage(SfInternalWitnessPlan selectedPlan,
            List<SfInternalWitnessPlan> sourceRows, String username)
    {
        SfDocumentArchivePackage archivePackage = new SfDocumentArchivePackage();
        String projectName = firstNonBlankSnapshot(sourceRows, SfInternalWitnessPlan::getProjectName,
                selectedPlan.getProjectName());
        String componentName = firstNonBlankSnapshot(sourceRows, SfInternalWitnessPlan::getComponentName,
                selectedPlan.getComponentName());
        archivePackage.setInternalPlanId(selectedPlan.getPlanId());
        archivePackage.setJobNo(selectedPlan.getJobNo());
        archivePackage.setProjectName(projectName);
        archivePackage.setProjectType(projectTypeFromSource(selectedPlan.getSourceType()));
        archivePackage.setEquipmentType(componentName);
        archivePackage.setComponentName(componentName);
        archivePackage.setPlanStartDate(sourceRows.stream().map(SfInternalWitnessPlan::getPlannedWitnessDate)
                .filter(Objects::nonNull).min(Date::compareTo).orElse(null));
        archivePackage.setPlanEndDate(sourceRows.stream().map(SfInternalWitnessPlan::getPlannedWitnessDate)
                .filter(Objects::nonNull).max(Date::compareTo).orElse(null));
        int expectedFileCount = sourceRows.stream().mapToInt(this::expectedArchiveFileCount).sum();
        archivePackage.setWitnessPointCount(sourceRows.size());
        archivePackage.setExpectedFileCount(expectedFileCount);
        archivePackage.setUploadedFileCount(0);
        archivePackage.setCompletionRate(BigDecimal.ZERO);
        archivePackage.setMissingItemCount(expectedFileCount);
        archivePackage.setStatus(SfDocumentArchivePackageStatus.ARCHIVING.getCode());
        archivePackage.setCreateBy(username);
        archivePackage.setUpdateBy(username);
        return archivePackage;
    }

    private SfDocumentArchivePoint buildPoint(Long packageId, SfInternalWitnessPlan source, int index, String username,
            Map<String, String> witnessPointLabels, Map<String, String> planProcessLabels)
    {
        SfDocumentArchivePoint point = new SfDocumentArchivePoint();
        String witnessPointValue = trimToEmpty(source.getWitnessPointValue());
        String planProcessValue = trimToEmpty(source.getPlanProcessValue());
        String witnessPointType = normalizeWitnessPointType(source.getWitnessPointType());
        int expectedFileCount = expectedArchiveFileCount(source);
        point.setPackageId(packageId);
        point.setInternalPlanId(source.getPlanId());
        point.setWitnessPointCode(witnessPointValue);
        point.setWitnessPointName(firstNotBlank(source.getWitnessPointName(), dictLabel(witnessPointLabels, witnessPointValue)));
        point.setWitnessPointType(witnessPointType);
        point.setSourcePointName(trimToEmpty(source.getSourcePointName()));
        point.setPlanProcess(firstNotBlank(source.getPlanProcessName(), dictLabel(planProcessLabels, planProcessValue)));
        point.setPlannedWitnessDate(source.getPlannedWitnessDate());
        point.setExpectedFileCount(expectedFileCount);
        point.setUploadedFileCount(0);
        point.setMissingItemsNote("缺少 " + expectedFileCount + " 项见证点资料");
        point.setSortOrder(index + 1);
        point.setStatus(SfDocumentArchivePointStatus.PENDING.getCode());
        point.setCreateBy(username);
        point.setUpdateBy(username);
        return point;
    }

    private SfDocumentArchiveAttachment buildAttachment(Long packageId, Long pointId, Integer category,
            SfDocumentArchiveAttachment request, Long actorId, String username, String displayName)
    {
        if (request == null || trimToNull(request.getStorageName()) == null)
        {
            throw new ServiceException("附件上传失败，缺少文件服务返回信息");
        }
        String storageName = trimToNull(request.getStorageName());
        ensureDocumentArchiveResource(storageName);
        String originalName = trimToNull(request.getOriginalName());
        if (originalName == null)
        {
            originalName = storageName;
        }
        String extension = extensionOf(originalName);
        if (!ALLOWED_EXTENSIONS.contains(extension))
        {
            throw new ServiceException("附件类型不符合归档限制");
        }
        SfDocumentArchiveAttachment attachment = new SfDocumentArchiveAttachment();
        attachment.setPackageId(packageId);
        attachment.setPointId(pointId);
        attachment.setAttachmentCategory(category);
        attachment.setOriginalName(originalName);
        attachment.setStorageName(storageName);
        attachment.setPreviewFileName(trimToNull(request.getPreviewFileName()));
        attachment.setExtension(extension);
        attachment.setMimeType(trimToNull(request.getMimeType()));
        attachment.setFileSize(request.getFileSize());
        attachment.setUploadUserId(actorId);
        attachment.setUploadUserName(displayName);
        attachment.setUploadStatus(1);
        attachment.setCreateBy(username);
        attachment.setUpdateBy(username);
        return attachment;
    }

    private void hydratePackageDisplay(SfDocumentArchivePackage archivePackage)
    {
        archivePackage.setProjectTypeLabel(SfDocumentArchiveProjectType.labelOf(archivePackage.getProjectType()));
        archivePackage.setStatusLabel(SfDocumentArchivePackageStatus.labelOf(archivePackage.getStatus()));
        archivePackage.setPlanDateRange(dateRange(archivePackage.getPlanStartDate(), archivePackage.getPlanEndDate()));
        archivePackage.setWitnessPointSummary(String.format("%s 个见证点（H%s/W%s/R%s）",
                nvl(archivePackage.getWitnessPointCount()), nvl(archivePackage.getHPointCount()),
                nvl(archivePackage.getWPointCount()), nvl(archivePackage.getRPointCount())));
        archivePackage.setFileCountText(nvl(archivePackage.getUploadedFileCount()) + " / "
                + nvl(archivePackage.getExpectedFileCount()));
    }

    /**
     * 归档点保存的是来源快照；旧数据可能只保存了字典值，详情返回时补成可读标签给抽屉展示。
     */
    private void hydratePointDisplay(SfDocumentArchivePoint point, Map<String, String> witnessPointLabels,
            Map<String, String> planProcessLabels)
    {
        String witnessPointCode = trimToEmpty(point.getWitnessPointCode());
        String witnessPointName = trimToEmpty(point.getWitnessPointName());
        if (witnessPointName.isEmpty() || witnessPointName.equals(witnessPointCode))
        {
            point.setWitnessPointName(firstNotBlank(dictLabel(witnessPointLabels, witnessPointCode), witnessPointName));
        }
        String planProcess = trimToEmpty(point.getPlanProcess());
        point.setPlanProcess(firstNotBlank(dictLabel(planProcessLabels, planProcess), planProcess));
    }

    private Integer countPointType(List<SfDocumentArchivePoint> points, String typeCode)
    {
        return points.stream().mapToInt(point -> countControlPointType(point.getWitnessPointType(), typeCode)).sum();
    }

    /**
     * 资料归档的见证点目录按厂内计划行保存，但应上传资料按核电控制点串中的实际 H/W/R 数量计算。
     */
    private int expectedArchiveFileCount(SfInternalWitnessPlan source)
    {
        int controlPointCount = controlPointCount(source == null ? null : source.getWitnessPointType());
        return controlPointCount > 0 ? controlPointCount : 1;
    }

    private int controlPointCount(String witnessPointType)
    {
        return countControlPointType(witnessPointType, "H") + countControlPointType(witnessPointType, "W")
                + countControlPointType(witnessPointType, "R");
    }

    private int countControlPointType(String witnessPointType, String typeCode)
    {
        String normalized = normalizeWitnessPointType(witnessPointType);
        char expected = typeCode.charAt(0);
        int count = 0;
        for (int index = 0; index < normalized.length(); index++)
        {
            if (normalized.charAt(index) == expected)
            {
                count++;
            }
        }
        return count;
    }

    private String normalizeWitnessPointType(String witnessPointType)
    {
        return trimToEmpty(witnessPointType).toUpperCase();
    }

    private void updateExportTime(List<SfDocumentArchivePackage> list, String username)
    {
        Long[] ids = list.stream().map(SfDocumentArchivePackage::getPackageId).filter(Objects::nonNull)
                .toArray(Long[]::new);
        if (ids.length > 0)
        {
            archiveMapper.updatePackageExportTime(ids, username, new Date());
        }
    }

    private void writeZip(HttpServletResponse response, List<SfDocumentArchivePackage> packages)
    {
        String fileName = "资料包打包_" + DateUtils.dateTimeNow("yyyy-MM-dd_HHmmss") + ".zip";
        response.reset();
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''"
                + URLEncoder.encode(fileName, StandardCharsets.UTF_8));
        try (ZipOutputStream zip = new ZipOutputStream(response.getOutputStream(), StandardCharsets.UTF_8))
        {
            zip.putNextEntry(new ZipEntry("资料包清单.txt"));
            zip.write(buildManifest(packages).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (SfDocumentArchivePackage archivePackage : packages)
            {
                for (SfDocumentArchiveAttachment attachment : archiveMapper.selectAttachmentsByPackageId(
                        archivePackage.getPackageId()))
                {
                    addAttachmentToZip(zip, archivePackage, attachment);
                }
            }
        }
        catch (IOException exception)
        {
            throw new ServiceException("资料包打包下载失败：" + exception.getMessage());
        }
    }

    private String buildManifest(List<SfDocumentArchivePackage> packages)
    {
        StringBuilder builder = new StringBuilder();
        builder.append("资料归档管理打包清单\n");
        for (SfDocumentArchivePackage item : packages)
        {
            builder.append("\n工号：").append(item.getJobNo())
                    .append("\n项目：").append(item.getProjectName())
                    .append("\n部件：").append(item.getComponentName())
                    .append("\n见证点：").append(item.getWitnessPointSummary())
                    .append("\n资料数：").append(item.getFileCountText())
                    .append("\n完成度：").append(item.getCompletionRate()).append("%\n");
        }
        return builder.toString();
    }

    private void addAttachmentToZip(ZipOutputStream zip, SfDocumentArchivePackage archivePackage,
            SfDocumentArchiveAttachment attachment) throws IOException
    {
        Path filePath = resolveProfileFile(attachment.getStorageName());
        if (filePath == null || !Files.isRegularFile(filePath))
        {
            return;
        }
        String entryName = safeName(archivePackage.getJobNo()) + "/" + attachment.getAttachmentId() + "_"
                + safeName(attachment.getOriginalName());
        zip.putNextEntry(new ZipEntry(entryName));
        Files.copy(filePath, zip);
        zip.closeEntry();
    }

    private String archiveUploadDirectory(SfDocumentArchivePackage archivePackage, SfDocumentArchivePoint point)
    {
        Path base = Path.of(LiangYuConfig.getDocumentArchivePath()).normalize();
        String packageFolder = safeName(archivePackage.getJobNo(), PACKAGE_JOB_SEGMENT_LENGTH) + "_"
                + archivePackage.getPackageId();
        String attachmentFolder = point == null ? ARCHIVE_OTHER_FOLDER
                : point.getPointId() + "_" + safeName(pointFolderDisplayName(point), POINT_NAME_SEGMENT_LENGTH);
        Path target = base.resolve(packageFolder).resolve(attachmentFolder).normalize();
        if (!target.startsWith(base))
        {
            throw new ServiceException("资料归档附件目录不合法");
        }
        return target.toString();
    }

    private String pointFolderDisplayName(SfDocumentArchivePoint point)
    {
        return firstNotBlank(point.getWitnessPointName(), point.getPlanProcess(), point.getWitnessPointCode(),
                "见证点资料");
    }

    private void ensureDocumentArchiveResource(String storageName)
    {
        String normalized = trimToEmpty(storageName).replace('\\', '/');
        if (!normalized.startsWith(ARCHIVE_RESOURCE_PREFIX))
        {
            throw new ServiceException("请通过资料归档专属上传接口上传附件");
        }
    }

    private void deleteAttachmentFiles(List<SfDocumentArchiveAttachment> attachments)
    {
        for (SfDocumentArchiveAttachment attachment : attachments)
        {
            deleteAttachmentFiles(attachment.getStorageName(), attachment.getPreviewFileName());
        }
    }

    private void deleteAttachmentFiles(String... resources)
    {
        for (String resource : resources)
        {
            Path filePath = resolveProfileFile(resource);
            if (filePath == null)
            {
                continue;
            }
            try
            {
                Files.deleteIfExists(filePath);
                deleteEmptyPreviewDirectory(filePath);
            }
            catch (IOException exception)
            {
                throw new ServiceException("本地附件删除失败：" + safeName(resource));
            }
        }
    }

    private void deleteEmptyPreviewDirectory(Path deletedFilePath) throws IOException
    {
        Path parent = deletedFilePath.getParent();
        if (parent == null || !"_preview".equals(parent.getFileName().toString()))
        {
            return;
        }
        try
        {
            Files.deleteIfExists(parent);
        }
        catch (DirectoryNotEmptyException ignored)
        {
            // 只清理空的历史预览目录，目录内还有其它预览副本时保留。
        }
    }

    private Path resolveProfileFile(String resource)
    {
        String normalized = trimToNull(resource);
        if (normalized == null)
        {
            return null;
        }
        Path profile = Path.of(LiangYuConfig.getProfile()).normalize();
        String relativeResource = profileRelativeResource(normalized);
        if (trimToNull(relativeResource) == null)
        {
            throw new ServiceException("附件路径不合法：" + safeName(resource));
        }
        Path candidate = profile.resolve(relativeResource).normalize();
        if (!candidate.startsWith(profile))
        {
            throw new ServiceException("附件路径不在本地存储目录内：" + safeName(resource));
        }
        return candidate;
    }

    /**
     * 数据库存储的是 /profile/... 静态资源路径，物理删除前必须转成 profile 下的相对路径。
     */
    private String profileRelativeResource(String resource)
    {
        String normalized = resource.replace('\\', '/');
        if (normalized.equals(Constants.RESOURCE_PREFIX) || normalized.startsWith(Constants.RESOURCE_PREFIX + "/"))
        {
            normalized = normalized.substring(Constants.RESOURCE_PREFIX.length());
        }
        while (normalized.startsWith("/"))
        {
            normalized = normalized.substring(1);
        }
        return normalized;
    }

    private Integer projectTypeFromSource(Integer sourceType)
    {
        return Integer.valueOf(0).equals(sourceType)
                ? SfDocumentArchiveProjectType.NUCLEAR.getCode()
                : SfDocumentArchiveProjectType.NORMAL.getCode();
    }

    /**
     * 资料包按工号聚合创建，入口 planId 所在行可能缺少快照字段，需要优先从同工号来源行中取可用值。
     */
    private String firstNonBlankSnapshot(List<SfInternalWitnessPlan> rows,
            Function<SfInternalWitnessPlan, String> valueGetter, String fallback)
    {
        if (rows != null)
        {
            for (SfInternalWitnessPlan row : rows)
            {
                if (row == null)
                {
                    continue;
                }
                String value = trimToNull(valueGetter.apply(row));
                if (value != null)
                {
                    return value;
                }
            }
        }
        return trimToEmpty(fallback);
    }

    private String dateRange(Date start, Date end)
    {
        String startText = start == null ? "" : DateUtils.parseDateToStr("yyyy-MM-dd", start);
        String endText = end == null ? "" : DateUtils.parseDateToStr("yyyy-MM-dd", end);
        if (startText.isEmpty() && endText.isEmpty())
        {
            return "";
        }
        return startText + " ~ " + endText;
    }

    private String extensionOf(String fileName)
    {
        int index = fileName == null ? -1 : fileName.lastIndexOf('.');
        return index >= 0 && index < fileName.length() - 1 ? fileName.substring(index + 1).toLowerCase() : "";
    }

    private String safeName(String name)
    {
        return trimToNull(name) == null ? "-" : name.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private String safeName(String name, int maxLength)
    {
        String safe = safeName(name);
        return safe.length() > maxLength ? safe.substring(0, maxLength) : safe;
    }

    private String trimToNull(String value)
    {
        if (value == null)
        {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String trimToEmpty(String value)
    {
        String trimmed = trimToNull(value);
        return trimmed == null ? "" : trimmed;
    }

    private Map<String, String> witnessPointLabels()
    {
        return dictLabelMap(WITNESS_POINT_DICT);
    }

    private Map<String, String> planProcessLabels()
    {
        return dictLabelMap(PLAN_PROCESS_DICT);
    }

    private Map<String, String> dictLabelMap(String dictType)
    {
        if (dictDataService == null)
        {
            return Map.of();
        }
        List<SfDictData> rows = dictDataService.selectDictDataByDictType(dictType);
        if (rows == null)
        {
            return Map.of();
        }
        return rows.stream()
                .filter(row -> row != null && trimToNull(row.getDictValue()) != null)
                .collect(Collectors.toMap(row -> trimToEmpty(row.getDictValue()),
                        row -> trimToEmpty(row.getDictLabel()), (left, right) -> left));
    }

    private String dictLabel(Map<String, String> labels, String value)
    {
        if (value == null)
        {
            return "";
        }
        return labels.getOrDefault(value, value);
    }

    private String firstNotBlank(String... values)
    {
        for (String value : values)
        {
            String text = trimToEmpty(value);
            if (!text.isEmpty())
            {
                return text;
            }
        }
        return "";
    }

    private int nvl(Integer value)
    {
        return value == null ? 0 : value;
    }
}
