package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.FileUploadUtils;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.apache.poi.hemf.usermodel.HemfPicture;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.usermodel.TableIterator;
import org.apache.poi.hwmf.usermodel.HwmfPicture;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.web.multipart.MultipartFile;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/** 明细导入只读取正文末尾最后一张流程图片，OLE仅使用静态预览，不执行嵌入对象。 */
public final class NuclearQualityPlanFlowImport
{
    private static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final String R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String V = "urn:schemas-microsoft-com:vml";
    private static final String A = "http://schemas.openxmlformats.org/drawingml/2006/main";
    private static final String WARNING = "文档尾部工序流程图提取失败，已保留原图，请在工序流程图页手工上传";
    private NuclearQualityPlanFlowImport() { }

    private record Image(byte[] bytes, double width, double height) { }

    /** 安全校验必须在降级处理之外：危险文件不能作为普通图片失败继续导入。 */
    public static JSONObject enrich(JSONObject result, MultipartFile file)
    {
        if (!String.valueOf(file.getOriginalFilename()).toLowerCase(Locale.ROOT).matches(".*\\.docx?")) return result;
        byte[] source;
        FileMagic magic;
        try
        {
            source = result.containsKey("sanitizedSourceBase64")
                    ? Base64.getDecoder().decode(result.getString("sanitizedSourceBase64")) : file.getBytes();
            magic = FileMagic.valueOf(source);
            if (magic == FileMagic.OOXML) NuclearQualityPlanCoverWord.validateSource(source);
            else if (magic == FileMagic.OLE2) SupplierNuclearWordSource.validateLegacy(source);
            else return result; // 广核Excel/CSV不包含Word流程图。
        }
        catch (ServiceException error) { throw error; }
        catch (Exception error) { throw new ServiceException("导入文件无法通过安全校验，请检查文件格式"); }
        try
        {
            Image last = magic == FileMagic.OOXML ? docx(source) : doc(source);
            if (last != null) result.put("processFlowImage", encode(last));
        }
        catch (Exception error)
        {
            org.slf4j.LoggerFactory.getLogger(NuclearQualityPlanFlowImport.class).warn("质量计划尾部流程图提取失败：{}", error.getMessage());
            result.put("processFlowWarning", WARNING);
        }
        return result;
    }

    private static String compact(String text)
    {
        return text.replaceAll("(?U)[\\s\\p{Cf}\\u0007]+", "").toLowerCase(Locale.ROOT);
    }

    private static boolean title(String text)
    {
        String value = compact(text);
        return value.length() < 100 && (value.matches(".*(?:制造|工艺|工序|生产)?流程[图圖][:：]?")
                || value.matches(".*(?:flowchart|flowdiagram|processflow)[:：]?"));
    }

    private static boolean hasTitle(Element block)
    {
        if (title(text(block))) return true;
        var paragraphs = block.getElementsByTagNameNS(W, "p");
        for (int i = 0; i < paragraphs.getLength(); i++) if (title(text(paragraphs.item(i)))) return true;
        return false;
    }

    private static boolean detail(String text)
    {
        String value = compact(text);
        return (value.contains("序号") || value.contains("sl.no"))
                && (value.contains("工序名称") || value.contains("工序描述") || value.contains("proceduredescription"));
    }

