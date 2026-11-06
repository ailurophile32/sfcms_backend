package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfKnowledgeAttachment;
import com.liangyu.system.domain.SfKnowledgeDocument;
import com.liangyu.system.domain.SfKnowledgeRevision;
import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.dto.SfKnowledgeActor;
import com.liangyu.system.domain.dto.SfKnowledgeDocumentSaveRequest;
import com.liangyu.system.domain.dto.SfKnowledgeRcaArchiveRequest;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.SfRcaStage;
import com.liangyu.system.enums.SfRcaStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.mapper.SfKnowledgeDocumentMapper;
import com.liangyu.system.mapper.SfKnowledgeRevisionMapper;
import com.liangyu.system.mapper.SfRcaReportMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfKnowledgeAttachmentService;
import com.liangyu.system.service.ISfKnowledgeDocumentService;
import com.liangyu.system.service.ISfRcaReportService;
import com.liangyu.system.service.ISysDeptService;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.utils.OptionSearchUtils;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 知识文档领域服务实现。
 *
 * 功能职责：维护当前态聚合根，并在创建和统一保存时追加不可变完整快照。
 * 约束：作者只在创建时确定；编辑使用当前修订号作为并发令牌；RCA 来源关联建立后不可更换。
 */
@Slf4j
@Service
public class SfKnowledgeDocumentServiceImpl implements ISfKnowledgeDocumentService
{
    public static final String DOCUMENT_TYPE_DICT = "knowledge_document_type";
    public static final String RCA_DOCUMENT_TYPE_VALUE = "0";
    private static final String WORK_AREA_DICT = "work_area";
    private static final String WITNESS_POINT_DICT = "witness_point";
    private static final int QUERY_BATCH_SIZE = 500;

    private static final Map<String, String> SNAPSHOT_FIELD_LABELS = Map.ofEntries(
            Map.entry("title", "标题"), Map.entry("documentTypeValue", "文档类型"),
            Map.entry("businessVersion", "业务版本号"), Map.entry("deptName", "所属部门"),
            Map.entry("publishDate", "发布日期"), Map.entry("summary", "摘要"),
            Map.entry("content", "正文"), Map.entry("productType", "产品类型"),
            Map.entry("planProcess", "工序"),
            Map.entry("jobNo", "工号"), Map.entry("witnessPoint", "见证点"),
            Map.entry("workArea", "工区"), Map.entry("componentName", "部件名称"),
            Map.entry("rcaNo", "关联 意见整改单"),
            Map.entry("tags", "标签"), Map.entry("attachments", "附件"));

    private final SfKnowledgeDocumentMapper documentMapper;
    private final SfKnowledgeRevisionMapper revisionMapper;
    private final ISfKnowledgeAttachmentService attachmentService;
    private final ISfDictDataService dictDataService;
    private final ISysDeptService deptService;
    private final ISysFormCodeService formCodeService;
    private final SfRcaReportMapper rcaReportMapper;
    private final ISfRcaReportService rcaReportService;
    private final ISysWorkflowInstanceService workflowInstanceService;

    public SfKnowledgeDocumentServiceImpl(SfKnowledgeDocumentMapper documentMapper,
            SfKnowledgeRevisionMapper revisionMapper, ISfKnowledgeAttachmentService attachmentService,
            ISfDictDataService dictDataService, ISysDeptService deptService,
            ISysFormCodeService formCodeService, SfRcaReportMapper rcaReportMapper,
            ISfRcaReportService rcaReportService, ISysWorkflowInstanceService workflowInstanceService)
    {
        this.documentMapper = documentMapper;
        this.revisionMapper = revisionMapper;
        this.attachmentService = attachmentService;
        this.dictDataService = dictDataService;
        this.deptService = deptService;
        this.formCodeService = formCodeService;
        this.rcaReportMapper = rcaReportMapper;
        this.rcaReportService = rcaReportService;
        this.workflowInstanceService = workflowInstanceService;
    }

    @Override
    public List<SfKnowledgeDocument> selectKnowledgeDocumentList(SfKnowledgeDocument query)
    {
        normalizeQuery(query);
        List<SfKnowledgeDocument> result = documentMapper.selectKnowledgeDocumentList(query);
        hydrateListTags(result);
        return result;
    }

    /**
     * 列表标签按已命中的文档 ID 分批聚合，分页查询不再为每一行执行相关子查询。
     */
    private void hydrateListTags(List<SfKnowledgeDocument> documents)
    {
        if (documents == null || documents.isEmpty())
        {
            return;
        }
        documents.forEach(document -> document.setTags(List.of()));
        Map<Long, SfKnowledgeDocument> documentMap = new LinkedHashMap<>();
        for (SfKnowledgeDocument document : documents)
        {
            if (document.getDocumentId() != null)
            {
                documentMap.putIfAbsent(document.getDocumentId(), document);
            }
        }
        List<Long> documentIds = List.copyOf(documentMap.keySet());
        for (int offset = 0; offset < documentIds.size(); offset += QUERY_BATCH_SIZE)
        {
            int end = Math.min(offset + QUERY_BATCH_SIZE, documentIds.size());
            Long[] batchIds = documentIds.subList(offset, end).toArray(Long[]::new);
            for (SfKnowledgeDocument tagRow : documentMapper.selectDocumentTagsByDocumentIds(batchIds))
            {
                SfKnowledgeDocument target = documentMap.get(tagRow.getDocumentId());
                if (target != null && tagRow.getTagsJson() != null)
                {
                    target.setTags(JSON.parseArray(tagRow.getTagsJson(), String.class));
                }
            }
        }
    }

