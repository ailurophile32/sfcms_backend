package com.liangyu.system.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.system.domain.*;
import com.liangyu.system.enums.NuclearTemplateType;
import com.liangyu.system.enums.SfInternalWitnessPlanSourceType;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.usermodel.Table;
import org.apache.poi.hwpf.usermodel.TableCell;
import org.apache.poi.hwpf.usermodel.TableIterator;
import org.apache.poi.ss.usermodel.Sheet;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 根据服务端来源关系生成三类通知模板；生成全程只读，原 Word 导出继续独立兼容。 */
@Service
public class SfWitnessNoticeGenerationService
{
    private static final String TEMPLATE_ROOT = "templates/witness-notice-";
    private final SfInternalWitnessPlanMapper internalPlanMapper;
    private final SfNuclearQualityPlanMapper nuclearPlanMapper;
    private final SfSupervisionAgreementMapper agreementMapper;
    private final SfWitnessNoticeMapper noticeMapper;
    private final ISfDictDataService dictDataService;

    public SfWitnessNoticeGenerationService(SfInternalWitnessPlanMapper internalPlanMapper,
            SfNuclearQualityPlanMapper nuclearPlanMapper, SfSupervisionAgreementMapper agreementMapper,
            SfWitnessNoticeMapper noticeMapper, ISfDictDataService dictDataService)
    {
        this.internalPlanMapper = internalPlanMapper;
        this.nuclearPlanMapper = nuclearPlanMapper;
        this.agreementMapper = agreementMapper;
        this.noticeMapper = noticeMapper;
        this.dictDataService = dictDataService;
    }

    /** 文件在内存中完整生成后才写响应，业务错误不会变成损坏的下载文件。 */
    @Transactional(readOnly = true)
    public void generate(SfWitnessNotice notice, HttpServletResponse response)
    {
        GeneratedDocument document = generateDocument(notice);
        String number = first(notice.getNoticeNo(), notice.getJobNo());
        String name = document.typeName() + "见证通知单_" + number.replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_")
                + document.extension();
        response.setContentType(document.mimeType());
        response.setContentLength(document.bytes().length);
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''"
                + URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20"));
        try { response.getOutputStream().write(document.bytes()); }
        catch (IOException error) { throw new ServiceException("见证通知单文件输出失败"); }
    }

    /** 原文件格式和 MIME 随模板返回，避免前端将 Excel 或旧版 Word 强制改名为 DOCX。 */
    public record GeneratedDocument(String typeName, String extension, String mimeType, byte[] bytes) { }

