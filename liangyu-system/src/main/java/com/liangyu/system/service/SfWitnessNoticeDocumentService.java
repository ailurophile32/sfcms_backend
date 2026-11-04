package com.liangyu.system.service;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONException;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.enums.SfWitnessNoticeStatus;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.mapper.SysUserMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.xml.namespace.QName;
import org.apache.poi.util.Units;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.xwpf.usermodel.Document;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.apache.xmlbeans.XmlCursor;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTHeight;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTabStop;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STHeightRule;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STTabJc;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

/**
 * 按不可变 Word 模板生成见证通知单。
 *
 * 仅替换模板中的固定槽位，导出前一次性验证所有参加人的账号和私有签名文件。
 */
@Service
public class SfWitnessNoticeDocumentService
{
    private static final String TEMPLATE_PATH = "templates/witness-notice-template.docx";
    private static final String SUPERVISION_UNIT = "北京华电万方认证有限公司";
    private static final String MANUFACTURER = "上海发电机厂";
    private static final String RECIPIENT = "上海电气电站设备有限公司上海发电机厂";
    private static final String DOCUMENT_DATE_FORMAT = "yyyy.M.d";
    private static final String WORDPROCESSING_NAMESPACE =
            "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final DateTimeFormatter COMPACT_DATE_TIME_FORMATTER = DateTimeFormatter
            .ofPattern("uuuuMMddHHmmss").withResolverStyle(ResolverStyle.STRICT);
    private static final int PAGE_TOP_MARGIN = 567;
    private static final int SIGNATURE_LEFT_INDENT = 900;
    private static final int SIGNATURE_DATE_TAB = 6465;
    private static final int NOTICE_SECTION_HEIGHT = 3885;
    private static final int FEEDBACK_SECTION_HEIGHT = 2910;
    private static final int CONFIRM_SECTION_HEIGHT = 2325;
    private static final int NOTICE_SIGNATURE_SPACING = 2355;
    private static final int FEEDBACK_SIGNATURE_SPACING = 1380;
    private static final int CONFIRM_SIGNATURE_SPACING = 795;

    @Autowired
    private SfWitnessNoticeMapper witnessNoticeMapper;

    @Autowired
    private SysUserMapper userMapper;

    @Autowired
    private SysUserSignatureService userSignatureService;

    /** 服务就绪前初始化不可变模板的 POI 元数据；不缓存模板内容、签名或任何业务查询结果。 */
    @jakarta.annotation.PostConstruct
    public void initializeDocumentTemplateMetadata()
    {
        try (InputStream input = new ClassPathResource(TEMPLATE_PATH).getInputStream();
                XWPFDocument document = new XWPFDocument(input))
        {
            document.write(java.io.OutputStream.nullOutputStream());
        }
        catch (IOException error)
        {
            // 初始化失败仍沿用导出入口的原错误处理，不能影响其它业务启动。
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("见证通知文档模板元数据初始化失败", error);
        }
    }

    /** 在内存中完整生成后再写响应，避免校验失败时返回半个 DOCX。 */
    public void exportDocument(Long noticeId, HttpServletResponse response)
    {
        SfWitnessNotice notice = requireClosedNotice(noticeId);
        byte[] document = generateDocument(notice);
        String number = text(notice.getNoticeNo()).isBlank() ? String.valueOf(noticeId) : text(notice.getNoticeNo());
        String fileName = "见证通知单_" + safeFileName(number) + ".docx";
        response.setContentType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        response.setContentLength(document.length);
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''"
                + URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20"));
        try
        {
            response.getOutputStream().write(document);
        }
        catch (IOException exception)
        {
            throw new ServiceException("见证通知单文件输出失败");
        }
    }