    /**
     * 查询当前详情；只有显式打开或刷新详情的调用才累计浏览次数。
     */
    @Override
    public SfKnowledgeDocument selectKnowledgeDocumentById(Long documentId, boolean countView)
    {
        SfKnowledgeDocument document = requireActiveDocument(documentId);
        hydrateCurrentRelations(document);
        if (countView)
        {
            try
            {
                if (documentMapper.incrementViewCount(documentId) == 1)
                {
                    document.setViewCount(document.getViewCount() + 1);
                }
            }
            catch (Exception exception)
            {
                log.warn("知识文档浏览次数累计失败 documentId={}", documentId, exception);
            }
        }
        return document;
    }

    /** 知识库权限入口先校验文档真实绑定，再复用 RCA 领域服务组装只读聚合。 */
    @Override
    public JSONObject selectLinkedRcaDetail(Long documentId)
    {
        SfKnowledgeDocument document = requireActiveDocument(documentId);
        if (document.getRcaReportId() == null) throw new ServiceException("当前知识文档未关联 意见整改单");
        SfRcaReport report = rcaReportService.selectRcaReportById(document.getRcaReportId(), null, false);
        JSONObject result = new JSONObject();
        result.put("report", report);
        result.put("options", rcaReportService.selectRcaOptions(null, null, null));
        result.put("history", rcaReportService.selectWorkflowHistory(report.getReportId()));
        return result;
    }

    /** 保留历史预览调用，默认读取独立预览副本。 */
    @Override
    public RcaAttachmentContent loadLinkedRcaAttachment(Long documentId, int attachmentIndex)
    {
        return loadLinkedRcaAttachment(documentId, attachmentIndex, false);
    }

    /** 索引只解析文档绑定 RCA 的已保存引用；下载读原件，预览优先副本，并约束 profile 根目录。 */
    @Override
    public RcaAttachmentContent loadLinkedRcaAttachment(Long documentId, int attachmentIndex, boolean download)
    {
        SfKnowledgeDocument document = requireActiveDocument(documentId);
        if (document.getRcaReportId() == null) throw new ServiceException("当前知识文档未关联 意见整改单");
        SfRcaReport report = rcaReportMapper.selectRcaReportById(document.getRcaReportId());
        if (report == null) throw new ServiceException("关联 意见整改单 不存在或已删除");
        JSONArray attachments;
        try
        {
            Object parsed = JSON.parse(report.getAttachmentJson());
            attachments = parsed instanceof JSONArray array ? array : parsed instanceof JSONObject object
                    ? object.getJSONArray("attachments") : null;
            if (attachments == null && parsed instanceof JSONObject object) attachments = object.getJSONArray("evidence");
            if (attachments == null) attachments = new JSONArray();
            // 原附件索引不变，个人附件按表格顺序追加，共享根本原因附件最后追加。
            JSONObject form = JSON.parseObject(report.getFormJson());
            if (form != null && form.getJSONObject("data") != null) form = form.getJSONObject("data");
            JSONObject analysis = form == null ? null : form.getJSONObject("analysis");
            if (analysis != null)
            {
                JSONArray participants = analysis.getJSONArray("participants");
                if (participants != null) for (int i = 0; i < participants.size(); i++)
                {
                    JSONArray personal = participants.getJSONObject(i).getJSONArray("attachments");
                    if (personal != null) attachments.addAll(personal);
                }
                JSONArray shared = analysis.getJSONArray("rootCauseAttachments");
                if (shared != null) attachments.addAll(shared);
            }
        }
        catch (Exception exception)
        {
            throw new ServiceException("关联 意见整改单 附件信息格式不正确");
        }
        if (attachments == null || attachmentIndex < 0 || attachmentIndex >= attachments.size())
            throw new ServiceException("关联 意见整改单 附件不存在");
        JSONObject attachment = attachments.getJSONObject(attachmentIndex);
        String resource = download ? null : trimToNull(attachment.getString("previewFileName"));
        if (resource == null) resource = trimToNull(attachment.getString("fileName"));
        if (resource == null || !FileUtils.checkAllowDownload(resource))
            throw new ServiceException("关联 意见整改单 附件路径无效");
        Path profile = Path.of(LiangYuConfig.getProfile()).toAbsolutePath().normalize();
        Path file = Path.of(LiangYuConfig.getProfile() + FileUtils.stripPrefix(resource)).toAbsolutePath().normalize();
        if (!file.startsWith(profile) || !Files.isRegularFile(file))
            throw new ServiceException("关联 意见整改单 附件不存在");
        try
        {
            String originalName = first(attachment.getString("originalFilename"), attachment.getString("name"),
                    file.getFileName().toString());
            String mimeType = URLConnection.guessContentTypeFromName(originalName);
            return new RcaAttachmentContent(Files.readAllBytes(file), originalName,
                    StringUtils.defaultIfEmpty(mimeType, "application/octet-stream"));
        }
        catch (Exception exception)
        {
            throw new ServiceException("读取关联 意见整改单 附件失败");
        }
    }

