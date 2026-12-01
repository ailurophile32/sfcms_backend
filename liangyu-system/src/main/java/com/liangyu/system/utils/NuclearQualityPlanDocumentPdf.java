package com.liangyu.system.utils;

import com.liangyu.common.exception.ServiceException;
import java.awt.Color;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.poi.xwpf.usermodel.*;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTP;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTbl;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTStyles;
import org.springframework.core.io.ClassPathResource;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/** 核电质量计划的独立 PDF 排版；读取已填充文档，保留原件正文，不调用 Office 或系统字体。 */
public final class NuclearQualityPlanDocumentPdf
{
    private static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final float MARGIN = 34, BOTTOM = 38, PADDING = 3;
    private static final java.util.regex.Pattern LATIN_WORD=java.util.regex.Pattern.compile("[A-Za-z0-9][A-Za-z0-9./_-]*");
    private static final List<String> HEADINGS = List.of("质量计划编制实施说明", "编制目的", "编制依据", "适用范围",
            "管理部门", "实施要求", "见证要求", "版次说明", "更改记录", "升版记录", "质量计划表格", "质量计划明细表", "工艺流程图", "制造流程图");

    private NuclearQualityPlanDocumentPdf() { }

    /** 从完整 DOCX 中读取实际段落、表格和图片，返回可搜索且内嵌中文字体的 PDF；输入只读。 */
    public static byte[] generate(byte[] word) throws Exception
    {
        try (var source = new XWPFDocument(new ByteArrayInputStream(word)); var pdf = new PDDocument();
                var font = new ClassPathResource("fonts/SfjzDocumentSans-Regular.ttf").getInputStream();
                var serif = new ClassPathResource("fonts/SfjzDocumentSerif-Regular.ttf").getInputStream();
                var latin = new ClassPathResource("fonts/Tinos-Regular.ttf").getInputStream())
        {
            Renderer renderer = new Renderer(source, pdf, PDType0Font.load(pdf, font, true), PDType0Font.load(pdf, serif, true),PDType0Font.load(pdf,latin,true));
            renderer.render();
            var output = new ByteArrayOutputStream();
            pdf.save(output);
            return output.toByteArray();
        }
    }

    /** 排版对象仅属于本次请求；PDF 字体、图片与流均不能跨文档或跨线程共享。 */
    private static final class Renderer
    {
        private final XWPFDocument source;
        private final PDDocument pdf;
        private final PDType0Font font;
        private final PDType0Font serif;
        private final PDType0Font latin;
        private final Map<PDType0Font, Map<Integer, Float>> glyphWidths = new HashMap<>();
        private final Map<String, PDImageXObject> images = new HashMap<>();
        private final Map<String, PDPage> contents = new LinkedHashMap<>();
        private PDRectangle size = PDRectangle.A4;
        private PDPage page, cover;
        private PDPageContentStream stream;
        private float y, contentTop, pendingSpace;
        private boolean used;
        private boolean afterFloatingTable;
        private float left=MARGIN, right=MARGIN, top=MARGIN, bottom=BOTTOM;
        private PageFormat format, contentsFormat;
        private int sectionIndex=-1;
        private final Map<PDPage, PageFormat> pageFormats=new LinkedHashMap<>();
        private final Map<String, String> contentsLabels=new LinkedHashMap<>();
        private Element defaultRun, defaultParagraph;
        private String normalStyle;
        private final Map<String,int[]> numberCounters=new HashMap<>();
        private final Map<XWPFParagraph,String> paragraphNumbers=new java.util.IdentityHashMap<>();
        private final Map<XWPFFooter,FooterLayout> footerLayouts=new java.util.IdentityHashMap<>();
        private XWPFParagraph contentsTitle;
        private float contentsLeading,contentsPrelude,contentsStep=22;
        private boolean contentsRead;

        private Renderer(XWPFDocument source, PDDocument pdf, PDType0Font font, PDType0Font serif, PDType0Font latin) throws Exception
        {
            this.source = source; this.pdf = pdf; this.font = font; this.serif=serif; this.latin=latin;
            if (source.getStyles()!=null)
            {
                try (var input=source.getStyles().getPackagePart().getInputStream())
                {
                    Node root=CTStyles.Factory.parse(input).getDomNode();
                    Element styleRoot=root instanceof Element e ? e : (Element)root.getFirstChild();
                    Element defaults=child(styleRoot,"docDefaults");
                    defaultRun=child(child(defaults,"rPrDefault"),"rPr");
                    defaultParagraph=child(child(defaults,"pPrDefault"),"pPr");
                    for (Node node=styleRoot.getFirstChild();node!=null;node=node.getNextSibling())
                        if (node instanceof Element style && is(style,"style") && style.getAttributeNS(W,"type").equals("paragraph")
                                && List.of("1","true").contains(style.getAttributeNS(W,"default"))) normalStyle=style.getAttributeNS(W,"styleId");
                }
            }
        }

        private void render() throws Exception
        {
            var elements = source.getBodyElements();
            var controls = new ArrayList<Element>();
            for (Node child = source.getDocument().getBody().getDomNode().getFirstChild(); child != null; child = child.getNextSibling())
                if (is(child, "sdt")) controls.add((Element)child);
            boolean originalContents = false;
            try
            {
                for (int i = 0; i < elements.size(); i++)
                {
                    IBodyElement element = elements.get(i);
                    useSection(elements,i);
                    if (element instanceof XWPFSDT control)
                    {
                        Element xml = controls.remove(0);
                        if (isContents(xml)) { originalContents = true; contentsFormat=format; readContentsLabels(xml); contentsRead=true; continue; }
                        // 内容控件可能包含原件正文与图片，不把所有 SDT 都当成目录丢弃。
                        renderControl(xml);
                    }
                    else if (element instanceof XWPFParagraph paragraph)
                    {
                        String text = clean(paragraph.getText()).strip();
                        if (text.replaceAll("\\s", "").matches("(?:质量计划)?目录"))
                        {
                            originalContents=true; contentsFormat=format; contentsTitle=paragraph;
                            contentsLeading=pendingSpace; pendingSpace=0; contentsRead=false; continue;
                        }
                        if (originalContents && !contentsRead && text.isBlank() && section(paragraph)==null)
                            contentsPrelude+=blankHeight((Element)paragraph.getCTP().getDomNode());
                        if (!originalContents) paragraph(paragraph, false);
                        if (section(paragraph) != null)
                        {
                            if (cover == null && pdf.getNumberOfPages() > 0) cover = pdf.getPage(pdf.getNumberOfPages()-1);
                            finishPage(); originalContents = false;
                        }
                    }
                    else if (element instanceof XWPFTable table) table(table);
                }
                if (pdf.getNumberOfPages() == 0) ensurePage();
                finishPage();
                addContents();
                addPageNumbers();
            }
            finally { if (stream != null) stream.close(); }
        }

        private void renderControl(Element control) throws Exception
        {
            Element content = child(control, "sdtContent");
            if (content == null) return;
            for (Node node = content.getFirstChild(); node != null; node = node.getNextSibling())
            {
                if (is(node, "p")) paragraph(new XWPFParagraph(CTP.Factory.parse(node), source), false);
                else if (is(node, "tbl")) table(new XWPFTable(CTTbl.Factory.parse(node), source));
                else if (is(node, "sdt")) renderControl((Element)node);
            }
        }

