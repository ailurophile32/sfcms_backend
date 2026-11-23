package com.liangyu.system.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.system.domain.*;
import com.liangyu.system.enums.NuclearTemplateType;
import com.liangyu.system.enums.SfWitnessProductClass;
import com.liangyu.system.enums.SfInternalWitnessPlanSourceType;
import com.liangyu.system.enums.WitnessNoticeTemplateType;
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
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.hssf.record.UnknownRecord;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.usermodel.CharacterProperties;
import org.apache.poi.hwpf.usermodel.CharacterRun;
import org.apache.poi.hwpf.usermodel.Table;
import org.apache.poi.hwpf.usermodel.TableCell;
import org.apache.poi.hwpf.usermodel.TableIterator;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.util.LittleEndian;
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
        generate(notice, null, response);
    }

    /** 显式模板优先于来源识别，文件在内存中完整生成后才开始下载。 */
    @Transactional(readOnly = true)
    public void generate(SfWitnessNotice notice, Integer templateType, HttpServletResponse response)
    {
        generate(notice, templateType, null, response);
    }

    /** 别名在来源、权限和模板解析后应用，不进入任何保存路径。 */
    @Transactional(readOnly = true)
    public void generate(SfWitnessNotice notice, Integer templateType, Map<String, String> aliases, HttpServletResponse response)
    {
        GeneratedDocument document = generateDocument(notice, templateType, aliases);
        String number = first(alias(aliases, "notice_entry.noticeNo", notice.getNoticeNo()),
                notice.getJobNo());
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

    /** 来源身份与输出模板分离；核电供方等无法细分的来源保持未识别。 */
    private record SourceMaterial(SfInternalWitnessPlan internal, SfSupplierWitnessPlan supplier,
            SfNuclearQualityPlan plan, WitnessNoticeTemplateType detected) { }

    /** 只读识别，不因缺少模板专属资料阻断用户手选。 */
    @Transactional(readOnly = true)
    public JSONObject prepare(SfWitnessNotice notice)
    {
        if (notice == null) throw new ServiceException("通知单生成内容不能为空");
        SourceMaterial source = loadSource(notice);
        JSONObject result = new JSONObject();
        result.put("templateOptions", WitnessNoticeTemplateType.options());
        result.put("detectedTemplateType", source.detected() == null ? null : source.detected().getCode());
        return result;
    }

    /** 每次生成读取当前台账及原关联质量计划版本，不选择系列中的新版本，不缓存业务数据。 */
    @Transactional(readOnly = true)
    public GeneratedDocument generateDocument(SfWitnessNotice notice)
    {
        return generateDocument(notice, null);
    }

    /** 按真实来源读取资料，按用户选择写模板；缺失或不能可靠关联的内容留空。 */
    @Transactional(readOnly = true)
    public GeneratedDocument generateDocument(SfWitnessNotice notice, Integer templateType)
    {
        return generateDocument(notice, templateType, null);
    }

    /** 展示别名只传入文件填充方法，不改写业务编码、日期或来源查询参数。 */
    @Transactional(readOnly = true)
    public GeneratedDocument generateDocument(SfWitnessNotice notice, Integer templateType, Map<String, String> aliases)
    {
        if (notice == null) throw new ServiceException("通知单生成内容不能为空");
        validateAliases(aliases);
        WitnessNoticeTemplateType selected = templateType == null ? null : WitnessNoticeTemplateType.fromCode(templateType);
        SourceMaterial material = loadSource(notice);
        WitnessNoticeTemplateType outputType = selected == null ? material.detected() : selected;
        if (outputType == null) throw new ServiceException("无法识别通知单模板类型，请手动选择模板");
        validateTemplateAliases(aliases, outputType);
        SfInternalWitnessPlan source = material.internal();
        SfSupplierWitnessPlan supplierSource = material.supplier();
        SfNuclearQualityPlan plan = material.plan();
        JSONObject form = object(notice.getFormJson(), "通知表单");
        String location = text(form.getString("witnessLocation"));
        String date = dateRange(notice, form);
        JSONObject data = new JSONObject();
        JSONObject row = new JSONObject();
        boolean sourceCgn = plan != null && Objects.equals(plan.getTemplateType(), NuclearTemplateType.CGN.getCode());
        boolean sourceCnnc = plan != null && Objects.equals(plan.getTemplateType(), NuclearTemplateType.CNNC.getCode());
        if (plan != null)
        {
            JSONObject root = object(plan.getFormJson(), "质量计划正文");
            data = root.getJSONObject("data");
            if (data == null) data = new JSONObject();
            if ((sourceCgn || sourceCnnc) && text(notice.getWitnessPoint()).equals(text(source.getWitnessPointValue())))
                row = sourceRow(source, root, sourceCgn);
        }
        // 只为文档构造副本，不修改通知单或 MyBatis 会话里的来源对象。
        SfWitnessNotice content = JSON.parseObject(JSON.toJSONString(notice), SfWitnessNotice.class);
        content.setJobNo(first(notice.getJobNo(), source == null ? null : source.getJobNo(),
                supplierSource == null ? null : supplierSource.getJobNo()));
        content.setComponentName(first(notice.getComponentName(), source == null ? null : source.getComponentName(),
                supplierSource == null ? null : supplierSource.getComponentName()));
        content.setSupplierName(first(notice.getSupplierName(), supplierSource == null ? null : supplierSource.getSupplierName()));
        SfSupervisionAgreement agreement = null;
        if (!text(content.getJobNo()).isEmpty())
        {
            List<SfSupervisionAgreement> agreements = agreementMapper.selectSupervisionAgreementsByJobNo(content.getJobNo());
            if (agreements != null && agreements.size() == 1) agreement = agreements.getFirst();
        }
        SfSupervisionAgreement documentAgreement = new SfSupervisionAgreement();
        documentAgreement.setProjectName(first(notice.getProjectName(), plan == null ? null : plan.getProjectName(), data.getString("projectName"),
                source == null ? null : source.getProjectName(), supplierSource == null ? null : supplierSource.getProjectName(),
                agreement == null ? null : agreement.getProjectName()));
        documentAgreement.setContractNo(agreement == null ? "" : agreement.getContractNo());
        SfNuclearQualityPlan documentPlan = new SfNuclearQualityPlan();
        documentPlan.setPlanTitle(first(plan == null ? null : plan.getPlanTitle(), data.getString("planTitle")));
        documentPlan.setPlanNo(first(plan == null ? null : plan.getPlanNo(), data.getString("qualityPlanNo"),
                sourceCgn ? data.getString("internalFileNo") : data.getString("fileNo")));
        documentPlan.setRevision(plan == null ? "" : plan.getRevision());
        if (!sourceCgn) data.remove("engineeringFileCode");
        data.put("internalFileNo", first(sourceCgn ? data.getString("internalFileNo") : null, documentPlan.getPlanNo()));
        String point = alias(aliases, "notice_entry.witnessPoint", witnessPointName(notice, source, supplierSource));
        String supplier = alias(aliases, "notice_entry.supplierName", content.getSupplierName());
        boolean sourceNuclear = source != null && Objects.equals(source.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode());
        String sequence = text(notice.getSerialNo());
        // 核电关联行失效时，其控制点不能再借来源快照填入常规模板的监理列。
        String regularSupervisorPoint = source != null
                && text(notice.getWitnessPoint()).equals(text(source.getWitnessPointValue()))
                && (!sourceNuclear || !row.isEmpty()) ? text(source.getWitnessPointType()) : "";
        // 所有业务查询使用原始值完成后，才改写独立的文档副本；原单据和来源对象保持不变。
        content.setComponentName(alias(aliases, "notice_entry.componentName", content.getComponentName()));
        content.setNoticeNo(alias(aliases, "notice_entry.noticeNo", content.getNoticeNo()));
        location = alias(aliases, "notice_entry.witnessLocation", location);
        date = alias(aliases, "notice_entry.witnessDate", date);
        sequence = alias(aliases, "notice_entry.serialNo", sequence);
        try
        {
            if (outputType == WitnessNoticeTemplateType.CGN)
                return new GeneratedDocument("广核", ".xls", "application/vnd.ms-excel",
                        cgnDocument(content, documentAgreement, documentPlan, data, row, sourceCgn,
                                sequence, point, date, location, supplier, aliases));
            return new GeneratedDocument(outputType.getLabel(), ".doc", "application/msword",
                    wordDocument(content, documentAgreement, documentPlan, row, regularSupervisorPoint, sequence, point, date, location,
                            supplier, outputType == WitnessNoticeTemplateType.CNNC, sourceCnnc, aliases));
        }
        catch (IOException error)
        {
            org.slf4j.LoggerFactory.getLogger(getClass()).error("见证通知单模板生成失败", error);
            throw new ServiceException("见证通知单模板读取或生成失败，请联系管理员");
        }
    }

    /** 只沿原始来源 ID 取资料，不能为了匹配手选模板而改查其它计划或新版本。 */
    private SourceMaterial loadSource(SfWitnessNotice notice)
    {
        SfInternalWitnessPlan internal = null;
        SfSupplierWitnessPlan supplier = null;
        SfNuclearQualityPlan plan = null;
        WitnessNoticeTemplateType detected = null;
        if (notice.getInternalPlanId() != null && notice.getSupplierPlanId() == null)
        {
            internal = internalPlanMapper.selectInternalWitnessPlanById(notice.getInternalPlanId());
            if (internal != null && Objects.equals(internal.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode()))
            {
                if (internal.getSourcePlanId() != null) plan = nuclearPlanMapper.selectNuclearQualityPlanById(internal.getSourcePlanId());
            }
        }
        else if (notice.getSupplierPlanId() != null && notice.getInternalPlanId() == null)
        {
            supplier = noticeMapper.selectSupplierWitnessPlanById(notice.getSupplierPlanId());
        }
        // 常规/核电只认通知第一行；来源质量计划仅用于进一步识别核电模板，不反向覆盖分类。
        if (Objects.equals(notice.getProductType(), SfWitnessProductClass.REGULAR.getCode()))
            detected = WitnessNoticeTemplateType.REGULAR;
        else if (Objects.equals(notice.getProductType(), SfWitnessProductClass.NUCLEAR.getCode()) && plan != null)
        {
            if (Objects.equals(plan.getTemplateType(), NuclearTemplateType.CGN.getCode())) detected = WitnessNoticeTemplateType.CGN;
            else if (Objects.equals(plan.getTemplateType(), NuclearTemplateType.CNNC.getCode())) detected = WitnessNoticeTemplateType.CNNC;
        }
        return new SourceMaterial(internal, supplier, plan, detected);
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
            return new JSONObject();
        String identity = key.substring(prefix.length(), key.length() - suffix.length());
        JSONArray rows = root.getJSONArray(group);
        List<JSONObject> matches = new ArrayList<>();
        if (rows != null) for (int i = 0; i < rows.size(); i++)
        {
            JSONObject item = rows.getJSONObject(i);
            if (item != null && identity.equals(first(item.getString("id"), item.getString("key"), item.getString("no"))))
                matches.add(item);
        }
        if (matches.size() != 1) return new JSONObject();
        JSONObject row = matches.getFirst();
        // 行身份虽存在但描述已变化时，不把失效的控制点或序号填入文档。
        return text(row.getString(cgn ? "desc" : "procedure")).equals(text(source.getWitnessPointName()))
                ? row : new JSONObject();
    }

    /** 广核模板按槽位填充并统一黑色字体，其余文字内容、合并、尺寸及打印设置由原工作簿保留。 */
    private byte[] cgnDocument(SfWitnessNotice notice, SfSupervisionAgreement agreement, SfNuclearQualityPlan plan,
            JSONObject data, JSONObject row, boolean sourceCgn, String sequence, String point, String date,
            String location, String supplier, Map<String, String> aliases) throws IOException
    {
        try (var input = new ClassPathResource(TEMPLATE_ROOT + "cgn.xls").getInputStream();
                var workbook = new HSSFWorkbook(input); var output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.getSheet("NOTIFICATION");
            if (sheet == null) throw new ServiceException("广核通知模板缺少 NOTIFICATION 工作表");
            for (int i = workbook.getNumberOfSheets() - 1; i >= 0; i--)
                if (!"NOTIFICATION".equals(workbook.getSheetName(i))) workbook.removeSheetAt(i);
            cell(sheet, 2, 5, notice.getNoticeNo());
            cell(sheet, 3, 5, "发送人姓名/日期 : \n\n");
            cell(sheet, 7, 3, agreement.getProjectName());
            // 制造厂、见证地址只由非空实际值覆盖；缺值时保留所选模板自身的默认内容。
            if (!text(supplier).isEmpty()) cell(sheet, 8, 3, supplier);
            cell(sheet, 9, 3, notice.getComponentName());
            cell(sheet, 10, 3, agreement.getContractNo());
            cell(sheet, 11, 3, "");
            String engineeringCode = text(data.getString("engineeringFileCode"));
            String revision = text(plan.getRevision());
            cell(sheet, 12, 3, engineeringCode.isEmpty() ? revision.isEmpty() ? "" : "版本：" + revision
                    : engineeringCode + (revision.isEmpty() ? "" : " / " + revision));
            cell(sheet, 13, 3, data.getString("internalFileNo"));
            cell(sheet, 14, 3, sequence);
            // 工序编号已有独立槽位，操作描述只输出见证点，避免序号或其别名串入。
            cell(sheet, 15, 3, point);
            cell(sheet, 16, 3, date);
            if (!text(location).isEmpty()) cell(sheet, 17, 3, location);
            // 原模板带样例控制点、姓名、邮箱及电话；没有对应事实时必须清空，不能混入生成结果。
            String supplierPoint = sourceCgn ? text(row.getString("notificationPoint1")) : "";
            String customerPoint = sourceCgn ? text(row.getString("notificationPoint2")) : "";
            List<String> points = new ArrayList<>();
            if (!supplierPoint.isEmpty()) points.add("供应商：" + supplierPoint);
            if (!customerPoint.isEmpty()) points.add("CNPEC：" + customerPoint);
            cell(sheet, 18, 3, String.join("；", points));
            cell(sheet, 19, 3, "");
            cell(sheet, 21, 1, "如有疑问，请联系：" + contactText(object(notice.getFormJson(), "通知表单"), aliases));
            cell(sheet, 22, 1, "备注：" + alias(aliases, "cust_attend.remark", text(notice.getRemark())));
            cell(sheet, 26, 1, "TG专业：专业经理\n");
            cell(sheet, 26, 3, "监造人员\n");
            cell(sheet, 27, 1, "电子邮件：\n");
            cell(sheet, 27, 3, "电子邮件：\n");
            cell(sheet, 28, 1, "联系电话：\n");
            cell(sheet, 28, 3, "联系电话：\n");
            // 修改字体表可覆盖模板固定文字和富文本；HSSF 保留索引 4，第五条字体记录从索引 5 开始。
            for (int i = 0; i < workbook.getNumberOfFontsAsInt(); i++)
                workbook.getFontAt(i < 4 ? i : i + 1).setColor(IndexedColors.BLACK.getIndex());
            blackenExtendedExcelTextColors(workbook);
            workbook.setActiveSheet(0);
            workbook.write(output);
            return output.toByteArray();
        }
    }

    /** 按 MS-XLS 的 XFExt/StyleExt 结构仅覆盖文字颜色；POI 4 原样保留的扩展色会覆盖普通字体颜色。 */
    private void blackenExtendedExcelTextColors(HSSFWorkbook workbook)
    {
        var records = workbook.getInternalWorkbook().getRecords();
        for (int index = 0; index < records.size(); index++)
        {
            int sid = records.get(index).getSid() & 0xffff;
            boolean xfExtension = sid == 0x087d;
            if (!xfExtension && sid != 0x0892) continue;
            byte[] serialized = records.get(index).serialize();
            byte[] data = Arrays.copyOfRange(serialized, 4, serialized.length);
            if (data.length < 20) throw new ServiceException("广核通知模板扩展格式无效，请联系管理员");
            // MS-XLS：XFEXT 的属性计数位于 18；STYLEEXT 先跳过 UTF-16 样式名及 XFProps 保留字段。
            int countOffset = xfExtension ? 18 : 20 + 2 * LittleEndian.getUShort(data, 16);
            if (countOffset + 2 > data.length) throw new ServiceException("广核通知模板扩展格式无效，请联系管理员");
            int offset = countOffset + 2;
            for (int property = 0; property < LittleEndian.getUShort(data, countOffset); property++)
            {
                if (offset + 4 > data.length) throw new ServiceException("广核通知模板扩展格式无效，请联系管理员");
                int type = LittleEndian.getUShort(data, offset);
                int size = LittleEndian.getUShort(data, offset + 2);
                if (size < 4 || size > data.length - offset)
                    throw new ServiceException("广核通知模板扩展格式无效，请联系管理员");
                // 只改文字颜色：ExtProp 0x000D 为 FullColorExt，XFProp 0x0005 为 XFPropColor。
                if (type == (xfExtension ? 0x000d : 0x0005))
                {
                    if (size < (xfExtension ? 20 : 12))
                        throw new ServiceException("广核通知模板扩展文字颜色无效，请联系管理员");
                    LittleEndian.putShort(data, offset + 4, (short) (xfExtension ? 2 : 5));
                    LittleEndian.putShort(data, offset + 6, (short) 0);
                    LittleEndian.putInt(data, offset + 8, 0xff000000); // 固定 RGBA 黑色且无 tint，避免主题色再次覆盖。
                }
                offset += size;
            }
            records.set(index, new UnknownRecord(sid, data));
        }
    }

    /** 中核和常规保持各自 DOC 原版式，文字统一黑色且无高亮；清除样例行，缺少来源的计划资料留空。 */
    private byte[] wordDocument(SfWitnessNotice notice, SfSupervisionAgreement agreement, SfNuclearQualityPlan plan,
            JSONObject row, String regularSupervisorPoint, String sequence, String point, String date,
            String location, String supplier, boolean nuclear, boolean sourceCnnc, Map<String, String> aliases) throws IOException
    {
        try (var input = new ClassPathResource(TEMPLATE_ROOT + (nuclear ? "cnnc.doc" : "regular.doc")).getInputStream();
                var document = new HWPFDocument(input); var output = new ByteArrayOutputStream())
        {
            TableIterator tables = new TableIterator(document.getRange());
            if (!tables.hasNext()) throw new ServiceException("通知单模板缺少业务表格");
            Table table = tables.next();
            // 从后往前替换可变长度文字，避免旧 HWPF 范围对象因前方长度变化而失效。
            JSONObject form = object(notice.getFormJson(), "通知表单");
            String contacts = contactText(form, aliases);
            wordCell(document, table, 10, 0, "联系人：" + contacts);
            wordCell(document, table, 9, 0, "备注：" + alias(aliases, "cust_attend.remark", text(notice.getRemark())));
            for (int r = 8; r >= 7; r--) for (int c = 5; c >= 0; c--)
                wordCell(document, table, r, c, r == 8 ? "" : switch (c) {
                    case 0 -> text(notice.getComponentName());
                    case 1 -> sequence;
                    case 2 -> date;
                    case 3 -> point;
                    // 中核 B=CNPE、C=ZGZEC；常规仅监理列有来源控制点，业主列无来源留空。
                    case 4 -> nuclear ? sourceCnnc ? text(row.getString("pointB")) : "" : regularSupervisorPoint;
                    case 5 -> nuclear && sourceCnnc ? text(row.getString("pointC")) : "";
                    default -> "";
                });
            wordCell(document, table, 4, 3, plan == null ? "" : text(plan.getRevision()));
            wordCell(document, table, 4, 1, plan == null ? "" : text(plan.getPlanNo()));
            wordCell(document, table, 3, 1, plan == null ? "" : text(plan.getPlanTitle()));
            // null、空字符串和纯空格均视为没有实际值，保留原模板的制造厂与见证地址。
            if (!text(location).isEmpty()) wordCell(document, table, 2, 3, location);
            if (!text(supplier).isEmpty()) wordCell(document, table, 2, 1, supplier);
            wordCell(document, table, 1, 1, agreement.getProjectName());
            // DOC 索引色 1 和 RGB 0 均为黑色；写入全部格式记录，覆盖正文、页眉页脚并清除模板高亮。
            for (var run : document.getCharacterTable().getTextRuns())
            {
                run.getSprmBuf().updateSprm(CharacterRun.SPRM_ICO, (byte) 1);
                run.getSprmBuf().updateSprm(CharacterProperties.SPRM_CCV, 0);
                run.getSprmBuf().updateSprm(CharacterRun.SPRM_HIGHLIGHT, (byte) 0);
            }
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

    private String witnessPointName(SfWitnessNotice notice, SfInternalWitnessPlan source, SfSupplierWitnessPlan supplier)
    {
        String value = first(notice.getWitnessPoint(), source == null ? null : source.getWitnessPointValue(),
                supplier == null ? null : supplier.getWitnessPoint());
        if (value.isEmpty()) return "";
        if (source != null && value.equals(text(source.getWitnessPointValue()))) return text(source.getWitnessPointName());
        if (supplier != null && value.equals(text(supplier.getWitnessPoint())) && !text(supplier.getWitnessPointLabel()).isEmpty())
            return text(supplier.getWitnessPointLabel());
        List<SfDictData> rows = dictDataService.selectDictDataByDictType("witness_point");
        if (rows != null) for (SfDictData item : rows)
            if (value.equals(item.getDictValue())) return text(item.getDictLabel());
        return "";
    }

    private String contactText(JSONObject form, Map<String, String> aliases)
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
        contacts = alias(aliases, "notice_entry.onsiteContacts", contacts);
        String phone = alias(aliases, "notice_entry.contactPhone", text(form.getString("contactPhone")));
        return contacts + (phone.isEmpty() ? "" : " " + phone);
    }

    private String dateRange(SfWitnessNotice notice, JSONObject form)
    {
        String start = notice.getWitnessDate() == null ? "" : DateUtils.parseDateToStr("yyyy-MM-dd", notice.getWitnessDate());
        String end = text(form.getString("witnessEndDate"));
        try
        {
            if (!end.isEmpty() && (!end.matches("\\d{4}-\\d{2}-\\d{2}")
                    || !start.isEmpty() && LocalDate.parse(end).isBefore(LocalDate.parse(start))))
                throw new ServiceException("见证日期范围无效，结束日期不得早于开始日期");
            if (!end.isEmpty()) LocalDate.parse(end);
        }
        catch (DateTimeException error) { throw new ServiceException("见证日期范围无效，请检查通知信息"); }
        return start.isEmpty() ? end : end.isEmpty() || start.equals(end) ? start : start + "～" + end;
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

    private static String text(String value) { return value == null ? "" : value.trim(); }

    /** 空别名沿用原值；按字段键匹配，避免相同值或包含关系导致跨字段误替换。 */
    private static String alias(Map<String, String> aliases, String key, String original)
    {
        String value = aliases == null ? null : aliases.get(key);
        return text(value).isEmpty() ? original : value;
    }

    /** 不接受模板没有的字段，避免输入被静默忽略或多个字段争用一个槽位。 */
    private static void validateTemplateAliases(Map<String, String> aliases, WitnessNoticeTemplateType template)
    {
        if (aliases == null) return;
        Set<String> supported = Set.of("notice_entry.componentName", "notice_entry.supplierName",
                "notice_entry.serialNo", "notice_entry.witnessPoint", "notice_entry.witnessLocation",
                "notice_entry.witnessDate", "notice_entry.onsiteContacts", "notice_entry.contactPhone", "cust_attend.remark");
        for (var entry : aliases.entrySet())
            if (!text(entry.getValue()).isEmpty() && !supported.contains(entry.getKey())
                    && !(template == WitnessNoticeTemplateType.CGN && "notice_entry.noticeNo".equals(entry.getKey())))
                throw new ServiceException("所选模板不支持导出别名字段：" + entry.getKey());
    }

    /** 限制请求规模与键格式；别名是普通文字，不能绑定到业务字段或执行模板表达式。 */
    private static void validateAliases(Map<String, String> aliases)
    {
        if (aliases == null) return;
        if (aliases.size() > 250) throw new ServiceException("导出别名最多支持250个字段");
        for (var entry : aliases.entrySet())
        {
            if (entry.getKey() == null || !entry.getKey().matches("(?:notice_entry|cust_attend|int_attend|exec_entry|notice_close)\\.[a-zA-Z0-9_.]{1,100}"))
                throw new ServiceException("导出别名字段无效");
            if (entry.getValue() != null && (entry.getValue().length() > 500 || entry.getValue().chars().anyMatch(c -> c < 32 && c != '\n' && c != '\t')))
                throw new ServiceException("导出别名不能超过500字或包含控制字符");
        }
    }
    private static String first(String... values)
    {
        for (String value : values) if (!text(value).isEmpty()) return text(value);
        return "";
    }
}