    /**
     * 在同一事务内生成文档编号、写入当前态、绑定附件和创建首个修订。
     */
    @Override
    @Transactional
    public SfKnowledgeDocument createKnowledgeDocument(SfKnowledgeDocumentSaveRequest request,
            SfKnowledgeActor actor)
    {
        ValidatedDocument validated = validateAndNormalize(request, null);
        SfKnowledgeDocument document = toDocument(validated, request, actor);
        document.setDocumentNo(formCodeService.nextCode(BusinessFormKey.KNOWLEDGE_BASE.code(), actor.username()));
        document.setCurrentRevisionNo(1);
        document.setAuthorId(actor.userId());
        document.setAuthorName(actor.displayName());
        document.setLastModifiedById(actor.userId());
        document.setLastModifiedByName(actor.displayName());
        document.setCreateBy(actor.username());
        document.setUpdateBy(actor.username());
        documentMapper.insertKnowledgeDocument(document);
        replaceTags(document.getDocumentId(), validated.tags(), actor.username());
        document.setTags(validated.tags());
        document.setAttachments(attachmentService.replaceCurrentAttachments(
                document.getDocumentId(), validated.attachmentIds(), actor));
        appendRevision(document, "创建文档", request.getChangeNote(), actor);
        return selectKnowledgeDocumentById(document.getDocumentId(), false);
    }

    /**
     * 使用行锁和 expectedRevisionNo 双重校验并发，避免后保存请求静默覆盖。
     */
    @Override
    @Transactional
    public SfKnowledgeDocument updateKnowledgeDocument(SfKnowledgeDocumentSaveRequest request,
            SfKnowledgeActor actor)
    {
        if (request.getDocumentId() == null || request.getExpectedRevisionNo() == null)
        {
            throw new ServiceException("编辑请求缺少文档标识或当前修订号");
        }
        SfKnowledgeDocument current = documentMapper.selectKnowledgeDocumentByIdForUpdate(request.getDocumentId());
        if (current == null)
        {
            throw new ServiceException("知识文档不存在或已删除");
        }
        if (!Objects.equals(current.getCurrentRevisionNo(), request.getExpectedRevisionNo()))
        {
            throw new ServiceException("文档已被其他用户修改，请保留当前内容并刷新后重新提交");
        }
        JSONObject previousSnapshot = selectRevisionSnapshot(current.getDocumentId(), current.getCurrentRevisionNo());
        ValidatedDocument validated = validateAndNormalize(request, current);
        SfKnowledgeDocument updated = toDocument(validated, request, actor);
        updated.setDocumentId(current.getDocumentId());
        updated.setDocumentNo(current.getDocumentNo());
        updated.setCurrentRevisionNo(current.getCurrentRevisionNo() + 1);
        updated.setViewCount(current.getViewCount());
        updated.setAuthorId(current.getAuthorId());
        updated.setAuthorName(current.getAuthorName());
        updated.setLastModifiedById(actor.userId());
        updated.setLastModifiedByName(actor.displayName());
        updated.setUpdateBy(actor.username());
        if (documentMapper.updateKnowledgeDocument(updated, request.getExpectedRevisionNo()) != 1)
        {
            throw new ServiceException("文档已被其他用户修改，请刷新后重试");
        }
        replaceTags(updated.getDocumentId(), validated.tags(), actor.username());
        updated.setTags(validated.tags());
        updated.setAttachments(attachmentService.replaceCurrentAttachments(
                updated.getDocumentId(), validated.attachmentIds(), actor));
        JSONObject nextSnapshot = snapshot(updated);
        appendRevision(updated, diffSummary(previousSnapshot, nextSnapshot), request.getChangeNote(), actor);
        return selectKnowledgeDocumentById(updated.getDocumentId(), false);
    }

    /**
     * 将已保存 RCA 的最新表单沉淀到唯一知识文档；重复归档只追加修订，不新增重复文档。
     */
    @Override
    @Transactional
    public SfKnowledgeDocument archiveRcaDocument(SfKnowledgeRcaArchiveRequest request, SfKnowledgeActor actor)
    {
        if (request == null || request.getRcaReportId() == null)
        {
            throw new ServiceException("关联 意见整改单 不能为空");
        }
        SfRcaReport rca = rcaReportMapper.selectRcaReportByIdForUpdate(request.getRcaReportId());
        if (rca == null)
        {
            throw new ServiceException("关联 意见整改单 不存在或已删除");
        }
        requireArchivableRca(rca);
        SfDictData documentType = requireRcaDocumentType();
        List<String> tags = normalizeTags(request.getTags());
        SfKnowledgeDocument current = documentMapper.selectKnowledgeDocumentByRcaReportIdForUpdate(rca.getReportId());
        if (current == null)
        {
            return createRcaArchiveDocument(request, rca, documentType, tags, actor);
        }
        return updateRcaArchiveDocument(request, rca, documentType, tags, current, actor);
    }