        /** Word 分节属性属于边界前的正文；按节继承页眉页脚，不把各节页眉拼到同一页。 */
        private void useSection(List<IBodyElement> elements, int start) throws IOException
        {
            Element properties = null; int boundary=elements.size();
            for (int i = start; i < elements.size(); i++)
                if (elements.get(i) instanceof XWPFParagraph paragraph && section(paragraph) != null)
                { properties = section(paragraph); boundary=i; break; }
            if (boundary==sectionIndex) return;
            if (properties == null && source.getDocument().getBody().isSetSectPr())
                properties = (Element)source.getDocument().getBody().getSectPr().getDomNode();
            Element pageSize = child(properties, "pgSz");
            Element margins=child(properties,"pgMar");
            if (used) finishPage();
            size=pageSize==null ? PDRectangle.A4 : new PDRectangle(number(pageSize,"w",11906)/20,number(pageSize,"h",16838)/20);
            left=number(margins,"left",MARGIN*20)/20; right=number(margins,"right",MARGIN*20)/20;
            top=number(margins,"top",MARGIN*20)/20; bottom=number(margins,"bottom",BOTTOM*20)/20;
            XWPFHeader header=format==null ? null : format.header;
            XWPFFooter footer=format==null ? null : format.footer;
            XWPFFooter firstFooter=format==null ? null : format.firstFooter;
            if (properties!=null) for (Node node=properties.getFirstChild();node!=null;node=node.getNextSibling())
            {
                if (!(node instanceof Element element)) continue;
                if (!is(element,"headerReference") && !is(element,"footerReference")) continue;
                String type=element.getAttributeNS(W,"type");
                var part=source.getRelationById(element.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships","id"));
                if (type.equals("first") && part instanceof XWPFFooter value) firstFooter=value;
                if (!type.isEmpty() && !type.equals("default")) continue;
                if (part instanceof XWPFHeader value) header=value;
                if (part instanceof XWPFFooter value) footer=value;
            }
            Element numbering=child(properties,"pgNumType");
            Element titlePage=child(properties,"titlePg");
            format=new PageFormat(boundary,size,left,right,top,bottom,number(margins,"header",400)/20,number(margins,"footer",400)/20,
                    header,footer,(int)number(numbering,"start",-1),numbering==null ? "decimal" : numbering.getAttributeNS(W,"fmt"),
                    pageSize!=null || margins!=null,number(child(properties,"docGrid"),"linePitch",0)/20,firstFooter,
                    titlePage!=null && !List.of("0","false","off").contains(titlePage.getAttributeNS(W,"val")));
            sectionIndex=boundary;
        }

        private float bodyWidth() { return size.getWidth()-left-right; }

        private void ensurePage() throws Exception
        {
            if (stream != null) return;
            page = new PDPage(size); pdf.addPage(page);
            pageFormats.put(page,format);
            stream = new PDPageContentStream(pdf, page);
            stream.setLineWidth(.4f);
            y = size.getHeight() - top; used = false;
            drawHeader();
            contentTop=y;
            y-=pendingSpace; pendingSpace=0;
        }

        private void drawHeader() throws Exception
        {
            if (format==null || format.header==null) return;
            float imageHeight=0, headerTop=size.getHeight()-format.headerDistance;
            for (XWPFParagraph paragraph : format.header.getParagraphs())
            {
                for (Piece piece : pieces(paragraph,bodyWidth(),7)) if (piece.image!=null)
                { draw(piece,left,headerTop,bodyWidth()); imageHeight=Math.max(imageHeight,piece.height-4); }
                String label=withoutPageFields(paragraph);
                if (!label.isBlank()) text(label,size.getWidth()-right-textWidth(label,7,serif),headerTop-Math.max(7,imageHeight),7,serif,false);
            }
            if (imageHeight>0)
            {
                stream.moveTo(left,headerTop-imageHeight-4); stream.lineTo(size.getWidth()-right,headerTop-imageHeight-4); stream.stroke();
            }
        }

        private void finishPage() throws IOException
        { if (stream != null) stream.close(); stream = null; used = false; pendingSpace=0; }

        private List<Element> styleLayers(XWPFParagraph paragraph, String property)
        {
            List<Element> layers=new ArrayList<>();
            Element direct=child((Element)paragraph.getCTP().getDomNode(),"pPr");
            if (property.equals("pPr") && direct!=null) layers.add(direct);
            String id=paragraph.getStyle()==null ? normalStyle : paragraph.getStyle();
            appendStyle(layers,id,property);
            Element defaults=property.equals("pPr") ? defaultParagraph : defaultRun;
            if (defaults!=null) layers.add(defaults);
            return layers;
        }

        /** 按直接格式、样式 basedOn、文档默认值逐级查找，不能把样式继承丢成统一字号。 */
        private void appendStyle(List<Element> layers, String id, String property)
        {
            var visited=new java.util.HashSet<String>();
            while (id!=null && source.getStyles()!=null && visited.add(id))
            {
                XWPFStyle style=source.getStyles().getStyle(id);
                if (style==null) break;
                Element xml=(Element)style.getCTStyle().getDomNode(), properties=child(xml,property);
                if (properties!=null) layers.add(properties);
                Element base=child(xml,"basedOn"); id=base==null ? null : base.getAttributeNS(W,"val");
            }
        }

        private TextStyle textStyle(XWPFParagraph paragraph, float fallback)
        {
            List<Element> layers=new ArrayList<>();
            // ponytail: 当前模板按段落首个文字 run 选字体；混合字号段落需要逐 run 排版后才能完全复现。
            XWPFRun selected=paragraph.getRuns().stream().filter(run -> !run.text().isBlank()).findFirst().orElse(null);
            if (selected!=null)
            {
                Element direct=child((Element)selected.getCTR().getDomNode(),"rPr");
                if (direct!=null) layers.add(direct);
                Element character=child(direct,"rStyle");
                if (character!=null) appendStyle(layers,character.getAttributeNS(W,"val"),"rPr");
            }
            else
            {
                Element mark=child(child((Element)paragraph.getCTP().getDomNode(),"pPr"),"rPr");
                if (mark!=null) layers.add(mark);
            }
            layers.addAll(styleLayers(paragraph,"rPr"));
            float size=Math.max(1,attribute(layers,"sz","val",String.valueOf(fallback*2)).isBlank() ? fallback
                    : Float.parseFloat(attribute(layers,"sz","val",String.valueOf(fallback*2)))/2);
            String family=attribute(layers,"rFonts","eastAsia",attribute(layers,"rFonts","ascii","宋体"));
            PDType0Font face=family.matches("(?i).*(?:黑|Hei|雅黑|Arial|Sans|Calibri|等线).*?" ) ? font : serif;
            Element bold=property(layers,"b");
            return new TextStyle(size,face,bold!=null && !List.of("0","false","off").contains(bold.getAttributeNS(W,"val")));
        }

        private float paragraphSpacing(List<Element> layers, String edge, float fontSize)
        {
            String lines=attribute(layers,"spacing",edge+"Lines","");
            return lines.isBlank() ? Float.parseFloat(attribute(layers,"spacing",edge,"0"))/20 : Float.parseFloat(lines)*fontSize/100;
        }

        /** 章节及条款编号来自 numbering.xml；只读取 w:t 会漏掉“2.1、5.1”等自动编号。 */
        private String numberPrefix(XWPFParagraph paragraph, List<Element> properties)
        {
            if (paragraphNumbers.containsKey(paragraph)) return paragraphNumbers.get(paragraph);
            Element number=property(properties,"numPr"), idElement=child(number,"numId");
            if (idElement==null || source.getNumbering()==null) return "";
            String id=idElement.getAttributeNS(W,"val"); if (id.equals("0")) return "";
            int depth=Math.min(8,(int)number(child(number,"ilvl"),"val",0));
            var instance=source.getNumbering().getNum(new java.math.BigInteger(id)); if (instance==null) return "";
            Element instanceXml=(Element)instance.getCTNum().getDomNode();
            var definition=source.getNumbering().getAbstractNum(new java.math.BigInteger(child(instanceXml,"abstractNumId").getAttributeNS(W,"val")));
            if (definition==null) return "";
            Element abstractXml=(Element)definition.getCTAbstractNum().getDomNode(), level=null;
            for (Node node=abstractXml.getFirstChild();node!=null;node=node.getNextSibling())
                if (is(node,"lvl") && (int)number((Element)node,"ilvl",0)==depth) { level=(Element)node; break; }
            if (level==null) return "";
            int start=(int)number(child(level,"start"),"val",1);
            for (Node node=instanceXml.getFirstChild();node!=null;node=node.getNextSibling())
                if (is(node,"lvlOverride") && (int)number((Element)node,"ilvl",0)==depth)
                    start=(int)number(child((Element)node,"startOverride"),"val",start);
            int[] counters=numberCounters.computeIfAbsent(id,ignored -> new int[9]);
            // 文档可从二级条款接续另一编号实例；父级初值必须取该定义的 start，不能一律补成 1。
            for (int parent=0;parent<depth;parent++) if (counters[parent]==0)
            {
                int initial=1;
                for (Node node=abstractXml.getFirstChild();node!=null;node=node.getNextSibling())
                    if (is(node,"lvl") && (int)number((Element)node,"ilvl",0)==parent)
                        initial=(int)number(child((Element)node,"start"),"val",1);
                for (Node node=instanceXml.getFirstChild();node!=null;node=node.getNextSibling())
                    if (is(node,"lvlOverride") && (int)number((Element)node,"ilvl",0)==parent)
                        initial=(int)number(child((Element)node,"startOverride"),"val",initial);
                counters[parent]=initial;
            }
            counters[depth]=counters[depth]==0 ? start : counters[depth]+1;
            java.util.Arrays.fill(counters,depth+1,counters.length,0);
            Element label=child(level,"lvlText"); String value=label==null ? "%"+(depth+1) : label.getAttributeNS(W,"val");
            for (int i=0;i<=depth;i++) value=value.replace("%"+(i+1),String.valueOf(counters[i]==0 ? 1 : counters[i]));
            value=clean(value).strip()+" "; paragraphNumbers.put(paragraph,value); return value;
        }

        private void paragraph(XWPFParagraph paragraph, boolean cell) throws Exception
        {
            boolean empty=paragraphText(paragraph).strip().isEmpty() && paragraph.getRuns().stream().allMatch(run -> run.getEmbeddedPictures().isEmpty());
            // 浮动表后的空锚点不占用表格下方正文高度；否则内部编号会被额外推出一行。
            if (afterFloatingTable && empty) return;
            afterFloatingTable=false;
            // 先暂存页首空段落的高度，遇后续显式分页时丢弃，避免制造只有页眉的空页。
            if (!used && empty)
            { for (Piece piece : pieces(paragraph,bodyWidth(),10.5f)) pendingSpace+=piece.height; return; }
            if (paragraph.isPageBreak()) { if (used) finishPage(); pendingSpace=0; }
            String title = clean(paragraph.getText()).strip();
            boolean heading = HEADINGS.contains(title);
            List<Piece> pieces = pieces(paragraph, bodyWidth(), cell ? 9 : heading ? 13 : 10.5f);
            if (pieces.isEmpty()) return;
            ensurePage();
            // 标题与至少两行正文放在同页，避免长内容恰好挤出孤立标题。
            if (heading && y-bottom < 60) { finishPage(); ensurePage(); }
            if (heading) contents.putIfAbsent(title, page);
            for (Piece piece : pieces)
            {
                if (piece.text.equals("\f")) { if (used) finishPage(); continue; }
                ensurePage();
                if (piece.image!=null && piece.height>contentTop-bottom)
                {
                    float factor=(contentTop-bottom-4)/(piece.height-4);
                    piece=new Piece("",piece.image,piece.width*factor,contentTop-bottom,0,piece.align);
                }
                if (y-piece.height < bottom) { finishPage(); ensurePage(); }
                draw(piece, left, y, bodyWidth());
                y -= piece.height; used = true;
            }
        }

        private List<Piece> pieces(XWPFParagraph paragraph, float width, float defaultSize) throws Exception
        {
            List<Piece> result = new ArrayList<>();
            String rawText=paragraphText(paragraph), text = clean(rawText);
            TextStyle style=textStyle(paragraph,defaultSize);
            float fontSize=style.size;
            List<Element> properties=styleLayers(paragraph,"pPr");
            text=numberPrefix(paragraph,properties)+text;
            String alignment=attribute(properties,"jc","val","left");
            int align=alignment.equals("center") ? 1 : alignment.equals("right") ? 2 : List.of("both","distribute").contains(alignment) ? 3 : 0;
            if (rawText.startsWith("\t"))
            {
                Element tabs=property(properties,"tabs");
                if (tabs!=null) for (Node node=tabs.getFirstChild();node!=null;node=node.getNextSibling())
                    if (is(node,"tab") && ((Element)node).getAttributeNS(W,"val").equals("center")) { align=1; break; }
            }
            float before=paragraphSpacing(properties,"before",fontSize), after=paragraphSpacing(properties,"after",fontSize);
            float paragraphLeft=Float.parseFloat(attribute(properties,"ind","left","0"))/20;
            float paragraphRight=Float.parseFloat(attribute(properties,"ind","right","0"))/20;
            float first=Float.parseFloat(attribute(properties,"ind","firstLine","0"))/20;
            float hanging=Float.parseFloat(attribute(properties,"ind","hanging","0"))/20;
            if (paragraphLeft>0) first-=hanging;
            String lineRule=attribute(properties,"spacing","lineRule","auto");
            float spacing=Float.parseFloat(attribute(properties,"spacing","line",lineRule.equals("auto") ? "240" : String.valueOf(fontSize*24)));
            float lineHeight=lineRule.equals("auto") ? fontSize*1.3f*spacing/240 : Math.max(fontSize,spacing/20);
            if (before>0) result.add(new Piece("",null,0,before,0,0));
            List<String> lines=wrap(text,Math.max(1,width-paragraphLeft-paragraphRight-first),fontSize,style.face,
                    Math.max(1,width-paragraphLeft-paragraphRight));
            boolean empty=text.isEmpty() && paragraph.getRuns().stream().allMatch(run -> run.getEmbeddedPictures().isEmpty());
            if (empty)
            {
                if (!(paragraph.getBody() instanceof XWPFTableCell) && format!=null) lineHeight=Math.max(lineHeight,format.grid);
                lines=List.of("");
            }
            for (int i=0;i<lines.size();i++)
                result.add(new Piece(lines.get(i),null,0,lineHeight,fontSize,align==3 && i==lines.size()-1 ? 0 : align,
                        style.face,style.bold,paragraphLeft+(i==0 ? first : 0)));
            for (XWPFRun run : paragraph.getRuns()) for (XWPFPicture picture : run.getEmbeddedPictures())
            {
                XWPFPictureData data = picture.getPictureData();
                if (data == null) throw new ServiceException("PDF图片内容缺失，请检查文档原件");
                PDImageXObject image = images.get(data.getPackagePart().getPartName().getName());
                if (image == null)
                {
                    BufferedImage bitmap = ImageIO.read(new ByteArrayInputStream(data.getData()));
                    if (bitmap == null) bitmap = metafile(data.getData(), data.getPictureType());
                    if (bitmap == null) throw new ServiceException("PDF暂不支持文档中的图片格式：" + data.suggestFileExtension());
                    image = LosslessFactory.createFromImage(pdf, bitmap);
                    images.put(data.getPackagePart().getPartName().getName(), image);
                }
                float requestedWidth = image.getWidth(), requestedHeight = image.getHeight();
                Element pictureProperties = child((Element)picture.getCTPicture().getDomNode(), "spPr", "http://schemas.openxmlformats.org/drawingml/2006/picture");
                if (pictureProperties != null)
                {
                    var extents = pictureProperties.getElementsByTagNameNS("http://schemas.openxmlformats.org/drawingml/2006/main", "ext");
                    if (extents.getLength() > 0)
                    {
                        Element extent = (Element)extents.item(0);
                        requestedWidth = Math.max(1, Float.parseFloat(extent.getAttribute("cx"))/12700);
                        requestedHeight = Math.max(1, Float.parseFloat(extent.getAttribute("cy"))/12700);
                    }
                }
                var displayExtents=((Element)run.getCTR().getDomNode()).getElementsByTagNameNS(
                        "http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing","extent");
                if (run.getEmbeddedPictures().size()==1 && displayExtents.getLength()>0)
                {
                    Element extent=(Element)displayExtents.item(0);
                    requestedWidth=Float.parseFloat(extent.getAttribute("cx"))/12700;
                    requestedHeight=Float.parseFloat(extent.getAttribute("cy"))/12700;
                }
                float factor = Math.min(1, Math.min(width/requestedWidth, (size.getHeight()-top-bottom-30)/requestedHeight));
                result.add(new Piece("", image, requestedWidth*factor, requestedHeight*factor+4, 0, align));
            }
            if (after>0) result.add(new Piece("",null,0,after,0,0));
            return result;
        }

        private void table(XWPFTable table) throws Exception
        {
            ensurePage();
            float availableWidth = bodyWidth();
            Element tableProperties=child((Element)table.getCTTbl().getDomNode(),"tblPr");
            Element tableWidth=child(tableProperties,"tblW");
            float declared=number(tableWidth,"w",0);
            if (declared>0)
                availableWidth=tableWidth.getAttributeNS(W,"type").equals("pct") ? bodyWidth()*declared/5000 : declared/20;
            if (availableWidth>size.getWidth()) availableWidth=bodyWidth();
            float tableX=left+number(child(tableProperties,"tblInd"),"w",0)/20;
            String tableAlignment=child(tableProperties,"jc")==null ? "left" : child(tableProperties,"jc").getAttributeNS(W,"val");
            if (tableAlignment.equals("center")) tableX=left+(bodyWidth()-availableWidth)/2;
            else if (tableAlignment.equals("right")) tableX=left+bodyWidth()-availableWidth;
            Element floating=child(tableProperties,"tblpPr");
            if (floating!=null)
            {
                // 模板封面使用距页边距的浮动坐标，不能仅按前置空段落推算表格起点。
                String anchor=floating.getAttributeNS(W,"horzAnchor");
                if (floating.getAttributeNS(W,"tblpXSpec").equals("center"))
                    tableX=anchor.equals("page") ? (size.getWidth()-availableWidth)/2 : left+(bodyWidth()-availableWidth)/2;
                else if (floating.hasAttributeNS(W,"tblpX")) tableX=(anchor.equals("page") ? 0 : left)+number(floating,"tblpX",0)/20;
                if (floating.hasAttributeNS(W,"tblpY"))
                {
                    float anchorTop=floating.getAttributeNS(W,"vertAnchor").equals("page") ? size.getHeight() : size.getHeight()-top;
                    y=Math.min(y,anchorTop-number(floating,"tblpY",0)/20);
                }
            }
            List<Float> grid = new ArrayList<>();
            Element gridElement = child((Element)table.getCTTbl().getDomNode(), "tblGrid");
            if (gridElement != null) for (Node node = gridElement.getFirstChild(); node != null; node=node.getNextSibling())
                if (is(node, "gridCol")) grid.add(Math.max(1, number((Element)node,"w",100)));
            if (grid.isEmpty())
            {
                int columns = table.getRows().stream().mapToInt(row -> row.getTableCells().stream().mapToInt(NuclearQualityPlanDocumentPdf::span).sum()).max().orElse(1);
                for (int i=0; i<columns; i++) grid.add(1f);
            }
            float total = grid.stream().reduce(0f,Float::sum);
            List<Row> rows = new ArrayList<>();
            Map<Integer,Cell> merges=new HashMap<>();
            for (XWPFTableRow row : table.getRows())
            {
                List<Cell> cells = new ArrayList<>(); int column=0; float x=tableX;
                Map<Integer,Cell> nextMerges=new HashMap<>();
                Element rowProperties = child((Element)row.getCtRow().getDomNode(),"trPr");
                Element before = child(rowProperties,"gridBefore");
                if (before != null) column=(int)number(before,"val",0);
                for (int c=0;c<column && c<grid.size();c++) x+=availableWidth*grid.get(c)/total;
                for (XWPFTableCell cell : row.getTableCells())
                {
                    int start=column, end = column+span(cell); float width=0;
                    if (end>grid.size()) throw new ServiceException("PDF表格列结构不完整，请检查文档原件");
                    for (;column<end;column++) width+=availableWidth*grid.get(column)/total;
                    List<Piece> content = new ArrayList<>();
                    Element cellProperties=child((Element)cell.getCTTc().getDomNode(),"tcPr");
                    Cell box=new Cell(x,width,content,start,end,cellProperties,tableProperties,rows.size(),table.getNumberOfRows(),grid.size());
                    Element merge=child(cellProperties,"vMerge");
                    if (merge!=null)
                    {
                        Cell parent=merges.get(start);
                        if (!merge.getAttributeNS(W,"val").equals("restart") && parent!=null && parent.end==end)
                        { box.master=parent; parent.rowSpan++; nextMerges.put(start,parent); }
                        else nextMerges.put(start,box);
                    }
                    if (box.master==null) appendCell(cell,Math.max(1,width-box.padLeft-box.padRight),content);
                    cells.add(box); x+=width;
                }
                Element height = child(rowProperties,"trHeight");
                rows.add(new Row(cells,Math.max(0,number(height,"val",0)/20)));
                merges=nextMerges;
            }
            for (Row row : rows) row.computeHeight();
            for (int index=0;index<rows.size();index++) for (Cell cell : rows.get(index).cells)
                if (cell.master==null && cell.rowSpan>1)
                {
                    float height=groupHeight(rows,index,Math.min(rows.size(),index+cell.rowSpan));
                    if (cell.contentHeight()>height) rows.get(Math.min(rows.size(),index+cell.rowSpan)-1).measured+=cell.contentHeight()-height;
                }
            int headers = headers(table);
            String title = tableTitle(table);
            List<Row> repeated = rows.subList(0,Math.min(headers,rows.size()));
            float headerHeight = (float)repeated.stream().mapToDouble(Row::height).sum();
            if (headerHeight>contentTop-bottom-40)
                throw new ServiceException("PDF表头超过单页高度，请检查文档原件");
            // 单元格中的整张图片不可拆分，按扣除重复表头后的可用高度缩放，避免翻页后仍放不下。
            float imageLimit=contentTop-bottom-headerHeight-12;
            for (int index=headers;index<rows.size();index++) for (Cell cell : rows.get(index).cells)
                for (int i=0;i<cell.pieces.size();i++)
                {
                    Piece piece=cell.pieces.get(i);
                    if (piece.image!=null && piece.height>imageLimit)
                    {
                        float factor=(imageLimit-4)/(piece.height-4);
                        cell.pieces.set(i,new Piece("",piece.image,piece.width*factor,imageLimit,0,piece.align));
                    }
                }
            // 首个表头和首条数据一起换页，不能只在上一页留下半个表头。
            if (used && headers>0 && y-bottom<headerHeight+30) { finishPage(); ensurePage(); }
            if (!title.isBlank()) contents.putIfAbsent(title,page);
            for (int index=0;index<rows.size();)
            {
                int end=index+1;
                for (int rowIndex=index;rowIndex<end;rowIndex++) for (Cell cell : rows.get(rowIndex).cells)
                    if (cell.master==null) end=Math.min(rows.size(),Math.max(end,rowIndex+cell.rowSpan));
                float height=groupHeight(rows,index,end), pageCapacity=contentTop-bottom-(index>=headers ? headerHeight : 0);
                if (height<=pageCapacity)
                {
                    if (height>y-bottom) newTablePage(index>=headers ? repeated : List.of());
                    drawGroup(rows,index,end); index=end; continue;
                }
                Row row=rows.get(index);
                if (row.height()<=contentTop-bottom-headerHeight && row.height()>y-bottom && used)
                { newTablePage(index>=headers ? repeated : List.of()); }
                int[] cursors=new int[row.cells.size()]; boolean first=true, stalled=false;
                // 每个单元格独立记录已输出位置；超长行跨页续写，不能整行裁切或重复输出前半段。
                do
                {
                    float remaining=remainingHeight(row,cursors);
                    float fragmentHeight=Math.max(first ? row.minimum : 0,remaining+PADDING*2);
                    float capacity=y-bottom;
                    if (capacity<20) { newTablePage(index>=headers ? repeated : List.of()); capacity=y-bottom; }
                    float fragment=Math.min(fragmentHeight,capacity);
                    boolean consumed=drawRow(row,cursors,fragment);
                    if (!consumed && remaining>0)
                    {
                        if (stalled) throw new ServiceException("PDF表格中的内容超过单页可用区域，请检查文档原件");
                        stalled=true; newTablePage(index>=headers ? repeated : List.of()); continue;
                    }
                    stalled=false;
                    y-=fragment; used=true; first=false;
                    if (remainingHeight(row,cursors)>0) newTablePage(index>=headers ? repeated : List.of());
                } while (remainingHeight(row,cursors)>0);
                index++;
            }
            afterFloatingTable=floating!=null;
        }

        private float groupHeight(List<Row> rows, int start, int end)
        { float height=0; for (int i=start;i<end;i++) height+=rows.get(i).height(); return height; }

        /** 纵向合并的行组整体排版；跨行单元格只画一个边框，正文按原垂直对齐放入。 */
        private void drawGroup(List<Row> rows, int start, int end) throws IOException
        {
            float top=y;
            for (int index=start;index<end;index++)
            {
                Row row=rows.get(index);
                for (Cell cell : row.cells) if (cell.master==null)
                {
                    float height=groupHeight(rows,index,Math.min(end,index+cell.rowSpan));
                    drawCellBorder(cell,top,height);
                    float extra=Math.max(0,height-cell.contentHeight());
                    float cursor=top-cell.padTop-(cell.valign.equals("center") ? extra/2 : cell.valign.equals("bottom") ? extra : 0);
                    for (Piece piece : cell.pieces)
                    { draw(piece,cell.x+cell.padLeft,cursor,cell.width-cell.padLeft-cell.padRight); cursor-=piece.height; }
                }
                top-=row.height();
            }
            y=top; used=true;
        }

        private void appendCell(XWPFTableCell cell, float width, List<Piece> pieces) throws Exception
        {
            for (IBodyElement element : cell.getBodyElements())
            {
                if (element instanceof XWPFParagraph paragraph) pieces.addAll(pieces(paragraph,width,9));
                else if (element instanceof XWPFTable nested)
                {
                    // 嵌套表按行展开内容，避免原件中的备注或签批子表被忽略。
                    for (XWPFTableRow row : nested.getRows()) for (XWPFTableCell nestedCell : row.getTableCells()) appendCell(nestedCell,width,pieces);
                }
                else if (element instanceof XWPFSDT control)
                    for (String line : wrap(clean(control.getContent().getText()),width,9)) pieces.add(new Piece(line,null,0,13.05f,9,0));
            }
        }

        private void newTablePage(List<Row> headers) throws Exception
        {
            finishPage(); ensurePage();
            drawGroup(headers,0,headers.size());
        }

        private float remainingHeight(Row row, int[] cursors)
        {
            float maximum=0;
            for (int i=0;i<row.cells.size();i++)
            {
                float height=0; List<Piece> pieces=row.cells.get(i).pieces;
                for (int j=cursors[i];j<pieces.size();j++) height+=pieces.get(j).height;
                Cell cell=row.cells.get(i);
                maximum=Math.max(maximum,height>0 ? height+cell.padTop+cell.padBottom : 0);
            }
            return maximum;
        }

        private boolean drawRow(Row row, int[] cursors, float height) throws IOException
        {
            boolean consumed=false;
            for (int i=0;i<row.cells.size();i++)
            {
                Cell cell=row.cells.get(i); if (cell.master!=null) continue;
                float top=y-cell.padTop;
                drawCellBorder(cell,y,height);
                while (cursors[i]<cell.pieces.size())
                {
                    Piece piece=cell.pieces.get(cursors[i]);
                    if (top-piece.height<y-height+cell.padBottom-.01f) break;
                    draw(piece,cell.x+cell.padLeft,top,cell.width-cell.padLeft-cell.padRight);
                    top-=piece.height; cursors[i]++; consumed=true;
                }
            }
            return consumed;
        }

        private void drawCellBorder(Cell cell, float top, float height) throws IOException
        {
            Element shade=child(cell.properties,"shd");
            if (shade!=null && shade.getAttributeNS(W,"fill").matches("[0-9a-fA-F]{6}"))
            {
                stream.setNonStrokingColor(new Color(Integer.parseInt(shade.getAttributeNS(W,"fill"),16)));
                stream.addRect(cell.x,top-height,cell.width,height); stream.fill(); stream.setNonStrokingColor(Color.BLACK);
            }
            for (String edge : List.of("top","right","bottom","left"))
            {
                Element border=cell.border(edge);
                if (border!=null && List.of("none","nil").contains(border.getAttributeNS(W,"val"))) continue;
                stream.setLineWidth(Math.max(.1f,number(border,"sz",4)/8));
                String color=border==null ? "" : border.getAttributeNS(W,"color");
                stream.setStrokingColor(color.matches("[0-9a-fA-F]{6}") ? new Color(Integer.parseInt(color,16)) : Color.BLACK);
                switch (edge)
                {
                    case "top" -> { stream.moveTo(cell.x,top); stream.lineTo(cell.x+cell.width,top); }
                    case "bottom" -> { stream.moveTo(cell.x,top-height); stream.lineTo(cell.x+cell.width,top-height); }
                    case "left" -> { stream.moveTo(cell.x,top); stream.lineTo(cell.x,top-height); }
                    default -> { stream.moveTo(cell.x+cell.width,top); stream.lineTo(cell.x+cell.width,top-height); }
                }
                stream.stroke();
            }
            stream.setStrokingColor(Color.BLACK); stream.setLineWidth(.4f);
        }

        private void draw(Piece piece, float x, float top, float width) throws IOException
        {
            PDType0Font face=piece.face==null ? font : piece.face;
            x+=piece.indent; width-=piece.indent;
            float actual=piece.image==null ? textWidth(piece.text,piece.size,face) : piece.width;
            if (piece.align==1) x+=Math.max(0,(width-actual)/2);
            else if (piece.align==2) x+=Math.max(0,width-actual);
            if (piece.image!=null) stream.drawImage(piece.image,x,top-piece.height+4,piece.width,piece.height-4);
            else if (!piece.text.isEmpty())
            {
                int characters=piece.text.codePointCount(0,piece.text.length());
                float spread=piece.align==3 && characters>1 ? Math.max(0,(width-actual)/(characters-1)) : 0;
                stream.setCharacterSpacing(spread);
                text(piece.text,x,top-piece.size,piece.size,face,piece.bold);
                stream.setCharacterSpacing(0);
            }
        }

        private void text(String text, float x, float baseline, float size) throws IOException
        { text(text,x,baseline,size,font,false); }

        private void text(String text, float x, float baseline, float size, PDType0Font face, boolean bold) throws IOException
        {
            stream.beginText(); stream.setFont(face,size);
            stream.setRenderingMode(bold ? org.apache.pdfbox.pdmodel.graphics.state.RenderingMode.FILL_STROKE
                    : org.apache.pdfbox.pdmodel.graphics.state.RenderingMode.FILL);
            if (bold) stream.setLineWidth(size*.018f);
            stream.newLineAtOffset(x,baseline);
            PDType0Font current=null; var segment=new StringBuilder();
            for (int offset=0;offset<text.length();)
            {
                int code=text.codePointAt(offset); offset+=Character.charCount(code);
                PDType0Font actual=face==serif && code<0x300 ? latin : face;
                if (current!=actual && !segment.isEmpty()) { stream.setFont(current,size); stream.showText(segment.toString()); segment.setLength(0); }
                segment.appendCodePoint(code); current=actual;
            }
            if (!segment.isEmpty()) { stream.setFont(current,size); stream.showText(segment.toString()); }
            stream.endText();
            stream.setLineWidth(.4f);
        }

        private List<String> wrap(String text, float width, float size) throws IOException
        { return wrap(text,width,size,font); }

        private List<String> wrap(String text, float width, float size, PDType0Font face) throws IOException
        { return wrap(text,width,size,face,width); }

        private List<String> wrap(String text, float firstWidth, float size, PDType0Font face, float followingWidth) throws IOException
        {
            List<String> lines=new ArrayList<>();
            float width=firstWidth;
            for (String paragraph : text.split("\n",-1))
            {
                StringBuilder line=new StringBuilder(); float current=0;
                for (int offset=0;offset<paragraph.length();)
                {
                    // Word 优先在西文词/编号之间换行；只有单个词本身超宽时才逐字拆分。
                    var word=LATIN_WORD.matcher(paragraph);
                    word.region(offset,paragraph.length());
                    if (word.lookingAt())
                    {
                        String token=word.group(); float tokenWidth=textWidth(token,size,face);
                        if (tokenWidth<=width+.5f)
                        {
                            if (current+tokenWidth>width+.5f && !line.isEmpty()) { lines.add(line.toString()); line.setLength(0); current=0; width=followingWidth; }
                            line.append(token); current+=tokenWidth; offset+=token.length(); continue;
                        }
                    }
                    int code=paragraph.codePointAt(offset); offset+=Character.charCount(code);
                    if (code=='\f') { if (!line.isEmpty()) lines.add(line.toString()); lines.add("\f"); line.setLength(0); current=0; continue; }
                    String character=new String(Character.toChars(code));
                    float advance=textWidth(character,size,face);
                    if (current+advance>width+.5f && !line.isEmpty()) { lines.add(line.toString()); line.setLength(0); current=0; width=followingWidth; }
                    line.append(character); current+=advance;
                }
                if (!line.isEmpty() || !text.isEmpty()) lines.add(line.toString());
            }
            return lines;
        }

        private float textWidth(String text, float size) throws IOException
        { return textWidth(text,size,font); }

        private float textWidth(String text, float size, PDType0Font face) throws IOException
        {
            float width=0;
            for (int offset=0;offset<text.length();)
            {
                int code=text.codePointAt(offset); offset+=Character.charCount(code);
                PDType0Font actual=face==serif && code<0x300 ? latin : face;
                Map<Integer,Float> widths=glyphWidths.computeIfAbsent(actual,ignored -> new HashMap<>());
                Float value=widths.get(code);
                if (value==null)
                {
                    try { value=actual.getStringWidth(new String(Character.toChars(code))); }
                    catch (IllegalArgumentException error)
                    { throw new ServiceException("PDF字体不支持字符 U+"+Integer.toHexString(code).toUpperCase()+"，请联系管理员补充字体"); }
                    widths.put(code,value);
                }
                width+=value*size/1000;
            }
            return width;
        }

        private void readContentsLabels(Element control)
        {
            var paragraphs=control.getElementsByTagNameNS(W,"p");
            for (int i=0;i<paragraphs.getLength();i++)
            {
                var texts=((Element)paragraphs.item(i)).getElementsByTagNameNS(W,"t"); var label=new StringBuilder();
                for (int j=0;j<texts.getLength();j++) label.append(nodeText(texts.item(j)));
                if (label.toString().isBlank() && contentsLabels.isEmpty())
                { contentsPrelude+=blankHeight((Element)paragraphs.item(i)); continue; }
                String title=label.toString().replaceFirst("[-\\s]*\\d+[-\\s]*$","").strip();
                // 目录缓存可能仍是旧标题；按 PAGEREF 书签取现有正文标题，避免改名后漏掉目录项。
                var instructions=((Element)paragraphs.item(i)).getElementsByTagNameNS(W,"instrText");
                for (int j=0;j<instructions.getLength();j++)
                {
                    var reference=java.util.regex.Pattern.compile("PAGEREF\\s+(\\S+)").matcher(nodeText(instructions.item(j)));
                    if (!reference.find()) continue;
                    for (XWPFParagraph paragraph : source.getParagraphs())
                    {
                        var bookmarks=paragraph.getCTP().getDomNode().getChildNodes();
                        for (int k=0;k<bookmarks.getLength();k++)
                            if (bookmarks.item(k) instanceof Element bookmark && is(bookmark,"bookmarkStart")
                                    && bookmark.getAttributeNS(W,"name").equals(reference.group(1)))
                            {
                                String actual=clean(paragraph.getText()).strip();
                                if (HEADINGS.contains(actual) && !title.replaceAll("\\s", "").endsWith(actual)) title=actual;
                            }
                    }
                }
                for (String key : HEADINGS) if (title.replaceAll("\\s","").endsWith(key))
                    contentsLabels.putIfAbsent(key,title.replaceFirst("^(\\d+)\\s*(?=\\p{IsHan})","$1  "));
                if (contentsLabels.size()==1)
                {
                    List<Element> layers=paragraphProperties((Element)paragraphs.item(i),"pPr");
                    float point=11;
                    contentsStep=point*1.3f*Float.parseFloat(attribute(layers,"spacing","line","240"))/240
                            +paragraphSpacing(layers,"after",point)+paragraphSpacing(layers,"before",point);
                }
            }
        }

        private List<Element> paragraphProperties(Element paragraph, String kind)
        {
            List<Element> layers=new ArrayList<>(); Element properties=child(paragraph,"pPr");
            Element direct=kind.equals("pPr") ? properties : child(properties,"rPr"); if (direct!=null) layers.add(direct);
            Element style=child(properties,"pStyle"); appendStyle(layers,style==null ? normalStyle : style.getAttributeNS(W,"val"),kind);
            Element defaults=kind.equals("pPr") ? defaultParagraph : defaultRun; if (defaults!=null) layers.add(defaults); return layers;
        }

        private float blankHeight(Element paragraph)
        {
            List<Element> run=paragraphProperties(paragraph,"rPr"), properties=paragraphProperties(paragraph,"pPr");
            float point=Float.parseFloat(attribute(run,"sz","val","21"))/2;
            String rule=attribute(properties,"spacing","lineRule","auto");
            float line=Float.parseFloat(attribute(properties,"spacing","line","240"));
            return (rule.equals("auto") ? point*1.3f*line/240 : line/20)
                    +paragraphSpacing(properties,"before",point)+paragraphSpacing(properties,"after",point);
        }

        private Map<PDPage,Integer> logicalPages()
        {
            Map<PDPage,Integer> numbers=new LinkedHashMap<>(); var seen=new java.util.HashSet<Integer>(); int number=0;
            for (PDPage page : pdf.getPages())
            {
                PageFormat properties=pageFormats.get(page);
                if (properties!=null && seen.add(properties.id) && properties.start>0) number=properties.start;
                else number++;
                numbers.put(page,number);
            }
            return numbers;
        }

        private void addContents() throws Exception
        {
            // 只更新 Word 原有目录；广核模板没有目录时，PDF 不能擅自插入一整页。
            if (contents.isEmpty() || contentsFormat==null) return;
            if (contentsFormat!=null)
            {
                var actual=new LinkedHashMap<String,PDPage>();
                for (String key : contentsLabels.keySet()) if (contents.containsKey(key)) actual.put(key,contents.get(key));
                if (!actual.isEmpty()) { contents.clear(); contents.putAll(actual); }
            }
            List<PDPage> pages=new ArrayList<>(); PDPage anchor=cover==null ? pdf.getPage(0) : cover;
            PageFormat indexFormat=contentsFormat==null ? pageFormats.get(pdf.getPage(0)) : contentsFormat;
            int count=(contents.size()+29)/30;
            for (int i=0;i<count;i++)
            {
                PDPage index=new PDPage(indexFormat.size); pdf.getPages().insertAfter(index,anchor); anchor=index; pages.add(index); pageFormats.put(index,indexFormat);
            }
            Map<PDPage,Integer> numbers=logicalPages();
            format=indexFormat; size=indexFormat.size; left=indexFormat.left; right=indexFormat.right;
            top=indexFormat.top; bottom=indexFormat.bottom;
            int position=0;
            TextStyle titleStyle=contentsTitle==null ? new TextStyle(16,serif,true) : textStyle(contentsTitle,16);
            float titlePoint=titleStyle.size;
            List<Element> titleProperties=contentsTitle==null ? List.of() : styleLayers(contentsTitle,"pPr");
            float titleIndent=Float.parseFloat(attribute(titleProperties,"ind","firstLine","0"))/20;
            float titleBaseline=size.getHeight()-top-contentsLeading-paragraphSpacing(titleProperties,"before",titlePoint)-titlePoint;
            float entryBaseline=titleBaseline-titlePoint*.3f-paragraphSpacing(titleProperties,"after",titlePoint)-contentsPrelude-11;
            for (var entry : contents.entrySet())
            {
                if (position%30==0)
                {
                    if (stream!=null) stream.close();
                    stream=new PDPageContentStream(pdf,pages.get(position/30));
                    drawHeader();
                    text("质量计划目录",left+(bodyWidth()+titleIndent-textWidth("质量计划目录",titlePoint,titleStyle.face))/2,
                            titleBaseline,titlePoint,titleStyle.face,titleStyle.bold);
                }
                float baseline=entryBaseline-(position%30)*contentsStep;
                String label=contentsLabels.getOrDefault(entry.getKey(),entry.getKey());
                text(label,left,baseline,11,serif,false);
                String pageNumber=indexFormat.numbering.equals("numberInDash") ? "- "+numbers.get(entry.getValue())+" -" : String.valueOf(numbers.get(entry.getValue()));
                float numberX=size.getWidth()-right-textWidth(pageNumber,11,serif);
                text(pageNumber,numberX,baseline,11,serif,false);
                float dotX=left+textWidth(label,11,serif)+5;
                float dotWidth=textWidth(".",11,serif);
                while (dotX+dotWidth<numberX) { text(".",dotX,baseline,11,serif,false); dotX+=dotWidth; }
                position++;
            }
            finishPage();
        }

        /** 页码可能放在内容控件内，且后面有空段落；这些样式与高度决定页脚实际位置。 */
        private FooterLayout footerLayout(XWPFFooter footer) throws Exception
        {
            if (footerLayouts.containsKey(footer)) return footerLayouts.get(footer);
            TextStyle style=new TextStyle(9,serif,false);
            String alignment="center"; float indentLeft=0,indentRight=0,trailing=0; boolean found=false;
            try (var input=footer.getPackagePart().getInputStream())
            {
                Element root=(Element)org.openxmlformats.schemas.wordprocessingml.x2006.main.FtrDocument.Factory.parse(input).getFtr().getDomNode();
                var paragraphs=root.getElementsByTagNameNS(W,"p");
                for (int i=0;i<paragraphs.getLength();i++)
                {
                    Element paragraph=(Element)paragraphs.item(i);
                    var instructions=paragraph.getElementsByTagNameNS(W,"instrText"); boolean field=false;
                    for (int j=0;j<instructions.getLength();j++) field|=nodeText(instructions.item(j)).strip().matches("(?is)^PAGE\\b.*");
                    var simple=paragraph.getElementsByTagNameNS(W,"fldSimple");
                    for (int j=0;j<simple.getLength();j++) field|=((Element)simple.item(j)).getAttributeNS(W,"instr").strip().matches("(?is)^PAGE\\b.*");
                    if (field)
                    {
                        style=footerStyle(paragraph);
                        List<Element> properties=paragraphProperties(paragraph,"pPr");
                        alignment=attribute(properties,"jc","val","left");
                        indentLeft=Float.parseFloat(attribute(properties,"ind","left",attribute(properties,"ind","start","0")))/20;
                        indentRight=Float.parseFloat(attribute(properties,"ind","right",attribute(properties,"ind","end","0")))/20;
                        trailing=paragraphSpacing(properties,"after",style.size); found=true;
                    }
                    else if (found) trailing+=blankHeight(paragraph);
                }
            }
            FooterLayout result=new FooterLayout(style,alignment,indentLeft,indentRight,trailing); footerLayouts.put(footer,result); return result;
        }

        /** 页码是西文，优先取 ascii 字体，避免继承的宋体覆盖模板显式指定的 Arial。 */
        private TextStyle footerStyle(Element paragraph)
        {
            List<Element> layers=new ArrayList<>();
            var runs=paragraph.getElementsByTagNameNS(W,"r");
            for (int i=0;i<runs.getLength();i++)
            {
                Element run=(Element)runs.item(i);
                if (child(run,"t")==null || nodeText(child(run,"t")).isBlank()) continue;
                Element direct=child(run,"rPr"); if (direct!=null) layers.add(direct);
                Element character=child(direct,"rStyle");
                if (character!=null) appendStyle(layers,character.getAttributeNS(W,"val"),"rPr");
                break;
            }
            layers.addAll(paragraphProperties(paragraph,"rPr"));
            float point=Float.parseFloat(attribute(layers,"sz","val","18"))/2;
            String family=attribute(layers,"rFonts","ascii","Times New Roman");
            PDType0Font face=family.matches("(?i).*(?:Arial|Sans|Calibri|等线|黑|Hei|雅黑).*?") ? font : serif;
            Element bold=property(layers,"b");
            return new TextStyle(point,face,bold!=null && !List.of("0","false","off").contains(bold.getAttributeNS(W,"val")));
        }

        private void addPageNumbers() throws Exception
        {
            Map<PDPage,Integer> numbers=logicalPages();
            var sections=new java.util.HashSet<Integer>();
            for (int i=0;i<pdf.getNumberOfPages();i++)
            {
                PDPage current=pdf.getPage(i);
                PageFormat properties=pageFormats.get(current);
                boolean first=properties!=null && sections.add(properties.id);
                XWPFFooter selected=properties==null ? null : first && properties.titlePage ? properties.firstFooter : properties.footer;
                if (properties!=null && properties.template && selected==null) continue;
                try (var footer=new PDPageContentStream(pdf,current,PDPageContentStream.AppendMode.APPEND,true,true))
                {
                    stream=footer;
                    String number=properties!=null && properties.template
                            ? properties.numbering.equals("numberInDash") ? "- "+numbers.get(current)+" -" : "Page "+numbers.get(current)+" of "+pdf.getNumberOfPages()
                            : "第 "+(i+1)+" / "+pdf.getNumberOfPages()+" 页";
                    FooterLayout layout=selected!=null ? footerLayout(selected) : new FooterLayout(new TextStyle(9,font,false),"center",0,0,0);
                    TextStyle style=layout.style;
                    PDType0Font actual=style.face==serif ? latin : style.face;
                    float baseline=properties!=null && properties.template
                            ? properties.footerDistance+layout.trailing-actual.getFontDescriptor().getDescent()*style.size/1000 : 18;
                    float width=textWidth(number,style.size,style.face), pageWidth=current.getMediaBox().getWidth();
                    float start=properties==null ? 0 : properties.left+layout.left;
                    float end=pageWidth-(properties==null ? 0 : properties.right+layout.right);
                    float x=layout.alignment.equals("right") ? end-width : layout.alignment.equals("center") ? (start+end-width)/2 : start;
                    stream.setNonStrokingColor(Color.BLACK);
                    text(number,x,baseline,style.size,style.face,style.bold);
                }
                finally { stream=null; }
            }
        }
    }

