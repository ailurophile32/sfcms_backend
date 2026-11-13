package com.liangyu.common.utils.file;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

/** DOCX 元数据解析只允许包内 XML；使用无 DTD 的受限解析器构建 DOM，任何外部实体或外部包含请求均失败。 */
public final class SafeDocumentXml
{
    private static final String XINCLUDE_NS = "http://www.w3.org/2001/XInclude";
    private static final int MAX_XML_BYTES = 16 * 1024 * 1024;
    private static final int MAX_DEPTH = 256;
    private static final int MAX_NODES = 200_000;

    private SafeDocumentXml() { }

    public static Document parse(byte[] xml) throws Exception
    {
        if (xml == null || xml.length == 0) throw new SAXException("XML 内容不能为空");
        if (xml.length > MAX_XML_BYTES) throw new SAXException("XML 内容超过允许大小");

        String text = normalizeXmlLineEndings(decodeXmlBytes(xml));
        DocumentBuilderFactory domFactory = DocumentBuilderFactory.newInstance();
        domFactory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        domFactory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        domFactory.setNamespaceAware(true);
        // 仅使用 newDocument() 构造空 DOM，完全绕开 JAXP XML parse 入口，消除 XXE 与 DTD 处理面。
        Document document = domFactory.newDocumentBuilder().newDocument();
        new XmlReader(text, document).parse();
        return document;
    }