    /** 生成固定模板文档，供控制器和文档结构回归验证复用。 */
    public byte[] generateDocument(SfWitnessNotice notice)
    {
        // 同一账号在两个签字区出现时仅复用本次读取；后续导出重新校验账号和私有签名文件。
        java.util.Map<Long, SysUser> users = new java.util.HashMap<>();
        java.util.Map<Path, byte[]> images = new java.util.HashMap<>();
        SignerValidation customerValidation = validateSigners(
                parseAttendees(notice.getCustomerAttendJson()), "客户出席人员", users, images);
        SignerValidation internalValidation = validateSigners(
                parseAttendees(notice.getInternalAttendJson()), "内部出席人员", users, images);
        List<String> validationIssues = new ArrayList<>(customerValidation.issues());
        validationIssues.addAll(internalValidation.issues());
        if (!validationIssues.isEmpty())
        {
            throw new ServiceException("见证通知单无法导出：" + String.join("；", validationIssues),
                    HttpStatus.BAD_REQUEST);
        }
        List<Signer> customerSigners = customerValidation.signers();
        List<Signer> internalSigners = internalValidation.signers();
        ClassPathResource template = new ClassPathResource(TEMPLATE_PATH);
        try (InputStream input = template.getInputStream();
                XWPFDocument document = new XWPFDocument(input);
                ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            fillHeader(document, notice);
            XWPFTable table = document.getTables().get(0);
            applyDocumentLayout(document, table);
            setCenteredCellText(table.getRow(0).getCell(1), text(notice.getProjectName()));
            setCenteredCellText(table.getRow(0).getCell(3), MANUFACTURER);
            // 模板原“产品”单元格实际承载部件快照，统一标签但保留取值与布局。
            setCenteredCellText(table.getRow(1).getCell(0), "部件名称");
            setCenteredCellText(table.getRow(1).getCell(1), text(notice.getComponentName()));
            setCenteredCellText(table.getRow(1).getCell(3), "");
            setCenteredCellText(table.getRow(2).getCell(1), RECIPIENT);
            setCenteredCellText(table.getRow(2).getCell(3), "");
            setCenteredCellText(table.getRow(3).getCell(3), "");
            setCenteredCellText(table.getRow(4).getCell(1), "");
            fillSignatureSection(table.getRow(5).getCell(0), "通知内容", "监理工程师", customerSigners,
                    formatDocumentDate(notice.getNoticeDate()), NOTICE_SIGNATURE_SPACING);
            Date executionDate = readJsonDate(notice.getExecutionJson(), "executionDate");
            fillSignatureSection(table.getRow(6).getCell(0), "处理结果反馈", "制造厂代表", internalSigners,
                    formatDocumentDate(executionDate == null ? notice.getWitnessDate() : executionDate),
                    FEEDBACK_SIGNATURE_SPACING);
            Date reviewDate = readJsonDate(notice.getAuditJson(), "reviewDate");
            fillSignatureSection(table.getRow(7).getCell(0), "结果确认：", "监理工程师", customerSigners,
                    formatDocumentDate(reviewDate == null ? notice.getUpdateTime() : reviewDate),
                    CONFIRM_SIGNATURE_SPACING);
            document.write(output);
            return output.toByteArray();
        }
        catch (IOException exception)
        {
            throw new ServiceException("见证通知单模板读取或生成失败，请联系管理员");
        }
    }

    /** 将模板的页面和正文区块恢复到原版比例，多人签名时仅向下扩展而不裁切。 */
    private void applyDocumentLayout(XWPFDocument document, XWPFTable table)
    {
        setPageTopMargin(document);
        setMinimumRowHeight(table.getRow(5), NOTICE_SECTION_HEIGHT);
        setMinimumRowHeight(table.getRow(6), FEEDBACK_SECTION_HEIGHT);
        setMinimumRowHeight(table.getRow(7), CONFIRM_SECTION_HEIGHT);
    }

    /** POI 4.1.2 精简 schemas 缺少 CTPageMar 接口，直接更新模板已有的页边距 XML 属性。 */
    private void setPageTopMargin(XWPFDocument document)
    {
        XmlCursor cursor = document.getDocument().getBody().getSectPr().newCursor();
        try
        {
            cursor.selectPath("declare namespace w='" + WORDPROCESSING_NAMESPACE + "'; ./w:pgMar");
            if (cursor.toNextSelection())
            {
                cursor.setAttributeText(new QName(WORDPROCESSING_NAMESPACE, "top", "w"),
                        String.valueOf(PAGE_TOP_MARGIN));
            }
        }
        finally
        {
            cursor.dispose();
        }
    }

    private void setMinimumRowHeight(XWPFTableRow row, int height)
    {
        row.setHeight(height);
        CTHeight rowHeight = row.getCtRow().getTrPr().getTrHeightArray(0);
        rowHeight.setHRule(STHeightRule.AT_LEAST);
    }

    private SfWitnessNotice requireClosedNotice(Long noticeId)
    {
        SfWitnessNotice notice = noticeId == null ? null : witnessNoticeMapper.selectWitnessNoticeById(noticeId);
        if (notice == null)
        {
            throw new ServiceException("见证通知单不存在", HttpStatus.BAD_REQUEST);
        }
        if (!Integer.valueOf(SfWitnessNoticeStatus.CLOSED.getCode()).equals(notice.getStatus()))
        {
            throw new ServiceException("见证通知流程完成后才能导出 Word", HttpStatus.BAD_REQUEST);
        }
        return notice;
    }