    /** 已换行的文字/图片片段，带其实际字体和段落缩进，不再统一重设字号。 */
    private record Piece(String text, PDImageXObject image, float width, float height, float size, int align,
            PDType0Font face, boolean bold, float indent)
    {
        Piece(String text, PDImageXObject image, float width, float height, float size, int align)
        { this(text,image,width,height,size,align,null,false,0); }
    }
    /** 从直接格式和样式继承链解析的字号、字体类别与字重。 */
    private record TextStyle(float size, PDType0Font face, boolean bold) { }
    /** 页码西文字体、段落对齐/缩进及其下方段落的占高。 */
    private record FooterLayout(TextStyle style, String alignment, float left, float right, float trailing) { }
    /** 一节 Word 正文的纸张、页边距、页眉页脚及页码重启设置。 */
    private record PageFormat(int id, PDRectangle size, float left, float right, float top, float bottom,
            float headerDistance, float footerDistance, XWPFHeader header, XWPFFooter footer,
            int start, String numbering, boolean template, float grid, XWPFFooter firstFooter, boolean titlePage) { }
    /** 表格单元格的实际边距、边框、对齐及纵向合并起点。 */
    private static final class Cell
    {
        final float x,width,padTop,padBottom,padLeft,padRight;
        final List<Piece> pieces;
        final int start,end,row,rows,columns;
        final Element properties,tableProperties;
        final String valign;
        Cell master;
        int rowSpan=1;