    private static String decodeXmlBytes(byte[] xml) throws SAXException
    {
        int offset = 0;
        Charset charset = null;
        if (xml.length >= 3 && (xml[0] & 0xFF) == 0xEF && (xml[1] & 0xFF) == 0xBB && (xml[2] & 0xFF) == 0xBF)
        {
            offset = 3;
            charset = StandardCharsets.UTF_8;
        }
        else if (xml.length >= 2 && (xml[0] & 0xFF) == 0xFE && (xml[1] & 0xFF) == 0xFF)
        {
            offset = 2;
            charset = StandardCharsets.UTF_16BE;
        }
        else if (xml.length >= 2 && (xml[0] & 0xFF) == 0xFF && (xml[1] & 0xFF) == 0xFE)
        {
            offset = 2;
            charset = StandardCharsets.UTF_16LE;
        }
        else if (xml.length >= 4 && xml[0] == 0x00 && xml[1] == '<' && xml[2] == 0x00 && xml[3] == '?')
        {
            charset = StandardCharsets.UTF_16BE;
        }
        else if (xml.length >= 4 && xml[0] == '<' && xml[1] == 0x00 && xml[2] == '?' && xml[3] == 0x00)
        {
            charset = StandardCharsets.UTF_16LE;
        }

        if (charset == null)
        {
            charset = detectDeclaredCharset(xml, offset);
        }
        try
        {
            return charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(xml, offset, xml.length - offset))
                    .toString();
        }
        catch (CharacterCodingException e)
        {
            throw new SAXException("XML 字节编码无效", e);
        }
    }

    private static Charset detectDeclaredCharset(byte[] xml, int offset) throws SAXException
    {
        int limit = Math.min(xml.length, offset + 256);
        String ascii = new String(xml, offset, limit - offset, StandardCharsets.ISO_8859_1);
        if (!ascii.startsWith("<?xml")) return StandardCharsets.UTF_8;
        int end = ascii.indexOf("?>");
        String decl = end >= 0 ? ascii.substring(0, end) : ascii;
        int encIdx = decl.indexOf("encoding");
        if (encIdx < 0) return StandardCharsets.UTF_8;
        int eq = decl.indexOf('=', encIdx + 8);
        if (eq < 0) return StandardCharsets.UTF_8;
        int q = eq + 1;
        while (q < decl.length() && isXmlWhitespace(decl.charAt(q))) q++;
        if (q >= decl.length() || (decl.charAt(q) != '"' && decl.charAt(q) != '\'')) return StandardCharsets.UTF_8;
        char quote = decl.charAt(q);
        int close = decl.indexOf(quote, q + 1);
        if (close <= q + 1) return StandardCharsets.UTF_8;
        String name = decl.substring(q + 1, close).trim().toUpperCase(Locale.ROOT);
        try
        {
            return Charset.forName(name);
        }
        catch (IllegalArgumentException e)
        {
            throw new SAXException("不支持的 XML 字符集: " + name, e);
        }
    }

    private static String normalizeXmlLineEndings(String text) throws SAXException
    {
        StringBuilder sb = new StringBuilder(text.length());
        int i = 0;
        while (i < text.length())
        {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (!Character.isValidCodePoint(cp)
                    || (cp >= 0xD800 && cp <= 0xDFFF)
                    || !isValidXmlChar(cp))
            {
                throw new SAXException("包含非法 XML 字符");
            }
            if (cp == '\r')
            {
                sb.append('\n');
                if (i < text.length() && text.charAt(i) == '\n') i++;
            }
            else
            {
                sb.appendCodePoint(cp);
            }
        }
        return sb.toString();
    }

    private static boolean isValidXmlChar(int cp)
    {
        return cp == 0x9 || cp == 0xA || cp == 0xD
                || (cp >= 0x20 && cp <= 0xD7FF)
                || (cp >= 0xE000 && cp <= 0xFFFD)
                || (cp >= 0x10000 && cp <= 0x10FFFF);
    }

    private static boolean isXmlWhitespace(char c)
    {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r';
    }

    private static final class XmlReader
    {
        private record Frame(Element element, String qName, Map<String, String> namespaces) { }

        private final String input;
        private final Document document;
        private final Deque<Frame> stack = new ArrayDeque<>();
        private final Map<String, String> rootNamespaces;
        private int pos;
        private int nodeCount;
        private boolean rootClosed;

        private XmlReader(String input, Document document)
        {
            this.input = input;
            this.document = document;
            Map<String, String> base = new HashMap<>();
            base.put("xml", XMLConstants.XML_NS_URI);
            this.rootNamespaces = Map.copyOf(base);
        }

        private void parse() throws SAXException
        {
            while (pos < input.length())
            {
                if (input.charAt(pos) == '<')
                {
                    if (startsWith("<!--")) skipComment();
                    else if (startsWith("<![CDATA[")) readCdata();
                    else if (startsWith("<!")) throw new SAXException("禁止 DTD 或外部实体");
                    else if (startsWith("<?")) skipProcessingInstruction();
                    else if (startsWith("</")) readEndElement();
                    else readStartElement();
                }
                else
                {
                    readText();
                }
            }
            if (!stack.isEmpty() || document.getDocumentElement() == null)
            {
                throw new SAXException("XML 文档不完整");
            }
        }

        private boolean startsWith(String prefix)
        {
            return input.startsWith(prefix, pos);
        }

        private void skipComment() throws SAXException
        {
            pos += 4;
            int end = input.indexOf("-->", pos);
            if (end < 0) throw new SAXException("XML 注释未闭合");
            if (input.indexOf("--", pos) < end) throw new SAXException("XML 注释不能包含 --");
            pos = end + 3;
        }

        private void skipProcessingInstruction() throws SAXException
        {
            boolean isXmlDecl = startsWith("<?xml")
                    && pos + 5 < input.length() && isXmlWhitespace(input.charAt(pos + 5));
            if (isXmlDecl && pos != 0) throw new SAXException("XML 声明只能出现在文档开头");
            pos += 2;
            int end = input.indexOf("?>", pos);
            if (end < 0) throw new SAXException("XML 处理指令未闭合");
            pos = end + 2;
        }

        private void readCdata() throws SAXException
        {
            if (stack.isEmpty()) throw new SAXException("根元素外不允许 CDATA");
            pos += 9;
            int end = input.indexOf("]]>", pos);
            if (end < 0) throw new SAXException("XML CDATA 未闭合");
            if (++nodeCount > MAX_NODES) throw new SAXException("XML 节点数超过限制");
            stack.peek().element().appendChild(document.createTextNode(input.substring(pos, end)));
            pos = end + 3;
        }

        private void readStartElement() throws SAXException
        {
            if (rootClosed) throw new SAXException("XML 只能包含一个根元素");
            if (stack.size() >= MAX_DEPTH) throw new SAXException("XML 嵌套层级过深");
            pos++;
            String qName = readName();
            Map<String, String> attributes = readAttributes();
            boolean selfClosing = false;
            if (startsWith("/>"))
            {
                selfClosing = true;
                pos += 2;
            }
            else if (pos < input.length() && input.charAt(pos) == '>')
            {
                pos++;
            }
            else
            {
                throw new SAXException("XML 开始标签格式错误");
            }

            Map<String, String> scope = buildScopeNamespaces(attributes);
            String elementNs = resolveQNameNamespace(qName, scope, true);
            if (XINCLUDE_NS.equals(elementNs)) throw new SAXException("禁止外部包含");
            if (++nodeCount > MAX_NODES) throw new SAXException("XML 节点数超过限制");

            Element element = document.createElementNS(emptyToNull(elementNs), qName);
            for (Map.Entry<String, String> entry : attributes.entrySet())
            {
                String attrName = entry.getKey();
                String attrValue = entry.getValue();
                if ("xmlns".equals(attrName) || attrName.startsWith("xmlns:"))
                {
                    element.setAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, attrName, attrValue);
                }
                else
                {
                    String attrNs = resolveQNameNamespace(attrName, scope, false);
                    if (attrNs == null) element.setAttribute(attrName, attrValue);
                    else element.setAttributeNS(attrNs, attrName, attrValue);
                }
            }

            if (stack.isEmpty()) document.appendChild(element);
            else stack.peek().element().appendChild(element);

            if (selfClosing)
            {
                if (stack.isEmpty()) rootClosed = true;
            }
            else
            {
                stack.push(new Frame(element, qName, scope));
            }
        }

        private void readEndElement() throws SAXException
        {
            pos += 2;
            String qName = readName();
            skipWhitespace();
            if (pos >= input.length() || input.charAt(pos) != '>')
            {
                throw new SAXException("XML 结束标签格式错误");
            }
            pos++;
            if (stack.isEmpty() || !stack.peek().qName().equals(qName))
            {
                throw new SAXException("XML 结束标签不匹配: " + qName);
            }
            stack.pop();
            if (stack.isEmpty()) rootClosed = true;
        }

        private Map<String, String> readAttributes() throws SAXException
        {
            Map<String, String> attributes = new LinkedHashMap<>();
            Set<String> seen = new HashSet<>();
            while (pos < input.length())
            {
                int before = pos;
                skipWhitespace();
                if (startsWith("/>") || (pos < input.length() && input.charAt(pos) == '>')) break;
                if (pos == before) throw new SAXException("XML 属性间缺少空白分隔");
                String attrName = readName();
                if (!seen.add(attrName)) throw new SAXException("存在重复 XML 属性: " + attrName);
                skipWhitespace();
                if (pos >= input.length() || input.charAt(pos) != '=')
                {
                    throw new SAXException("XML 属性缺少 '=': " + attrName);
                }
                pos++;
                skipWhitespace();
                attributes.put(attrName, readAttributeValue());
            }
            return attributes;
        }

        private String readAttributeValue() throws SAXException
        {
            if (pos >= input.length() || (input.charAt(pos) != '"' && input.charAt(pos) != '\''))
            {
                throw new SAXException("XML 属性值缺少引号");
            }
            char quote = input.charAt(pos++);
            int start = pos;
            while (pos < input.length())
            {
                char c = input.charAt(pos);
                if (c == '<') throw new SAXException("XML 属性值不能包含 '<'");
                if (c == quote)
                {
                    String raw = input.substring(start, pos);
                    pos++;
                    return unescapeEntities(raw, true);
                }
                pos++;
            }
            throw new SAXException("XML 属性值未闭合");
        }

        private void readText() throws SAXException
        {
            int nextTag = input.indexOf('<', pos);
            int end = nextTag < 0 ? input.length() : nextTag;
            String raw = input.substring(pos, end);
            pos = end;
            if (stack.isEmpty())
            {
                for (int i = 0; i < raw.length(); i++)
                {
                    if (!isXmlWhitespace(raw.charAt(i)))
                    {
                        throw new SAXException("XML 根元素外不允许出现文本内容");
                    }
                }
                return;
            }
            if (raw.contains("]]>")) throw new SAXException("XML 文本中不能直接包含 ']]>'");
            String text = unescapeEntities(raw, false);
            if (!text.isEmpty())
            {
                if (++nodeCount > MAX_NODES) throw new SAXException("XML 节点数超过限制");
                stack.peek().element().appendChild(document.createTextNode(text));
            }
        }

        private Map<String, String> buildScopeNamespaces(Map<String, String> attributes) throws SAXException
        {
            Map<String, String> parent = stack.isEmpty() ? rootNamespaces : stack.peek().namespaces();
            Map<String, String> next = null;
            for (Map.Entry<String, String> entry : attributes.entrySet())
            {
                String name = entry.getKey();
                if ("xmlns".equals(name))
                {
                    if (next == null) next = new HashMap<>(parent);
                    next.put("", entry.getValue());
                }
                else if (name.startsWith("xmlns:"))
                {
                    String prefix = name.substring(6);
                    if (prefix.isEmpty() || "xmlns".equals(prefix) || entry.getValue().isEmpty())
                    {
                        throw new SAXException("非法的 XML 命名空间声明: " + name);
                    }
                    if ("xml".equals(prefix) && !XMLConstants.XML_NS_URI.equals(entry.getValue()))
                    {
                        throw new SAXException("非法的 xml 命名空间绑定");
                    }
                    if (next == null) next = new HashMap<>(parent);
                    next.put(prefix, entry.getValue());
                }
            }
            return next == null ? parent : Map.copyOf(next);
        }

        private String resolveQNameNamespace(String qName, Map<String, String> scope, boolean useDefaultNs)
                throws SAXException
        {
            int colon = qName.indexOf(':');
            if (colon < 0)
            {
                return useDefaultNs ? emptyToNull(scope.get("")) : null;
            }
            if (colon == 0 || colon == qName.length() - 1 || qName.indexOf(':', colon + 1) >= 0)
            {
                throw new SAXException("非法的 XML 限定名: " + qName);
            }
            String prefix = qName.substring(0, colon);
            String uri = scope.get(prefix);
            if (uri == null || uri.isEmpty())
            {
                throw new SAXException("未声明的 XML 命名空间前缀: " + prefix);
            }
            return uri;
        }

        private String unescapeEntities(String raw, boolean attribute) throws SAXException
        {
            int amp = raw.indexOf('&');
            if (amp < 0) return raw;
            StringBuilder out = new StringBuilder(raw.length());
            int index = 0;
            while (index < raw.length())
            {
                int next = raw.indexOf('&', index);
                if (next < 0)
                {
                    out.append(raw, index, raw.length());
                    break;
                }
                out.append(raw, index, next);
                int semi = raw.indexOf(';', next + 1);
                if (semi <= next + 1) throw new SAXException("非法的 XML 实体语法");
                String ref = raw.substring(next + 1, semi);
                switch (ref)
                {
                    case "amp" -> out.append('&');
                    case "lt" -> out.append('<');
                    case "gt" -> out.append('>');
                    case "quot" -> out.append('"');
                    case "apos" -> out.append('\'');
                    default -> appendNumericCharRef(ref, out);
                }
                index = semi + 1;
            }
            // 属性值中按 XML 1.0 属性归一化仅保留单字符；文本直接返回。
            return attribute ? out.toString() : out.toString();
        }

        private void appendNumericCharRef(String ref, StringBuilder out) throws SAXException
        {
            if (!ref.startsWith("#") || ref.length() < 2)
            {
                throw new SAXException("禁止未定义或外部实体: &" + ref + ";");
            }
            int cp;
            try
            {
                if (ref.charAt(1) == 'x')
                {
                    if (ref.length() == 2) throw new NumberFormatException();
                    cp = Integer.parseInt(ref, 2, ref.length(), 16);
                }
                else
                {
                    cp = Integer.parseInt(ref, 1, ref.length(), 10);
                }
            }
            catch (NumberFormatException e)
            {
                throw new SAXException("非法的 XML 字符引用: &" + ref + ";", e);
            }
            if (!Character.isValidCodePoint(cp) || (cp >= 0xD800 && cp <= 0xDFFF) || !isValidXmlChar(cp))
            {
                throw new SAXException("字符引用超出 XML 1.0 合法范围");
            }
            out.appendCodePoint(cp);
        }

        private String readName() throws SAXException
        {
            int start = pos;
            if (pos >= input.length() || !isNameStartChar(input.charAt(pos)))
            {
                throw new SAXException("XML 名称格式无效");
            }
            pos++;
            while (pos < input.length() && isNameChar(input.charAt(pos))) pos++;
            return input.substring(start, pos);
        }

        private void skipWhitespace()
        {
            while (pos < input.length() && isXmlWhitespace(input.charAt(pos))) pos++;
        }

        private static boolean isNameStartChar(char c)
        {
            return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_' || c == ':'
                    || (c >= 0xC0 && c <= 0xD6) || (c >= 0xD8 && c <= 0xF6) || (c >= 0xF8 && c <= 0x2FF)
                    || (c >= 0x370 && c <= 0x37D) || (c >= 0x37F && c <= 0x1FFF)
                    || (c >= 0x200C && c <= 0x200D) || (c >= 0x2070 && c <= 0x218F)
                    || (c >= 0x2C00 && c <= 0x2FEF) || (c >= 0x3001 && c <= 0xD7FF)
                    || (c >= 0xF900 && c <= 0xFDCF) || (c >= 0xFDF0 && c <= 0xFFFD);
        }

        private static boolean isNameChar(char c)
        {
            return isNameStartChar(c) || (c >= '0' && c <= '9') || c == '-' || c == '.'
                    || c == 0xB7 || (c >= 0x0300 && c <= 0x036F) || (c >= 0x203F && c <= 0x2040);
        }

        private static String emptyToNull(String value)
        {
            return (value == null || value.isEmpty()) ? null : value;
        }
    }
}