    /** 兼容历史姓名数据但不猜测用户身份，后续校验会明确阻断这些记录。 */
    private List<Participant> parseAttendees(String json)
    {
        if (json == null || json.isBlank())
        {
            return List.of();
        }
        try
        {
            Object raw = JSONObject.parseObject(json).get("attendees");
            if (raw == null)
            {
                return List.of();
            }
            if (raw instanceof String names)
            {
                List<Participant> participants = new ArrayList<>();
                for (String name : names.split("[/,，]"))
                {
                    if (!name.trim().isEmpty()) participants.add(new Participant(null, name.trim()));
                }
                return participants;
            }
            if (!(raw instanceof JSONArray rows))
            {
                throw new ServiceException("参加人数据格式无效，请重新选择参加人", HttpStatus.BAD_REQUEST);
            }
            List<Participant> participants = new ArrayList<>();
            for (Object row : rows)
            {
                if (row instanceof JSONObject object)
                {
                    participants.add(new Participant(object.getLong("userId"), text(object.getString("name"))));
                }
                else if (row != null && !text(row).isBlank())
                {
                    participants.add(new Participant(null, text(row)));
                }
            }
            return participants;
        }
        catch (JSONException | IllegalArgumentException exception)
        {
            throw new ServiceException("参加人数据格式无效，请重新选择参加人", HttpStatus.BAD_REQUEST);
        }
    }

    private SignerValidation validateSigners(List<Participant> participants, String fieldName,
            java.util.Map<Long, SysUser> users, java.util.Map<Path, byte[]> images)
    {
        if (participants.isEmpty())
        {
            return new SignerValidation(List.of(), List.of());
        }
        Set<String> missingIdentity = new LinkedHashSet<>();
        Set<String> invalidAccount = new LinkedHashSet<>();
        Set<String> missingSignature = new LinkedHashSet<>();
        Set<String> missingFile = new LinkedHashSet<>();
        List<Signer> signers = new ArrayList<>();
        for (Participant participant : participants)
        {
            String snapshotName = participant.name().isBlank() ? "未命名人员" : participant.name();
            if (participant.userId() == null)
            {
                missingIdentity.add(snapshotName);
                continue;
            }
            SysUser user = users.computeIfAbsent(participant.userId(), userMapper::selectUserById);
            if (user == null || !"0".equals(user.getDelFlag()) || !"0".equals(user.getStatus())
                    || !"Y".equals(user.getActiveFlag()))
            {
                invalidAccount.add(snapshotName);
                continue;
            }
            if (user.getSignatureFileName() == null || user.getSignatureFileName().isBlank())
            {
                missingSignature.add(snapshotName);
                continue;
            }
            Path signature = userSignatureService.resolveStoredSignature(user.getSignatureFileName());
            if (signature == null)
            {
                missingFile.add(snapshotName);
                continue;
            }
            try
            {
                byte[] image = images.get(signature);
                if (image == null)
                {
                    image = Files.readAllBytes(signature);
                    images.put(signature, image);
                }
                signers.add(new Signer(snapshotName, user.getSignatureFileName(), image));
            }
            catch (IOException exception)
            {
                missingFile.add(snapshotName);
            }
        }
        List<String> details = new ArrayList<>();
        appendIssue(details, "未关联系统账号", missingIdentity);
        appendIssue(details, "账号已失效", invalidAccount);
        appendIssue(details, "未维护电子签名", missingSignature);
        appendIssue(details, "签名文件丢失", missingFile);
        List<String> issues = details.isEmpty()
                ? List.of() : List.of(fieldName + "：" + String.join("、", details));
        return new SignerValidation(signers, issues);
    }

    private void appendIssue(List<String> issues, String label, Set<String> names)
    {
        if (!names.isEmpty())
        {
            issues.add(label + "（" + String.join("、", names) + "）");
        }
    }

    private void fillHeader(XWPFDocument document, SfWitnessNotice notice)
    {
        XWPFParagraph paragraph = document.getParagraphs().get(1);
        clearRuns(paragraph);
        createTextRun(paragraph, "监造单位：" + SUPERVISION_UNIT, true);
        createTextRun(paragraph, "           ", false);
        createTextRun(paragraph, "编号No.：", true);
        createTextRun(paragraph, text(notice.getNoticeNo()), false);
    }

    private void setCenteredCellText(XWPFTableCell cell, String value)
    {
        XWPFParagraph paragraph = resetCell(cell);
        paragraph.setAlignment(ParagraphAlignment.CENTER);
        createTextRun(paragraph, value, true);
    }

    private void fillSignatureSection(XWPFTableCell cell, String title, String role, List<Signer> signers,
            String date, int firstSignatureSpacing) throws IOException
    {
        XWPFParagraph titleParagraph = resetCell(cell);
        createTextRun(titleParagraph, title, true);
        cell.addParagraph();
        if (signers.isEmpty())
        {
            fillSignatureLine(cell.addParagraph(), role, null, date, firstSignatureSpacing, "通知内容".equals(title) ? "提前通知日期" : "日期");
            return;
        }
        for (int index = 0; index < signers.size(); index++)
        {
            fillSignatureLine(cell.addParagraph(), role, signers.get(index), date,
                    index == 0 ? firstSignatureSpacing : 0, "通知内容".equals(title) ? "提前通知日期" : "日期");
        }
    }

