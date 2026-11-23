package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.common.utils.file.SafeFilePaths;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.utils.ImportConfirmationMac;
import com.liangyu.system.utils.NuclearQualityPlanRevision;
import com.liangyu.system.utils.SupplierBusinessScope;
import com.liangyu.system.utils.SupplierNuclearWordSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/** 逐文件预览、补齐与确认；不缓存Word正文，不为导入新增业务表。 */
@Service
public class SupplierNuclearPlanImportService
{
    private final SfNuclearQualityPlanServiceImpl plans;
    private final TransactionTemplate transaction;
    private final ImportConfirmationMac mac = new ImportConfirmationMac();
    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private static final long TTL = 10 * 60 * 1000L;
    private static final List<String> FIELDS = List.of("projectName", "productType", "planTitle", "planNo", "revision");

    public SupplierNuclearPlanImportService(SfNuclearQualityPlanServiceImpl plans, PlatformTransactionManager manager)
    {
        this.plans = plans;
        this.transaction = new TransactionTemplate(manager);
    }

    public JSONObject preview(MultipartFile file, Long userId)
    {
        requireSupplier();
        JSONObject parsed = parse(file);
        JSONObject data = parsed.getJSONObject("data");
        JSONObject fields = new JSONObject();
        fields.put("projectName", data.getString("projectName"));
        fields.put("productType", parsed.getIntValue("templateType") == 0 ? data.getString("process") : data.getString("partName"));
        fields.put("planTitle", data.getString("planTitle"));
        fields.put("planNo", first(data.getString("qualityPlanNo"), data.getString("internalFileNo")));
        fields.put("revision", NuclearQualityPlanRevision.resolve(parsed.getInteger("templateType"), parsed.toJSONString(), null));
        parsed.remove("sanitizedSourceBase64");
        parsed.put("fields", fields);
        parsed.put("warnings", List.of("请核对识别结果；缺少的项目名称、产品类型、编号或版本需补齐后入库。章节标题已忽略。"));
        pending.entrySet().removeIf(entry -> entry.getValue().expires < System.currentTimeMillis());
        if (pending.size() >= 1000) throw new ServiceException("待确认导入较多，请稍后重试");
        String token = UUID.randomUUID().toString();
        pending.put(token, new Pending(userId, binding(file)));
        parsed.put("previewToken", token);
        return parsed;
    }

