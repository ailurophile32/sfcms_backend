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
            "<x xmlns:xi='http://www.w3.org/2001/XInclude'><xi:include href='file:///never-read'/></x>"})
    void rejectsExternalEntitiesAndIncludes(String xml)
    { assertThrows(Exception.class, () -> SafeDocumentXml.parse(xml.getBytes(StandardCharsets.UTF_8))); }
}