    /** 日期标签区分提前通知安排与其他签字日期，日期取值和签名布局保持原有规则。 */
    private void fillSignatureLine(XWPFParagraph paragraph, String role, Signer signer, String date,
            int spacingBefore, String dateLabel) throws IOException
    {
        paragraph.setSpacingAfter(0);
        paragraph.setSpacingBefore(spacingBefore);
        paragraph.setIndentationLeft(SIGNATURE_LEFT_INDENT);
        addDateTab(paragraph);
        createTextRun(paragraph, role + "：" + (signer == null ? "" : signer.name()) + "  ", true);
        if (signer != null)
        {
            XWPFRun imageRun = paragraph.createRun();
            int[] size = signatureSize(signer.image());
            try (ByteArrayInputStream input = new ByteArrayInputStream(signer.image()))
            {
                try
                {
                    imageRun.addPicture(input, Document.PICTURE_TYPE_PNG, signer.fileName(), size[0], size[1]);
                }
                catch (InvalidFormatException exception)
                {
                    throw new IOException("invalid signature picture format", exception);
                }
            }
        }
        paragraph.createRun().addTab();
        createTextRun(paragraph, dateLabel + "：" + date, true);
    }

    private void addDateTab(XWPFParagraph paragraph)
    {
        CTPPr properties = paragraph.getCTP().isSetPPr()
                ? paragraph.getCTP().getPPr() : paragraph.getCTP().addNewPPr();
        CTTabStop tab = (properties.isSetTabs() ? properties.getTabs() : properties.addNewTabs()).addNewTab();
        tab.setVal(STTabJc.LEFT);
        tab.setPos(BigInteger.valueOf(SIGNATURE_DATE_TAB));
    }

    private String formatDocumentDate(Date date)
    {
        return date == null ? "" : DateUtils.parseDateToStr(DOCUMENT_DATE_FORMAT, date);
    }

    /** 历史审核日期可能是十四位紧凑时间串，解析失败时交由调用方使用持久化日期回退。 */
    private Date readJsonDate(String json, String field)
    {
        if (json == null || json.isBlank())
        {
            return null;
        }
        try
        {
            String value = text(JSONObject.parseObject(json).getString(field));
            Date parsed = DateUtils.parseDate(value);
            if (parsed != null || value.isBlank())
            {
                return parsed;
            }
            LocalDateTime dateTime = LocalDateTime.parse(value, COMPACT_DATE_TIME_FORMATTER);
            return Date.from(dateTime.atZone(ZoneId.systemDefault()).toInstant());
        }
        catch (JSONException | DateTimeException exception)
        {
            return null;
        }
    }

    private int[] signatureSize(byte[] bytes) throws IOException
    {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
        if (image == null)
        {
            throw new IOException("invalid signature image");
        }
        double maxWidthPoints = 80d;
        double maxHeightPoints = 28d;
        double scale = Math.min(maxWidthPoints / image.getWidth(), maxHeightPoints / image.getHeight());
        return new int[] {
            Units.toEMU(Math.max(1d, image.getWidth() * scale)),
            Units.toEMU(Math.max(1d, image.getHeight() * scale))
        };
    }

    private XWPFParagraph resetCell(XWPFTableCell cell)
    {
        while (cell.getParagraphs().size() > 1)
        {
            cell.removeParagraph(cell.getParagraphs().size() - 1);
        }
        XWPFParagraph paragraph = cell.getParagraphs().isEmpty() ? cell.addParagraph() : cell.getParagraphs().get(0);
        clearRuns(paragraph);
        return paragraph;
    }

    private void clearRuns(XWPFParagraph paragraph)
    {
        for (int index = paragraph.getRuns().size() - 1; index >= 0; index--)
        {
            paragraph.removeRun(index);
        }
    }

    private XWPFRun createTextRun(XWPFParagraph paragraph, String value, boolean bold)
    {
        XWPFRun run = paragraph.createRun();
        run.setText(value == null ? "" : value);
        run.setBold(bold);
        run.setFontFamily("宋体");
        run.setFontSize(10);
        return run;
    }

    private String safeFileName(String value)
    {
        String safe = value.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return safe.isEmpty() ? "未编号" : safe;
    }

    private String text(Object value)
    {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private record Participant(Long userId, String name)
    {
    }

    private record Signer(String name, String fileName, byte[] image)
    {
    }

    private record SignerValidation(List<Signer> signers, List<String> issues)
    {
    }
}
