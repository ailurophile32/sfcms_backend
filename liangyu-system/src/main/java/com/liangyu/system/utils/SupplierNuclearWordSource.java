package com.liangyu.system.utils;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.LimitedStreams;
import com.liangyu.common.utils.file.SafeDocumentXml;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.xml.XMLConstants;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.springframework.web.multipart.MultipartFile;

/** 仅清理Word遗留的外部样式模板指针，不访问外部资源；其它外部引用仍由原安全校验拒绝。 */
public final class SupplierNuclearWordSource
{
    private SupplierNuclearWordSource() { }

    public static byte[] clean(byte[] source) throws Exception
    {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        boolean changed = false;
        long total = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(source)))
        {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null)
            {
                String name = entry.getName();
                if (entries.containsKey(name) || name.contains("../") || name.startsWith("/")) throw new ServiceException("Word内部路径不合法");
                byte[] bytes = LimitedStreams.limit(zip, 50L * 1024 * 1024 - total).readAllBytes(); total += bytes.length;
                if (name.toLowerCase(Locale.ROOT).endsWith(".rels"))
                {
                    var xml = SafeDocumentXml.parse(bytes);
                    var links = xml.getElementsByTagNameNS("*", "Relationship");
                    boolean removed = false;
                    for (int i = links.getLength() - 1; i >= 0; i--)
                    {
                        var link = (org.w3c.dom.Element) links.item(i);
                        if ("External".equalsIgnoreCase(link.getAttribute("TargetMode"))
                                && link.getAttribute("Type").endsWith("/attachedTemplate"))
                        { link.getParentNode().removeChild(link); removed = true; }
                    }
                    if (removed) { bytes = serialize(xml); changed = true; }
                }
                if (name.equals("word/settings.xml"))
                {
                    var xml = SafeDocumentXml.parse(bytes);
                    var templates = xml.getElementsByTagNameNS("*", "attachedTemplate");
                    if (templates.getLength() > 0)
                    {
                        for (int i = templates.getLength() - 1; i >= 0; i--) templates.item(i).getParentNode().removeChild(templates.item(i));
                        bytes = serialize(xml); changed = true;
                    }
                }
                entries.put(name, bytes);
            }
        }
        if (!changed) { NuclearQualityPlanCoverWord.validateSource(source); return source; }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output))
        {
            for (var entry : entries.entrySet())
            {
                zip.putNextEntry(new ZipEntry(entry.getKey())); zip.write(entry.getValue()); zip.closeEntry();
            }
        }
        byte[] cleaned = output.toByteArray(); NuclearQualityPlanCoverWord.validateSource(cleaned); return cleaned;
    }

    private static byte[] serialize(org.w3c.dom.Document xml) throws Exception
    {
        TransformerFactory factory = TransformerFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, ""); factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        factory.newTransformer().transform(new DOMSource(xml), new StreamResult(output)); return output.toByteArray();
    }

    public record File(MultipartFile original, byte[] content) implements MultipartFile
    {
        @Override public String getName() { return original.getName(); }
        @Override public String getOriginalFilename() { return original.getOriginalFilename(); }
        @Override public String getContentType() { return original.getContentType(); }
        @Override public boolean isEmpty() { return content.length == 0; }
        @Override public long getSize() { return content.length; }
        @Override public byte[] getBytes() { return content; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(content); }
        @Override public void transferTo(java.io.File destination) throws java.io.IOException { Files.write(destination.toPath(), content); }
    }
}