    /**
     * 普通软删除只改变业务可见状态；修订和已绑定附件继续保留。
     */
    @Override
    @Transactional
    public int softDeleteKnowledgeDocuments(Long[] documentIds, SfKnowledgeActor actor)
    {
        if (documentIds == null || documentIds.length == 0)
        {
            throw new ServiceException("请选择需要删除的知识文档");
        }
        for (Long documentId : documentIds)
        {
            requireActiveDocument(documentId);
        }
        return documentMapper.softDeleteKnowledgeDocuments(documentIds, actor.userId(), actor.displayName(),
                actor.username(), "普通软删除");
    }

    @Override
    public List<SfKnowledgeRevision> selectRevisionList(Long documentId)
    {
        requireActiveDocument(documentId);
        return revisionMapper.selectKnowledgeRevisionList(documentId);
    }

    @Override
    public JSONObject selectRevisionSnapshot(Long documentId, Integer revisionNo)
    {
        requireActiveDocument(documentId);
        SfKnowledgeRevision revision = revisionMapper.selectKnowledgeRevision(documentId, revisionNo);
        if (revision == null)
        {
            throw new ServiceException("指定修订不存在");
        }
        return JSONObject.parseObject(revision.getSnapshotJson());
    }

    @Override
    public Map<String, Object> compareRevisions(Long documentId, Integer leftRevisionNo, Integer rightRevisionNo)
    {
        JSONObject left = selectRevisionSnapshot(documentId, leftRevisionNo);
        JSONObject right = selectRevisionSnapshot(documentId, rightRevisionNo);
        List<Map<String, Object>> changes = new ArrayList<>();
        for (Map.Entry<String, String> entry : SNAPSHOT_FIELD_LABELS.entrySet())
        {
            Object leftValue = normalizedSnapshotValue(left.get(entry.getKey()));
            Object rightValue = normalizedSnapshotValue(right.get(entry.getKey()));
            if (!Objects.equals(leftValue, rightValue))
            {
                changes.add(Map.of("field", entry.getKey(), "label", entry.getValue(),
                        "left", leftValue == null ? "" : leftValue,
                        "right", rightValue == null ? "" : rightValue));
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("leftRevisionNo", leftRevisionNo);
        result.put("rightRevisionNo", rightRevisionNo);
        result.put("changes", changes);
        return result;
    }

    @Override
    public Map<String, Object> selectKnowledgeMeta()
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("dictTypes", Map.of(
                "documentType", DOCUMENT_TYPE_DICT,
                "workArea", WORK_AREA_DICT,
                "witnessPoint", WITNESS_POINT_DICT));
        List<SfDictData> documentTypes = selectDocumentTypeOptions();
        result.put("documentTypes", documentTypes);
        result.put("workAreas", dictDataService.selectDictDataByDictType(WORK_AREA_DICT));
        result.put("witnessPoints", dictDataService.selectDictDataByDictType(WITNESS_POINT_DICT));
        result.put("productTypes", documentMapper.selectProductTypeOptions());
        SysDept deptQuery = new SysDept();
        deptQuery.setStatus("0");
        result.put("departments", deptService.selectDeptList(deptQuery).stream()
                .map(dept -> Map.of("value", dept.getDeptId(), "label", dept.getDeptName())).toList());
        result.put("searchScopes", List.of(
                Map.of("value", "full", "label", "全文检索"),
                Map.of("value", "title", "label", "仅标题"),
                Map.of("value", "attachment", "label", "附件名称")));
        result.put("timeRanges", List.of(
                Map.of("value", "", "label", "全部"),
                Map.of("value", "7d", "label", "近7天"),
                Map.of("value", "30d", "label", "近30天"),
                Map.of("value", "1y", "label", "近一年")));
        result.put("pageSizes", List.of(12, 24, 48));
        result.put("attachment", Map.of("maxFileSizeMb", 10, "maxCount", 20,
                "maxTotalSizeMb", 100, "previewExtensions", List.of("pdf"),
                "extensions", List.of("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "jpg", "jpeg", "png")));
        result.put("rcaAvailable", documentTypes.stream()
                .anyMatch(item -> RCA_DOCUMENT_TYPE_VALUE.equals(item.getDictValue())));
        return result;
    }

    @Override
    public List<SfDictData> selectDocumentTypeOptions()
    {
        return dictDataService.selectDictDataByDictType(DOCUMENT_TYPE_DICT);
    }

    @Override
    public List<SfRcaReport> selectRcaCandidates(String keyword, Long selectedValue, int pageNum, int pageSize)
    {
        int normalizedPage = Math.max(pageNum, 1);
        int normalizedSize = Math.min(Math.max(pageSize, 1), 50);
        return rcaReportMapper.selectKnowledgeCandidates(trimToNull(OptionSearchUtils.normalizeFilter(keyword)),
                selectedValue, (long) (normalizedPage - 1) * normalizedSize, normalizedSize);
    }

    /** 归档以持久完成状态为准；简化处理按设计没有流程实例，完整流程仍须核验实例办结。 */
    private void requireArchivableRca(SfRcaReport rca)
    {
        JSONObject form = JSON.parseObject(rca.getFormJson());
        Object simplified = form == null ? null : form.get("simplified");
        boolean simplifiedCompleted = rca.getWorkflowInstanceId() == null
                && simplified instanceof Number && "1".equals(simplified.toString());
        SysWorkflowInstance instance = rca.getWorkflowInstanceId() == null ? null
                : workflowInstanceService.selectWorkflowInstanceById(rca.getWorkflowInstanceId());
        if ((!simplifiedCompleted && (instance == null
                        || !Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus())))
                || !Integer.valueOf(SfRcaStatus.CLOSED.getCode()).equals(rca.getStatus())
                || !Integer.valueOf(SfRcaStage.COMPLETED.getCode()).equals(rca.getStage()))
            throw new ServiceException("仅已完成简化处理或流程已办结，且状态已关闭、阶段已完成的 意见整改单 可以归档");
    }

    private ValidatedDocument validateAndNormalize(SfKnowledgeDocumentSaveRequest request,
            SfKnowledgeDocument current)
    {
        if (request.getPublishDate() == null)
        {
            request.setPublishDate(LocalDate.now());
        }
        if (request.getPublishDate() != null && request.getPublishDate().isAfter(LocalDate.now()))
        {
            throw new ServiceException("发布日期不能晚于今天");
        }
        SfDictData documentType = selectDocumentTypeOptions().stream()
                .filter(item -> request.getDocumentTypeValue().trim().equals(item.getDictValue()))
                .findFirst().orElseThrow(() -> new ServiceException("文档类型不存在或已停用"));
        boolean rcaType = RCA_DOCUMENT_TYPE_VALUE.equals(documentType.getDictValue());
        SourceSnapshot source = validateSource(request, current, rcaType);
        String deptName = trimToNull(request.getDeptName());
        if (request.getDeptId() != null)
        {
            SysDept dept = deptService.selectDeptById(request.getDeptId());
            if (dept == null || !"0".equals(dept.getStatus()))
            {
                throw new ServiceException("所属部门不存在或已停用");
            }
            deptName = dept.getDeptName();
        }
        List<String> tags = normalizeTags(request.getTags());
        List<Long> attachmentIds = request.getAttachmentIds() == null ? List.of() : request.getAttachmentIds();
        return new ValidatedDocument(documentType.getDictValue(), documentType.getDictLabel(), deptName,
                tags, attachmentIds, source);
    }

    private SfKnowledgeDocument toDocument(ValidatedDocument validated, SfKnowledgeDocumentSaveRequest request,
            SfKnowledgeActor actor)
    {
        SfKnowledgeDocument document = new SfKnowledgeDocument();
        document.setTitle(request.getTitle().trim());
        document.setDocumentTypeValue(validated.documentTypeValue());
        document.setDocumentTypeLabel(validated.documentTypeLabel());
        document.setBusinessVersion(request.getBusinessVersion().trim());
        document.setDeptId(request.getDeptId());
        document.setDeptName(validated.deptName());
        document.setPublishDate(request.getPublishDate());
        document.setSummary(request.getSummary().trim());
        document.setContent(trimToEmpty(request.getContent()));
        SourceSnapshot source = validated.source();
        document.setProductType(source.productType());
        document.setPlanProcess(source.planProcess());
        document.setJobNo(source.jobNo());
        document.setWitnessPoint(source.witnessPoint());
        document.setWorkArea(source.workArea());
        document.setComponentName(source.componentName());
        document.setRcaReportId(source.rcaReportId());
        document.setRcaNo(source.rcaNo());
        document.setRcaStatus(source.rcaStatus());
        document.setLastModifiedById(actor.userId());
        document.setLastModifiedByName(actor.displayName());
        return document;
    }

    private SfKnowledgeDocument createRcaArchiveDocument(SfKnowledgeRcaArchiveRequest request, SfRcaReport rca,
            SfDictData documentType, List<String> tags, SfKnowledgeActor actor)
    {
        SfKnowledgeDocument document = toRcaArchiveDocument(request, rca, documentType, null, actor);
        document.setDocumentNo(formCodeService.nextCode(BusinessFormKey.KNOWLEDGE_BASE.code(), actor.username()));
        document.setCurrentRevisionNo(1);
        document.setViewCount(0L);
        document.setAuthorId(actor.userId());
        document.setAuthorName(actor.displayName());
        document.setLastModifiedById(actor.userId());
        document.setLastModifiedByName(actor.displayName());
        document.setCreateBy(actor.username());
        document.setUpdateBy(actor.username());
        documentMapper.insertKnowledgeDocument(document);
        replaceTags(document.getDocumentId(), tags, actor.username());
        document.setTags(tags);
        document.setAttachments(List.of());
        appendRevision(document, "意见整改单 表单归档", null, actor);
        return selectKnowledgeDocumentById(document.getDocumentId(), false);
    }

    private SfKnowledgeDocument updateRcaArchiveDocument(SfKnowledgeRcaArchiveRequest request, SfRcaReport rca,
            SfDictData documentType, List<String> tags, SfKnowledgeDocument current, SfKnowledgeActor actor)
    {
        hydrateCurrentRelations(current);
        JSONObject previousSnapshot = snapshot(current);
        SfKnowledgeDocument updated = toRcaArchiveDocument(request, rca, documentType, current, actor);
        updated.setDocumentId(current.getDocumentId());
        updated.setDocumentNo(current.getDocumentNo());
        updated.setCurrentRevisionNo(current.getCurrentRevisionNo() + 1);
        updated.setViewCount(current.getViewCount());
        updated.setAuthorId(current.getAuthorId());
        updated.setAuthorName(current.getAuthorName());
        updated.setLastModifiedById(actor.userId());
        updated.setLastModifiedByName(actor.displayName());
        updated.setUpdateBy(actor.username());
        if (documentMapper.updateKnowledgeDocument(updated, current.getCurrentRevisionNo()) != 1)
        {
            throw new ServiceException("文档已被其他用户修改，请刷新后重试");
        }
        replaceTags(updated.getDocumentId(), tags, actor.username());
        updated.setTags(tags);
        updated.setAttachments(current.getAttachments() == null ? List.of() : current.getAttachments());
        JSONObject nextSnapshot = snapshot(updated);
        appendRevision(updated, diffSummary(previousSnapshot, nextSnapshot), null, actor);
        return selectKnowledgeDocumentById(updated.getDocumentId(), false);
    }

    private SfKnowledgeDocument toRcaArchiveDocument(SfKnowledgeRcaArchiveRequest request, SfRcaReport rca,
            SfDictData documentType, SfKnowledgeDocument current, SfKnowledgeActor actor)
    {
        SfKnowledgeDocument document = new SfKnowledgeDocument();
        document.setTitle(requiredText(request.getTitle(), "知识库文档标题不能为空"));
        document.setDocumentTypeValue(documentType.getDictValue());
        document.setDocumentTypeLabel(documentType.getDictLabel());
        document.setBusinessVersion(current != null && trimToNull(current.getBusinessVersion()) != null
                ? current.getBusinessVersion() : "V1.0");
        document.setDeptId(current == null ? null : current.getDeptId());
        document.setDeptName(current == null ? null : current.getDeptName());
        document.setPublishDate(LocalDate.now());
        document.setSummary(requiredText(request.getSummary(), "摘要不能为空"));
        document.setContent(trimToEmpty(rca.getProblemDescription()));
        document.setProductType(trimToNull(rca.getProductType()));
        document.setPlanProcess(trimToNull(rca.getProcessName()));
        document.setJobNo(trimToNull(rca.getJobNo()));
        document.setWitnessPoint(trimToNull(rca.getWitnessPointName()));
        document.setWorkArea(current == null ? null : trimToNull(current.getWorkArea()));
        document.setComponentName(trimToNull(rca.getComponentName()));
        document.setRcaReportId(rca.getReportId());
        document.setRcaNo(trimToNull(rca.getReportNo()));
        document.setRcaStatus(rcaStatusLabel(rca));
        document.setLastModifiedById(actor.userId());
        document.setLastModifiedByName(actor.displayName());
        return document;
    }

    private SfDictData requireRcaDocumentType()
    {
        return selectDocumentTypeOptions().stream()
                .filter(item -> RCA_DOCUMENT_TYPE_VALUE.equals(item.getDictValue()))
                .findFirst().orElseThrow(() -> new ServiceException("意见整改单 知识文档类型不存在或已停用"));
    }

    private String requiredText(String value, String message)
    {
        String normalized = trimToNull(value);
        if (normalized == null)
        {
            throw new ServiceException(message);
        }
        return normalized;
    }

    private String rcaStatusLabel(SfRcaReport rca)
    {
        if (rca.getStatus() == null)
        {
            return null;
        }
        try
        {
            return SfRcaStatus.fromCode(rca.getStatus()).getLabel();
        }
        catch (IllegalArgumentException ignored)
        {
            return null;
        }
    }

    private void replaceTags(Long documentId, List<String> tags, String username)
    {
        documentMapper.retireDocumentTags(documentId, username);
        for (String tag : tags)
        {
            documentMapper.insertDocumentTag(documentId, tag, username);
        }
    }

    private void appendRevision(SfKnowledgeDocument document, String diffSummary, String changeNote,
            SfKnowledgeActor actor)
    {
        SfKnowledgeRevision revision = new SfKnowledgeRevision();
        revision.setDocumentId(document.getDocumentId());
        revision.setRevisionNo(document.getCurrentRevisionNo());
        revision.setBusinessVersion(document.getBusinessVersion());
        revision.setSnapshotJson(snapshot(document).toJSONString());
        revision.setDiffSummary(diffSummary);
        revision.setChangeNote(trimToNull(changeNote));
        revision.setRevisedById(actor.userId());
        revision.setRevisedByName(actor.displayName());
        revision.setCreateBy(actor.username());
        revisionMapper.insertKnowledgeRevision(revision);
    }

    /**
     * 快照只保存附件稳定引用和展示元数据，禁止把服务器物理路径写入历史 JSON。
     */
    private JSONObject snapshot(SfKnowledgeDocument document)
    {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("documentId", document.getDocumentId());
        values.put("documentNo", document.getDocumentNo());
        values.put("title", document.getTitle());
        values.put("documentTypeValue", document.getDocumentTypeValue());
        values.put("documentTypeLabel", document.getDocumentTypeLabel());
        values.put("businessVersion", document.getBusinessVersion());
        values.put("deptId", document.getDeptId());
        values.put("deptName", document.getDeptName());
        values.put("publishDate", document.getPublishDate() == null ? null : document.getPublishDate().toString());
        values.put("summary", document.getSummary());
        values.put("content", document.getContent());
        values.put("productType", document.getProductType());
        values.put("planProcess", document.getPlanProcess());
        values.put("jobNo", document.getJobNo());
        values.put("witnessPoint", document.getWitnessPoint());
        values.put("workArea", document.getWorkArea());
        values.put("componentName", document.getComponentName());
        values.put("rcaReportId", document.getRcaReportId());
        values.put("rcaNo", document.getRcaNo());
        values.put("rcaStatus", document.getRcaStatus());
        values.put("authorId", document.getAuthorId());
        values.put("authorName", document.getAuthorName());
        values.put("tags", document.getTags() == null ? List.of() : document.getTags());
        List<Map<String, Object>> attachmentRefs = (document.getAttachments() == null ? List.<SfKnowledgeAttachment>of() : document.getAttachments())
                .stream().map(attachment -> {
                    Map<String, Object> ref = new LinkedHashMap<>();
                    ref.put("attachmentId", attachment.getAttachmentId());
                    ref.put("originalName", attachment.getOriginalName());
                    ref.put("description", attachment.getDescription());
                    ref.put("extension", attachment.getExtension());
                    ref.put("mimeType", attachment.getMimeType());
                    ref.put("fileSize", attachment.getFileSize());
                    return ref;
                }).toList();
        values.put("attachments", attachmentRefs);
        return new JSONObject(values);
    }

    private String diffSummary(JSONObject previous, JSONObject next)
    {
        List<String> changed = SNAPSHOT_FIELD_LABELS.entrySet().stream()
                .filter(entry -> !Objects.equals(normalizedSnapshotValue(previous.get(entry.getKey())),
                        normalizedSnapshotValue(next.get(entry.getKey()))))
                .map(Map.Entry::getValue).toList();
        return changed.isEmpty() ? "保存文档（无业务字段变化）" : "修改：" + String.join("、", changed);
    }

    private Object normalizedSnapshotValue(Object value)
    {
        if (value instanceof JSONArray array)
        {
            List<String> normalized = array.stream().map(JSON::toJSONString).sorted().toList();
            return normalized;
        }
        return value;
    }

    private void hydrateCurrentRelations(SfKnowledgeDocument document)
    {
        document.setTags(documentMapper.selectDocumentTags(document.getDocumentId()));
        document.setAttachments(attachmentService.selectCurrentAttachments(document.getDocumentId()));
    }

    private SfKnowledgeDocument requireActiveDocument(Long documentId)
    {
        if (documentId == null)
        {
            throw new ServiceException("文档标识不能为空");
        }
        SfKnowledgeDocument document = documentMapper.selectKnowledgeDocumentById(documentId);
        if (document == null)
        {
            throw new ServiceException("知识文档不存在或已删除");
        }
        return document;
    }

    private void normalizeQuery(SfKnowledgeDocument query)
    {
        query.setFilter(trimToNull(query.getFilter()));
        query.setDocumentTypeValue(trimToNull(query.getDocumentTypeValue()));
        query.setProductType(trimToNull(query.getProductType()));
        query.setWitnessProductClassLabel(trimToNull(query.getWitnessProductClassLabel()));
        query.setPlanProcess(trimToNull(query.getPlanProcess()));
        query.setPlanProcessLabel(trimToNull(query.getPlanProcessLabel()));
        query.setWitnessPoint(trimToNull(query.getWitnessPoint()));
        query.setWitnessPointLabel(trimToNull(query.getWitnessPointLabel()));
        query.setTag(trimToNull(query.getTag()));
        query.setSearchScope(switch (trimToEmpty(query.getSearchScope()))
        {
            case "title", "attachment" -> query.getSearchScope().trim();
            default -> "full";
        });
        query.setSortMode(switch (trimToEmpty(query.getSortMode()))
        {
            case "latest", "hot" -> query.getSortMode().trim();
            default -> "updated";
        });
        // 表头排序字段必须在服务层收敛为白名单，Mapper 只消费稳定值，禁止请求值进入 SQL 标识符。
        String sortField = switch (trimToEmpty(query.getSortField()))
        {
            case "documentNo", "title", "documentTypeLabel", "productType", "businessVersion", "deptName",
                    "publishDate", "tags", "viewCount", "lastModifiedByName", "updateTime", "jobNo",
                    "witnessPoint", "workArea", "componentName", "summary", "authorName",
                    "currentRevisionNo", "rcaNo", "rcaStatus", "createTime", "createBy",
                    "updateBy" -> query.getSortField().trim();
            default -> null;
        };
        query.setSortField(sortField);
        query.setSortOrder(sortField == null ? null
                : "ascend".equals(trimToEmpty(query.getSortOrder())) ? "ascend" : "descend");
        query.setTimeRange(switch (trimToEmpty(query.getTimeRange()))
        {
            case "7d", "30d", "1y" -> query.getTimeRange().trim();
            default -> "";
        });
    }

    private List<String> normalizeTags(List<String> input)
    {
        if (input == null)
        {
            return List.of();
        }
        LinkedHashSet<String> values = new LinkedHashSet<>();
        for (String tag : input)
        {
            String normalized = trimToNull(tag);
            if (normalized == null)
            {
                continue;
            }
            if (normalized.length() > 30)
            {
                throw new ServiceException("单个标签长度不能超过30个字符");
            }
            values.add(normalized);
        }
        if (values.size() > 20)
        {
            throw new ServiceException("每篇文档最多维护20个标签");
        }
        return new ArrayList<>(values);
    }

    private String trimToNull(String value)
    {
        String trimmed = value == null ? null : value.trim();
        return trimmed == null || trimmed.isEmpty() ? null : trimmed;
    }

    private String trimToEmpty(String value)
    {
        return value == null ? "" : value.trim();
    }

    private String first(String... values)
    {
        for (String value : values)
            if (value != null && !value.isBlank()) return value.trim();
        return null;
    }

    private SourceSnapshot validateSource(SfKnowledgeDocumentSaveRequest request,
            SfKnowledgeDocument current, boolean rcaType)
    {
        if (!rcaType)
        {
            if (current != null && RCA_DOCUMENT_TYPE_VALUE.equals(current.getDocumentTypeValue()))
            {
                throw new ServiceException("意见整改单 案例不能转换为普通文档");
            }
            if (request.getRcaReportId() != null)
            {
                throw new ServiceException("普通文档不能关联 意见整改单");
            }
            String witnessPoint = validateOptionalDictionaryValue(WITNESS_POINT_DICT, "见证点",
                    request.getWitnessPoint(), current == null ? null : current.getWitnessPoint());
            String workArea = validateOptionalDictionaryValue(WORK_AREA_DICT, "工区",
                    request.getWorkArea(), current == null ? null : current.getWorkArea());
            return new SourceSnapshot(null, null, null,
                    trimToNull(request.getProductType()), trimToNull(request.getPlanProcess()), trimToNull(request.getJobNo()),
                    witnessPoint, workArea,
                    trimToNull(request.getComponentName()));
        }
        if (current != null)
        {
            if (!RCA_DOCUMENT_TYPE_VALUE.equals(current.getDocumentTypeValue()))
            {
                throw new ServiceException("普通文档不能通过编辑转换为 意见整改单 案例，请新建 意见整改单 案例");
            }
            if (!Objects.equals(current.getRcaReportId(), request.getRcaReportId()))
            {
                throw new ServiceException("意见整改单 案例的来源关联建立后不可更换或解除");
            }
            return new SourceSnapshot(current.getRcaReportId(), current.getRcaNo(),
                    current.getRcaStatus(), current.getProductType(), current.getPlanProcess(), current.getJobNo(),
                    current.getWitnessPoint(), current.getWorkArea(), current.getComponentName());
        }
        if (request.getRcaReportId() == null)
        {
            throw new ServiceException("请选择关联的已关闭 意见整改单");
        }
        SfRcaReport rca = rcaReportMapper.selectRcaReportById(request.getRcaReportId());
        if (rca == null)
        {
            throw new ServiceException("关联 意见整改单 不存在或已删除");
        }
        requireArchivableRca(rca);
        // RCA 来源不提供工区，新建时使用用户选择的有效工区并纳入文档快照。
        String workArea = validateOptionalDictionaryValue(WORK_AREA_DICT, "工区", request.getWorkArea(), null);
        return new SourceSnapshot(rca.getReportId(), rca.getReportNo(),
                SfRcaStatus.CLOSED.getLabel(), trimToNull(rca.getProductType()), trimToNull(rca.getProcessName()), trimToNull(rca.getJobNo()),
                trimToNull(rca.getWitnessPointName()), workArea, trimToNull(rca.getComponentName()));
    }

    /**
     * 校验知识库可选字典字段并返回规范化后的字典值。
     *
     * @param dictType 字典类型
     * @param fieldLabel 业务字段名称
     * @param requestedValue 本次提交值
     * @param currentValue 当前已保存值
     * @return 去除首尾空白后的字典值，空输入返回 {@code null}
     */
    private String validateOptionalDictionaryValue(String dictType, String fieldLabel,
            String requestedValue, String currentValue)
    {
        String normalized = trimToNull(requestedValue);
        if (normalized == null)
        {
            return null;
        }
        // 字典项后续停用时，允许原值随无关字段编辑继续保存，避免历史文档被锁死。
        if (Objects.equals(normalized, trimToNull(currentValue)))
        {
            return normalized;
        }
        boolean enabled = dictDataService.selectDictDataByDictType(dictType).stream()
                .anyMatch(item -> Objects.equals(normalized, trimToNull(item.getDictValue())));
        if (!enabled)
        {
            throw new ServiceException(fieldLabel + "不存在或已停用");
        }
        return normalized;
    }

    private record ValidatedDocument(String documentTypeValue, String documentTypeLabel,
            String deptName, List<String> tags, List<Long> attachmentIds, SourceSnapshot source)
    {
    }

    private record SourceSnapshot(Long rcaReportId, String rcaNo, String rcaStatus,
            String productType, String planProcess, String jobNo, String witnessPoint, String workArea, String componentName)
    {
    }
}
