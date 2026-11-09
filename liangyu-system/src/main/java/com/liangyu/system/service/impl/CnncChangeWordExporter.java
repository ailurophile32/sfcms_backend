package com.liangyu.system.service.impl;

import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.system.domain.SfCnncQualityPlanChange;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.SysWorkflowLog;
import com.liangyu.system.enums.WorkflowLogEventType;
import com.liangyu.system.mapper.SysWorkflowLogMapper;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import com.liangyu.system.enums.WorkflowTaskStatus;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.service.SysUserSignatureService;
import jakarta.servlet.http.HttpServletResponse;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.util.Units;
import org.apache.poi.xwpf.usermodel.Document;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTP;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTbl;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** 将已校验导出范围的变更单按附录 5 排版，签名只来源于本单实际办理记录。 */
@Component
class CnncChangeWordExporter
{
    private static final List<String> NODES = List.of("CHANGE_DRAFT", "SUPPLIER_REVIEW",
            "SUPPLIER_APPROVAL", "SUPERVISION_CONFIRM");
    private final SysWorkflowTaskMapper tasks;
    private final SysWorkflowLogMapper logs;
    private final SysUserMapper users;
    private final SysUserSignatureService signatures;

    CnncChangeWordExporter(SysWorkflowTaskMapper tasks, SysWorkflowLogMapper logs, SysUserMapper users, SysUserSignatureService signatures)
    {
        this.tasks = tasks;
        this.logs = logs;
        this.users = users;
        this.signatures = signatures;
    }

    /** 完整生成后再写响应，避免缺签时返回半份文件。 */
    void export(HttpServletResponse response, List<SfCnncQualityPlanChange> rows)
    {
        var ids = rows.stream().map(SfCnncQualityPlanChange::getWorkflowInstanceId)
                .filter(Objects::nonNull).distinct().toList();
        Map<Long, List<SysWorkflowTask>> history = ids.isEmpty() ? Map.of() :
                tasks.selectWorkflowTaskHistoryByInstanceIds(ids).stream()
                    .collect(Collectors.groupingBy(SysWorkflowTask::getInstanceId));
        Map<Long, SysUser> people = new HashMap<>();
        // 首节点可能由发起人直接提交而没有对应任务；日志查询已按新到旧排序并解析了人员昵称。
        Map<Long, String> authors = new HashMap<>();
        if (!ids.isEmpty())
            for (SysWorkflowLog log : logs.selectWorkflowLogsByInstanceIds(ids))
                if (NODES.get(0).equals(log.getNodeCode()) && Objects.equals(log.getEventType(), WorkflowLogEventType.SUBMIT.getCode())
                        && !text(log.getOperatorUserName()).isBlank())
                    authors.putIfAbsent(log.getInstanceId(), log.getOperatorUserName());
        Map<Long, byte[]> images = new HashMap<>();
        try (var input = new ClassPathResource("templates/cnnc-quality-plan-change.docx").getInputStream();
             var doc = new XWPFDocument(input); var bytes = new ByteArrayOutputStream())
        {
            var title = (CTP) doc.getParagraphs().get(0).getCTP().copy();
            var header = (CTP) doc.getParagraphs().get(1).getCTP().copy();
            var layout = (CTTbl) doc.getTables().get(0).getCTTbl().copy();
            for (int i = 0; i < rows.size(); i++)
            {
                XWPFParagraph heading = doc.getParagraphs().get(1);
                XWPFTable table = doc.getTables().get(0);
                if (i > 0)
                {
                    var next = doc.createParagraph();
                    next.getCTP().set(title);
                    next.setPageBreak(true);
                    var paragraph = doc.createParagraph().getCTP();
                    paragraph.set(header);
                    heading = new XWPFParagraph(paragraph, doc);
                    var copy = doc.createTable().getCTTbl();
                    copy.set(layout);
                    table = new XWPFTable(copy, doc);
                }
                var row = rows.get(i);
                fillForm(heading, table, row);
                var records = row.getWorkflowInstanceId() == null ? List.<SysWorkflowTask>of() :
                        history.getOrDefault(row.getWorkflowInstanceId(), List.of());
                fillSignatures(table, row, records, authors.get(row.getWorkflowInstanceId()), people, images);
            }
            doc.write(bytes);
            response.setContentType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
            FileUtils.setAttachmentResponseHeader(response, "质量计划变更申请单.docx");
            bytes.writeTo(response.getOutputStream());
        }
        catch (IOException | InvalidFormatException e)
        {
            throw new ServiceException("质量计划变更申请单 Word 生成失败：" + e.getMessage());
        }
    }