        Cell(float x, float width, List<Piece> pieces, int start, int end, Element properties, Element tableProperties,
                int row, int rows, int columns)
        {
            this.x=x; this.width=width; this.pieces=pieces; this.start=start; this.end=end;
            this.properties=properties; this.tableProperties=tableProperties; this.row=row; this.rows=rows; this.columns=columns;
            padTop=margin("top",0); padBottom=margin("bottom",0); padLeft=margin("left",108); padRight=margin("right",108);
            Element align=child(properties,"vAlign"); valign=align==null ? "top" : align.getAttributeNS(W,"val");
        }

        private float margin(String edge, float fallback)
        {
            Element value=child(child(properties,"tcMar"),edge);
            if (value==null) value=child(child(tableProperties,"tblCellMar"),edge);
            return Math.max(0,number(value,"w",fallback)/20);
        }

        float contentHeight() { return (float)pieces.stream().mapToDouble(Piece::height).sum()+padTop+padBottom; }

        Element border(String edge)
        {
            Element value=child(child(properties,"tcBorders"),edge);
            if (value!=null) return value;
            String tableEdge=switch(edge)
            {
                case "left" -> start==0 ? "left" : "insideV";
                case "right" -> end==columns ? "right" : "insideV";
                case "top" -> row==0 ? "top" : "insideH";
                default -> row+rowSpan>=rows ? "bottom" : "insideH";
            };
            return child(child(tableProperties,"tblBorders"),tableEdge);
        }
    }

