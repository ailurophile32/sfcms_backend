package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfCnncQualityPlanChange;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SfQualityMonitorRelease;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.vo.WorkflowFormFieldChange;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.SfInternalWitnessResult;
import com.liangyu.system.enums.NuclearTemplateType;
import com.liangyu.system.enums.SfWitnessNoticeParticipation;
import com.liangyu.system.enums.SfWitnessProductClass;
import java.util.List;
import java.util.function.Function;

/**
 * 正式流程的业务字段审计视图和展示规则；只处理业务服务已经授权、持久化的表单。
 * 不包含流程状态、版本和自动签字，也不负责权限或流程推进。RCA 保留其阶段专属规则。
 */
public final class WorkflowBusinessFormAudit
{
    private WorkflowBusinessFormAudit() { }

    private static final WorkflowFormDiff.Rules NUCLEAR = nuclearRules();
    private static final WorkflowFormDiff.Rules CHANGE = labels(baseRules(), "",
            "qualityPlanName:质量计划名称", "qualityPlanNo:质量计划编号", "version:版本",
            "supplierName:供应商名称", "qaGrade:质保等级", "specGrade:规范等级", "contractNo:合同包号",
            "equipmentName:设备名称", "partName:零部件名称", "reasonDesc:质量计划变更原因描述",
            "categoryProcess:工序序号和内容的变更", "categoryStandard:适用标准或文件变更",
            "categoryControlPoint:质量控制点类型的变更", "form:变更补充信息", "remark:备注");
    private static final WorkflowFormDiff.Rules CONTACT = contactRules();
    private static final WorkflowFormDiff.Rules RELEASE = releaseRules();
    private static final WorkflowFormDiff.Rules NOTICE = noticeRules();

    /** 比较同一单据加锁读取的旧视图与实际保存后的新视图，返回可直接交给 recordFormSave 的明细。 */
    public static List<WorkflowFormFieldChange> diff(BusinessFormKey form, JSONObject before, JSONObject after)
    {
        WorkflowFormDiff.Rules rules = switch (form)
        {
            case NUCLEAR_QUALITY_PLAN -> NUCLEAR;
            case CNNC_QUALITY_PLAN_CHANGE -> CHANGE;
            case WORK_CONTACT -> CONTACT;
            case QUALITY_RELEASE -> RELEASE;
            case WITNESS_NOTICE, SUPPLIER_WITNESS_NOTICE -> NOTICE;
            default -> throw new IllegalArgumentException("未配置表单修改记录：" + form);
        };
        return WorkflowFormDiff.diff(before, after, rules);
    }

    /** 复用质量计划既有正文快照，保留审批正文修改记录原有口径并补充主表业务字段。 */
    public static JSONObject capture(SfNuclearQualityPlan plan)
    {
        JSONObject view = SfNuclearQualityPlanSnapshot.capture(plan);
        view.putAll(fields(plan, "templateType", "productType", "projectName", "planTitle", "planNo",
                "subject", "revision", "remark"));
        return view;
    }

    /** 变更申请字段和附件；签字 JSON 是服务端办理快照，由流程动作日志独立追溯。 */
    public static JSONObject capture(SfCnncQualityPlanChange change)
    {
        JSONObject view = fields(change, "qualityPlanName", "qualityPlanNo", "version", "supplierName", "qaGrade",
                "specGrade", "contractNo", "equipmentName", "partName", "reasonDesc", "categoryProcess",
                "categoryStandard", "categoryControlPoint", "remark");
        view.put("form", parsed(change.getFormJson()));
        view.put("attachments", parsed(change.getAttachmentJson()));
        return view;
    }

    /** 联系单人工信息和已保存的部门/附件快照；办理意见继续保存在流程任务和动作日志中。 */
    public static JSONObject capture(SfWorkContact contact)
    {
        JSONObject view = fields(contact, "contactScope", "jobNo", "projectName", "subject", "problemCategory",
                "supervisionOpinion", "remark");
        view.put("departments", parsed(contact.getInvolvedDeptJson()));
        view.put("feedbackAttachments", parsed(contact.getFeedbackAttachmentJson()));
        view.put("replyAttachments", parsed(contact.getBusinessReplyAttachmentJson()));
        return view;
    }