    /** 每次生成读取当前台账及原关联质量计划版本，不选择系列中的新版本，不缓存业务数据。 */
    @Transactional(readOnly = true)
    public GeneratedDocument generateDocument(SfWitnessNotice notice)
    {
        if (notice == null) throw new ServiceException("通知单生成内容不能为空");
        List<String> missing = new ArrayList<>();
        require(missing, notice.getJobNo(), "项目工号（通知基本信息）");
        require(missing, notice.getComponentName(), "部件名称（通知基本信息）");
        JSONObject form = object(notice.getFormJson(), "通知表单");
        String location = text(form.getString("witnessLocation"));
        String date = dateRange(notice, form, missing);

        SfInternalWitnessPlan source = null;
        boolean nuclear;
        if (notice.getInternalPlanId() != null && notice.getSupplierPlanId() == null)
        {
            source = internalPlanMapper.selectInternalWitnessPlanById(notice.getInternalPlanId());
            if (source == null) throw new ServiceException("来源厂内见证计划不存在，请检查来源关联");
            nuclear = Objects.equals(source.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode())
                    || Objects.equals(source.getIsNuclear(), 1);
        }
        else if (notice.getSupplierPlanId() != null && notice.getInternalPlanId() == null)
        {
            SfSupplierWitnessPlan supplier = noticeMapper.selectSupplierWitnessPlanById(notice.getSupplierPlanId());
            if (supplier == null) throw new ServiceException("来源供方见证计划不存在，请检查来源关联");
            nuclear = Objects.equals(supplier.getIsNuclear(), 1);
        }
        else throw new ServiceException("请先关联唯一的来源见证计划后再生成通知单");

        SfNuclearQualityPlan plan = null;
        JSONObject data = new JSONObject();
        JSONObject row = new JSONObject();
        boolean cgn = false;
        if (nuclear)
        {
            if (source == null || !Objects.equals(source.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode())
                    || source.getSourcePlanId() == null)
                throw new ServiceException("无法确定广核或中核类型，请检查来源质量计划关联");
            plan = nuclearPlanMapper.selectNuclearQualityPlanById(source.getSourcePlanId());
            if (plan == null) throw new ServiceException("原关联质量计划不存在，请检查来源关联");
            cgn = Objects.equals(plan.getTemplateType(), NuclearTemplateType.CGN.getCode());
            if (!cgn && !Objects.equals(plan.getTemplateType(), NuclearTemplateType.CNNC.getCode()))
                throw new ServiceException("来源质量计划类型无法识别，不能生成通知单");
            JSONObject root = object(plan.getFormJson(), "质量计划正文");
            data = root.getJSONObject("data");
            if (data == null) data = new JSONObject();
            row = sourceRow(source, root, cgn);
            // 关联明细确定身份，当前见证点还须与该来源一致，不能把其它工序套入本行序号。
            if (!text(notice.getWitnessPoint()).equals(text(source.getWitnessPointValue())))
                throw new ServiceException("当前见证点与原质量计划来源不一致，请检查见证点及来源关联");
            String description = row.getString(cgn ? "desc" : "procedure");
            if (!text(description).equals(text(source.getWitnessPointName())))
                throw new ServiceException("原质量计划明细已发生变化，请检查来源关联");
            require(missing, row.getString("no"), "工序序号（原关联质量计划明细）");
            require(missing, plan.getRevision(), "版本（原关联质量计划）");
            if (cgn)
            {
                require(missing, data.getString("engineeringFileCode"), "工程文件编码（原关联广核质量计划顶部）");
                require(missing, data.getString("internalFileNo"), "质量计划内部文件编号（原关联广核质量计划）");
            }
            else
            {
                require(missing, plan.getPlanTitle(), "质量计划名称（原关联中核质量计划）");
                require(missing, plan.getPlanNo(), "质量计划编号（原关联中核质量计划）");
            }
        }

        // Word 模板自带默认见证地址；只有广核地点没有模板默认值，生成时仍须填写。
        if (cgn) require(missing, location, "见证地点（见证工序信息）");
        SfSupervisionAgreement agreement = null;
        if (!text(notice.getJobNo()).isEmpty())
        {
            List<SfSupervisionAgreement> agreements = agreementMapper.selectSupervisionAgreementsByJobNo(text(notice.getJobNo()));
            if (agreements != null && agreements.size() > 1)
                throw new ServiceException("项目工号匹配到多条监造协议，请先修正台账");
            if (agreements != null && !agreements.isEmpty()) agreement = agreements.getFirst();
        }
        require(missing, agreement == null ? null : agreement.getProjectName(), "项目名称（按工号匹配的监造协议台账）");
        String point = witnessPointName(notice, source);
        require(missing, point, "见证点（见证工序信息）");
        if (!missing.isEmpty()) throw new ServiceException("无法生成通知单，请补全：" + String.join("；", missing));

        String supplier = first(notice.getSupplierName(), "上海发电机厂");
        String sequence = plan == null ? source == null ? "" : text(source.getSerialNo()) : text(row.getString("no"));
        try
        {
            if (cgn)
                return new GeneratedDocument("广核", ".xls", "application/vnd.ms-excel",
                        cgnDocument(notice, agreement, plan, data, sequence, point, date, location, supplier));
            return new GeneratedDocument(nuclear ? "中核" : "常规", ".doc", "application/msword",
                    wordDocument(notice, agreement, plan, row, source, sequence, point, date, location, supplier, nuclear));
        }
        catch (IOException error)
        {
            org.slf4j.LoggerFactory.getLogger(getClass()).error("见证通知单模板生成失败", error);
            throw new ServiceException("见证通知单模板读取或生成失败，请联系管理员");
        }
    }