    /** 合并关系确定后测量的行高，保留原行最低高度并容纳完整正文。 */
    private static final class Row
    {
        final List<Cell> cells;
        final float minimum;
        float measured;
        Row(List<Cell> cells,float minimum) { this.cells=cells; this.minimum=minimum; }
        void computeHeight()
        {
            measured=Math.max(minimum,(float)cells.stream().filter(cell -> cell.master==null && cell.rowSpan==1)
                    .mapToDouble(Cell::contentHeight).max().orElse(0));
        }
        float height() { return measured; }
    }

    private static int span(XWPFTableCell cell)
    { return Math.max(1,(int)number(child(child((Element)cell.getCTTc().getDomNode(),"tcPr"),"gridSpan"),"val",1)); }

    private static Element section(XWPFParagraph paragraph)
    { return child(child((Element)paragraph.getCTP().getDomNode(),"pPr"),"sectPr"); }

    /** 中核有原生重复表头标记；广核旧模板没有标记，按既有多行表头结构识别。 */
    private static int headers(XWPFTable table)
    {
        int count=0;
        for (XWPFTableRow row : table.getRows())
        {
            if (child(child((Element)row.getCtRow().getDomNode(),"trPr"),"tblHeader")==null) break;
            count++;
        }
        if (count>0) return count;
        String text=table.getText().replaceAll("\\s","");
        if (text.contains("SL.No") || text.contains("ProcedureDescription")) return Math.min(5,table.getNumberOfRows());
        if (text.contains("修改范围及依据")) return Math.min(2,table.getNumberOfRows());
        if (text.contains("更改时间")) return 1;
        return 0;
    }

