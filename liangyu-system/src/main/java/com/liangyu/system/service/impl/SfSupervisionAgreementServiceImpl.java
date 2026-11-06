package com.liangyu.system.service.impl;

import java.io.File;
import java.text.Normalizer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.SfSupervisionAgreementCurrentViewExportRequest;
import com.liangyu.system.enums.BusinessYesNo;
import com.liangyu.system.enums.SfSupervisionAgreementDecomposeStatus;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.mapper.SysMenuMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfSupervisionAgreementService;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.utils.SfImportDictResolver;
import com.liangyu.system.utils.OptionSearchUtils;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISfSupervisionAgreementService.ImportRowContext;

/**
 * 监造协议台账 Service 实现。
 *
 * 功能职责：实现监造协议台账查询、保存、删除、导入校验和协议风险识别。
 * 输入：Controller 传入的页面表单、筛选条件、Excel 明细、协议联合键列表和当前操作人。
 * 输出：台账数据、数据库影响行数、导入结果或风险识别结果。
 * 约束：有效记录按厂内工号及容量全局唯一，产品类型和可配置字段必须使用当前有效值。
 * 提醒触发扩展点：本实现不包含真实提醒触发逻辑。待通知设置、通知待办、厂内/供方见证计划模块落地后，
 * 在见证计划创建或下达流程中调用 selectAgreementRisks 识别风险，按通知配置发送待办并回写 remind_status。
 *
 * @author codex
 */
@Service
public class SfSupervisionAgreementServiceImpl implements ISfSupervisionAgreementService
{
    @Autowired
    private ISysNotificationService notificationService;

    @Autowired
    private com.liangyu.system.service.ISysWorkflowInstanceService workflowInstanceService;
    private static final String AGREEMENT_STATUS_DICT = "agreement_status";

    private static final String SUPERVISOR_PARTY_DICT = "supervisor_party";

    /** 导入模板中“是否核电”的表头，用于判断旧版模板是否缺少该列。 */
    private static final String IS_NUCLEAR_COLUMN = "是否核电";

    private static final String SUPERVISION_AGREEMENT_LIST_PERMS = "basicSettings:supervisionAgreement:list";

    private static final int NO_SUPERVISION_STATUS = 3;

    private static final String AGREEMENT_RISK_STATUS_DICT = "sf_agreement_risk_status";

    private static final String REMIND_STATUS_PENDING = "0";

    private static final String REMIND_STATUS_SENT = "1";

    private static final String REMIND_STATUS_HANDLED = "2";

    private static final List<String> ATTACHMENT_ALLOWED_EXTENSIONS =
        List.of("pdf", "doc", "docx", "xls", "xlsx", "jpg", "jpeg", "png");

    private static final long BYTES_PER_MB = 1024 * 1024L;

    private static final long ATTACHMENT_MAX_FILE_SIZE = 10 * BYTES_PER_MB;

    private static final int ATTACHMENT_MAX_COUNT = 20;

    private static final long ATTACHMENT_MAX_TOTAL_SIZE = 100 * BYTES_PER_MB;

    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SfSupervisionAgreementMapper agreementMapper;

    @Autowired
    private SfWitnessPointTemplateMapper witnessPointTemplateMapper;

    @Autowired
    private ISfDictDataService dictDataService;

    @Autowired
    private SysMenuMapper menuMapper;

    @Autowired
    private SysUserMapper sysUserMapper;

    /**
     * 查询监造协议模块元数据。
     *
     * @return 字典类型和附件策略
     */
    @Override
    public Map<String, Object> selectSupervisionAgreementMeta()
    {
        Map<String, Object> dictTypes = new LinkedHashMap<>();
        dictTypes.put("agreementStatus", AGREEMENT_STATUS_DICT);
        dictTypes.put("supervisorParty", SUPERVISOR_PARTY_DICT);

        Map<String, Object> attachmentPolicy = new LinkedHashMap<>();
        attachmentPolicy.put("allowedExtensions", ATTACHMENT_ALLOWED_EXTENSIONS);
        attachmentPolicy.put("maxFileSize", ATTACHMENT_MAX_FILE_SIZE);
        attachmentPolicy.put("maxCount", ATTACHMENT_MAX_COUNT);
        attachmentPolicy.put("maxTotalSize", ATTACHMENT_MAX_TOTAL_SIZE);

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("menuId", supervisionAgreementMenuId());
        meta.put("decomposeStatusOptions", SfSupervisionAgreementDecomposeStatus.options());
        meta.put("dictTypes", dictTypes);
        meta.put("attachmentPolicy", attachmentPolicy);
        return meta;
    }