    /** 放行基础信息、各节点资料及结论；重新解析 JSON，防止后续原地合并污染旧视图。 */
    public static JSONObject capture(SfQualityMonitorRelease release)
    {
        JSONObject view = fields(release, "projectName", "contractNo", "purchasePackageNo", "boxNo", "supplier",
                "manufacturer", "releaseConclusion", "enableMonitor", "remark");
        view.put("form", parsed(release.getFormJson()));
        view.put("enableMonitor", release.getEnableMonitor() == null ? 0 : release.getEnableMonitor());
        view.put("attachments", parsed(release.getAttachmentJson()));
        return view;
    }

    /** 见证通知各填报分区；来源标识、推导状态与系统审核签字不作为人工修改。 */
    public static JSONObject capture(SfWitnessNotice notice)
    {
        JSONObject view = fields(notice, "categoryType", "productType", "jobNo", "projectName", "planBasis",
                "componentName", "supplierName", "planProcess", "witnessPoint", "plannedWitnessDate", "witnessDate",
                "noticeDays", "noticeDate", "workArea", "serialNo", "isAb", "matchOffset",
                "supplierContact", "supplierPhone", "customerAttendDate", "witnessResult", "witnessStatus", "isOverPoint", "remark");
        view.put("form", parsed(notice.getFormJson()));
        view.put("customerAttend", attendance(notice.getCustomerAttendJson()));
        view.put("internalAttend", attendance(notice.getInternalAttendJson()));
        view.put("execution", parsed(notice.getExecutionJson()));
        view.put("audit", parsed(notice.getAuditJson()));
        view.put("attachments", parsed(notice.getAttachmentJson()));
        return view;
    }

    private static WorkflowFormDiff.Rules nuclearRules()
    {
        WorkflowFormDiff.Rules rules = labels(baseRules(), "", "templateType:模板类型", "productType:产品类型",
                "projectName:项目名称", "planTitle:质量计划名称", "planNo:质量计划编号", "subject:主题",
                "revision:版本", "remark:备注", "data:封面信息", "modRows:文件修改记录", "processRows:工序明细",
                "revisionRows:升版记录", "qualityRows:质量计划明细");
        labels(rules, "data.", "projectName:项目名称", "internalFileNo:质量计划内部文件编号", "coverRev:版本",
                "coverDate:日期", "engineeringFileCode:工程文件编码", "modificationObservation:修改说明", "fileNo:文件编号", "qualityPlanNo:质量计划编号", "coverInternalNo:内部编号",
                "serialNo:流水号", "drawingNo:图号", "equipmentName:设备名称", "partName:零件名称", "supplier:供应商",
                "materialName:物料名称", "preparationUnit:编制单位", "manufactureOrders:制造单号",
                "applicableUnits:适用机组", "qaGrade:质保等级");
        labels(rules, "modRows[].", "rev:版本", "date:日期", "section:章节", "page:页码", "scope:修改范围及依据");
        labels(rules, "revisionRows[].", "rev:版次", "date:日期", "content:修改内容", "reason:修改原因", "person:修改人", "remark:备注");
        labels(rules, "processRows[].", "no:工序号", "desc:工序描述", "appDocNo:适用文件编号", "appRev:适用文件版本",
                "operator:执行者", "notificationPoint1:通知点Ⅰ", "notificationPoint2:通知点Ⅱ", "witnessI:见证Ⅰ",
                "witnessII:见证Ⅱ", "recordNo:记录编号", "annotation:说明");
        labels(rules, "qualityRows[].", "no:工序号", "procedure:工序内容", "docNo:文件编号", "docRev:文件版本",
                "pointA:控制点A", "pointB:控制点B", "pointC:控制点C", "operator:执行者", "implA:实施A",
                "implB:实施B", "implC:实施C", "recordNo:记录编号", "remark:备注");
        rules.ignore("data.qapGradeTable").format("templateType",
                WorkflowFormDiff.codeLabel(code -> NuclearTemplateType.fromCode(code).getLabel()));
        labels(rules, "ddpProcessFlowImage.", "name:工序流程图文件名", "originalFilename:工序流程图原文件名", "fileName:工序流程图文件");
        rules.label("ddpProcessFlowImage", "工序流程图").ignore("ddpProcessFlowImage.size");
        return rules;
    }

    private static WorkflowFormDiff.Rules contactRules()
    {
        WorkflowFormDiff.Rules rules = labels(baseRules(), "", "contactScope:联系单范围", "jobNo:工号",
                "projectName:项目名称", "subject:主题", "problemCategory:问题类别", "supervisionOpinion:监造意见", "departments:涉及事业部", "remark:备注");
        labels(rules, "departments[].", "deptName:事业部名称");
        rules.ignore("departments[].deptId");
        attachments(rules, "feedbackAttachments", "监造反馈附件");
        attachments(rules, "replyAttachments", "业务回复附件");
        return rules;
    }

