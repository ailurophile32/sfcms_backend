package com.liangyu.common.utils.file;

import static org.junit.jupiter.api.Assertions.*;
import com.liangyu.system.utils.NuclearQualityPlanCoverWord;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DocumentParserSecurityTest
{
    @ParameterizedTest
    @ValueSource(strings={"..","a/..","a/../b","..\\b","C:/b","/absolute","a//b","a/./b","a/CON.txt"})
    void rejectsUnsafeZipSegmentsInBothSharedAndWordValidators(String entry) throws Exception
    {
        assertThrows(RuntimeException.class, () -> SafeFilePaths.zipEntryName(entry));
        var output = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(output))
        { zip.putNextEntry(new ZipEntry(entry)); zip.write(new byte[]{1}); zip.closeEntry(); }
        assertThrows(Exception.class, () -> NuclearQualityPlanCoverWord.validateSource(output.toByteArray()));
    }

    @Test void acceptsLegitimatePackagePathsAndXml() throws Exception
    {
        assertEquals("word/_rels/document.xml.rels", SafeFilePaths.zipEntryName("word/_rels/document.xml.rels"));
        assertEquals("word", SafeFilePaths.zipEntryName("word/"));
        assertEquals("Relationships", SafeDocumentXml.parse("<Relationships/>".getBytes()).getDocumentElement().getNodeName());
    }

    @ParameterizedTest
    @ValueSource(strings={
            "<!DOCTYPE x [<!ENTITY e SYSTEM 'file:///never-read'>]><x>&e;</x>",
            "<!DOCTYPE x [<!ENTITY % e SYSTEM 'http://127.0.0.1:1/never-call'>%e;]><x/>",
            "<x xmlns:xi='http://www.w3.org/2001/XInclude'><xi:include href='file:///never-read'/></x>",
            "<x>&custom;</x>",
            "<x><y></x></y>",
            "<a/><b/>",
            "<x/>trailing"})
    void rejectsExternalEntitiesAndMalformedXml(String xml)
    { assertThrows(Exception.class, () -> SafeDocumentXml.parse(xml.getBytes(StandardCharsets.UTF_8))); }

    @Test void parsesBomXmlDeclarationNamespacesEntitiesAndCdata() throws Exception
    {
        byte[] bom = new byte[] { (byte) 0xEF, (byte) 0xBB, (byte) 0xBF };
        byte[] body = ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<!-- rels -->"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Target=\"word/document.xml\" note=\"A&amp;B &#x2F; &#47;\">"
                + "<![CDATA[<raw>&tag]]></Relationship></Relationships>").getBytes(StandardCharsets.UTF_8);
        byte[] xml = new byte[bom.length + body.length];
        System.arraycopy(bom, 0, xml, 0, bom.length);
        System.arraycopy(body, 0, xml, bom.length, body.length);

        var doc = SafeDocumentXml.parse(xml);
        var rels = doc.getElementsByTagNameNS("*", "Relationship");
        assertEquals(1, rels.getLength());
        var rel = (org.w3c.dom.Element) rels.item(0);
        assertEquals("word/document.xml", rel.getAttribute("Target"));
        assertEquals("A&B / /", rel.getAttribute("note"));
        assertEquals("<raw>&tag", rel.getTextContent());
    }

    @ParameterizedTest
    @ValueSource(strings = { "UTF-16LE", "UTF-16BE" })
    void parsesUtf16BomDocuments(String charsetName) throws Exception
    {
        byte[] xml = "\uFEFF<Relationships><Relationship Id=\"r1\"/></Relationships>".getBytes(charsetName);
        var doc = SafeDocumentXml.parse(xml);
        var rels = doc.getElementsByTagNameNS("*", "Relationship");
        assertEquals(1, rels.getLength());
        assertEquals("r1", ((org.w3c.dom.Element) rels.item(0)).getAttribute("Id"));
    }

    @Test void rejectsExcessiveNestingDepth()
    {
        String deep = "<a>".repeat(260) + "</a>".repeat(260);
        assertThrows(org.xml.sax.SAXException.class,
                () -> SafeDocumentXml.parse(deep.getBytes(StandardCharsets.UTF_8)));
    }
}