    /** 模块内远程查询产品类型，数据源只取当前有效见证点模板。 */
    @Override
    public List<Map<String, Object>> selectProductTypeOptions(String keyword, String selectedValue, Integer pageNum,
            Integer pageSize)
    {
        return witnessPointTemplateMapper.selectTemplateProductTypeOptions(
            OptionSearchUtils.normalizeKeyword(keyword), StringUtils.trimToEmpty(selectedValue),
            OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize));
    }

    /**
     * Resolve the supervision agreement page menu id for scoped business dictionaries.
     *
     * @return menu id, or null when the menu seed is missing
     */
    private Long supervisionAgreementMenuId()
    {
        return menuMapper.selectMenuList(new SysMenu()).stream()
            .filter(menu -> "C".equals(menu.getMenuType()))
            .filter(menu -> SUPERVISION_AGREEMENT_LIST_PERMS.equals(menu.getPerms()))
            .map(SysMenu::getMenuId)
            .findFirst()
            .orElse(null);
    }

    /**
     * 查询监造协议台账列表。
     *
     * @param agreement 查询条件
     * @return 监造协议台账列表
     */
    @Override
    public List<SfSupervisionAgreement> selectSupervisionAgreementList(SfSupervisionAgreement agreement)
    {
        List<SfSupervisionAgreement> list = agreementMapper.selectSupervisionAgreementList(agreement);
        translatePersonFields(list);
        return list;
    }

    /**
     * 根据ID查询监造协议台账。
     *
     * @param agreementId 台账ID
     * @return 监造协议台账
     */
    @Override
    public SfSupervisionAgreement selectSupervisionAgreementById(Long agreementId)
    {
        SfSupervisionAgreement agreement = agreementMapper.selectSupervisionAgreementById(agreementId);
        if (agreement != null)
        {
            translatePersonFields(List.of(agreement));
        }
        return agreement;
    }

    /**
     * 根据ID集合批量查询有效监造协议台账。
     *
     * @param agreementIds 台账ID集合
     * @return 已注入人员展示姓名的台账列表，不保证返回顺序
     */
    @Override
    public List<SfSupervisionAgreement> selectSupervisionAgreementByIds(List<Long> agreementIds)
    {
        if (agreementIds == null || agreementIds.isEmpty())
        {
            return List.of();
        }
        List<SfSupervisionAgreement> list = agreementMapper.selectSupervisionAgreementByIds(agreementIds);
        translatePersonFields(list);
        return list;
    }

    /**
     * 按当前用户提交的受控列表视图导出监造协议台账。
     *
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    @Override
    public void exportCurrentView(HttpServletResponse response, SfSupervisionAgreementCurrentViewExportRequest request)
    {
        validateCurrentViewRequest(request);
        Map<String, String> agreementStatusLabels = dictLabelMap(AGREEMENT_STATUS_DICT);
        Map<String, String> supervisorPartyLabels = dictLabelMap(SUPERVISOR_PARTY_DICT);
        List<CurrentViewExcelExporter.Column<SfSupervisionAgreement>> columns = resolveCurrentViewColumns(
            request.getView().getColumns(), currentViewRegistry(agreementStatusLabels, supervisorPartyLabels));
        columns = currentViewExportColumnTitleResolver.resolve(
            request.getView().getTableName(), columns);
        List<SfSupervisionAgreement> rows = resolveCurrentViewAgreements(request);
        if (rows.isEmpty())
        {
            throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                ? "当前筛选条件下没有可导出的监造协议台账" : "请选择要导出的监造协议台账");
        }
        CurrentViewExcelExporter.export(response, rows, columns, "监造协议台账当前列表",
            "监造协议台账当前列表.xlsx");
    }

    /** 校验当前视图导出请求结构、表格标识和排序参数。 */
    private void validateCurrentViewRequest(SfSupervisionAgreementCurrentViewExportRequest request)
    {
        if (request == null)
        {
            throw badRequest("导出参数不能为空");
        }
        request.assertNoUnknownFields();
        if (request.getScope() == null)
        {
            throw badRequest("导出范围必须为 ALL 或 SELECTED");
        }
        if (request.getView() == null || StringUtils.isBlank(request.getView().getTableName()))
        {
            throw badRequest("当前视图表格标识不能为空");
        }
        if (!"basic-supervision-agreement".equals(request.getView().getTableName()))
        {
            throw badRequest("当前接口不支持表格标识：" + request.getView().getTableName());
        }
        if (request.getView().getColumns() == null || request.getView().getColumns().isEmpty())
        {
            throw badRequest("当前视图至少保留一个可导出业务列");
        }
        if (StringUtils.isBlank(request.getOrderByColumn()) && StringUtils.isNotBlank(request.getIsAsc()))
        {
            throw badRequest("排序方向必须与排序字段同时提交");
        }
    }

    /** 按导出范围查询数据，并保持选择顺序或应用当前显式排序。 */
    private List<SfSupervisionAgreement> resolveCurrentViewAgreements(
            SfSupervisionAgreementCurrentViewExportRequest request)
    {
        List<SfSupervisionAgreement> agreements;
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            List<Long> selectedIds = normalizeSelectedAgreementIds(request.getAgreementIds());
            SfSupervisionAgreement query = new SfSupervisionAgreement();
            query.getParams().put("exportSummary", Boolean.TRUE);
            query.getParams().put("exportAgreementIds", selectedIds);
            Map<Long, SfSupervisionAgreement> agreementsById = new LinkedHashMap<>();
            for (SfSupervisionAgreement agreement : selectSupervisionAgreementList(query))
            {
                agreementsById.put(agreement.getAgreementId(), agreement);
            }
            agreements = new ArrayList<>();
            for (Long agreementId : selectedIds)
            {
                SfSupervisionAgreement agreement = agreementsById.get(agreementId);
                if (agreement == null)
                {
                    throw badRequest("监造协议台账ID " + agreementId + " 不存在或已失效");
                }
                agreements.add(agreement);
            }
        }
        else
        {
            SfSupervisionAgreement query = new SfSupervisionAgreement();
            query.getParams().put("exportSummary", Boolean.TRUE);
            query.setFactoryJobNoCapacity(StringUtils.trimToNull(request.getFactoryJobNoCapacity()));
            query.setProjectName(StringUtils.trimToNull(request.getProjectName()));
            query.setProductType(StringUtils.trimToNull(request.getProductType()));
            query.setAgreementStatus(request.getAgreementStatus());
            query.setSupervisorParty(StringUtils.trimToNull(request.getSupervisorParty()));
            query.setOwnerNames(StringUtils.trimToNull(request.getOwnerNames()));
            query.setHasAbWitness(request.getHasAbWitness());
            query.setFilter(StringUtils.trimToNull(request.getFilter()));
            agreements = new ArrayList<>(selectSupervisionAgreementList(query));
        }
        if (StringUtils.isNotBlank(request.getOrderByColumn()))
        {
            agreements.sort(currentViewComparator(request.getOrderByColumn(), request.getIsAsc()));
        }
        return agreements;
    }

    /** 校验所选台账ID，任一非法或重复值都会终止整次导出。 */
    private List<Long> normalizeSelectedAgreementIds(List<Long> agreementIds)
    {
        if (agreementIds == null || agreementIds.isEmpty())
        {
            throw badRequest("请选择要导出的监造协议台账");
        }
        LinkedHashSet<Long> normalized = new LinkedHashSet<>();
        for (Long agreementId : agreementIds)
        {
            if (agreementId == null || agreementId <= 0)
            {
                throw badRequest("监造协议台账ID必须为正整数");
            }
            if (!normalized.add(agreementId))
            {
                throw badRequest("监造协议台账ID存在重复值：" + agreementId);
            }
        }
        return new ArrayList<>(normalized);
    }

    /** 注册监造协议台账页面允许导出的业务列及显示值转换。 */
    private Map<String, CurrentViewExcelExporter.Column<SfSupervisionAgreement>> currentViewRegistry(
            Map<String, String> agreementStatusLabels, Map<String, String> supervisorPartyLabels)
    {
        Map<String, CurrentViewExcelExporter.Column<SfSupervisionAgreement>> registry = new LinkedHashMap<>();
        registry.put("factoryJobNoCapacity", registeredColumn("factoryJobNoCapacity", "厂内工号及容量", 170,
            SfSupervisionAgreement::getFactoryJobNoCapacity));
        registry.put("scheduleP1", registeredColumn("scheduleP1", "排产情况（P1）", 140,
            agreement -> agreement.getScheduleP1() == null ? ""
                : DateUtils.parseDateToStr("yyyy-MM-dd", agreement.getScheduleP1())));
        registry.put("maintenanceStatusLabel", registeredColumn("maintenanceStatusLabel", "维护状态", 130,
            SfSupervisionAgreement::getMaintenanceStatusLabel));
        registry.put("productType", registeredColumn("productType", "产品类型", 140,
            SfSupervisionAgreement::getProductType));
        registry.put("isNuclear", registeredColumn("isNuclear", "是否核电", 110,
            agreement -> yesNoLabel(agreement.getIsNuclear())));
        registry.put("projectName", registeredColumn("projectName", "项目名称", 180,
            SfSupervisionAgreement::getProjectName));
        registry.put("contractNo", registeredColumn("contractNo", "合同号", 150,
            SfSupervisionAgreement::getContractNo));
        registry.put("purchasePackageNo", registeredColumn("purchasePackageNo", "采购包号", 150,
            SfSupervisionAgreement::getPurchasePackageNo));
        registry.put("agreementStatus", registeredColumn("agreementStatus", "监造协议/ITP/MQCP签订情况", 220,
            agreement -> dictLabel(agreementStatusLabels, agreement.getAgreementStatus())));
        registry.put("supervisorParty", registeredColumn("supervisorParty", "监理方", 150,
            agreement -> dictLabel(supervisorPartyLabels, agreement.getSupervisorParty())));
        registry.put("supervisors", registeredColumn("supervisors", "监理", 130,
            agreement -> personDisplayValue(agreement.getSupervisorNames(), agreement.getSupervisors())));
        registry.put("decomposeStatus", registeredColumn("decomposeStatus", "见证计划分解情况", 150,
            agreement -> decomposeStatusLabel(agreement.getDecomposeStatus())));
        registry.put("ownerNames", registeredColumn("ownerNames", "负责人", 150,
            agreement -> personDisplayValue(agreement.getOwnerDisplayNames(), agreement.getOwnerNames())));
        registry.put("hasAbWitness", registeredColumn("hasAbWitness", "含A、B类见证点", 130,
            agreement -> yesNoLabel(agreement.getHasAbWitness())));
        registry.put("focusContent", registeredColumn("focusContent", "需重点关注内容", 220,
            SfSupervisionAgreement::getFocusContent));
        registry.put("internalWitnessCount", registeredColumn("internalWitnessCount", "厂内见证点数", 130,
            SfSupervisionAgreement::getInternalWitnessCount));
        registry.put("supplierWitnessCount", registeredColumn("supplierWitnessCount", "供方见证点数", 130,
            SfSupervisionAgreement::getSupplierWitnessCount));
        registry.put("sourceFileName", registeredColumn("sourceFileName", "来源文件", 240,
            SfSupervisionAgreement::getSourceFileName));
        registry.put("remindStatus", registeredColumn("remindStatus", "提醒状态", 120,
            SfSupervisionAgreement::getRemindStatus));
        registry.put("createTime", registeredColumn("createTime", "创建时间", 180,
            agreement -> DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", agreement.getCreateTime())));
        registry.put("updateTime", registeredColumn("updateTime", "更新时间", 180,
            agreement -> DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", agreement.getUpdateTime())));
        registry.put("remark", registeredColumn("remark", "备注", 240,
            SfSupervisionAgreement::getRemark));
        CurrentViewAuditColumns.register("basic-supervision-agreement", registry, sysUserMapper);
        return registry;
    }

    /** 创建一个代码注册的当前视图导出列。 */
    private <T> CurrentViewExcelExporter.Column<T> registeredColumn(String key, String title, int width,
            Function<T, Object> extractor)
    {
        return new CurrentViewExcelExporter.Column<>(key, title, width, extractor);
    }

    /** 按前端最终列顺序解析白名单列，并校验重复列和列宽。 */
    private <T> List<CurrentViewExcelExporter.Column<T>> resolveCurrentViewColumns(
            List<ExportViewColumn> requested, Map<String, CurrentViewExcelExporter.Column<T>> registry)
    {
        List<CurrentViewExcelExporter.Column<T>> resolved = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ExportViewColumn requestColumn : requested)
        {
            if (requestColumn == null || StringUtils.isBlank(requestColumn.getColumnKey()))
            {
                throw badRequest("当前视图存在空列标识");
            }
            String columnKey = requestColumn.getColumnKey().trim();
            if (!seen.add(columnKey))
            {
                throw badRequest("当前视图存在重复列：" + columnKey);
            }
            CurrentViewExcelExporter.Column<T> registered = registry.get(columnKey);
            if (registered == null)
            {
                throw badRequest("当前视图包含未注册或不可导出的列：" + columnKey);
            }
            Integer requestedWidth = requestColumn.getWidth();
            if (requestedWidth != null && (requestedWidth < 80 || requestedWidth > 2000))
            {
                throw badRequest("列宽必须在80到2000像素之间：" + columnKey);
            }
            int width = requestedWidth == null ? registered.width() : requestedWidth;
            resolved.add(new CurrentViewExcelExporter.Column<>(registered.key(), registered.title(), width,
                registered.valueExtractor()));
        }
        return resolved;
    }

    /** 按当前页面允许的字段和方向构造稳定排序。 */
    private Comparator<SfSupervisionAgreement> currentViewComparator(String orderByColumn, String isAsc)
    {
        Comparator<SfSupervisionAgreement> comparator = switch (StringUtils.defaultString(orderByColumn))
        {
            case "factoryJobNoCapacity" -> Comparator.comparing(SfSupervisionAgreement::getFactoryJobNoCapacity,
                Comparator.nullsLast(String::compareTo));
            case "scheduleP1" -> Comparator.comparing(SfSupervisionAgreement::getScheduleP1,
                Comparator.nullsLast(Comparator.naturalOrder()));
            case "maintenanceStatusLabel" -> Comparator.comparing(SfSupervisionAgreement::getMaintenanceStatus,
                Comparator.nullsLast(Comparator.naturalOrder()));
            case "productType" -> Comparator.comparing(SfSupervisionAgreement::getProductType,
                Comparator.nullsLast(String::compareTo));
            case "projectName" -> Comparator.comparing(SfSupervisionAgreement::getProjectName,
                Comparator.nullsLast(String::compareTo));
            case "contractNo" -> Comparator.comparing(SfSupervisionAgreement::getContractNo,
                Comparator.nullsLast(String::compareTo));
            case "purchasePackageNo" -> Comparator.comparing(SfSupervisionAgreement::getPurchasePackageNo,
                Comparator.nullsLast(String::compareTo));
            case "agreementStatus" -> Comparator.comparing(SfSupervisionAgreement::getAgreementStatus,
                Comparator.nullsLast(Integer::compareTo));
            case "supervisorParty" -> Comparator.comparing(SfSupervisionAgreement::getSupervisorParty,
                Comparator.nullsLast(String::compareTo));
            case "supervisors" -> Comparator.comparing(SfSupervisionAgreement::getSupervisors,
                Comparator.nullsLast(String::compareTo));
            case "decomposeStatus" -> Comparator.comparing(SfSupervisionAgreement::getDecomposeStatus,
                Comparator.nullsLast(String::compareTo));
            case "ownerNames" -> Comparator.comparing(SfSupervisionAgreement::getOwnerNames,
                Comparator.nullsLast(String::compareTo));
            case "hasAbWitness" -> Comparator.comparing(SfSupervisionAgreement::getHasAbWitness,
                Comparator.nullsLast(Integer::compareTo));
            case "isNuclear" -> Comparator.comparing(SfSupervisionAgreement::getIsNuclear,
                Comparator.nullsLast(Integer::compareTo));
            case "focusContent" -> Comparator.comparing(SfSupervisionAgreement::getFocusContent,
                Comparator.nullsLast(String::compareTo));
            case "internalWitnessCount" -> Comparator.comparing(SfSupervisionAgreement::getInternalWitnessCount,
                Comparator.nullsLast(Integer::compareTo));
            case "supplierWitnessCount" -> Comparator.comparing(SfSupervisionAgreement::getSupplierWitnessCount,
                Comparator.nullsLast(Integer::compareTo));
            case "sourceFileName" -> Comparator.comparing(SfSupervisionAgreement::getSourceFileName,
                Comparator.nullsLast(String::compareTo));
            case "remindStatus" -> Comparator.comparing(SfSupervisionAgreement::getRemindStatus,
                Comparator.nullsLast(String::compareTo));
            case "createTime" -> Comparator.comparing(SfSupervisionAgreement::getCreateTime,
                Comparator.nullsLast(Comparator.naturalOrder()));
            case "updateTime" -> Comparator.comparing(SfSupervisionAgreement::getUpdateTime,
                Comparator.nullsLast(Comparator.naturalOrder()));
            case "remark" -> Comparator.comparing(SfSupervisionAgreement::getRemark,
                Comparator.nullsLast(String::compareTo));
            case "createBy" -> Comparator.comparing(SfSupervisionAgreement::getCreateBy,
                Comparator.nullsLast(String::compareTo));
            case "updateBy" -> Comparator.comparing(SfSupervisionAgreement::getUpdateBy,
                Comparator.nullsLast(String::compareTo));
            default -> throw badRequest("当前列表不支持排序字段：" + orderByColumn);
        };
        if ("descending".equalsIgnoreCase(isAsc) || "desc".equalsIgnoreCase(isAsc))
        {
            comparator = comparator.reversed();
        }
        else if (StringUtils.isNotBlank(isAsc) && !"ascending".equalsIgnoreCase(isAsc)
                && !"asc".equalsIgnoreCase(isAsc))
        {
            throw badRequest("当前列表不支持排序方向：" + isAsc);
        }
        return comparator.thenComparing(SfSupervisionAgreement::getAgreementId, Comparator.nullsLast(Long::compareTo));
    }

    /** 读取启用字典项形成存储值到显示名称的映射。 */
    private Map<String, String> dictLabelMap(String dictType)
    {
        Map<String, String> labels = new LinkedHashMap<>();
        List<SfDictData> dataList = dictDataService.selectDictDataByDictType(dictType);
        if (dataList != null)
        {
            for (SfDictData data : dataList)
            {
                labels.put(data.getDictValue(), data.getDictLabel());
            }
        }
        return labels;
    }

    /** 将字典存储值转换为显示名称，无法匹配时保留原值用于追溯。 */
    private String dictLabel(Map<String, String> labels, Object value)
    {
        String key = value == null ? "" : String.valueOf(value);
        return labels.getOrDefault(key, key);
    }

    /** 将分解状态转换为页面显示名称，历史空值按未分解展示。 */
    private String decomposeStatusLabel(String value)
    {
        String code = StringUtils.defaultIfBlank(value,
            SfSupervisionAgreementDecomposeStatus.UNDECOMPOSED.getCode()).trim();
        SfSupervisionAgreementDecomposeStatus status = SfSupervisionAgreementDecomposeStatus.fromCode(code);
        return status == null ? code : status.getLabel();
    }

    /** 将人员展示姓名回退到原存储值，确保历史姓名串和无法翻译的ID可追溯。 */
    private String personDisplayValue(String displayNames, String storedValue)
    {
        return StringUtils.isNotBlank(displayNames) ? displayNames : StringUtils.defaultString(storedValue);
    }

    /** 将0/1业务值转换为页面显示的是/否。 */
    private String yesNoLabel(Integer value)
    {
        Integer code = BusinessYesNo.parseCode(value);
        return code == null ? (value == null ? "" : String.valueOf(value))
            : Integer.valueOf(1).equals(code) ? "是" : "否";
    }

    /** 构造HTTP 400语义的可修正导出错误。 */
    private ServiceException badRequest(String message)
    {
        return new ServiceException(message, HttpStatus.BAD_REQUEST);
    }

    /**
     * 新增监造协议台账。
     *
     * @param agreement 监造协议台账
     * @return 数据库影响行数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertSupervisionAgreement(SfSupervisionAgreement agreement)
    {
        normalize(agreement);
        validateAgreement(agreement, new HashMap<>());
        if (!checkBusinessKeyUnique(agreement))
        {
            throw new ServiceException("新增失败：厂内工号及容量已存在");
        }
        normalizeAndValidateAttachments(agreement);
        agreement.setCreateTime(DateUtils.getNowDate());
        int rows = agreementMapper.insertSupervisionAgreement(agreement);
        if (rows > 0)
        {
            refreshDecomposeStatusByAgreementIds(List.of(agreement.getAgreementId()));
            notificationService.syncSupervisionAgreement(agreement.getAgreementId());
        }
        return rows;
    }

    /**
     * 修改监造协议台账。
     *
     * @param agreement 监造协议台账
     * @return 数据库影响行数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateSupervisionAgreement(SfSupervisionAgreement agreement)
    {
        agreementMapper.selectOwnerAgreementForUpdate(agreement.getAgreementId());
        normalize(agreement);
        validateAgreement(agreement, new HashMap<>());
        normalizeAndValidateAttachments(agreement);
        if (!checkBusinessKeyUnique(agreement))
        {
            throw new ServiceException("修改失败：厂内工号及容量已存在");
        }
        agreement.setUpdateTime(DateUtils.getNowDate());
        int rows = agreementMapper.updateSupervisionAgreement(agreement);
        if (rows > 0 && workflowInstanceService != null)
            workflowInstanceService.syncQualityReleaseOwners(List.of(agreement.getAgreementId()));
        if (rows > 0)
        {
            refreshDecomposeStatusByAgreementIds(List.of(agreement.getAgreementId()));
            notificationService.syncSupervisionAgreement(agreement.getAgreementId());
        }
        return rows;
    }

    /**
     * 批量删除监造协议台账。
     *
     * @param agreementIds 台账ID数组
     * @return 数据库影响行数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteSupervisionAgreementByIds(Long[] agreementIds, String operName)
    {
        if (agreementIds == null || agreementIds.length == 0)
        {
            throw new ServiceException("请选择要删除的监造协议台账");
        }
        List<Long> orderedAgreementIds = java.util.Arrays.stream(agreementIds).distinct().sorted().toList();
        for (Long id : orderedAgreementIds) agreementMapper.selectOwnerAgreementForUpdate(id);
        int rows = agreementMapper.softDeleteSupervisionAgreementByIds(agreementIds, operName);
        if (workflowInstanceService != null) workflowInstanceService.syncQualityReleaseOwners(orderedAgreementIds);
        for (Long agreementId : agreementIds)
        {
            notificationService.syncSupervisionAgreement(agreementId);
        }
        return rows;
    }

    /**
     * 导入监造协议台账。
     *
     * @param agreementList Excel 解析后的台账列表
     * @param overwriteExisting 是否覆盖已存在联合键
     * @param operName 操作人
     * @return 导入结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importSupervisionAgreement(List<SfSupervisionAgreement> agreementList,
        boolean overwriteExisting, String operName)
    {
        return importSupervisionAgreement(agreementList, overwriteExisting, operName, List.of());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importSupervisionAgreement(List<SfSupervisionAgreement> agreementList,
        boolean overwriteExisting, String operName, List<ImportRowContext> rowContexts)
    {
        if (agreementList == null || agreementList.isEmpty())
        {
            throw new ServiceException("导入失败：监造协议台账不能为空");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        List<ErrorDetail> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        Set<String> importKeys = new HashSet<>();
        Map<String, SfSupervisionAgreement> existingByKey = new HashMap<>();
        Map<String, List<SfDictData>> dictCache = new HashMap<>();
        // 仅在本次导入中共用有效工号与产品校验结果；下次请求重新读取数据库。
        Map<String, Boolean> productTypes = new HashMap<>();
        List<String> jobNos = agreementList.stream().filter(Objects::nonNull)
            .map(SfSupervisionAgreement::getFactoryJobNoCapacity).map(StringUtils::trimToNull)
            .filter(Objects::nonNull).distinct().toList();
        Map<String, List<SfSupervisionAgreement>> existingMatches = new HashMap<>();
        if (!jobNos.isEmpty())
        {
            for (SfSupervisionAgreement existing : agreementMapper.selectSupervisionAgreementsByJobNos(jobNos))
            {
                existingMatches.computeIfAbsent(existing.getFactoryJobNoCapacity(), key -> new ArrayList<>())
                    .add(existing);
            }
        }

        PersonLookup personLookup = buildPersonLookup();
        // 导入前按姓名批量翻译为 userId，翻译失败的行记录警告但不阻断
        for (int i = 0; i < agreementList.size(); i++)
        {
            SfSupervisionAgreement agreement = agreementList.get(i);
            ImportRowContext rowContext = i < rowContexts.size() ? rowContexts.get(i)
                : new ImportRowContext(null, i + 2, Map.of());
            int rowNumber = rowContext.rowNumber() == null ? i + 2 : rowContext.rowNumber();
            try
            {
                normalizeImportFields(agreement);
                validateImportAgreement(agreement, rowContext, dictCache, productTypes, personLookup, errors);
                if (hasRowErrors(errors, rowNumber))
                {
                    continue;
                }
                // 空工号无法识别为同一台账：不做文件内判重和覆盖匹配，每行都新增。
                if (agreement.getFactoryJobNoCapacity() != null)
                {
                    String canonicalKey = canonicalBusinessKeyPart(agreement.getFactoryJobNoCapacity());
                    if (!importKeys.add(canonicalKey))
                    {
                        addImportError(errors, rowContext, "厂内工号及容量", "厂内工号及容量在导入文件中重复");
                    }
                    else
                    {
                        List<SfSupervisionAgreement> matches = existingMatches
                            .getOrDefault(agreement.getFactoryJobNoCapacity(), List.of());
                        if (matches.size() > 1)
                        {
                            addImportError(errors, rowContext, "厂内工号及容量",
                                "厂内工号及容量存在多条有效历史数据，请先清理重复台账");
                            continue;
                        }
                        SfSupervisionAgreement existed = matches.isEmpty() ? null : matches.get(0);
                        existingByKey.put(canonicalKey, existed);
                        if (existed != null && !overwriteExisting)
                        {
                            addImportError(errors, rowContext, "厂内工号及容量",
                                "厂内工号及容量已存在，如需更新请勾选覆盖已有数据");
                        }
                    }
                }
                collectSupplementWarnings(agreement, rowNumber, warnings);
            }
            catch (ServiceException e)
            {
                addImportError(errors, rowContext, null, e.getMessage());
            }
        }

        result.put("total", agreementList.size());
        result.put("failed", errors.isEmpty() ? 0 : agreementList.size());
        result.put("failedCount", errors.isEmpty() ? 0 : agreementList.size());
        result.put("errorCount", errors.size());
        result.put("errorRowCount", com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.countErrorRows(errors));
        result.put("errors", errors);
        result.put("warnings", warnings);
        result.put("warningCount", warnings.size());
        result.put("overwriteExisting", overwriteExisting);
        if (!errors.isEmpty())
        {
            result.put("success", 0);
            result.put("inserted", 0);
            result.put("updated", 0);
            return result;
        }

        existingByKey.values().stream().map(SfSupervisionAgreement::getAgreementId).filter(java.util.Objects::nonNull)
            .distinct().sorted().forEach(agreementMapper::selectOwnerAgreementForUpdate);
        int inserted = 0;
        int updated = 0;
        for (int i = 0; i < agreementList.size(); i++)
        {
            SfSupervisionAgreement agreement = agreementList.get(i);
            SfSupervisionAgreement existed = agreement.getFactoryJobNoCapacity() == null ? null
                : existingByKey.get(canonicalBusinessKeyPart(agreement.getFactoryJobNoCapacity()));
            applyImportIsNuclear(agreement, existed, i < rowContexts.size() ? rowContexts.get(i) : null);
            if (existed == null)
            {
                agreement.setCreateBy(operName);
                agreement.setCreateTime(DateUtils.getNowDate());
                if (agreementMapper.insertSupervisionAgreement(agreement) <= 0) throw new ServiceException("协议未成功写入");
                inserted++;
            }
            else
            {
                agreement.setAgreementId(existed.getAgreementId());
                preserveAttachments(agreement, existed);
                // 联系方式仅由表单维护，覆盖导入时保留台账原值。
                agreement.setSupervisorContact(existed.getSupervisorContact());
                // 这两列不再由导入文件提供，覆盖导入必须保留台账原值。
                agreement.setSourceFileName(existed.getSourceFileName());
                agreement.setRemindStatus(existed.getRemindStatus());
                agreement.setUpdateBy(operName);
                agreement.setUpdateTime(DateUtils.getNowDate());
                if (agreementMapper.updateSupervisionAgreement(agreement) <= 0) throw new ServiceException("协议未成功更新");
                updated++;
            }
        }
        if (workflowInstanceService != null) workflowInstanceService.syncQualityReleaseOwners(agreementList.stream()
            .map(SfSupervisionAgreement::getAgreementId).toList());
        refreshDecomposeStatusByAgreementIds(agreementList.stream()
            .map(SfSupervisionAgreement::getAgreementId).toList());
        result.put("success", inserted + updated);
        result.put("inserted", inserted);
        result.put("updated", updated);
        notificationService.enqueueReconcile(operName);
        return result;
    }

    /**
     * 批量识别协议风险。
     *
     * @param agreementKeys 厂内工号及容量和项目名称联合键列表
     * @return 风险识别结果
     */
    @Override
    public List<Map<String, Object>> selectAgreementRisks(List<SfSupervisionAgreement> agreementKeys)
    {
        if (agreementKeys == null || agreementKeys.isEmpty())
        {
            return Collections.emptyList();
        }
        Map<AgreementBusinessKey, AgreementBusinessKey> uniqueKeys = new LinkedHashMap<>();
        agreementKeys.stream()
            .filter(item -> item != null && StringUtils.isNotBlank(item.getFactoryJobNoCapacity())
                && StringUtils.isNotBlank(item.getProjectName()))
            .map(this::businessKey)
            .forEach(key -> uniqueKeys.putIfAbsent(canonicalBusinessKey(key), key));
        List<AgreementBusinessKey> keys = new ArrayList<>(uniqueKeys.values());
        if (keys.isEmpty())
        {
            return Collections.emptyList();
        }
        List<SfSupervisionAgreement> queryKeys = keys.stream().map(key -> {
            SfSupervisionAgreement agreement = new SfSupervisionAgreement();
            agreement.setFactoryJobNoCapacity(key.factoryJobNoCapacity());
            agreement.setProjectName(key.projectName());
            return agreement;
        }).collect(Collectors.toList());
        Map<AgreementBusinessKey, SfSupervisionAgreement> agreements = agreementMapper
            .selectSupervisionAgreementByBusinessKeys(queryKeys)
            .stream()
            .collect(Collectors.toMap(
                item -> canonicalBusinessKey(businessKey(item)),
                Function.identity(),
                (left, right) -> left));

        Set<Integer> riskStatuses = selectRiskStatuses();
        List<Map<String, Object>> risks = new ArrayList<>();
        for (AgreementBusinessKey key : keys)
        {
            risks.add(buildRiskResult(key, agreements.get(canonicalBusinessKey(key)), riskStatuses));
        }
        return risks;
    }

    /** 按工号查出状态会变化的协议再分组批量写入，避免逐条更新并只同步实际变化的提醒。 */
    @Override
    public void refreshDecomposeStatusByJobNos(Collection<String> jobNos)
    {
        Set<String> normalized = jobNos == null ? Set.of() : jobNos.stream()
            .map(StringUtils::trimToNull)
            .filter(Objects::nonNull)
            .collect(Collectors.toCollection(LinkedHashSet::new));
        if (normalized.isEmpty())
        {
            return;
        }
        applyDecomposeStatusChanges(agreementMapper.selectDecomposeStatusChangesByJobNos(normalized,
            SfSupervisionAgreementDecomposeStatus.DECOMPOSED.getCode(),
            SfSupervisionAgreementDecomposeStatus.UNDECOMPOSED.getCode()));
    }

    /**
     * 协议自身新增、编辑或导入后按ID重算：空工号直接为未分解，工号由有改空时也能回到未分解，
     * 这是按工号重算覆盖不到的情况。
     */
    private void refreshDecomposeStatusByAgreementIds(List<Long> agreementIds)
    {
        List<Long> ids = agreementIds == null ? List.of()
            : agreementIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty())
        {
            return;
        }
        applyDecomposeStatusChanges(agreementMapper.selectDecomposeStatusChangesByAgreementIds(ids,
            SfSupervisionAgreementDecomposeStatus.DECOMPOSED.getCode(),
            SfSupervisionAgreementDecomposeStatus.UNDECOMPOSED.getCode()));
    }

    /** 只写入实际变化的协议，按目标状态分组批量更新，并同步依赖分解情况的协议风险提醒。 */
    private void applyDecomposeStatusChanges(List<SfSupervisionAgreement> changes)
    {
        if (changes == null || changes.isEmpty())
        {
            return;
        }
        changes.stream()
            .collect(Collectors.groupingBy(SfSupervisionAgreement::getDecomposeStatus,
                Collectors.mapping(SfSupervisionAgreement::getAgreementId, Collectors.toList())))
            .forEach((status, agreementIds) -> agreementMapper.updateDecomposeStatusByIds(agreementIds, status));
        // “协议未签订”提醒以分解情况为触发条件，状态变化后必须同步。
        notificationService.syncSupervisionAgreements(changes.stream()
            .map(SfSupervisionAgreement::getAgreementId).toList());
    }

    /**
     * 检查有效厂内工号是否全局唯一。
     *
     * @param agreement 待检查台账
     * @return true 表示唯一，false 表示重复
     */
    @Override
    public boolean checkBusinessKeyUnique(SfSupervisionAgreement agreement)
    {
        // 空工号的台账允许多条，不参与唯一性判断。
        if (StringUtils.isBlank(agreement.getFactoryJobNoCapacity()))
        {
            return true;
        }
        List<SfSupervisionAgreement> matches = agreementMapper
            .selectSupervisionAgreementsByJobNo(agreement.getFactoryJobNoCapacity());
        if (matches.isEmpty())
        {
            return true;
        }
        return matches.size() == 1 && agreement.getAgreementId() != null
            && agreement.getAgreementId().equals(matches.get(0).getAgreementId());
    }

    /**
     * 校验待上传协议附件。
     *
     * @param file 待上传文件
     */
    @Override
    public void validateAttachmentFile(MultipartFile file)
    {
        if (file == null || file.isEmpty())
        {
            throw new ServiceException("请选择要上传的协议附件");
        }
        String fileName = StringUtils.defaultString(file.getOriginalFilename());
        String extension = FilenameUtils.getExtension(fileName).toLowerCase();
        if (!ATTACHMENT_ALLOWED_EXTENSIONS.contains(extension))
        {
            throw new ServiceException("附件类型不支持，仅允许：" + String.join("、", ATTACHMENT_ALLOWED_EXTENSIONS));
        }
        if (file.getSize() > ATTACHMENT_MAX_FILE_SIZE)
        {
            throw new ServiceException("单个附件不能超过" + ATTACHMENT_MAX_FILE_SIZE / BYTES_PER_MB + "MB");
        }
    }

    /**
     * 导入和软删恢复不管理附件，空附件值沿用原台账引用。
     *
     * @param target 待保存台账
     * @param existed 原台账
     */
    /**
     * 导入文件带“是否核电”列时留空按否；不带该列（旧版模板）时，覆盖导入保留台账原值，避免把已维护的“是”清成“否”。
     */
    private void applyImportIsNuclear(SfSupervisionAgreement agreement, SfSupervisionAgreement existed,
        ImportRowContext rowContext)
    {
        if (agreement.getIsNuclear() != null)
        {
            return;
        }
        boolean columnPresent = rowContext != null && rowContext.columnIndex(IS_NUCLEAR_COLUMN) != null;
        agreement.setIsNuclear(existed != null && !columnPresent
            ? BusinessYesNo.defaultNo(existed.getIsNuclear()) : BusinessYesNo.NO.getCode());
    }

    private void preserveAttachments(SfSupervisionAgreement target, SfSupervisionAgreement existed)
    {
        if (StringUtils.isBlank(target.getAttachmentJson()))
        {
            target.setAttachmentJson(existed.getAttachmentJson());
        }
    }

    /**
     * 规范化输入字段，避免空值、首尾空格和默认值导致保存或导入结果不一致。
     *
     * @param agreement 待规范化台账
     */
    private void normalize(SfSupervisionAgreement agreement)
    {
        agreement.setSupervisorContact(StringUtils.trimToNull(agreement.getSupervisorContact()));
        // 工号允许为空，空值存 NULL：PostgreSQL 唯一索引允许多条 NULL，空串会被视为重复。
        agreement.setFactoryJobNoCapacity(StringUtils.trimToNull(agreement.getFactoryJobNoCapacity()));
        agreement.setProductType(StringUtils.trimToEmpty(agreement.getProductType()));
        agreement.setProjectName(StringUtils.trimToEmpty(agreement.getProjectName()));
        agreement.setContractNo(StringUtils.trimToNull(agreement.getContractNo()));
        agreement.setPurchasePackageNo(StringUtils.trimToNull(agreement.getPurchasePackageNo()));
        agreement.setSupervisorParty(StringUtils.trimToEmpty(agreement.getSupervisorParty()));
        agreement.setSupervisors(StringUtils.trimToEmpty(agreement.getSupervisors()));
        // 分解情况由系统按工号计算，忽略页面或导入文件提交的值；写入后按协议ID重算。
        agreement.setDecomposeStatus(SfSupervisionAgreementDecomposeStatus.UNDECOMPOSED.getCode());
        agreement.setOwnerNames(StringUtils.trimToEmpty(agreement.getOwnerNames()));
        agreement.setHasAbWitness(normalizeBusinessYesNo(agreement.getHasAbWitness(), "含A、B类见证点"));
        agreement.setFocusContent(StringUtils.trimToEmpty(agreement.getFocusContent()));
        agreement.setSourceFileName(StringUtils.trimToEmpty(agreement.getSourceFileName()));
        agreement.setRemindStatus(StringUtils.defaultIfBlank(agreement.getRemindStatus(), REMIND_STATUS_PENDING));
        if (agreement.getInternalWitnessCount() != null && agreement.getInternalWitnessCount() < 0)
        {
            throw new ServiceException("厂内见证点数不能小于0");
        }
        if (agreement.getSupplierWitnessCount() != null && agreement.getSupplierWitnessCount() < 0)
        {
            throw new ServiceException("供方见证点数不能小于0");
        }
    }

    private void normalizeImportFields(SfSupervisionAgreement agreement)
    {
        // Excel 不维护联系方式：新增为空，覆盖已有台账时在写入前恢复原值。
        agreement.setSupervisorContact(null);
        // 工号允许为空，空值存 NULL：PostgreSQL 唯一索引允许多条 NULL，空串会被视为重复。
        agreement.setFactoryJobNoCapacity(StringUtils.trimToNull(agreement.getFactoryJobNoCapacity()));
        agreement.setProductType(StringUtils.trimToEmpty(agreement.getProductType()));
        agreement.setProjectName(StringUtils.trimToEmpty(agreement.getProjectName()));
        agreement.setContractNo(StringUtils.trimToNull(agreement.getContractNo()));
        agreement.setPurchasePackageNo(StringUtils.trimToNull(agreement.getPurchasePackageNo()));
        agreement.setSupervisorParty(StringUtils.trimToEmpty(agreement.getSupervisorParty()));
        agreement.setSupervisors(StringUtils.trimToEmpty(agreement.getSupervisors()));
        // 分解情况由系统按工号计算，忽略页面或导入文件提交的值；写入后按协议ID重算。
        agreement.setDecomposeStatus(SfSupervisionAgreementDecomposeStatus.UNDECOMPOSED.getCode());
        agreement.setOwnerNames(StringUtils.trimToEmpty(agreement.getOwnerNames()));
        agreement.setFocusContent(StringUtils.trimToEmpty(agreement.getFocusContent()));
        agreement.setSourceFileName(StringUtils.trimToEmpty(agreement.getSourceFileName()));
        agreement.setRemindStatus(StringUtils.defaultIfBlank(agreement.getRemindStatus(), REMIND_STATUS_PENDING));
    }

    private void validateImportAgreement(SfSupervisionAgreement agreement, ImportRowContext rowContext,
        Map<String, List<SfDictData>> dictCache, Map<String, Boolean> productTypes,
        PersonLookup personLookup, List<ErrorDetail> errors)
    {
        if (StringUtils.isBlank(agreement.getProjectName()))
        {
            addImportError(errors, rowContext, "项目名称", "项目名称不能为空");
        }
        if (StringUtils.length(agreement.getContractNo()) > 120)
        {
            addImportError(errors, rowContext, "合同号", "合同号长度不能超过120个字符");
        }
        if (StringUtils.length(agreement.getPurchasePackageNo()) > 120)
        {
            addImportError(errors, rowContext, "采购包号", "采购包号长度不能超过120个字符");
        }
        validateImportProductType(agreement, rowContext, productTypes, errors);
        try
        {
            agreement.setAgreementStatus(matchAgreementStatus(agreement.getAgreementStatus(), dictCache));
        }
        catch (ServiceException e)
        {
            addImportError(errors, rowContext, "监造协议/ITP/MQCP签订情况", e.getMessage());
        }
        try
        {
            agreement.setSupervisorParty(matchImportBusinessDictValue(SUPERVISOR_PARTY_DICT,
                agreement.getSupervisorParty(), "监理方", dictCache, true));
        }
        catch (ServiceException e)
        {
            addImportError(errors, rowContext, "监理方", e.getMessage());
        }
        Integer hasAbWitness = BusinessYesNo.parseCode(agreement.getHasAbWitness());
        if (hasAbWitness == null)
        {
            addImportError(errors, rowContext, "含A、B类见证点", "含A、B类见证点只能填写：是、否");
        }
        else
        {
            agreement.setHasAbWitness(hasAbWitness);
        }
        if (agreement.getInternalWitnessCount() != null && agreement.getInternalWitnessCount() < 0)
        {
            addImportError(errors, rowContext, "厂内见证点数（不含R点）", "厂内见证点数（不含R点）不能小于0");
        }
        if (agreement.getSupplierWitnessCount() != null && agreement.getSupplierWitnessCount() < 0)
        {
            addImportError(errors, rowContext, "供方见证点数", "供方见证点数不能小于0");
        }
        if (!REMIND_STATUS_PENDING.equals(agreement.getRemindStatus())
            && !REMIND_STATUS_SENT.equals(agreement.getRemindStatus())
            && !REMIND_STATUS_HANDLED.equals(agreement.getRemindStatus()))
        {
            addImportError(errors, rowContext, "提醒状态", "提醒状态只能填写：未提醒、已提醒、已处理");
        }
        agreement.setSupervisors(resolvePersonIdsForImport(agreement.getSupervisors(), personLookup, rowContext,
            "监理", errors));
        agreement.setOwnerNames(resolvePersonIdsForImport(agreement.getOwnerNames(), personLookup, rowContext,
            "负责人", errors));
    }

    private boolean hasRowErrors(List<ErrorDetail> errors, int rowNumber)
    {
        return errors.stream().anyMatch(error -> error.rowNumber() != null && error.rowNumber() == rowNumber);
    }

    private void addImportError(List<ErrorDetail> errors, ImportRowContext rowContext, String columnName,
        String message)
    {
        errors.add(new ErrorDetail(rowContext.sheetName(), rowContext.rowNumber(), columnName,
            StringUtils.isBlank(columnName) ? null : rowContext.columnIndex(columnName), message));
    }

    /**
     * 校验台账必填、枚举和字典项。
     *
     * @param agreement 待校验台账
     * @param dictCache 字典缓存
     */
    private void validateAgreement(SfSupervisionAgreement agreement, Map<String, List<SfDictData>> dictCache)
    {
        if (StringUtils.length(agreement.getSupervisorContact()) > 100)
        {
            throw new ServiceException("监理联系方式长度不能超过100个字符");
        }
        if (StringUtils.isBlank(agreement.getProjectName()))
        {
            throw new ServiceException("项目名称不能为空");
        }
        if (StringUtils.length(agreement.getContractNo()) > 120)
        {
            throw new ServiceException("合同号长度不能超过120个字符");
        }
        if (StringUtils.length(agreement.getPurchasePackageNo()) > 120)
        {
            throw new ServiceException("采购包号长度不能超过120个字符");
        }
        validateProductType(agreement.getProductType());
        agreement.setAgreementStatus(matchAgreementStatus(agreement.getAgreementStatus(), dictCache));
        agreement.setSupervisorParty(matchBusinessDictValue(SUPERVISOR_PARTY_DICT, agreement.getSupervisorParty(),
            "监理方", dictCache, true));
        Integer hasAbWitness = BusinessYesNo.parseCode(agreement.getHasAbWitness());
        if (hasAbWitness == null)
        {
            throw new ServiceException("含A、B类见证点只能为0或1");
        }
        agreement.setHasAbWitness(hasAbWitness);
        // 是否核电非必填，未传按否；传了 0/1 以外的值才报错。
        if (agreement.getIsNuclear() != null && BusinessYesNo.parseCode(agreement.getIsNuclear()) == null)
        {
            throw new ServiceException("是否核电只能为0或1");
        }
        agreement.setIsNuclear(BusinessYesNo.defaultNo(agreement.getIsNuclear()));
        if (!REMIND_STATUS_PENDING.equals(agreement.getRemindStatus())
            && !REMIND_STATUS_SENT.equals(agreement.getRemindStatus())
            && !REMIND_STATUS_HANDLED.equals(agreement.getRemindStatus()))
        {
            throw new ServiceException("提醒状态只能为0、1或2");
        }
    }

    /** 页面保存必须选择当前仍存在于有效模板中的精确产品类型。 */
    private void validateProductType(String productType)
    {
        String value = StringUtils.trimToEmpty(productType);
        if (StringUtils.isBlank(value))
        {
            throw new ServiceException("产品类型不能为空");
        }
        if (witnessPointTemplateMapper.countActiveTemplatesByProductType(value) <= 0)
        {
            throw new ServiceException("产品类型[" + value + "]在当前有效见证点模板中不存在");
        }
    }

    /** 导入逐行记录产品类型错误，保证错误文件能定位到原始单元格。 */
    private void validateImportProductType(SfSupervisionAgreement agreement, ImportRowContext rowContext,
            Map<String, Boolean> productTypes, List<ErrorDetail> errors)
    {
        try
        {
            String value = StringUtils.trimToEmpty(agreement.getProductType());
            if (StringUtils.isBlank(value)) throw new ServiceException("产品类型不能为空");
            if (!productTypes.computeIfAbsent(value,
                    key -> witnessPointTemplateMapper.countActiveTemplatesByProductType(key) > 0))
            {
                throw new ServiceException("产品类型[" + value + "]在当前有效见证点模板中不存在");
            }
        }
        catch (ServiceException exception)
        {
            addImportError(errors, rowContext, "产品类型", exception.getMessage());
        }
    }

    private Integer normalizeBusinessYesNo(Object input, String fieldName)
    {
        Integer code = BusinessYesNo.parseCode(input);
        if (code != null)
        {
            return code;
        }
        if (input == null || StringUtils.isBlank(String.valueOf(input)))
        {
            return BusinessYesNo.NO.getCode();
        }
        throw new ServiceException(fieldName + "只能为0或1");
    }

    /**
     * 导入仅按显示名称匹配启用业务字典项；页面保存继续使用既有 value 契约。
     */
    private String matchImportBusinessDictValue(String dictType, String input, String fieldName,
        Map<String, List<SfDictData>> dictCache, boolean allowBlank)
    {
        List<SfDictData> dictItems = dictCache.computeIfAbsent("import:" + dictType, key -> {
            Long menuId = supervisionAgreementMenuId();
            List<SfDictData> items = menuId == null ? List.of() : dictDataService.selectDictDataByType(menuId, dictType);
            return items == null ? List.of() : items;
        });
        return SfImportDictResolver.resolveValueByLabel(input, dictItems, fieldName, allowBlank);
    }

    /**
     * 匹配启用业务字典项，允许页面提交字典标签或存储值。
     *
     * @param dictType 字典类型
     * @param input 输入值
     * @param fieldName 字段名称
     * @param dictCache 字典缓存
     * @param allowBlank 是否允许空值
     * @return 标准字典存储值
     */
    private String matchBusinessDictValue(String dictType, String input, String fieldName,
        Map<String, List<SfDictData>> dictCache, boolean allowBlank)
    {
        String value = StringUtils.trimToEmpty(input);
        List<SfDictData> dictItems = dictCache.computeIfAbsent(dictType, key -> {
            List<SfDictData> items = dictDataService.selectDictDataByDictType(key);
            return items == null ? List.of() : items;
        });
        if (dictItems.isEmpty())
        {
            throw new ServiceException(fieldName + "字典未配置或无启用项");
        }
        if (StringUtils.isBlank(value))
        {
            if (allowBlank)
            {
                return "";
            }
            throw new ServiceException(fieldName + "不能为空");
        }
        for (SfDictData dict : dictItems)
        {
            if (UserConstants.DICT_NORMAL.equals(dict.getStatus())
                && (value.equals(dict.getDictValue()) || value.equals(dict.getDictLabel())))
            {
                return dict.getDictValue();
            }
        }
        throw new ServiceException(fieldName + "[" + value + "]在数据字典中不存在或已停用，请先维护有效字典项");
    }

    /**
     * 匹配启用的签订情况数字编码。
     *
     * @param input 签订情况数字编码，允许为空
     * @param dictCache 字典缓存
     * @return 通过启用字典校验的数字编码
     */
    private Integer matchAgreementStatus(Integer input, Map<String, List<SfDictData>> dictCache)
    {
        if (input == null)
        {
            return null;
        }
        List<SfDictData> dictItems = dictCache.computeIfAbsent(AGREEMENT_STATUS_DICT, key -> {
            List<SfDictData> items = dictDataService.selectDictDataByDictType(key);
            return items == null ? List.of() : items;
        });
        if (dictItems.isEmpty())
        {
            throw new ServiceException("签订情况字典未配置或无启用项");
        }
        for (SfDictData dict : dictItems)
        {
            if (!UserConstants.DICT_NORMAL.equals(dict.getStatus()))
            {
                continue;
            }
            String dictValue = StringUtils.trimToEmpty(dict.getDictValue());
            try
            {
                if (input.equals(Integer.valueOf(dictValue)))
                {
                    return input;
                }
            }
            catch (NumberFormatException e)
            {
                throw new ServiceException("签订情况字典项[" + dict.getDictLabel() + "]存储值必须为数字编码");
            }
        }
        throw new ServiceException("签订情况[" + input + "]在数据字典中不存在或已停用，请先维护有效字典项");
    }

    /**
     * 收集允许保存但需要用户补充的导入提示。
     *
     * @param agreement 台账行
     * @param rowNumber Excel 行号
     * @param warnings 提示列表
     */
    private void collectSupplementWarnings(SfSupervisionAgreement agreement, int rowNumber, List<String> warnings)
    {
        if (agreement.getAgreementStatus() == null)
        {
            warnings.add("第" + rowNumber + "行：签订情况为空，建议补充");
        }
        if (StringUtils.isBlank(agreement.getSupervisorParty()))
        {
            warnings.add("第" + rowNumber + "行：监理方为空，建议补充");
        }
    }

    /** 批量将台账列表中的 supervisors/ownerNames（userId 串）翻译为姓名，注入展示字段。 */
    private void translatePersonFields(List<SfSupervisionAgreement> list)
    {
        if (list == null || list.isEmpty())
        {
            return;
        }
        // 收集所有需要翻译的 userId
        Set<Long> allUserIds = new HashSet<>();
        for (SfSupervisionAgreement item : list)
        {
            collectUserIds(item.getSupervisors(), allUserIds);
            collectUserIds(item.getOwnerNames(), allUserIds);
        }
        Map<Long, String> idToNickName = batchQueryNickNames(new ArrayList<>(allUserIds));
        for (SfSupervisionAgreement item : list)
        {
            item.setSupervisorNames(translateIds(item.getSupervisors(), idToNickName));
            item.setOwnerDisplayNames(translateIds(item.getOwnerNames(), idToNickName));
        }
    }

    /**
     * 解析 / 分隔的 userId 字符串，收集合法数字到集合中。
     *
     * @param idStr  / 分隔的 userId 字符串
     * @param result 目标集合
     */
    private void collectUserIds(String idStr, Set<Long> result)
    {
        if (StringUtils.isBlank(idStr))
        {
            return;
        }
        for (String part : idStr.split("/"))
        {
            String token = part.trim();
            if (token.isEmpty())
            {
                continue;
            }
            if (token.matches("\\d+"))
            {
                result.add(Long.parseLong(token));
            }
        }
    }

    /**
     * 按 userId 批量查询 nickName，返回 userId → nickName 映射。
     *
     * @param userIds 用户ID列表
     * @return 映射表，查不到的 userId 不在 map 中
     */
    private Map<Long, String> batchQueryNickNames(List<Long> userIds)
    {
        if (userIds == null || userIds.isEmpty())
        {
            return Collections.emptyMap();
        }
        List<SysUser> users = sysUserMapper.selectWorkflowAssignees(userIds);
        if (users == null || users.isEmpty())
        {
            return Collections.emptyMap();
        }
        Map<Long, String> map = new HashMap<>();
        for (SysUser user : users)
        {
            if (user.getUserId() != null)
            {
                String displayName = StringUtils.isNotBlank(user.getNickName())
                    ? user.getNickName()
                    : user.getUserName();
                map.put(user.getUserId(), displayName);
            }
        }
        return map;
    }

    /**
     * 将 / 分隔的 userId 串按映射翻译为 / 分隔的姓名串。
     *
     * @param idStr      / 分隔的 userId 字符串
     * @param idToNickName userId → nickName 映射
     * @return / 分隔的姓名串
     */
    private String translateIds(String idStr, Map<Long, String> idToNickName)
    {
        if (StringUtils.isBlank(idStr))
        {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (String part : idStr.split("/"))
        {
            String token = part.trim();
            if (token.isEmpty())
            {
                continue;
            }
            if (token.matches("\\d+"))
            {
                Long uid = Long.parseLong(token);
                String name = idToNickName.get(uid);
                // 已能翻译则用姓名，否则保留 userId 数字以便后续排查
                names.add(name != null ? name : token);
            }
            else
            {
                names.add(token);
            }
        }
        return String.join("/", names);
    }

    /**
     * 构建 nickName（或 userName）→ userId 映射，用于导入时按姓名反查 userId。
     * 若存在同名用户，取 userId 最小的记录（约定首个注册用户优先）。
     *
     * @return nickName → userId 映射
     */
    private Map<String, Long> buildNickNameToIdMap()
    {
        SysUser query = new SysUser();
        query.setStatus("0");
        List<SysUser> users = sysUserMapper.selectUserList(query);
        if (users == null || users.isEmpty())
        {
            return Collections.emptyMap();
        }
        Map<String, Long> map = new HashMap<>();
        for (SysUser user : users)
        {
            if (user.getUserId() == null)
            {
                continue;
            }
            // nickName 优先；同名取 userId 较小（较早注册）的用户
            String name = StringUtils.isNotBlank(user.getNickName()) ? user.getNickName() : user.getUserName();
            map.merge(name, user.getUserId(), Math::min);
        }
        return map;
    }

    private PersonLookup buildPersonLookup()
    {
        SysUser query = new SysUser();
        query.setStatus(UserConstants.NORMAL);
        List<SysUser> users = sysUserMapper.selectUserList(query);
        if (users == null || users.isEmpty())
        {
            return new PersonLookup(Map.of(), Map.of());
        }
        Map<Long, SysUser> usersById = new HashMap<>();
        Map<String, List<SysUser>> usersByName = new HashMap<>();
        for (SysUser user : users)
        {
            if (user.getUserId() == null)
            {
                continue;
            }
            usersById.put(user.getUserId(), user);
            addPersonLookupName(usersByName, user.getUserName(), user);
            addPersonLookupName(usersByName, user.getNickName(), user);
        }
        return new PersonLookup(usersById, usersByName);
    }

    private void addPersonLookupName(Map<String, List<SysUser>> usersByName, String name, SysUser user)
    {
        String key = StringUtils.trimToEmpty(name);
        if (StringUtils.isBlank(key))
        {
            return;
        }
        List<SysUser> users = usersByName.computeIfAbsent(key, ignored -> new ArrayList<>());
        if (users.stream().noneMatch(item -> item.getUserId().equals(user.getUserId())))
        {
            users.add(user);
        }
    }

    private String resolvePersonIdsForImport(String nameStr, PersonLookup personLookup, ImportRowContext rowContext,
        String columnName, List<ErrorDetail> errors)
    {
        if (StringUtils.isBlank(nameStr))
        {
            return "";
        }
        List<String> ids = new ArrayList<>();
        int before = errors.size();
        for (String part : nameStr.split("/"))
        {
            String token = part.trim();
            if (StringUtils.isBlank(token))
            {
                continue;
            }
            SysUser user = null;
            if (token.matches("\\d+"))
            {
                user = personLookup.usersById().get(Long.valueOf(token));
                if (user == null)
                {
                    addImportError(errors, rowContext, columnName, columnName + "[" + token + "]不存在或已停用");
                    continue;
                }
            }
            else
            {
                List<SysUser> users = personLookup.usersByName().get(token);
                if (users == null || users.isEmpty())
                {
                    addImportError(errors, rowContext, columnName, columnName + "[" + token + "]不存在或已停用");
                    continue;
                }
                if (users.size() > 1)
                {
                    addImportError(errors, rowContext, columnName, columnName + "[" + token + "]不唯一，请填写用户账号或用户ID");
                    continue;
                }
                user = users.get(0);
            }
            ids.add(String.valueOf(user.getUserId()));
        }
        return String.join("/", ids);
    }

    /**
     * 查询启用的协议风险状态字典值。
     *
     * @return 协议风险状态值集合
     */
    private Set<Integer> selectRiskStatuses()
    {
        List<SfDictData> items = dictDataService.selectDictDataByDictType(AGREEMENT_RISK_STATUS_DICT);
        if (items == null || items.isEmpty())
        {
            throw new ServiceException("协议风险状态字典未配置或无启用项");
        }
        Set<Integer> statuses = new HashSet<>();
        for (SfDictData item : items)
        {
            String value = StringUtils.trimToEmpty(item.getDictValue());
            try
            {
                statuses.add(Integer.valueOf(value));
            }
            catch (NumberFormatException e)
            {
                throw new ServiceException("协议风险状态字典项[" + item.getDictLabel() + "]存储值必须为数字编码");
            }
        }
        return statuses;
    }

    /**
     * 构造供后续模块使用的协议风险结果。
     *
     * @param key 厂内工号及容量和项目名称联合键
     * @param agreement 台账记录
     * @param riskStatuses 风险状态字典值集合
     * @return 风险结果
     */
    private Map<String, Object> buildRiskResult(AgreementBusinessKey key, SfSupervisionAgreement agreement,
        Set<Integer> riskStatuses)
    {
        // 扩展点：下游模块依据 risk/riskReason 决定是否触发通知设置，并回写 remind_status。
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("factoryJobNoCapacity", key.factoryJobNoCapacity());
        result.put("projectName", key.projectName());
        result.put("exists", agreement != null);
        if (agreement == null)
        {
            result.put("risk", true);
            result.put("riskReason", "未维护监造协议台账");
            return result;
        }
        Integer status = agreement.getAgreementStatus();
        List<String> reasons = new ArrayList<>();
        if (status == null)
        {
            reasons.add("签订情况缺失");
        }
        if (riskStatuses.contains(status))
        {
            reasons.add("协议未完成签订");
        }
        if (!Integer.valueOf(NO_SUPERVISION_STATUS).equals(status) && StringUtils.isBlank(agreement.getSupervisorParty()))
        {
            reasons.add("监理方缺失");
        }
        result.put("agreementId", agreement.getAgreementId());
        result.put("agreementStatus", agreement.getAgreementStatus());
        result.put("supervisorParty", agreement.getSupervisorParty());
        result.put("supervisors", agreement.getSupervisors());
        result.put("risk", !reasons.isEmpty());
        result.put("riskReason", String.join("；", reasons));
        return result;
    }

    /**
     * 校验并回写协议附件的真实文件大小。
     *
     * @param agreement 待保存台账
     */
    private void normalizeAndValidateAttachments(SfSupervisionAgreement agreement)
    {
        String attachmentJson = StringUtils.trimToEmpty(agreement.getAttachmentJson());
        if (StringUtils.isBlank(attachmentJson))
        {
            agreement.setAttachmentJson("");
            return;
        }
        JSONArray attachments;
        try
        {
            attachments = JSON.parseArray(attachmentJson);
        }
        catch (Exception e)
        {
            throw new ServiceException("协议附件数据格式不正确");
        }
        if (attachments == null || attachments.size() > ATTACHMENT_MAX_COUNT)
        {
            throw new ServiceException("每条台账最多上传" + ATTACHMENT_MAX_COUNT + "个附件");
        }
        long totalSize = 0;
        for (int i = 0; i < attachments.size(); i++)
        {
            JSONObject attachment = attachments.getJSONObject(i);
            if (attachment == null)
            {
                throw new ServiceException("第" + (i + 1) + "个协议附件数据格式不正确");
            }
            String displayName = StringUtils.defaultIfBlank(attachment.getString("originalFilename"),
                attachment.getString("name"));
            String extension = FilenameUtils.getExtension(StringUtils.defaultString(displayName)).toLowerCase();
            if (!ATTACHMENT_ALLOWED_EXTENSIONS.contains(extension))
            {
                throw new ServiceException("附件[" + StringUtils.defaultIfBlank(displayName, "未命名") + "]类型不支持");
            }
            String storedExtension = FilenameUtils
                .getExtension(StringUtils.defaultString(attachment.getString("fileName"))).toLowerCase();
            if (!ATTACHMENT_ALLOWED_EXTENSIONS.contains(storedExtension) || !extension.equals(storedExtension))
            {
                throw new ServiceException("附件[" + displayName + "]显示类型与服务器文件类型不一致");
            }
            long fileSize = resolveAttachmentSize(attachment);
            if (fileSize > ATTACHMENT_MAX_FILE_SIZE)
            {
                throw new ServiceException("附件[" + displayName + "]不能超过"
                    + ATTACHMENT_MAX_FILE_SIZE / BYTES_PER_MB + "MB");
            }
            totalSize += fileSize;
            if (totalSize > ATTACHMENT_MAX_TOTAL_SIZE)
            {
                throw new ServiceException("协议附件总大小不能超过"
                    + ATTACHMENT_MAX_TOTAL_SIZE / BYTES_PER_MB + "MB");
            }
            attachment.put("size", fileSize);
        }
        agreement.setAttachmentJson(attachments.toJSONString());
    }

    /**
     * 根据服务器文件引用读取真实大小，拒绝伪造路径和不存在的文件。
     *
     * @param attachment 附件元数据
     * @return 服务器文件真实字节数
     */
    private long resolveAttachmentSize(JSONObject attachment)
    {
        String fileName = StringUtils.trimToEmpty(attachment.getString("fileName"));
        if (StringUtils.isBlank(fileName))
        {
            throw new ServiceException("协议附件缺少服务器文件引用");
        }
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
            throw new ServiceException("协议附件服务器文件不存在或路径非法");
        }
        try
        {
            return Files.size(filePath);
        }
        catch (Exception e)
        {
            throw new ServiceException("协议附件服务器文件无法读取");
        }
    }

    /**
     * 构造规范化联合业务键。
     *
     * @param agreement 协议台账或风险查询条件
     * @return 联合业务键
     */
    private AgreementBusinessKey businessKey(SfSupervisionAgreement agreement)
    {
        return new AgreementBusinessKey(StringUtils.trimToEmpty(agreement.getFactoryJobNoCapacity()),
            StringUtils.trimToEmpty(agreement.getProjectName()));
    }

    /**
     * 将联合键转换为与数据库 utf8mb4_0900_ai_ci 接近的比较形式。
     *
     * @param key 原始联合键
     * @return 用于导入去重和结果匹配的规范化联合键
     */
    private AgreementBusinessKey canonicalBusinessKey(AgreementBusinessKey key)
    {
        return new AgreementBusinessKey(canonicalBusinessKeyPart(key.factoryJobNoCapacity()),
            canonicalBusinessKeyPart(key.projectName()));
    }

    /**
     * 统一大小写并去除重音符号，避免应用预检漏掉数据库判定为相同的常见文本。
     *
     * @param value 联合键字段值
     * @return 规范化比较值
     */
    private String canonicalBusinessKeyPart(String value)
    {
        String normalized = Normalizer.normalize(StringUtils.trimToEmpty(value), Normalizer.Form.NFD);
        return normalized.replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    private record AgreementBusinessKey(String factoryJobNoCapacity, String projectName)
    {
    }

    private record PersonLookup(Map<Long, SysUser> usersById, Map<String, List<SysUser>> usersByName)
    {
    }
}
