package com.liangyu.system.service;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.service.SfStatisticsDashboardService.Access;
import com.liangyu.system.service.SfStatisticsDashboardService.CategoryBoard;
import com.liangyu.system.service.SfStatisticsDashboardService.CategoryCount;
import com.liangyu.system.service.SfStatisticsDashboardService.Dashboard;
import com.liangyu.system.service.SfWitnessStatisticsService.ClassBoard;
import com.liangyu.system.service.SfWitnessStatisticsService.Counts;
import com.liangyu.system.service.SfWitnessStatisticsService.Detail;
import com.liangyu.system.service.SfWitnessStatisticsService.Filter;
import com.liangyu.system.service.SfWitnessStatisticsService.MonthCount;
import com.liangyu.system.service.SfWitnessStatisticsService.ProductTypeCounts;
import com.liangyu.system.service.SfWitnessStatisticsService.Subject;
import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 监造管理月报PDF：只渲染看板聚合结果，不自行统计，保证导出与页面同一筛选、同一数字。
 * 使用内置思源黑体（Noto Sans SC，OFL）子集，服务器不依赖系统中文字体；逐条见证明细仍在系统内下钻，
 * PDF 只附日期待核对清单，避免上千行明细让月报失去汇报用途。
 */
@Service
public class SfStatisticsMonthlyReportService
{
    /** 附录清单行数上限；超出时注明总数并提示到系统查看完整清单。 */
    static final int ISSUE_LIMIT = 200;
    private static final String FONT_RESOURCE = "fonts/NotoSansSC-Subset.ttf";
    private static final float MARGIN = 40;
    private static final float FOOTER_HEIGHT = 36;
    private static final Color TEXT = new Color(0x0f172a);
    private static final Color MUTED = new Color(0x64748b);
    private static final Color RULE = new Color(0xe2e8f0);
    private static final Color HEADER_FILL = new Color(0xf1f5f9);
    /** 与统计页面同一主体配色，厂内/供方在页面与PDF中颜色一致。 */
    private static final Color INTERNAL = new Color(0x2171ff);
    private static final Color SUPPLIER = new Color(0x16c79a);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final SfStatisticsDashboardService dashboardService;
    private final SfWitnessStatisticsService witnessService;
    private volatile byte[] fontBytes;

    public SfStatisticsMonthlyReportService(SfStatisticsDashboardService dashboardService,
            SfWitnessStatisticsService witnessService)
    {
        this.dashboardService = dashboardService;
        this.witnessService = witnessService;
    }

    /** 看板汇总与附录清单在同一只读事务内读取，PDF各节数字来自同一快照。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public byte[] export(Filter filter, Access access, String currentUsername, Long currentUserId)
    {
        return render(dashboardService.dashboard(filter, access, currentUsername, currentUserId), filter,
                currentUsername);
    }

    /** 渲染PDF字节；附录清单按主体来源查询权限取数，无权限的主体只写明“无权限”。 */
    byte[] render(Dashboard dashboard, Filter filter, String operator)
    {
        try (PDDocument document = new PDDocument())
        {
            Writer writer = new Writer(document, PDType0Font.load(document, new ByteArrayInputStream(font()), true));
            writeCover(writer, dashboard, operator);
            writeKpis(writer, dashboard);
            writeClasses(writer, dashboard);
            writeTrend(writer, dashboard);
            writeCategories(writer, "四、工作联系单（按流程发起时间归月）", dashboard.contacts(), "联系单列表");
            writeCategories(writer, "五、RCA（按编制日期归月）", dashboard.rca(), "RCA列表");
            writeIssues(writer, dashboard, filter);
            writer.finish();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            return output.toByteArray();
        }
        catch (IOException exception)
        {
            throw new ServiceException("月报PDF生成失败：" + exception.getMessage());
        }
    }

    /** 字体文件约7MB，首次导出读入内存后复用字节；每份PDF仍各自解析并只嵌入用到的字形子集。 */
    private byte[] font() throws IOException
    {
        byte[] value = fontBytes;
        if (value == null)
        {
            try (InputStream input = getClass().getClassLoader().getResourceAsStream(FONT_RESOURCE))
            {
                if (input == null) throw new IOException("缺少内置中文字体 " + FONT_RESOURCE);
                value = input.readAllBytes();
            }
            fontBytes = value;
        }
        return value;
    }