    /** 使用来源键中的原始行身份精确定位；不使用工序名称或数组位置猜测关联。 */
    private JSONObject sourceRow(SfInternalWitnessPlan source, JSONObject root, boolean cgn)
    {
        String group = cgn ? "processRows" : "qualityRows";
        String prefix = source.getSourcePlanId() + ":" + group + ":";
        String suffix = ":" + text(source.getSourcePointName()) + ":"
                + (source.getTemplateId() == null ? "unmatched" : source.getTemplateId()) + ":" + text(source.getWitnessPointType());
        String key = text(source.getSourceRowKey());
        if (!key.startsWith(prefix) || !key.endsWith(suffix) || key.length() <= prefix.length() + suffix.length())
            throw new ServiceException("质量计划来源行标识缺失或失效，请检查来源关联");
        String identity = key.substring(prefix.length(), key.length() - suffix.length());
        JSONArray rows = root.getJSONArray(group);
        List<JSONObject> matches = new ArrayList<>();
        if (rows != null) for (int i = 0; i < rows.size(); i++)
        {
            JSONObject item = rows.getJSONObject(i);
            if (item != null && identity.equals(first(item.getString("id"), item.getString("key"), item.getString("no"))))
                matches.add(item);
        }
        if (matches.size() != 1) throw new ServiceException("无法唯一定位质量计划工序，请检查序号及来源关联");
        return matches.getFirst();
    }

    /** 广核模板只改已确认槽位，其余文字、合并、尺寸及打印设置由原工作簿保留。 */
    private byte[] cgnDocument(SfWitnessNotice notice, SfSupervisionAgreement agreement, SfNuclearQualityPlan plan,
            JSONObject data, String sequence, String point, String date, String location, String supplier) throws IOException
    {
        try (var input = new ClassPathResource(TEMPLATE_ROOT + "cgn.xls").getInputStream();
                var workbook = new HSSFWorkbook(input); var output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.getSheet("NOTIFICATION");
            if (sheet == null) throw new ServiceException("广核通知模板缺少 NOTIFICATION 工作表");
            for (int i = workbook.getNumberOfSheets() - 1; i >= 0; i--)
                if (!"NOTIFICATION".equals(workbook.getSheetName(i))) workbook.removeSheetAt(i);
            cell(sheet, 2, 5, "");
            cell(sheet, 3, 5, "发送人姓名/日期 : \n\n");
            cell(sheet, 7, 3, agreement.getProjectName());
            cell(sheet, 8, 3, supplier);
            cell(sheet, 9, 3, notice.getComponentName());
            cell(sheet, 10, 3, agreement.getContractNo());
            cell(sheet, 11, 3, "/");
            cell(sheet, 12, 3, text(data.getString("engineeringFileCode")) + " / " + text(plan.getRevision()));
            cell(sheet, 13, 3, data.getString("internalFileNo"));
            cell(sheet, 14, 3, sequence);
            cell(sheet, 15, 3, sequence + " " + point);
            cell(sheet, 16, 3, date);
            cell(sheet, 17, 3, location);
            workbook.setActiveSheet(0);
            workbook.write(output);
            return output.toByteArray();
        }
    }

    /** 中核和常规保持各自 DOC 原版式；清除样例行，缺少来源的常规计划资料留给下载后维护。 */
    private byte[] wordDocument(SfWitnessNotice notice, SfSupervisionAgreement agreement, SfNuclearQualityPlan plan,
            JSONObject row, SfInternalWitnessPlan source, String sequence, String point, String date,
            String location, String supplier, boolean nuclear) throws IOException
    {
        try (var input = new ClassPathResource(TEMPLATE_ROOT + (nuclear ? "cnnc.doc" : "regular.doc")).getInputStream();
                var document = new HWPFDocument(input); var output = new ByteArrayOutputStream())
        {
            TableIterator tables = new TableIterator(document.getRange());
            if (!tables.hasNext()) throw new ServiceException("通知单模板缺少业务表格");
            Table table = tables.next();
            // 从后往前替换可变长度文字，避免旧 HWPF 范围对象因前方长度变化而失效。
            JSONObject form = object(notice.getFormJson(), "通知表单");
            String contacts = contactText(form);
            wordCell(document, table, 10, 0, "联系人：" + contacts);
            wordCell(document, table, 9, 0, "备注：" + text(notice.getRemark()));
            for (int r = 8; r >= 7; r--) for (int c = 5; c >= 0; c--)
                wordCell(document, table, r, c, r == 8 ? "" : switch (c) {
                    case 0 -> text(notice.getComponentName());
                    case 1 -> sequence;
                    case 2 -> date;
                    case 3 -> point;
                    // 中核 B=CNPE、C=ZGZEC；常规仅监理列有来源控制点，业主列无来源留空。
                    case 4 -> nuclear ? text(row.getString("pointB")) : source == null ? "" : text(source.getWitnessPointType());
                    case 5 -> nuclear ? text(row.getString("pointC")) : "";
                    default -> "";
                });
            wordCell(document, table, 4, 3, plan == null ? "" : text(plan.getRevision()));
            wordCell(document, table, 4, 1, plan == null ? "" : text(plan.getPlanNo()));
            wordCell(document, table, 3, 1, plan == null ? "" : text(plan.getPlanTitle()));
            // 地点为空时不改动模板单元格，保留原有地址文字和版式，不回填业务表单。
            if (!location.isEmpty()) wordCell(document, table, 2, 3, location);
            wordCell(document, table, 2, 1, supplier);
            wordCell(document, table, 1, 1, agreement.getProjectName());
            document.write(output);
            return output.toByteArray();
        }
    }