    private static String tableTitle(XWPFTable table)
    {
        String text=table.getText().replaceAll("\\s","");
        if (text.contains("SL.No") || text.contains("ProcedureDescription") || text.contains("符号说明")) return "质量计划明细";
        if (text.contains("修改范围及依据")) return "文件修改记录";
        if (text.contains("更改时间")) return "升版记录";
        if (text.contains("说明Instruction")) return "说明 Instruction";
        return "";
    }

    private static boolean isContents(Element control)
    {
        var instructions=control.getElementsByTagNameNS(W,"instrText");
        for (int i=0;i<instructions.getLength();i++) if (nodeText(instructions.item(i)).strip().startsWith("TOC ")) return true;
        var galleries=control.getElementsByTagNameNS(W,"docPartGallery");
        for (int i=0;i<galleries.getLength();i++)
            if (((Element)galleries.item(i)).getAttributeNS(W,"val").matches("(?i).*?(?:Table of Contents|目录).*")) return true;
        return false;
    }

    private static String clean(String text)
    {
        // 软连字符及不可见排版标记不属于业务文字；私用 Wingdings 方框改为标准 Unicode。
        return text.replace('\t',' ').replace("\r\n","\n").replace('\r','\n').replace("\u00ad","")
                .replace("\u200b","").replace("\ufeff","").replace('\uf0a8','\u2610').replace('\uf0a3','\u2610').replace('\uf0fe','\u2611');
    }