    private static void writeCover(Writer writer, Dashboard dashboard, String operator) throws IOException
    {
        writer.text("质控部监造管理月报", 20, TEXT);
        writer.gap(6);
        writer.text(period(dashboard), 13, TEXT);
        writer.gap(4);
        writer.text("见证主体：" + subjectLabel(dashboard.subject()) + "    产品分类："
                + productClassLabel(dashboard.productClass()) + "    生成人：" + operator + "    生成时间："
                + LocalDateTime.now().format(TIME), 9, MUTED);
        writer.gap(4);
        writer.text("产品分类筛选仅作用于见证统计；联系单按主体筛选，RCA不拆主体。历史月份按当前有效记录重算。", 9, MUTED);
        writer.gap(14);
    }

    private static void writeKpis(Writer writer, Dashboard dashboard) throws IOException
    {
        Counts witness = dashboard.witness().total();
        writer.heading("一、关键指标");
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] { "一次见证通过率", rate(witness),
                "一次通过 " + witness.firstPassCount() + " / 判定 " + witness.judgedCount() + "，越点 "
                        + witness.skippedCount() + " 不计入" });
        rows.add(new String[] { "见证点数量", String.valueOf(witness.witnessCount()),
                split(dashboard.witness().subjects().internal(), dashboard.witness().subjects().supplier()) });
        rows.add(moduleRow("工作联系单", dashboard.contacts()));
        rows.add(moduleRow("RCA", dashboard.rca()));
        rows.add(new String[] { "日期待核对", String.valueOf(witness.dateIssueCount()),
                "未取得有效执行日期，不计入任何年月（全部年份）" });
        writer.table(new String[] { "指标", "本期数值", "说明" }, new float[] { 110, 90, 315 }, rows);
    }

    private static String[] moduleRow(String name, CategoryBoard board)
    {
        if (board == null) return new String[] { name, "—", "无来源列表权限，未统计" };
        String detail = board.internal() == null && board.supplier() == null ? "不拆主体"
                : "厂内 " + dash(board.internal()) + " / 供方 " + dash(board.supplier());
        return new String[] { name, String.valueOf(board.total()), detail };
    }

    private static void writeClasses(Writer writer, Dashboard dashboard) throws IOException
    {
        writer.heading("二、产品分类统计", 18 * 4);
        List<String[]> rows = new ArrayList<>();
        for (ClassBoard group : dashboard.witness().classes())
        {
            Counts total = group.total();
            rows.add(new String[] { group.label(), String.valueOf(total.witnessCount()),
                    group.subjects().internal() == null ? "—" : String.valueOf(group.subjects().internal().witnessCount()),
                    group.subjects().supplier() == null ? "—" : String.valueOf(group.subjects().supplier().witnessCount()),
                    rate(total), String.valueOf(total.skippedCount()), String.valueOf(total.dateIssueCount()) });
        }
        writer.table(new String[] { "分类", "见证量", "厂内", "供方", "一次通过率", "越点", "待核对" },
                new float[] { 85, 70, 70, 70, 80, 60, 80 }, rows);
        writer.text("分类取最新有效见证通知的产品分类；未发通知或分类缺失的计划归入“未分类”。", 9, MUTED);
        writer.gap(10);
        for (ClassBoard group : dashboard.witness().classes())
        {
            List<ProductTypeCounts> types = group.productTypes();
            if (types.isEmpty()) continue;
            List<String[]> typeRows = new ArrayList<>();
            types.stream().limit(10).forEach(item -> typeRows.add(new String[] { item.productType(),
                    String.valueOf(item.counts().witnessCount()), rate(item.counts()),
                    String.valueOf(item.counts().dateIssueCount()) }));
            writer.ensure(15 + 18 * Math.min(typeRows.size() + 1, 3));
            writer.text(group.label() + "产品 · 按产品类型（前10）", 10.5f, TEXT);
            writer.gap(4);
            writer.table(new String[] { "产品类型", "见证量", "一次通过率", "待核对" },
                    new float[] { 215, 100, 100, 100 }, typeRows);
        }
    }

    private static void writeTrend(Writer writer, Dashboard dashboard) throws IOException
    {
        writer.heading("三、见证量月度趋势（" + dashboard.year() + "年）", 220);
        writer.barChart(dashboard.witness().trend(), dashboard.witness().subjects().internal() != null,
                dashboard.witness().subjects().supplier() != null);
        List<String[]> rows = new ArrayList<>();
        String[] internal = new String[13];
        String[] supplier = new String[13];
        String[] header = new String[13];
        header[0] = "主体";
        internal[0] = "厂内";
        supplier[0] = "供方";
        for (MonthCount month : dashboard.witness().trend())
        {
            header[month.month()] = month.month() + "月";
            internal[month.month()] = dashboard.witness().subjects().internal() == null ? "—" : String.valueOf(month.internal());
            supplier[month.month()] = dashboard.witness().subjects().supplier() == null ? "—" : String.valueOf(month.supplier());
        }
        rows.add(internal);
        rows.add(supplier);
        float[] widths = new float[13];
        widths[0] = 47;
        for (int i = 1; i < 13; i++) widths[i] = 39;
        writer.table(header, widths, rows);
    }

    private static void writeCategories(Writer writer, String title, CategoryBoard board, String source)
            throws IOException
    {
        writer.heading(title, board == null ? 20 : 18 * (board.categories().size() + 2));
        if (board == null)
        {
            writer.text("当前账号无" + source + "权限，本节未统计。", 10, MUTED);
            writer.gap(12);
            return;
        }
        List<String[]> rows = new ArrayList<>();
        for (CategoryCount item : board.categories())
            rows.add(new String[] { item.label(), String.valueOf(item.count()) });
        rows.add(new String[] { "合计", String.valueOf(board.total()) });
        writer.table(new String[] { "问题类别", "本期数量" }, new float[] { 257, 258 }, rows);
    }

    private void writeIssues(Writer writer, Dashboard dashboard, Filter filter) throws IOException
    {
        writer.heading("附录：日期待核对清单（全部年份）", 80);
        for (Subject subject : filter.subjects())
        {
            String label = subject == Subject.INTERNAL ? "厂内" : "供方";
            boolean allowed = subject == Subject.INTERNAL ? dashboard.access().internalDetails()
                    : dashboard.access().supplierDetails();
            if (!allowed)
            {
                writer.text(label + "：当前账号无见证计划查询权限，不列明细。", 10, MUTED);
                writer.gap(8);
                continue;
            }
            List<Detail> rows = new ArrayList<>();
            long total = 0;
            for (int page = 1; rows.size() < ISSUE_LIMIT; page++)
            {
                var result = witnessService.details(subject, filter, null, true, page, 100);
                total = result.total();
                rows.addAll(result.rows().stream().limit(ISSUE_LIMIT - rows.size()).toList());
                if (result.rows().size() < 100) break;
            }
            // 小标题与表头、前几行同页，避免“共N条”落在页尾而表格在下一页。
            writer.ensure(14 + 18 * Math.min(rows.size() + 1, 3));
            writer.text(label + "：共 " + total + " 条" + (total > rows.size()
                    ? "，仅列前 " + rows.size() + " 条，完整清单请在统计分析页下钻查看" : ""), 10, TEXT);
            writer.gap(4);
            if (rows.isEmpty()) continue;
            List<String[]> cells = new ArrayList<>();
            for (Detail row : rows)
                cells.add(new String[] { nvl(row.jobNo()), nvl(row.projectName()), nvl(row.componentName()),
                        nvl(row.witnessPoint()), nvl(row.dateIssue()) });
            writer.table(new String[] { "工号", "项目", "部件", "见证点", "问题" },
                    new float[] { 80, 110, 95, 95, 135 }, cells);
        }
    }

    private static String period(Dashboard dashboard)
    {
        return dashboard.year() + "年" + (dashboard.month() == null ? "全年" : dashboard.month() + "月") + " · 统计期间";
    }

    private static String subjectLabel(String subject)
    {
        return subject == null ? "全部" : "internal".equals(subject) ? "厂内" : "供方";
    }

    private static String productClassLabel(Integer productClass)
    {
        var value = com.liangyu.system.enums.SfWitnessProductClass.fromCode(productClass);
        return value == null ? "全部" : value.getLabel();
    }

    /** 分母为0显示“—”，与页面一致，不输出0%。 */
    private static String rate(Counts counts)
    {
        return counts.passRate() == null ? "—" : String.format("%.1f%%", counts.passRate() * 100);
    }

    private static String split(Counts internal, Counts supplier)
    {
        return "厂内 " + (internal == null ? "—" : internal.witnessCount()) + " / 供方 "
                + (supplier == null ? "—" : supplier.witnessCount());
    }

    private static String dash(Long value)
    {
        return value == null ? "—" : String.valueOf(value);
    }

    private static String nvl(String value)
    {
        return value == null || value.isBlank() ? "—" : value;
    }

    /** 简单流式排版：自上而下写入，空间不足自动换页，最后统一补页脚“第x/共y页”。 */
    private static final class Writer
    {
        private final PDDocument document;
        private final PDType0Font font;
        private final Map<Integer, Boolean> glyphs = new HashMap<>();
        private PDPageContentStream stream;
        private float y;

        Writer(PDDocument document, PDType0Font font) throws IOException
        {
            this.document = document;
            this.font = font;
            newPage();
        }

        private float width()
        {
            return PDRectangle.A4.getWidth() - MARGIN * 2;
        }

        private void newPage() throws IOException
        {
            if (stream != null) stream.close();
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            stream = new PDPageContentStream(document, page);
            y = PDRectangle.A4.getHeight() - MARGIN;
        }

        private void ensure(float height) throws IOException
        {
            if (y - height < MARGIN + FOOTER_HEIGHT) newPage();
        }

        void gap(float height)
        {
            y -= height;
        }

        void heading(String value) throws IOException
        {
            heading(value, 36);
        }

        /** following 为标题后紧随内容的最小高度，避免标题孤零零留在页尾而内容落到下一页。 */
        void heading(String value, float following) throws IOException
        {
            ensure(30 + following);
            gap(6);
            stream.setNonStrokingColor(INTERNAL);
            stream.addRect(MARGIN, y - 13, 3, 14);
            stream.fill();
            draw(value, MARGIN + 9, y - 12, 13, TEXT);
            gap(24);
        }

        void text(String value, float size, Color color) throws IOException
        {
            ensure(size + 4);
            draw(fit(value, size, width()), MARGIN, y - size, size, color);
            gap(size + 4);
        }

        /** 表头每页重复；单元格超宽时截断加省略号，保持行高一致便于阅读。 */
        void table(String[] header, float[] widths, List<String[]> rows) throws IOException
        {
            float rowHeight = 18;
            ensure(rowHeight * Math.min(rows.size() + 1, 3));
            row(header, widths, rowHeight, true);
            for (String[] row : rows)
            {
                if (y - rowHeight < MARGIN + FOOTER_HEIGHT)
                {
                    newPage();
                    row(header, widths, rowHeight, true);
                }
                row(row, widths, rowHeight, false);
            }
            gap(12);
        }

        private void row(String[] cells, float[] widths, float height, boolean header) throws IOException
        {
            float x = MARGIN;
            float total = 0;
            for (float value : widths) total += value;
            if (header)
            {
                stream.setNonStrokingColor(HEADER_FILL);
                stream.addRect(MARGIN, y - height, total, height);
                stream.fill();
            }
            for (int i = 0; i < widths.length; i++)
            {
                String value = i < cells.length && cells[i] != null ? cells[i] : "";
                draw(fit(value, 9, widths[i] - 8), x + 4, y - height + 5.5f, 9, header ? MUTED : TEXT);
                x += widths[i];
            }
            stream.setStrokingColor(RULE);
            stream.setLineWidth(0.6f);
            stream.moveTo(MARGIN, y - height);
            stream.lineTo(MARGIN + total, y - height);
            stream.stroke();
            gap(height);
        }

        /**
         * 12个月分组柱：厂内、供方并排，柱间留2pt空隙；柱顶直接标数值，配合图例与下方表格，
         * 颜色不是唯一的识别手段（供方青色对白底对比度不足3:1，按可视化规范以数值标签补偿）。
         */
        void barChart(List<MonthCount> trend, boolean showInternal, boolean showSupplier) throws IOException
        {
            float height = 150;
            ensure(height + 50);
            float top = y - 16;
            float bottom = top - height;
            long max = 1;
            for (MonthCount month : trend) max = Math.max(max, Math.max(month.internal(), month.supplier()));
            float slot = width() / 12;
            float bar = Math.min(12, (slot - 10) / 2);
            legend(MARGIN, y - 10, INTERNAL, "厂内", showInternal);
            legend(MARGIN + 60, y - 10, SUPPLIER, "供方", showSupplier);
            stream.setStrokingColor(RULE);
            stream.setLineWidth(0.6f);
            stream.moveTo(MARGIN, bottom);
            stream.lineTo(MARGIN + width(), bottom);
            stream.stroke();
            for (MonthCount month : trend)
            {
                float center = MARGIN + slot * (month.month() - 1) + slot / 2;
                if (showInternal) bar(center - bar - 1, bottom, bar, month.internal(), max, height - 14, INTERNAL);
                if (showSupplier) bar(center + 1, bottom, bar, month.supplier(), max, height - 14, SUPPLIER);
                String label = month.month() + "月";
                draw(label, center - font.getStringWidth(label) / 1000 * 8 / 2, bottom - 12, 8, MUTED);
            }
            y = bottom - 22;
        }

        private void bar(float x, float bottom, float width, long value, long max, float height, Color color)
                throws IOException
        {
            float h = value == 0 ? 0 : Math.max(1.5f, height * value / max);
            if (h > 0)
            {
                stream.setNonStrokingColor(color);
                stream.addRect(x, bottom, width, h);
                stream.fill();
            }
            if (value > 0)
            {
                String label = String.valueOf(value);
                float size = 7;
                draw(label, x + width / 2 - font.getStringWidth(label) / 1000 * size / 2, bottom + h + 2, size, MUTED);
            }
        }

        private void legend(float x, float baseline, Color color, String label, boolean shown) throws IOException
        {
            stream.setNonStrokingColor(color);
            stream.addRect(x, baseline, 8, 8);
            stream.fill();
            draw(label + (shown ? "" : "（未纳入）"), x + 12, baseline, 9, MUTED);
        }

        private void draw(String value, float x, float baseline, float size, Color color) throws IOException
        {
            stream.beginText();
            stream.setFont(font, size);
            stream.setNonStrokingColor(color);
            stream.newLineAtOffset(x, baseline);
            stream.showText(safe(value));
            stream.endText();
        }

        /** 子集字体之外的罕见字符替换为“□”，不因单个字符让整份月报导出失败。 */
        private String safe(String value)
        {
            StringBuilder builder = new StringBuilder();
            value.codePoints().forEach(code -> {
                boolean ok = glyphs.computeIfAbsent(code, ignored -> {
                    try
                    {
                        font.encode(new String(Character.toChars(code)));
                        return true;
                    }
                    catch (IOException | IllegalArgumentException exception)
                    {
                        return false;
                    }
                });
                if (ok) builder.appendCodePoint(code);
                else if (!Character.isISOControl(code)) builder.append('□');
            });
            return builder.toString();
        }

        private String fit(String value, float size, float max) throws IOException
        {
            String text = safe(value);
            if (font.getStringWidth(text) / 1000 * size <= max) return text;
            String ellipsis = "…";
            int end = text.length();
            while (end > 0 && font.getStringWidth(text.substring(0, end) + ellipsis) / 1000 * size > max) end--;
            return text.substring(0, end) + ellipsis;
        }

        /** 所有页写完后补统一页脚，需要总页数所以放在最后。 */
        void finish() throws IOException
        {
            stream.close();
            int total = document.getNumberOfPages();
            for (int i = 0; i < total; i++)
            {
                try (PDPageContentStream footer = new PDPageContentStream(document, document.getPage(i),
                        PDPageContentStream.AppendMode.APPEND, true))
                {
                    stream = footer;
                    String left = "见证量按通知实际执行日期归月；一次通过率不含越点。数据来源：见证计划/通知、工作联系单、RCA。";
                    draw(fit(left, 7.5f, width() - 70), MARGIN, MARGIN - 4, 7.5f, MUTED);
                    String right = "第 " + (i + 1) + " / " + total + " 页";
                    draw(right, MARGIN + width() - font.getStringWidth(right) / 1000 * 7.5f, MARGIN - 4, 7.5f, MUTED);
                }
            }
        }
    }
}