    private void cell(Sheet sheet, int row, int column, String value)
    {
        var targetRow = sheet.getRow(row);
        if (targetRow == null) targetRow = sheet.createRow(row);
        var target = targetRow.getCell(column);
        if (target == null) target = targetRow.createCell(column);
        target.setCellValue(text(value));
    }

    /** 保留单元格末尾的段落/单元格标记，不能用整段清空破坏 DOC 表格结构。 */
    private void wordCell(HWPFDocument document, Table table, int row, int column, String value)
    {
        TableCell cell = table.getRow(row).getCell(column);
        String old = cell.text();
        int end = old.length();
        while (end > 0 && (old.charAt(end - 1) == '\r' || old.charAt(end - 1) == '\u0007')) end--;
        // 结束标记承载表格行格式，必须留在原位置；仅替换正文一次，空格也不能循环匹配。
        var content = new org.apache.poi.hwpf.usermodel.Range(cell.getStartOffset(), cell.getStartOffset() + end, document);
        if (end > 0) content.replaceText(old.substring(0, end), text(value), 0);
        else if (!text(value).isEmpty()) content.insertBefore(text(value));
    }

    private String witnessPointName(SfWitnessNotice notice, SfInternalWitnessPlan source)
    {
        String value = text(notice.getWitnessPoint());
        if (value.isEmpty()) return "";
        if (source != null && value.equals(text(source.getWitnessPointValue()))) return text(source.getWitnessPointName());
        String dict = notice.getSupplierPlanId() == null ? "witness_point" : "customer_witness_point";
        List<SfDictData> rows = dictDataService.selectDictDataByDictType(dict);
        if (rows != null) for (SfDictData item : rows)
            if (value.equals(item.getDictValue())) return text(item.getDictLabel());
        throw new ServiceException("见证点展示名称无法确定，请检查见证点字典及来源关联");
    }

    private String contactText(JSONObject form)
    {
        Object raw = form.get("onsiteContacts");
        String contacts = "";
        if (raw instanceof String value) contacts = text(value);
        else if (raw instanceof JSONArray people)
        {
            List<String> names = new ArrayList<>();
            for (int i = 0; i < people.size(); i++)
                if (people.getJSONObject(i) != null) names.add(text(people.getJSONObject(i).getString("name")));
            contacts = String.join("/", names);
        }
        String phone = text(form.getString("contactPhone"));
        return contacts + (phone.isEmpty() ? "" : " " + phone);
    }

    private String dateRange(SfWitnessNotice notice, JSONObject form, List<String> missing)
    {
        String start = notice.getWitnessDate() == null ? "" : DateUtils.parseDateToStr("yyyy-MM-dd", notice.getWitnessDate());
        String end = text(form.getString("witnessEndDate"));
        require(missing, start, "见证开始日期（通知信息）");
        require(missing, end, "见证结束日期（通知信息）");
        if (start.isEmpty() || end.isEmpty()) return "";
        try
        {
            if (!end.matches("\\d{4}-\\d{2}-\\d{2}") || LocalDate.parse(end).isBefore(LocalDate.parse(start)))
                throw new ServiceException("见证日期范围无效，结束日期不得早于开始日期");
        }
        catch (DateTimeException error) { throw new ServiceException("见证日期范围无效，请检查通知信息"); }
        return start.equals(end) ? start : start + "～" + end;
    }

    private JSONObject object(String json, String label)
    {
        try
        {
            JSONObject value = json == null || json.isBlank() ? null : JSON.parseObject(json);
            return value == null ? new JSONObject() : value;
        }
        catch (RuntimeException error) { throw new ServiceException(label + "格式不正确"); }
    }

    private void require(List<String> missing, String value, String label)
    {
        if (text(value).isEmpty()) missing.add(label);
    }

    private static String text(String value) { return value == null ? "" : value.trim(); }
    private static String first(String... values)
    {
        for (String value : values) if (!text(value).isEmpty()) return text(value);
        return "";
    }
}
