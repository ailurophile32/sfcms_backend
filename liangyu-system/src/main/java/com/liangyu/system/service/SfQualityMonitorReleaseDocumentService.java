package com.liangyu.system.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfQualityMonitorRelease;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowLog;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.QualityMonitorReleaseStage;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowLogEventType;
import com.liangyu.system.enums.WorkflowLogResultType;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import com.liangyu.system.enums.WorkflowTaskStatus;
import com.liangyu.system.mapper.SysUserMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.imageio.ImageIO;
import org.apache.poi.util.Units;
import org.apache.poi.xwpf.usermodel.Document;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.apache.poi.xwpf.usermodel.UnderlinePatterns;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 固定设备监装模板导出；只读已保存数据，不保存表单或推进流程。 */
@Service
public class SfQualityMonitorReleaseDocumentService
{
    private static final String TEMPLATE = "templates/quality-monitor-release.docx";
    private static final String APPROVAL = QualityMonitorReleaseStage.APPROVAL_CONFIRM.getNodeCode();
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    // 参考图在100%显示时约为100×50像素；以磅限定显示框，图片始终等比适配。
    private static final double SIGNATURE_MAX_WIDTH_PT = 78;
    private static final double SIGNATURE_MAX_HEIGHT_PT = 38;
    private final ISfQualityMonitorReleaseService releaseService;
    private final ISysWorkflowInstanceService workflowService;
    private final SysUserMapper userMapper;
    private final SysUserSignatureService signatureService;

    public SfQualityMonitorReleaseDocumentService(ISfQualityMonitorReleaseService releaseService,
            ISysWorkflowInstanceService workflowService, SysUserMapper userMapper,
            SysUserSignatureService signatureService)
    {
        this.releaseService = releaseService;
        this.workflowService = workflowService;
        this.userMapper = userMapper;
        this.signatureService = signatureService;
    }