    private static WorkflowFormDiff.Rules releaseRules()
    {
        WorkflowFormDiff.Rules rules = labels(baseRules(), "", "projectName:项目名称", "contractNo:合同号",
                "purchasePackageNo:采购包号", "boxNo:箱号", "supplier:供方", "manufacturer:制造厂",
                "releaseConclusion:放行结论", "enableMonitor:开启监装放行", "remark:备注", "form:放行填报信息");
        rules.format("enableMonitor", WorkflowFormDiff.yesNo()).ignore("form.data.prepOperator",
                "form.data.externalOperator", "form.data.projectManagerOperator", "form.data.supervisorOperator");
        labels(rules, "form.", "data:节点资料");
        attachments(rules, "form.data.prepFiles", "放行准备文档");
        attachments(rules, "form.data.externalReturnFiles", "回传文档");
        attachments(rules, "form.data.pmReleaseFiles", "项目经理附件");
        labels(rules, "form.data.", "jobNo:工号", "productName:品名", "packingListFile:装箱单", "packingListRows:装箱明细",
                "monitorApprovalConclusion:监装审批结论");
        rules.format("form.data.monitorApprovalConclusion", WorkflowFormDiff.codeLabel(code -> switch (code)
        {
            case 0 -> "不通过";
            case 1 -> "通过";
            default -> "";
        }));
        labels(rules, "form.data.packingListFile.", "name:文件名", "originalFilename:原文件名");
        labels(rules, "form.data.packingListRows[].", "sequence:序号", "moduleDrawingNo:组件图号",
                "partSequence:零件序号", "partDrawingNo:零件图号", "description:品名&规格",
                "unit:单位", "quantity:数量", "remark:备注");
        attachments(rules, "form.data.packingListRows[].photos", "照片");
        // 解析标记和资源定位属于系统事实，不作为人工修改字段展示。
        rules.ignore("form.data.packingListParsedJobNo", "form.data.packingListParseStatus",
                "form.data.packingListParseMessage", "form.data.packingListInitializedFileUid",
                "form.data.packingListRows[].rowId", "form.data.packingListRows[].photos[].thumbnailFileName",
                "form.data.packingListFile.uid", "form.data.packingListFile.fileName", "form.data.packingListFile.size",
                "form.data.packingListFile.uploadTime");
        return rules;
    }

    private static WorkflowFormDiff.Rules noticeRules()
    {
        WorkflowFormDiff.Rules rules = labels(baseRules(), "", "categoryType:大分类", "productType:产品类型",
                "jobNo:工号", "projectName:项目名称", "planBasis:计划依据", "componentName:见证部件", "supplierName:供方名称",
                "planProcess:作业工序", "witnessPoint:见证点", "plannedWitnessDate:计划见证日期", "witnessDate:见证日期",
                "noticeDays:提前通知天数", "noticeDate:通知日期", "workArea:发起通知处室或工区", "serialNo:序号",
                "isAb:是否AB类", "matchOffset:匹配偏移", "supplierContact:供方联系人",
                "supplierPhone:供方联系电话", "customerAttendDate:客户出席计划日期", "witnessResult:见证结论", "witnessStatus:见证状态", "isOverPoint:是否越点", "remark:备注",
                "form:通知信息", "customerAttend:客户出席安排", "internalAttend:内部出席安排", "execution:见证执行", "audit:审核关闭");
        labels(rules, "form.", "witnessLocation:见证地点", "onsiteContacts:现场联系人", "mqcpNo:MQCP序号", "contactPhone:手机号",
                "witnessEndDate:见证结束日期", "noticeOffsetDays:修正天数", "projectManagerUserName:项目经理");
        rules.label("form.projectManagerUserId", "项目经理用户ID");
        for (String prefix : List.of("customerAttend.", "internalAttend."))
        {
            labels(rules, prefix, "participate:见证参与选择", "waiverReason:放弃依据", "attendees:出席人员",
                    "contactPhone:联系电话", "remark:备注", "confirmedDate:确认日期");
            people(rules, prefix + "attendees");
            rules.format(prefix + "participate", optionLabel(SfWitnessNoticeParticipation.options()));
        }
        rules.label("customerAttend.projectManagerOpinion", "项目经理意见");
        labels(rules, "execution.", "detail:见证详细情况", "witnessResult:见证结论", "personnel:见证人员", "executionDate:见证日期");
        people(rules, "execution.personnel");
        attachments(rules, "execution.gaugeReports", "量具报告");
        labels(rules, "execution.gaugeReports[].", "gaugeNo:量具编号", "gaugeName:量具名称",
                "certificateNo:证书编号", "meteringDate:检定日期", "validUntil:有效期", "resultLabel:计量结果",
                "reportId:来源报告ID", "recordId:计量履历ID", "sha256:报告内容摘要");
        rules.ignore("execution.gaugeReports[].clientKey");
        rules.label("audit.reNotify", "是否重新通知现场见证").format("audit.reNotify", WorkflowFormDiff.yesNo())
                .ignore("audit.reviewer", "audit.reviewDate");
        rules.format("witnessStatus", WorkflowFormDiff.codeLabel(code -> SfInternalWitnessResult.fromCode(code).getLabel()))
                .format("isOverPoint", WorkflowFormDiff.yesNo());
        rules.format("productType", WorkflowFormDiff.codeLabel(code -> SfWitnessProductClass.fromCode(code).getLabel()));
        // 兼容旧审计视图，不把已移除的派生字段重复记为人工变更。
        rules.ignore("isNuclear", "supplierWitness");
        return rules;
    }

