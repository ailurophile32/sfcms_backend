package com.liangyu.system.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfMonthlyReport;
import com.liangyu.system.domain.SfMonthlyReportStaff;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Service;

/**
 * 月报 Word 导出：只渲染已保存的人工数据、正文与系统快照，不重新统计，保证导出与预览同一数字。
 * 章节顺序对齐纸质《质控部监造管理月报》；图表在打印/PDF 中保留，Word 以同口径数据表呈现。
 */
@Service
public class SfMonthlyReportDocumentService
{
    private static final String FONT = "宋体";
    private static final String EMPTY = "—";

    private final SfMonthlyReportService reportService;

    public SfMonthlyReportDocumentService(SfMonthlyReportService reportService)
    {
        this.reportService = reportService;
    }

    /** 生成 .docx 字节；人工字段未填写显示“—”，不写成 0。 */
    public byte[] export(Long reportId)
    {
        SfMonthlyReport report = reportService.detail(reportId);
        JSONObject snapshot = report.getSnapshot() instanceof JSONObject value ? value : new JSONObject();
        try (XWPFDocument document = new XWPFDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Writer writer = new Writer(document);
            writer.title("质控部监造管理月报");
            writer.center(report.getReportYear() + "年" + report.getReportMonth() + "月", 13, false);
            writer.caption("系统统计截止 " + snapshot.getString("cutoff") + "；客户见证点为厂内与供方客户参与的 W/H 现场见证点。");
            contracts(writer, report);
            staff(writer, report);
            witness(writer, snapshot);
            contacts(writer, snapshot);
            rca(writer, snapshot);
            narrative(writer, report);
            document.write(output);
            return output.toByteArray();
        }
        catch (IOException exception)
        {
            throw new ServiceException("月报Word生成失败：" + exception.getMessage());
        }
    }

    private static void contracts(Writer writer, SfMonthlyReport report)
    {
        writer.heading("一、合同接收及监造协议");
        Map<String, Integer> values = new java.util.HashMap<>();
        values.put("receivedMonth", report.getReceivedMonth());
        values.put("receivedYtd", report.getReceivedYtd());
        values.put("bidMonth", report.getBidMonth());
        values.put("bidYtd", report.getBidYtd());
        values.put("newProjects", report.getNewProjects());
        values.put("signedYtd", report.getSignedYtd());
        List<String[]> rows = new ArrayList<>();
        for (Map<String, Object> field : SfMonthlyReportService.CONTRACT_FIELDS)
        {
            String unit = String.valueOf(field.get("unit"));
            rows.add(new String[] { String.valueOf(field.get("name")), manual(values, field.get("monthField"), unit),
                    manual(values, field.get("yearField"), unit), String.valueOf(field.get("source")) });
        }
        writer.table(new String[] { "指标", "本月", "年累计", "来源" }, rows);
        writer.text("待签项目：" + amount(report.getPendingProjects(), "个") + "，作为补充信息单列，不计入本月新签项目数。");
    }

    private static void staff(Writer writer, SfMonthlyReport report)
    {
        writer.heading("二、驻厂监造人员管理");
        LocalDate monthEnd = LocalDate.of(report.getReportYear(), report.getReportMonth(), 1);
        writer.text("统计时点：" + monthEnd.withDayOfMonth(monthEnd.lengthOfMonth()) + "。");
        List<SfMonthlyReportStaff> staff = report.getStaff() == null ? List.of() : report.getStaff();
        List<String[]> rows = new ArrayList<>();
        for (SfMonthlyReportStaff row : staff)
            rows.add(new String[] { StringUtils.defaultIfBlank(row.getUnitName(), "未填写"),
                    amount(row.getResidentCount(), ""), amount(row.getTemporaryCount(), ""),
                    amount(SfMonthlyReportService.completeSum(java.util.Arrays.asList(row.getResidentCount(),
                            row.getTemporaryCount())), ""),
                    amount(row.getAddedCount(), "") });
        Integer[] totals = SfMonthlyReportService.staffTotals(staff);
        rows.add(new String[] { "合计", amount(totals[0], ""), amount(totals[1], ""), amount(totals[2], ""),
                amount(totals[3], "") });
        writer.table(new String[] { "监造单位", "月末常驻（人）", "月末临时（人）", "月末合计（人）", "本月新增（人）" }, rows);
        writer.caption("月末合计 = 常驻 + 临时；本月新增为期间人数，不与月末存量相加。");
    }