    public JSONObject confirm(MultipartFile file, String token, String metadata, Long userId, String userName)
    {
        requireSupplier();
        Pending item = token == null ? null : pending.get(token);
        if (item == null || item.expires < System.currentTimeMillis() || !Objects.equals(userId, item.userId)
                || !ImportConfirmationMac.matches(item.binding, binding(file)))
            throw new ServiceException("导入预览已失效或文件已变化，请重新预览");
        JSONObject fields;
        try { fields = JSON.parseObject(metadata); }
        catch (RuntimeException error) { throw new ServiceException("导入补充信息格式不正确"); }
        if (fields == null || !FIELDS.containsAll(fields.keySet())) throw new ServiceException("导入补充字段不正确");
        JSONObject normalized = new JSONObject();
        for (String key : FIELDS)
        {
            Object raw = fields.get(key);
            if (raw != null && !(raw instanceof String)) throw new ServiceException("导入字段必须为文本");
            String value = raw == null ? "" : ((String) raw).strip();
            int limit = key.equals("revision") ? 50 : key.equals("productType") || key.equals("planNo") ? 100 : key.equals("planTitle") ? 300 : 200;
            if (value.length() > limit) throw new ServiceException(key + "长度不能超过" + limit);
            normalized.put(key, value);
        }
        String signature = mac.sign("supplier-fields", normalized.toJSONString().getBytes(StandardCharsets.UTF_8));
        synchronized (item)
        {
            if (item.fields != null && !ImportConfirmationMac.matches(item.fields, signature))
                throw new ServiceException("本次确认已处理，请勿修改参数后重试");
            if (item.failure != null) throw new ServiceException(item.failure);
            if (item.result != null)
            {
                if (!ImportConfirmationMac.matches(item.fields, signature)) throw new ServiceException("本次确认已处理，请勿修改参数后重试");
                return item.result;
            }
            JSONObject parsed = parse(file);
            JSONObject data = parsed.getJSONObject("data");
            data.put("projectName", normalized.getString("projectName"));
            data.put("planTitle", normalized.getString("planTitle"));
            data.put("qualityPlanNo", normalized.getString("planNo"));
            boolean cnnc = parsed.getIntValue("templateType") == 1;
            if (cnnc)
            {
                data.put("rev", normalized.getString("revision"));
                JSONArray revisions = parsed.getJSONArray("revisionRows");
                if (revisions == null || revisions.isEmpty()) parsed.put("revisionRows", List.of(Map.of("rev", normalized.getString("revision"))));
                else revisions.getJSONObject(revisions.size() - 1).put("rev", normalized.getString("revision"));
            }
            else
            {
                data.put("internalFileNo", normalized.getString("planNo"));
                data.put("coverRev", normalized.getString("revision"));
                data.put("qualityPlanRev", normalized.getString("revision"));
            }
            SfNuclearQualityPlan plan = new SfNuclearQualityPlan();
            plan.setTemplateType(parsed.getInteger("templateType"));
            plan.setProjectName(normalized.getString("projectName"));
            plan.setProductType(normalized.getString("productType"));
            plan.setPlanTitle(normalized.getString("planTitle"));
            plan.setPlanNo(normalized.getString("planNo"));
            plan.setRevision(normalized.getString("revision"));
            if (plan.getProjectName().isBlank() || plan.getProductType().isBlank() || plan.getPlanNo().isBlank() || plan.getRevision().isBlank())
                throw new ServiceException("请补齐项目名称、产品类型、质量计划编号和版本");
            byte[] safeBytes;
            try { safeBytes = parsed.containsKey("sanitizedSourceBase64") ? Base64.getDecoder().decode(parsed.getString("sanitizedSourceBase64")) : file.getBytes(); }
            catch (Exception error) { throw new ServiceException("Word文件读取失败"); }
            for (String key : List.of("sanitizedSourceBase64", "templateType", "fileName", "total", "coverOnly")) parsed.remove(key);
            plan.setFormJson(parsed.toJSONString());
            String[] uploaded = new String[1];
            boolean[] bodySaved = new boolean[1];
            boolean[] rolledBack = new boolean[1];
            item.fields = signature;
            try
            {
                SfNuclearQualityPlan saved = transaction.execute(status -> {
                    if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive())
                        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                            new org.springframework.transaction.support.TransactionSynchronization() {
                                @Override public void afterCompletion(int completion) { rolledBack[0] = completion == STATUS_ROLLED_BACK; }
                            });
                    uploaded[0] = store(new SupplierNuclearWordSource.File(file, safeBytes));
                    JSONObject attachment = new JSONObject();
                    attachment.put("uid", token); attachment.put("name", file.getOriginalFilename());
                    attachment.put("originalFilename", file.getOriginalFilename()); attachment.put("fileName", uploaded[0]);
                    attachment.put("url", uploaded[0]); attachment.put("size", safeBytes.length);
                    attachment.put("kind", "import");
                    attachment.put("templateType", plan.getTemplateType());
                    attachment.put("importedRows", parsed.getJSONArray(cnnc ? "qualityRows" : "processRows").size());
                    plan.setAttachmentJson(JSON.toJSONString(List.of(attachment)));
                    SfNuclearQualityPlan savedPlan = plans.insertNuclearQualityPlan(plan, userName, userId);
                    bodySaved[0] = true;
                    return savedPlan;
                });
                JSONObject result = new JSONObject();
                result.put("planId", Objects.requireNonNull(saved).getPlanId());
                result.put("total", parsed.getJSONArray(cnnc ? "qualityRows" : "processRows").size());
                result.put("fileName", file.getOriginalFilename()); result.put("status", "success");
                item.fields = signature; item.result = result;
                return result;
            }
            catch (RuntimeException failure)
            {
                // 提交阶段异常不能假定数据库零写入，更不能删除可能已被引用的附件。
                if (uploaded[0] != null && (!bodySaved[0] || rolledBack[0])) removeStored(uploaded[0]);
                item.failure = bodySaved[0] && !rolledBack[0] ? "入库结果暂未确认，请先核对台账后再操作"
                    : failure instanceof ServiceException ? failure.getMessage() : "导入保存失败，请联系管理员核对";
                throw new ServiceException(item.failure);
            }
        }
    }

    private JSONObject parse(MultipartFile file)
    {
        JSONObject result = plans.previewSupplierWord(file);
        if (result.getBooleanValue("coverOnly")) throw new ServiceException("未识别到有效工序，请上传包含明细的完整质量计划，独立封面暂不支持导入");
        return result;
    }

    protected String store(MultipartFile file)
    {
        try { return FileUploadUtils.uploadOriginalNameWithPreview(LiangYuConfig.getUploadPath(), file, new String[] {"doc", "docx"}).getFileName(); }
        catch (Exception failure) { throw new ServiceException("导入附件保存失败，请检查文件名与存储配置"); }
    }

    protected void removeStored(String resource)
    {
        try { Files.deleteIfExists(SafeFilePaths.deletableFile(SafeFilePaths.profileRoot(), resource.substring(Constants.RESOURCE_PREFIX.length() + 1))); }
        catch (Exception failure) { throw new ServiceException("入库失败且临时附件清理失败，请联系管理员核对附件：" + resource); }
    }

    private String binding(MultipartFile file)
    {
        try { return mac.sign("supplier-word", file.getOriginalFilename().getBytes(StandardCharsets.UTF_8), file.getBytes()); }
        catch (Exception error) { throw new ServiceException("Word文件读取失败"); }
    }

    private static String first(String a, String b) { return a == null || a.isBlank() ? b : a; }
    private static void requireSupplier() { if (!SupplierBusinessScope.supplier()) throw new ServiceException("仅供方入口支持该导入"); }
    private static final class Pending
    {
        final Long userId;
        final String binding;
        final long expires = System.currentTimeMillis() + TTL;
        String fields;
        JSONObject result;
        String failure;
        Pending(Long userId, String binding) { this.userId = userId; this.binding = binding; }
    }
}