    private static Element property(List<Element> layers, String name)
    { for (Element layer : layers) { Element value=child(layer,name); if (value!=null) return value; } return null; }

    private static String attribute(List<Element> layers, String name, String attribute, String fallback)
    {
        for (Element layer : layers)
        {
            Element element=child(layer,name);
            if (element!=null && element.hasAttributeNS(W,attribute)) return element.getAttributeNS(W,attribute);
        }
        return fallback;
    }

    /** POI 的纯文本接口忽略 Wingdings 符号；按文档顺序读取标准文本、换行与方框。 */
    private static String paragraphText(XWPFParagraph paragraph)
    {
        var text=new StringBuilder(); appendText(paragraph.getCTP().getDomNode(),text); return text.toString();
    }

    private static void appendText(Node node, StringBuilder text)
    {
        if (is(node,"t")) { text.append(nodeText(node)); return; }
        if (is(node,"tab")) { text.append('\t'); return; }
        if (is(node,"br")) { text.append(((Element)node).getAttributeNS(W,"type").equals("page") ? '\f' : '\n'); return; }
        if (is(node,"sym"))
        {
            try
            {
                Element symbol=(Element)node; int code=Integer.parseInt(symbol.getAttributeNS(W,"char"),16);
                if (code<=255 && symbol.getAttributeNS(W,"font").toLowerCase(java.util.Locale.ROOT).contains("wingdings")) code+=0xF000;
                text.append((char)code);
            }
            catch (NumberFormatException error) { throw new ServiceException("Word文档包含无效符号，无法生成PDF"); }
            return;
        }
        if (is(node,"drawing") || is(node,"instrText") || is(node,"delText")) return;
        for (Node child=node.getFirstChild();child!=null;child=child.getNextSibling()) appendText(child,text);
    }