    private static void witness(Writer writer, JSONObject snapshot)
    {
        writer.heading("三、客户见证点完成情况");
        JSONObject month = object(snapshot, "monthCounts");
        JSONObject year = object(snapshot, "yearCounts");
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] { "本月在制机组台数", snapshot.getLongValue("units") + "台", EMPTY });
        rows.add(new String[] { "客户 W/H 现场见证点数", month.getLongValue("total") + "点", year.getLongValue("total") + "点" });
        rows.add(new String[] { "一次通过点数", month.getLongValue("first") + "点", year.getLongValue("first") + "点" });
        rows.add(new String[] { "非一次通过点数（含整改中）", month.getLongValue("nonFirst") + "点",
                year.getLongValue("nonFirst") + "点" });
        rows.add(new String[] { "其中：整改中", month.getLongValue("rectifying") + "点", year.getLongValue("rectifying") + "点" });
        rows.add(new String[] { "越点数（单列）", month.getLongValue("skipped") + "点", year.getLongValue("skipped") + "点" });
        rows.add(new String[] { "一次通过率", rate(month), rate(year) });
        writer.table(new String[] { "指标", "本月", "年累计" }, rows);
        writer.caption("一次通过率 = 一次通过 ÷（一次通过 + 非一次通过）；越点不进入分母；累计通过率由累计分子除以累计分母。"
                + "日期待核对 " + snapshot.getLongValue("dateIssueCount") + " 点未计入任何月份。");

        writer.subheading("按容量档汇总");
        List<String[]> capacity = new ArrayList<>();
        long[] sum = new long[7];
        for (JSONObject row : objects(snapshot, "capacity"))
        {
            JSONObject m = object(row, "month");
            JSONObject y = object(row, "year");
            capacity.add(new String[] { row.getString("label"), String.valueOf(row.getLongValue("units")),
                    String.valueOf(m.getLongValue("total")), String.valueOf(m.getLongValue("nonFirst")),
                    String.valueOf(m.getLongValue("skipped")), rate(m), String.valueOf(y.getLongValue("total")),
                    String.valueOf(y.getLongValue("nonFirst")), rate(y) });
            sum[0] += row.getLongValue("units");
            sum[1] += m.getLongValue("total");
            sum[2] += m.getLongValue("first");
            sum[3] += m.getLongValue("nonFirst");
            sum[4] += m.getLongValue("skipped");
            sum[5] += y.getLongValue("total");
            sum[6] += y.getLongValue("first");
        }
        long yearNonFirst = objects(snapshot, "capacity").stream()
                .mapToLong(row -> object(row, "year").getLongValue("nonFirst")).sum();
        capacity.add(new String[] { "合计", String.valueOf(sum[0]), String.valueOf(sum[1]), String.valueOf(sum[3]),
                String.valueOf(sum[4]), rate(sum[2], sum[1]), String.valueOf(sum[5]), String.valueOf(yearNonFirst),
                rate(sum[6], sum[5]) });
        writer.table(new String[] { "容量档", "在制台份", "本月见证点", "本月未一次通过", "本月越点", "本月一次通过率",
                "全年见证点", "全年未一次通过", "全年一次通过率" }, capacity);
        writer.caption("容量按《LINS 2278 项目工号管理》从工号解析；核电单列；档外或无法解析的工号列为“容量未归档”。"
                + "合计通过率按总分子除以总分母，不平均各档通过率。");

        String[][] trends = { { "overallTrend", "总体（常规＋核电）" }, { "regularTrend", "常规产品" },
                { "nuclearTrend", "核电产品" } };
        for (String[] trend : trends)
        {
            writer.subheading(trend[1] + "一次通过率走势");
            List<String[]> trendRows = new ArrayList<>();
            for (JSONObject point : objects(snapshot, trend[0]))
                trendRows.add(new String[] { point.getIntValue("month") + "月", rate(object(point, "currentMonthly")),
                        rate(object(point, "currentCumulative")), rate(object(point, "previousMonthly")),
                        rate(object(point, "previousCumulative")) });
            writer.table(new String[] { "月份", "本年当月", "本年累计", "上年当月", "上年累计" }, trendRows);
        }
    }

    private static void contacts(Writer writer, JSONObject snapshot)
    {
        writer.heading("四、监造工作联系单处理情况");
        JSONObject contacts = snapshot.getJSONObject("contacts");
        if (contacts == null)
        {
            writer.text("本快照未包含工作联系单统计。");
            return;
        }
        writer.text("本月收到监造工作联系单 " + contacts.getLongValue("month") + " 张，年累计 "
                + contacts.getLongValue("year") + " 张（按流程发起时间归月）。");
        List<String[]> rows = new ArrayList<>();
        for (JSONObject point : objects(contacts, "trend"))
            rows.add(new String[] { point.getIntValue("month") + "月", String.valueOf(point.getLongValue("current")),
                    String.valueOf(point.getLongValue("currentCumulative")), String.valueOf(point.getLongValue("previous")),
                    String.valueOf(point.getLongValue("previousCumulative")) });
        writer.table(new String[] { "月份", "本年当月", "本年累计", "上年当月", "上年累计" }, rows);
        writer.subheading("本月问题分类");
        writer.table(new String[] { "问题分类", "数量", "占比" }, categoryRows(contacts, "张"));
    }

    private static void rca(Writer writer, JSONObject snapshot)
    {
        JSONObject rca = snapshot.getJSONObject("rca");
        if (rca == null) return;
        writer.heading("五、意见整改单 原因分析");
        writer.text("本月编制 意见整改单 " + rca.getLongValue("month") + " 份，年累计 " + rca.getLongValue("year") + " 份（按编制日期归月）。");
        writer.table(new String[] { "问题归类", "数量", "占比" }, categoryRows(rca, "份"));
    }

    private static void narrative(Writer writer, SfMonthlyReport report)
    {
        writer.heading("六、监造管理工作说明");
        writer.subheading("本月工作概述");
        writer.text(StringUtils.defaultIfBlank(report.getSummaryText(), "尚未填写"));
        writer.subheading("问题与跟踪事项");
        writer.text(StringUtils.defaultIfBlank(report.getIssueText(), "尚未填写"));
        writer.subheading("下月工作安排");
        writer.text(StringUtils.defaultIfBlank(report.getNextPlanText(), "尚未填写"));
        writer.subheading("来源附件与备注");
        JSONArray attachments = StringUtils.isBlank(report.getAttachmentJson()) ? new JSONArray()
                : JSON.parseArray(report.getAttachmentJson());
        List<String> names = new ArrayList<>();
        for (int i = 0; i < attachments.size(); i++)
        {
            JSONObject item = attachments.getJSONObject(i);
            names.add(StringUtils.defaultIfBlank(item.getString("originalFilename"), item.getString("name")));
        }
        writer.text(names.isEmpty() ? "未添加附件" : "附件：" + String.join("；", names));
        writer.text(StringUtils.defaultIfBlank(report.getNotes(), "无补充备注"));
    }

    private static List<String[]> categoryRows(JSONObject board, String unit)
    {
        long total = board.getLongValue("month");
        List<String[]> rows = new ArrayList<>();
        for (JSONObject category : objects(board, "categories"))
        {
            long count = category.getLongValue("count");
            rows.add(new String[] { category.getString("label"), count + unit,
                    total == 0 ? EMPTY : String.format("%.1f%%", count * 100.0 / total) });
        }
        return rows;
    }

    /** 指标定义中的字段名映射到人工值；字段为空表示该口径不适用。 */
    private static String manual(Map<String, Integer> values, Object field, String unit)
    {
        return field == null ? EMPTY : amount(values.get(String.valueOf(field)), unit);
    }

    private static String amount(Integer value, String unit)
    {
        return value == null ? EMPTY : value + unit;
    }

    private static String rate(JSONObject counts)
    {
        Double value = counts.getDouble("rate");
        return value == null ? EMPTY : String.format("%.2f%%", value * 100);
    }

    private static String rate(long first, long total)
    {
        return total == 0 ? EMPTY : String.format("%.2f%%", first * 100.0 / total);
    }

    private static JSONObject object(JSONObject source, String key)
    {
        JSONObject value = source.getJSONObject(key);
        return value == null ? new JSONObject() : value;
    }

    private static List<JSONObject> objects(JSONObject source, String key)
    {
        JSONArray array = source.getJSONArray(key);
        List<JSONObject> rows = new ArrayList<>();
        if (array != null) for (int i = 0; i < array.size(); i++) rows.add(array.getJSONObject(i));
        return rows;
    }

    /** XWPF 段落/表格的最小封装，统一中文字体与字号。 */
    private static final class Writer
    {
        private final XWPFDocument document;

        Writer(XWPFDocument document)
        {
            this.document = document;
        }

        void title(String text)
        {
            center(text, 18, true);
        }

        void center(String text, int size, boolean bold)
        {
            XWPFParagraph paragraph = document.createParagraph();
            paragraph.setAlignment(ParagraphAlignment.CENTER);
            run(paragraph, text, size, bold);
        }

        void heading(String text)
        {
            XWPFParagraph paragraph = document.createParagraph();
            paragraph.setSpacingBefore(240);
            paragraph.setSpacingAfter(120);
            run(paragraph, text, 14, true);
        }

        void subheading(String text)
        {
            XWPFParagraph paragraph = document.createParagraph();
            paragraph.setSpacingBefore(120);
            run(paragraph, text, 12, true);
        }

        void text(String text)
        {
            XWPFParagraph paragraph = document.createParagraph();
            String[] lines = text.split("\n", -1);
            XWPFRun run = run(paragraph, lines[0], 11, false);
            for (int i = 1; i < lines.length; i++)
            {
                run.addBreak();
                run.setText(lines[i]);
            }
        }

        void caption(String text)
        {
            XWPFParagraph paragraph = document.createParagraph();
            XWPFRun run = run(paragraph, text, 9, false);
            run.setColor("78869F");
        }

        void table(String[] headers, List<String[]> rows)
        {
            XWPFTable table = document.createTable(rows.size() + 1, headers.length);
            table.setWidth("100%");
            fill(table.getRow(0), headers, true);
            for (int i = 0; i < rows.size(); i++) fill(table.getRow(i + 1), rows.get(i), false);
            document.createParagraph();
        }

        private void fill(XWPFTableRow row, String[] values, boolean header)
        {
            for (int i = 0; i < values.length; i++)
            {
                XWPFParagraph paragraph = row.getCell(i).getParagraphs().getFirst();
                run(paragraph, values[i] == null ? "" : values[i], 10, header);
                if (header) row.getCell(i).setColor("EAF1F8");
            }
        }

        private static XWPFRun run(XWPFParagraph paragraph, String text, int size, boolean bold)
        {
            XWPFRun run = paragraph.createRun();
            run.setFontFamily(FONT);
            run.setFontSize(size);
            run.setBold(bold);
            run.setText(text);
            return run;
        }
    }
}