    private static String text(Node node)
    {
        if (node.getNodeType() == Node.TEXT_NODE) return node.getNodeValue();
        StringBuilder value = new StringBuilder();
        for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) value.append(text(child));
        return value.toString();
    }

    private static Image docx(byte[] source) throws Exception
    {
        try (var document = new XWPFDocument(new ByteArrayInputStream(source)))
        {
            // 正文树保留表格、内容控件及图片的引用顺序，不依赖word/media文件名或关系编号。
            List<Element> blocks = new ArrayList<>();
            blocks(document.getDocument().getBody().getDomNode(), blocks);
            int start = -1;
            for (int i = 0; i < blocks.size(); i++)
            {
                Element block = blocks.get(i);
                if ("tbl".equals(block.getLocalName()) && detail(text(block))) start = i + 1;
                else if (hasTitle(block)) start = i;
            }
            if (start < 0) return null;
            List<Element> pictures = new ArrayList<>();
            for (int i = start; i < blocks.size(); i++) pictures(blocks.get(i), pictures);
            if (pictures.isEmpty()) return null;
            Element picture = pictures.get(pictures.size() - 1);
            String relationship = picture.getAttributeNS(R, "embed");
            if (relationship.isBlank()) relationship = picture.getAttributeNS(R, "id");
            if (relationship.isBlank()) throw new IllegalArgumentException("绘图缺少可读取的静态图片");
            var relation = document.getPackagePart().getRelationship(relationship);
            if (relation == null) throw new IllegalArgumentException("流程图关系不存在");
            var part = document.getPackagePart().getRelatedPart(relation);
            try (var input = part.getInputStream())
            {
                double width = 0, height = 0;
                for (Node ancestor = picture; ancestor instanceof Element element; ancestor = ancestor.getParentNode())
                {
                    if (V.equals(element.getNamespaceURI()) && "shape".equals(element.getLocalName()))
                    {
                        var size = java.util.regex.Pattern.compile("(?:^|;)\\s*(width|height):\\s*([0-9.]+)pt").matcher(element.getAttribute("style"));
                        while (size.find())
                            if (size.group(1).equals("width")) width = Double.parseDouble(size.group(2));
                            else height = Double.parseDouble(size.group(2));
                        break;
                    }
                    if ("inline".equals(element.getLocalName()) || "anchor".equals(element.getLocalName()))
                    {
                        var sizes = element.getElementsByTagNameNS("http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing", "extent");
                        if (sizes.getLength() > 0)
                        {
                            var size = (Element) sizes.item(0);
                            width = Double.parseDouble(size.getAttribute("cx")) / 12700;
                            height = Double.parseDouble(size.getAttribute("cy")) / 12700;
                        }
                        break;
                    }
                }
                return new Image(com.liangyu.common.utils.file.LimitedStreams.limit(input, FileUploadUtils.DEFAULT_MAX_SIZE).readAllBytes(), width, height);
            }
        }
    }

    private static void blocks(Node parent, List<Element> result)
    {
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling())
        {
            if (!(child instanceof Element element)) continue;
            if (W.equals(element.getNamespaceURI()) && ("p".equals(element.getLocalName()) || "tbl".equals(element.getLocalName()))) result.add(element);
            else blocks(element, result);
        }
    }

    private static void pictures(Node node, List<Element> result)
    {
        if (!(node instanceof Element element)) return;
        String name = element.getLocalName(), namespace = element.getNamespaceURI();
        // AlternateContent只取实际存在的首个表示，避免Choice/Fallback把同一张图重复计算。
        if ("http://schemas.openxmlformats.org/markup-compatibility/2006".equals(namespace) && "AlternateContent".equals(name))
        {
            for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling())
                if (child instanceof Element) { pictures(child, result); return; }
        }
        int before = result.size();
        if ((A.equals(namespace) && "blip".equals(name)) || (V.equals(namespace) && "imagedata".equals(name)))
        { result.add(element); return; }
        for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) pictures(child, result);
        if (result.size() == before && W.equals(namespace) && List.of("drawing", "pict", "object").contains(name)) result.add(element);
    }

    private static Image doc(byte[] source) throws Exception
    {
        try (var document = new HWPFDocument(new ByteArrayInputStream(source)))
        {
            var range = document.getRange();
            int start = -1;
            var tables = new TableIterator(range);
            while (tables.hasNext())
            {
                var table = tables.next();
                if (detail(table.text())) start = Math.max(start, table.getEndOffset());
            }
            for (int i = 0; i < range.numParagraphs(); i++)
            {
                var paragraph = range.getParagraph(i);
                if (title(paragraph.text())) start = Math.max(start, paragraph.getStartOffset());
            }
            if (start < 0) return null;
            // 倒序定位最后的正文锚点，不从PicturesTable.getAllPictures中误取徽标或未引用图。
            for (int i = range.numCharacterRuns() - 1; i >= 0; i--)
            {
                var run = range.getCharacterRun(i);
                if (run.getEndOffset() <= start) break;
                if (!run.isSpecialCharacter()) continue;
                String value = run.text();
                for (int j = value.length() - 1; j >= 0; j--)
                {
                    if (run.getStartOffset() + j < start) continue;
                    if (value.charAt(j) == '\u0008')
                    {
                        var drawing = document.getOfficeDrawingsMain().getOfficeDrawingAt(run.getStartOffset() + j);
                        if (drawing == null) throw new IllegalArgumentException("浮动绘图缺少预览图");
                        return new Image(drawing.getPictureData(), (drawing.getRectangleRight() - (double) drawing.getRectangleLeft()) / 20,
                                (drawing.getRectangleBottom() - (double) drawing.getRectangleTop()) / 20);
                    }
                    if (value.charAt(j) == '\u0001')
                    {
                        // OLE的可视内容同样存于PICF；直接读取预览，不打开ObjectPool对象。
                        var picture = new org.apache.poi.hwpf.usermodel.Picture(run.getPicOffset(), document.getDataStream(), true);
                        return new Image(picture.getContent(), picture.getDxaGoal() / 20.0, picture.getDyaGoal() / 20.0);
                    }
                }
            }
            return null;
        }
    }

    private static JSONObject encode(Image image) throws Exception
    {
        byte[] bytes = image.bytes();
        if (bytes == null || bytes.length == 0 || bytes.length > FileUploadUtils.DEFAULT_MAX_SIZE) throw new IllegalArgumentException("流程图片为空或超限");
        String extension;
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes)))
        {
            var readers = ImageIO.getImageReaders(input);
            if (readers.hasNext())
            {
                var reader = readers.next();
                try
                {
                    reader.setInput(input);
                    checkSize(reader.getWidth(0), reader.getHeight(0));
                    String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                    BufferedImage bitmap = reader.read(0);
                    if (bitmap == null) throw new IllegalArgumentException("流程图片不能解码");
                    if (format.equals("png") || format.equals("jpeg")) extension = format.equals("png") ? "png" : "jpg";
                    else { bytes = png(bitmap); extension = "png"; }
                }
                finally { reader.dispose(); }
            }
            else
            {
                FileMagic magic = FileMagic.valueOf(bytes);
                if (magic != FileMagic.EMF && magic != FileMagic.WMF) throw new IllegalArgumentException("不支持的流程图片格式");
                bytes = metafile(image, magic); extension = "png";
            }
        }
        if (bytes.length > FileUploadUtils.DEFAULT_MAX_SIZE) throw new IllegalArgumentException("流程图片超过10MB");
        JSONObject result = new JSONObject();
        result.put("fileName", "工序流程图." + extension);
        result.put("contentType", extension.equals("jpg") ? "image/jpeg" : "image/png");
        result.put("base64", Base64.getEncoder().encodeToString(bytes));
        return result;
    }

    private static byte[] metafile(Image image, FileMagic magic) throws Exception
    {
        var emf = magic == FileMagic.EMF ? new HemfPicture(new ByteArrayInputStream(image.bytes())) : null;
        var wmf = magic == FileMagic.WMF ? new HwmfPicture(new ByteArrayInputStream(image.bytes())) : null;
        var size = emf != null ? emf.getSize() : wmf.getSize();
        double width = image.width() > 0 ? image.width() : size.getWidth();
        double height = image.height() > 0 ? image.height() : size.getHeight();
        if (!Double.isFinite(width) || !Double.isFinite(height) || width <= 0 || height <= 0) throw new IllegalArgumentException("无效流程图尺寸");
        double scale = Math.min(200.0 / 72, Math.sqrt(39_000_000.0 / width / height));
        int pixelsWide = Math.max(1, (int) Math.round(width * scale));
        int pixelsHigh = Math.max(1, (int) Math.round(height * scale));
        checkSize(pixelsWide, pixelsHigh);
        BufferedImage bitmap = new BufferedImage(pixelsWide, pixelsHigh, BufferedImage.TYPE_INT_RGB);
        var graphics = bitmap.createGraphics();
        try
        {
            graphics.setColor(Color.WHITE); graphics.fillRect(0, 0, pixelsWide, pixelsHigh);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Rectangle2D target = new Rectangle2D.Double(0, 0, pixelsWide, pixelsHigh);
            if (emf != null) emf.draw(graphics, target); else wmf.draw(graphics, target);
        }
        finally { graphics.dispose(); }
        return png(bitmap);
    }

    private static void checkSize(int width, int height)
    {
        if (width <= 0 || height <= 0 || (long) width * height > 40_000_000) throw new IllegalArgumentException("流程图像素超限");
    }

    private static byte[] png(BufferedImage bitmap) throws Exception
    {
        var output = new ByteArrayOutputStream();
        if (!ImageIO.write(bitmap, "png", output)) throw new IllegalArgumentException("流程图PNG转换失败");
        return output.toByteArray();
    }
}