    /** 原 Word 页码域的缓存结果不能进入 PDF 页眉；文件编号等普通文字仍完整保留。 */
    private static String withoutPageFields(XWPFParagraph paragraph)
    {
        var text=new StringBuilder(); var instruction=new StringBuilder(); boolean field=false;
        var nodes=((Element)paragraph.getCTP().getDomNode()).getElementsByTagNameNS(W,"*");
        for (int i=0;i<nodes.getLength();i++)
        {
            Element element=(Element)nodes.item(i);
            if (is(element,"fldChar"))
            {
                String type=element.getAttributeNS(W,"fldCharType");
                if (type.equals("begin")) { field=true; instruction.setLength(0); }
                else if (type.equals("end")) field=false;
            }
            else if (is(element,"instrText")) instruction.append(nodeText(element));
            else if (is(element,"t") && (!field || !instruction.toString().matches("(?is).*\\b(?:PAGE|NUMPAGES|SECTIONPAGES)\\b.*")))
                text.append(nodeText(element));
            else if (is(element,"tab")) text.append(' ');
        }
        return clean(text.toString()).strip().replaceAll("^[-\\s]+|[-\\s]+$", "");
    }

    /** 当前 POI 所带 XMLBeans 只实现 DOM Level 2，不能调用 Node.getTextContent。 */
    private static String nodeText(Node node)
    {
        if (node.getNodeType()==Node.TEXT_NODE || node.getNodeType()==Node.CDATA_SECTION_NODE) return node.getNodeValue();
        var text=new StringBuilder();
        for (Node child=node.getFirstChild();child!=null;child=child.getNextSibling()) text.append(nodeText(child));
        return text.toString();
    }

    /** 原件徽标可能为 EMF/WMF；用已安装的 POI 读取矢量记录，不调用本地 Office。 */
    private static BufferedImage metafile(byte[] bytes, int type) throws IOException
    {
        BufferedImage image=new BufferedImage(1200,600,BufferedImage.TYPE_INT_ARGB);
        var graphics=image.createGraphics();
        try
        {
            graphics.setColor(Color.WHITE); graphics.fillRect(0,0,1200,600);
            if (type==Document.PICTURE_TYPE_EMF)
                new org.apache.poi.hemf.usermodel.HemfPicture(new ByteArrayInputStream(bytes)).draw(graphics,new Rectangle2D.Double(0,0,1200,600));
            else if (type==Document.PICTURE_TYPE_WMF)
                new org.apache.poi.hwmf.usermodel.HwmfPicture(new ByteArrayInputStream(bytes)).draw(graphics,new Rectangle2D.Double(0,0,1200,600));
            else return null;
            return image;
        }
        finally { graphics.dispose(); }
    }

    private static boolean is(Node node, String name) { return W.equals(node.getNamespaceURI()) && name.equals(node.getLocalName()); }
    private static Element child(Element parent, String name) { return child(parent,name,W); }
    private static Element child(Element parent, String name, String namespace)
    {
        if (parent==null) return null;
        for (Node node=parent.getFirstChild();node!=null;node=node.getNextSibling())
            if (namespace.equals(node.getNamespaceURI()) && name.equals(node.getLocalName())) return (Element)node;
        return null;
    }
    private static float number(Element element, String name, float fallback)
    {
        if (element==null || !element.hasAttributeNS(W,name)) return fallback;
        try { return Float.parseFloat(element.getAttributeNS(W,name)); } catch (NumberFormatException ignored) { return fallback; }
    }
}