    private static WorkflowFormDiff.Rules baseRules()
    {
        // 文件路径优先于上传控件 uid，人员和部门按已持久化 ID 对齐；旧正文无行 ID 时仍按原顺序比较。
        WorkflowFormDiff.Rules rules = new WorkflowFormDiff.Rules().rowKeys("rowId", "fileName", "userId", "deptId", "uid");
        attachments(rules, "attachments", "附件");
        return rules;
    }

    private static void attachments(WorkflowFormDiff.Rules rules, String path, String label)
    {
        rules.label(path, label);
        labels(rules, path + "[].", "name:文件名", "originalFilename:原文件名", "kind:资料类型", "sectionKey:所属节点");
        rules.ignore(path + "[].uid", path + "[].url", path + "[].previewFileName", path + "[].size",
                path + "[].uploadTime", path + "[].status", path + "[].percent", path + "[].response");
    }

    private static void people(WorkflowFormDiff.Rules rules, String path)
    {
        labels(rules, path + "[].", "name:姓名", "userName:姓名", "nickName:姓名", "phone:联系电话", "company:单位");
        rules.ignore(path + "[].userId");
    }

    /** 字段白名单排除查询辅助属性；JSON 转换同时使 Date 等值按相同序列化口径比较。 */
    private static JSONObject fields(Object bean, String... keys)
    {
        JSONObject source = (JSONObject) JSON.toJSON(bean);
        JSONObject view = new JSONObject();
        for (String key : keys) view.put(key, source.get(key));
        return view;
    }

    /** 旧数据的非标准 JSON 按原文保留，避免增加留痕后把原来可保存的业务阻断。 */
    private static Object parsed(String value)
    {
        if (value == null || value.isBlank()) return null;
        try { return JSON.parse(value); }
        catch (RuntimeException exception) { return value; }
    }

    /** 与通知单既有读取规则一致：缺省参与表示参与，不能把历史默认值回填当作人工修改。 */
    private static Object attendance(String value)
    {
        Object parsed = parsed(value);
        if (parsed != null && !(parsed instanceof JSONObject)) return parsed;
        JSONObject data = parsed == null ? new JSONObject() : (JSONObject) parsed;
        Object participate = data.get("participate");
        if (participate == null || String.valueOf(participate).isBlank())
            data.put("participate", SfWitnessNoticeParticipation.PARTICIPATE.getCode());
        return data;
    }

    /** 使用业务枚举已有选项生成保存当时的展示值，未知历史编码仍保留原文。 */
    private static Function<Object, String> optionLabel(JSONArray options)
    {
        return value -> {
            String code = String.valueOf(value);
            for (int i = 0; i < options.size(); i++)
            {
                JSONObject option = options.getJSONObject(i);
                if (code.equals(option.getString("value"))) return option.getString("label");
            }
            return code;
        };
    }

    /** 批量声明同一分区的中文字段名；冒号左侧为现有 JSON 键，不改变表单契约。 */
    private static WorkflowFormDiff.Rules labels(WorkflowFormDiff.Rules rules, String prefix, String... entries)
    {
        for (String entry : entries)
        {
            int separator = entry.indexOf(':');
            rules.label(prefix + entry.substring(0, separator), entry.substring(separator + 1));
        }
        return rules;
    }
}