    private void fillForm(XWPFParagraph header, XWPFTable table, SfCnncQualityPlanChange row)
    {
        while (!header.getRuns().isEmpty()) header.removeRun(0);
        var run = header.createRun();
        var stops = header.getCTP().getPPr().isSetTabs() ? header.getCTP().getPPr().getTabs()
                : header.getCTP().getPPr().addNewTabs();
        var numberStop = stops.addNewTab();
        numberStop.setVal(org.openxmlformats.schemas.wordprocessingml.x2006.main.STTabJc.LEFT);
        numberStop.setPos(java.math.BigInteger.valueOf(4200));
        run.setText("供应商名称：" + text(row.getSupplierName()));
        run.addTab();
        run.setText("编号：" + text(row.getChangeNo()));
        String[][] fields = {{row.getQualityPlanName(), row.getQualityPlanNo(), row.getVersion()},
                {row.getQaGrade(), row.getSpecGrade(), row.getContractNo()},
                {row.getEquipmentName(), row.getPartName()}};
        for (int r = 0; r < fields.length; r++)
            for (int c = 0; c < fields[r].length; c++)
                table.getRow(r).getCell(c).getParagraphs().get(0).createRun().setText(text(fields[r][c]));
        var body = table.getRow(3);
        // 原附录通过空段落撑高正文。改为实测等高的最小行高，使长文本仍能自动扩展。
        body.setHeight(9180);
        var reason = body.getCell(0);
        trimParagraphs(reason, 1);
        addLines(reason.addParagraph(), row.getReasonDesc());
        var changes = body.getCell(1);
        // 模板每个分类标题后有三段示例；保留原有标题格式，去掉样例编号和省略号。
        var paragraphs = changes.getParagraphs();
        var labels = List.of(paragraphs.get(0).getText(), paragraphs.get(4).getText(), paragraphs.get(8).getText());
        trimParagraphs(changes, 1);
        String[] values = {row.getCategoryProcess(), row.getCategoryStandard(), row.getCategoryControlPoint()};
        for (int i = 0; i < values.length; i++)
        {
            if (i > 0) changes.addParagraph().createRun().setText(labels.get(i));
            addLines(changes.addParagraph(), values[i]);
        }
    }

    private static void trimParagraphs(XWPFTableCell cell, int keep)
    {
        while (cell.getParagraphs().size() > keep) cell.removeParagraph(cell.getParagraphs().size() - 1);
    }

    private static void addLines(XWPFParagraph paragraph, String value)
    {
        var run = paragraph.createRun();
        String[] lines = text(value).split("\\R", -1);
        for (int i = 0; i < lines.length; i++)
        {
            if (i > 0) run.addBreak();
            run.setText(lines[i]);
        }
    }

    /** 任务按轮次返回。重进上游节点时废弃此前该节点及下游签名，会签保留本轮所有实际提交人。 */
    private void fillSignatures(XWPFTable table, SfCnncQualityPlanChange row, List<SysWorkflowTask> history,
            String author, Map<Long, SysUser> people, Map<Long, byte[]> images) throws IOException, InvalidFormatException
    {
        Map<Integer, List<SysWorkflowTask>> completed = new HashMap<>();
        Integer round = null;
        for (var task : history)
        {
            int role = NODES.indexOf(text(task.getNodeCode()));
            if (role < 0 || !Objects.equals(task.getRecordType(), WorkflowTaskRecordType.TASK.getCode())) continue;
            if (!Objects.equals(round, task.getNodeRound()))
            {
                completed.keySet().removeIf(index -> index >= role);
                round = task.getNodeRound();
            }
            if (Objects.equals(task.getTaskStatus(), WorkflowTaskStatus.DONE.getCode()) &&
                    "submit".equals(task.getActionCode()))
                completed.computeIfAbsent(role, ignored -> new ArrayList<>()).add(task);
        }
        var footer = table.getRow(4);
        // 保留模板的角色标签和格式，用实际办理人替换同段内的“（供应商）”。
        for (int i = 0; i < 3; i++)
        {
            var cell = footer.getCell(i);
            trimParagraphs(cell, 1);
            var paragraph = cell.getParagraphs().get(0);
            while (paragraph.getRuns().size() > 1) paragraph.removeRun(1);
        }
        if (author != null)
        {
            footer.getCell(0).getParagraphs().get(0).createRun().setText(author);
            completed.remove(0);
        }
        else if (!completed.containsKey(0) && !text(row.getCreateBy()).isBlank())
        {
            var creator = users.selectUserByUserName(row.getCreateBy());
            footer.getCell(0).getParagraphs().get(0).createRun().setText(displayName(creator, row.getCreateBy()));
        }
        for (var entry : completed.entrySet())
        {
            var cell = footer.getCell(entry.getKey());
            boolean first = true;
            for (var task : entry.getValue())
            {
                Long id = task.getAssigneeUserId();
                var user = id == null ? null : people.computeIfAbsent(id, users::selectUserById);
                String name = displayName(user, task.getAssigneeUserName());
                var paragraph = first && entry.getKey() < 3 ? cell.getParagraphs().get(0) : cell.addParagraph();
                var run = paragraph.createRun();
                first = false;
                if (entry.getKey() == 0) run.setText(name);
                else
                {
                    byte[] image = images.get(id);
                    if (image == null)
                    {
                        Path file = user == null ? null : signatures.resolveStoredSignature(user.getSignatureFileName());
                        if (file == null) throw new ServiceException(row.getChangeNo() + "：" + name
                                + "缺少个人签名，请补充个人签名后重试", HttpStatus.BAD_REQUEST);
                        image = Files.readAllBytes(file);
                        images.put(id, image);
                    }
                    BufferedImage png = ImageIO.read(new ByteArrayInputStream(image));
                    if (png == null) throw new ServiceException(row.getChangeNo() + "：" + name
                            + "的个人签名无法读取，请重新上传个人签名后重试", HttpStatus.BAD_REQUEST);
                    // 编审签栏内为 12pt 标签留出宽度，避免行内签名被挤到下一行。
                    double maxWidth = entry.getKey() < 3 ? 64d : 78d;
                    double scale = Math.min(maxWidth / png.getWidth(), 28d / png.getHeight());
                    run.addPicture(new ByteArrayInputStream(image), Document.PICTURE_TYPE_PNG, "signature.png",
                            Units.toEMU(png.getWidth() * scale), Units.toEMU(png.getHeight() * scale));
                }
            }
        }
    }

    private static String displayName(SysUser user, String fallback)
    {
        return user != null && !text(user.getNickName()).isBlank() ? user.getNickName() : text(fallback);
    }

    private static String text(String value)
    {
        return value == null ? "" : value.trim();
    }
}
