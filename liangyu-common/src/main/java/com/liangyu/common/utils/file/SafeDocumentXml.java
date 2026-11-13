package com.liangyu.common.utils.file;

import java.io.ByteArrayInputStream;
import java.util.ArrayDeque;
import java.util.Deque;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

/** DOCX 元数据解析只允许包内 XML；任何外部实体或外部包含请求均失败。 */
public final class SafeDocumentXml
{
    private static final String XINCLUDE_NS = "http://www.w3.org/2001/XInclude";
    private static final int MAX_DEPTH = 256;

    private SafeDocumentXml() { }

    public static Document parse(byte[] xml) throws Exception
    {
        if (xml == null || xml.length == 0) throw new SAXException("XML 内容不能为空");
        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setXIncludeAware(false);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);

        SAXParser parser = factory.newSAXParser();
        try
        {
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        }
        catch (SAXException ignored)
        {
            // 部分精简 JAXP 解析器不支持该属性，已通过 disallow-doctype-decl 禁止外部 DTD。
        }

        DocumentBuilderFactory domFactory = DocumentBuilderFactory.newInstance();
        domFactory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        domFactory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        domFactory.setNamespaceAware(true);
        Document document = domFactory.newDocumentBuilder().newDocument();
        Deque<Element> stack = new ArrayDeque<>();

        // 通过只构建空 DOM 的 SAX 事件流完成解析，彻底规避 DocumentBuilder.parse 入口。
        parser.parse(new ByteArrayInputStream(xml), new DefaultHandler()
        {
            @Override public InputSource resolveEntity(String publicId, String systemId) throws SAXException
            {
                throw new SAXException("禁止外部实体");
            }

            @Override public void startElement(String uri, String localName, String qName, Attributes attributes)
                    throws SAXException
            {
                if (XINCLUDE_NS.equals(uri)) throw new SAXException("禁止外部包含");
                if (stack.size() >= MAX_DEPTH) throw new SAXException("XML 嵌套层级过深");
                String name = (qName == null || qName.isEmpty()) ? localName : qName;
                Element element = document.createElementNS(uri == null || uri.isEmpty() ? null : uri, name);
                for (int i = 0; i < attributes.getLength(); i++)
                {
                    String attrUri = attributes.getURI(i);
                    String attrQName = attributes.getQName(i);
                    String attrLocal = attributes.getLocalName(i);
                    String attrName = (attrQName == null || attrQName.isEmpty()) ? attrLocal : attrQName;
                    String attrValue = attributes.getValue(i);
                    if (attrUri == null || attrUri.isEmpty()) element.setAttribute(attrName, attrValue);
                    else element.setAttributeNS(attrUri, attrName, attrValue);
                }
                if (stack.isEmpty()) document.appendChild(element);
                else stack.peek().appendChild(element);
                stack.push(element);
            }

            @Override public void characters(char[] ch, int start, int length)
            {
                if (!stack.isEmpty() && length > 0)
                {
                    stack.peek().appendChild(document.createTextNode(new String(ch, start, length)));
                }
            }

            @Override public void endElement(String uri, String localName, String qName)
            {
                if (!stack.isEmpty()) stack.pop();
            }

            @Override public void error(SAXParseException e) throws SAXException { throw e; }

            @Override public void fatalError(SAXParseException e) throws SAXException { throw e; }
        });
        return document;
    }
}