    /** 同一数据库快照读取表单、实例、任务和日志，文件完整生成后才开始写响应。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public void exportDocument(Long releaseId, Long userId, HttpServletResponse response)
    {
        SfQualityMonitorRelease release = releaseService.selectQualityMonitorReleaseById(releaseId, userId);
        if (release == null) throw invalid("单据不存在或已删除");
        byte[] bytes = generateDocument(release);
        String number = text(release.getReleaseNo()).isBlank() ? String.valueOf(releaseId) : release.getReleaseNo();
        String fileName = "设备监装放行单_" + number.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_") + ".docx";
        response.setContentType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        response.setContentLength(bytes.length);
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''"
                + URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20"));
        try { response.getOutputStream().write(bytes); }
        catch (IOException error) { throw new ServiceException("设备监装放行单文件输出失败"); }
    }

    /** 模板的三个表格仅替换已确认槽位；检查项原文、表头和页面设置保持不变。 */
    byte[] generateDocument(SfQualityMonitorRelease release)
    {
        List<Signer> signers = approvalSigners(release);
        JSONObject root;
        try { root = JSON.parseObject(text(release.getFormJson())); }
        catch (RuntimeException error) { throw invalid("单据表单格式异常，请检查已保存数据"); }
        JSONObject data = root == null ? null : root.getJSONObject("data");
        if (data == null) data = new JSONObject();
        try (InputStream input = new ClassPathResource(TEMPLATE).getInputStream();
                XWPFDocument document = new XWPFDocument(input);
                ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            validateTemplate(document);
            for (XWPFParagraph paragraph : document.getParagraphs())
            {
                if (paragraph.getText().startsWith("设备供应商名称"))
                {
                    String date = text(data.getString("monitorPreparationDate"));
                    if (!date.isBlank()) date = LocalDate.parse(date).format(DateTimeFormatter.ofPattern("yyyy年M月d日"));
                    replaceParagraph(paragraph, "设备供应商名称：                            " + date);
                }
            }
            XWPFTable main = document.getTables().get(0);
            setCell(main.getRow(0).getCell(1), text(release.getContractNo()));
            setCell(main.getRow(0).getCell(3), "");
            for (int row : new int[] { 1, 2 })
            {
                setCell(main.getRow(row).getCell(1), "");
                setCell(main.getRow(row).getCell(3), "");
            }
            setCell(main.getRow(3).getCell(1), data.getString("productName"));
            for (int row : new int[] { 0, 3 })
                if (main.getRow(row).getCtRow().isSetTrPr()) main.getRow(row).getCtRow().getTrPr().getTrHeightList().clear();
            setCell(main.getRow(4).getCell(1), "总数：  箱  无包装：  箱  木箱：  箱  铁箱：  箱  其它：  箱");
            setCell(main.getRow(5).getCell(1), "设备：  箱  材料：  箱  备件：  箱  工具：  箱");
            // 装车区的示例斜线和较长空白挤占右侧槽位；复用模板装箱区的横向空位分配。
            // 只复制两行原有run，保留装车区本身的段落属性、单元格和行高。
            for (int paragraph = 1; paragraph <= 2; paragraph++)
            {
                XWPFParagraph source = main.getRow(13).getCell(0).getParagraphs().get(paragraph);
                XWPFParagraph target = main.getRow(21).getCell(0).getParagraphs().get(paragraph);
                while (!target.getRuns().isEmpty()) target.removeRun(target.getRuns().size() - 1);
                for (XWPFRun run : source.getRuns()) target.createRun().getCTR().set(run.getCTR());
            }
            fillSignatures(main.getRow(13).getCell(0), "装箱监装结论：" + text(data.getString("monitorConclusion")), signers, true);
            fillSignatures(main.getRow(21).getCell(0), "装车监装结论1：", signers, false);
            setCell(main.getRow(22).getCell(1), "");
            setCell(main.getRow(23).getCell(1), "");
            XWPFTable boxes = document.getTables().get(1);
            while (boxes.getNumberOfRows() > 2) boxes.removeRow(2);
            clearRow(boxes.getRow(1));
            setCell(boxes.getRow(1).getCell(0), "1");
            setCell(boxes.getRow(1).getCell(1), release.getBoxNo());
            XWPFTable items = document.getTables().get(2);
            while (items.getNumberOfRows() > 2) items.removeRow(2);
            XWPFTableRow prototype = items.getRow(1);
            clearRow(prototype);
            JSONArray rows = data.getJSONArray("packingListRows");
            for (int i = 0; rows != null && i < rows.size(); i++)
            {
                XWPFTableRow row = i == 0 ? prototype
                        : new XWPFTableRow((org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRow) prototype.getCtRow().copy(), items);
                clearRow(row);
                JSONObject source = rows.getJSONObject(i);
                setCell(row.getCell(0), release.getBoxNo());
                setCell(row.getCell(7), source.getString("unit"));
                setCell(row.getCell(8), source.getString("quantity"));
                // POI addRow 会复制底层 XML，必须在填完该行后加入表格。
                if (i > 0) items.addRow(row);
            }
            document.write(output);
            return output.toByteArray();
        }
        catch (ServiceException error) { throw error; }
        catch (Exception error) { throw new ServiceException("设备监装放行单生成失败，请检查模板及已保存数据"); }
    }

    private List<Signer> approvalSigners(SfQualityMonitorRelease release)
    {
        if (release.getWorkflowInstanceId() == null) throw invalid("审批确认尚未完成，不能导出");
        SysWorkflowInstance instance = workflowService.selectWorkflowInstanceById(release.getWorkflowInstanceId());
        if (instance == null || !Objects.equals(instance.getBusinessId(), release.getReleaseId())
                || !Objects.equals(instance.getFormKey(), BusinessFormKey.QUALITY_RELEASE.code()))
            throw invalid("无法确定单据对应的审批流程");
        if (!Objects.equals(instance.getInstanceStatus(), WorkflowInstanceStatus.RUNNING.getCode())
                && !Objects.equals(instance.getInstanceStatus(), WorkflowInstanceStatus.COMPLETED.getCode()))
            throw invalid("当前流程状态不能导出签字文档");
        List<SysWorkflowTask> tasks = workflowService.selectWorkflowTaskHistory(instance.getInstanceId()).stream()
                .filter(task -> APPROVAL.equals(task.getNodeCode())
                        && Objects.equals(task.getRecordType(), WorkflowTaskRecordType.TASK.getCode()))
                .toList();
        int round = tasks.stream().map(SysWorkflowTask::getNodeRound).filter(Objects::nonNull)
                .max(Integer::compareTo).orElseThrow(() -> invalid("审批确认尚未完成，不能导出"));
        List<SysWorkflowTask> latest = tasks.stream().filter(task -> Objects.equals(task.getNodeRound(), round)).toList();
        if (latest.stream().anyMatch(task -> Objects.equals(task.getTaskStatus(), WorkflowTaskStatus.PENDING.getCode())
                || Objects.equals(task.getTaskStatus(), WorkflowTaskStatus.REJECTED.getCode())))
            throw invalid("审批确认尚未完成或已退回，请完成本轮审批后再导出");
        Integer index = latest.get(0).getNodeIndex();
        if (Objects.equals(instance.getInstanceStatus(), WorkflowInstanceStatus.RUNNING.getCode())
                && (index == null || instance.getCurrentNodeIndex() == null || instance.getCurrentNodeIndex() <= index))
            throw invalid("审批确认尚未完成或已退回，请完成本轮审批后再导出");
        List<SysWorkflowLog> logs = workflowService.selectWorkflowLogsByInstanceId(instance.getInstanceId()).stream()
                .filter(log -> APPROVAL.equals(log.getNodeCode()) && Objects.equals(log.getNodeRound(), round)
                        && Objects.equals(log.getOperatorType(), 0) && Objects.equals(log.getRecordType(), 0)
                        && (Objects.equals(log.getEventType(), WorkflowLogEventType.APPROVE.getCode())
                            || Objects.equals(log.getEventType(), WorkflowLogEventType.SUBMIT.getCode()))
                        && (Objects.equals(log.getResultType(), WorkflowLogResultType.HANDLED.getCode())
                            || Objects.equals(log.getResultType(), WorkflowLogResultType.ADVANCED.getCode())
                            || Objects.equals(log.getResultType(), WorkflowLogResultType.COMPLETED.getCode()))
                        && latest.stream().anyMatch(task -> Objects.equals(task.getTaskId(), log.getTaskId())
                            && Objects.equals(task.getTaskStatus(), WorkflowTaskStatus.DONE.getCode())))
                .sorted(Comparator.comparing(SysWorkflowLog::getOperateTime, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(SysWorkflowLog::getLogId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        if (logs.stream().noneMatch(log -> Objects.equals(log.getResultType(), WorkflowLogResultType.ADVANCED.getCode())
                || Objects.equals(log.getResultType(), WorkflowLogResultType.COMPLETED.getCode()))
                || latest.stream().filter(task -> Objects.equals(task.getTaskStatus(), WorkflowTaskStatus.DONE.getCode()))
                    .anyMatch(task -> logs.stream().noneMatch(log -> Objects.equals(task.getTaskId(), log.getTaskId()))))
            throw invalid("无法确定审批确认的实际办理记录，不能导出");
        Map<Long, Signer> signers = new LinkedHashMap<>();
        for (SysWorkflowLog log : logs)
        {
            if (log.getOperatorUserId() == null || log.getOperateTime() == null)
                throw invalid("审批确认办理人或办理日期缺失，不能导出");
            if (!signers.containsKey(log.getOperatorUserId())) signers.put(log.getOperatorUserId(), readSigner(log));
        }
        return List.copyOf(signers.values());
    }

    private Signer readSigner(SysWorkflowLog log)
    {
        String name = text(log.getOperatorUserName()).isBlank() ? String.valueOf(log.getOperatorUserId()) : log.getOperatorUserName();
        SysUser user = userMapper.selectUserById(log.getOperatorUserId());
        if (user == null) throw invalid("审批确认办理人「" + name + "」的用户记录不存在，不能导出");
        if (text(user.getSignatureFileName()).isBlank())
            throw invalid("审批确认办理人「" + name + "」未上传电子签名，请维护电子签名后重试");
        try
        {
            Path path = signatureService.resolveStoredSignature(user.getSignatureFileName());
            if (path == null || !Files.isRegularFile(path) || Files.size(path) > 500 * 1024)
                throw new IOException("signature missing");
            byte[] bytes = Files.readAllBytes(path);
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null || bytes.length < 8 || bytes[0] != (byte) 0x89 || bytes[1] != 'P'
                    || bytes[2] != 'N' || bytes[3] != 'G') throw new IOException("signature invalid");
            return new Signer(bytes, image.getWidth(), image.getHeight(), log.getOperateTime());
        }
        catch (IOException | RuntimeException error)
        {
            throw invalid("审批确认办理人「" + name + "」的电子签名文件缺失或损坏，请重新上传后重试");
        }
    }

    private void validateTemplate(XWPFDocument document)
    {
        if (document.getTables().size() != 3 || document.getTables().get(0).getNumberOfRows() != 25
                || !document.getTables().get(0).getRow(0).getCell(0).getText().equals("合同号")
                || !document.getTables().get(1).getRow(0).getCell(1).getText().equals("箱号")
                || document.getTables().get(2).getRow(0).getTableCells().size() != 16)
            throw invalid("设备监装放行单模板结构不匹配");
    }

    /** 装车区签名和日期槽位留空，装箱区写入签名及实际审批办理日期。 */
    private void fillSignatures(XWPFTableCell cell, String conclusion, List<Signer> signers,
            boolean writeSignature) throws Exception
    {
        // 原模板依次是结论、左右并排签字、左右并排日期；只替换槽位，不能重建成上下布局。
        if (cell.getParagraphs().size() != 3) throw invalid("签字区域模板结构不匹配");
        replaceParagraph(cell.getParagraphs().get(0), conclusion);
        XWPFParagraph signature = cell.getParagraphs().get(1);
        XWPFParagraph date = cell.getParagraphs().get(2);
        blankPlaceholderSlashes(signature, signature.getText().indexOf("：") + 1,
                signature.getText().indexOf("监装人"));
        blankPlaceholderSlashes(date, date.getText().indexOf("：") + 1, date.getText().lastIndexOf("日期"));
        // 参考图的右侧签字位置略靠左，缩短供应商空白两个空格，为放大的签名留出宽度。
        int gapStart = signature.getText().indexOf("：") + 1;
        int monitorStart = signature.getText().indexOf("监装人");
        int offset = 0;
        for (XWPFRun run : signature.getRuns())
        {
            String value = run.text();
            if (offset >= gapStart && offset < monitorStart && value.isBlank() && value.length() >= 2)
            {
                setRunText(run, value.substring(2));
                break;
            }
            offset += value.length();
        }
        XWPFRun pictureRun = clearSlotAfterLastColon(signature);
        XWPFRun dateRun = clearSlotAfterLastColon(date);
        if (writeSignature)
        {
            // 会签图片共用右侧空位；按参考图放大显示，原最小行高允许自然容纳图片，保持左右布局。
            double totalWidth = signers.stream().mapToDouble(signer -> signer.width() * SIGNATURE_MAX_HEIGHT_PT / signer.height()).sum();
            double widthScale = Math.min(1.0, SIGNATURE_MAX_WIDTH_PT / totalWidth);
            for (Signer signer : signers)
            {
                double ratio = SIGNATURE_MAX_HEIGHT_PT / signer.height() * widthScale;
                var picture = pictureRun.addPicture(new ByteArrayInputStream(signer.bytes()), Document.PICTURE_TYPE_PNG, "电子签名.png",
                        Units.toEMU(signer.width() * ratio), Units.toEMU(signer.height() * ratio));
                var properties = picture.getCTPicture().getNvPicPr().getCNvPicPr();
                var locks = properties.isSetPicLocks() ? properties.getPicLocks() : properties.addNewPicLocks();
                locks.setNoChangeAspect(true);
            }
            setRunText(dateRun, signers.stream().map(signer -> signer.date().toInstant().atZone(ZONE).toLocalDate().toString())
                    .collect(java.util.stream.Collectors.joining(" / ")));
        }
        else
        {
            restoreBlankUnderline(signature, pictureRun);
            restoreBlankUnderline(date, dateRun);
        }
    }

    /** 复用左侧带下划线的空位宽度；不换行空格保证段尾空白也能显示下划线。 */
    private void restoreBlankUnderline(XWPFParagraph paragraph, XWPFRun slot)
    {
        String blank = paragraph.getRuns().stream()
                .filter(run -> run.getUnderline() == UnderlinePatterns.SINGLE && run.text().isBlank())
                .map(XWPFRun::text).collect(java.util.stream.Collectors.joining());
        // 首个值 run 可能含有标签末尾的冒号，追加空白时必须保留它。
        setRunText(slot, slot.text() + blank.replace(' ', '\u00a0'));
    }

    /** 保留标签、前导空格、字体和段落属性，仅清空最右侧值槽位。 */
    private XWPFRun clearSlotAfterLastColon(XWPFParagraph paragraph)
    {
        int end = paragraph.getText().lastIndexOf("：") + 1;
        if (end <= 0) throw invalid("签字区域模板标签缺失");
        int offset = 0;
        XWPFRun slot = null;
        for (XWPFRun run : paragraph.getRuns())
        {
            String value = run.text();
            int next = offset + value.length();
            if (next > end)
            {
                setRunText(run, offset < end ? value.substring(0, end - offset) : "");
                if (slot == null) slot = run;
            }
            offset = next;
        }
        if (slot == null) throw invalid("签字区域模板空位缺失");
        return slot;
    }

    /** 清空供应商值中的示例斜线，保留“分/供应商”标签和原横向空白。 */
    private void blankPlaceholderSlashes(XWPFParagraph paragraph, int start, int end)
    {
        if (start <= 0 || end < start) throw invalid("签字区域模板标签缺失");
        int offset = 0;
        for (XWPFRun run : paragraph.getRuns())
        {
            String value = run.text();
            StringBuilder updated = new StringBuilder(value);
            for (int i = 0; i < value.length(); i++)
                if (offset + i >= start && offset + i < end && value.charAt(i) == '/') updated.setCharAt(i, ' ');
            if (!value.contentEquals(updated)) setRunText(run, updated.toString());
            offset += value.length();
        }
    }

    private static void setRunText(XWPFRun run, String value)
    {
        run.getCTR().getTList().clear();
        run.setText(value);
    }

    private static void clearRow(XWPFTableRow row)
    {
        for (XWPFTableCell cell : row.getTableCells()) setCell(cell, "");
        if (row.getCtRow().isSetTrPr()) row.getCtRow().getTrPr().getTrHeightList().clear();
    }

    private static void setCell(XWPFTableCell cell, String value)
    {
        while (cell.getParagraphs().size() > 1) cell.removeParagraph(1);
        replaceParagraph(cell.getParagraphs().get(0), text(value));
    }

    private static void replaceParagraph(XWPFParagraph paragraph, String value)
    {
        // 只清空动态值段落，保留段落和单元格格式；静态检查行不经过此方法。
        XWPFRun original = paragraph.getRuns().isEmpty() ? null : paragraph.getRuns().get(0);
        var properties = original != null && original.getCTR().isSetRPr() ? original.getCTR().getRPr().copy() : null;
        for (int i = paragraph.getRuns().size() - 1; i >= 0; i--) paragraph.removeRun(i);
        XWPFRun run = paragraph.createRun();
        if (properties != null) run.getCTR().setRPr((org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRPr) properties);
        run.setText(value);
    }

    private static String text(String value) { return value == null ? "" : value; }
    private static ServiceException invalid(String message)
    {
        return new ServiceException("设备监装放行单无法导出：" + message, HttpStatus.BAD_REQUEST);
    }
    private record Signer(byte[] bytes, int width, int height, Date date) { }
}
