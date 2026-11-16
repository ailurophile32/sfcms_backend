package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSONObject;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** 可通过supplier.fixture.dir对本次用户给出的真实文件重复验收，不把机器路径写死在测试中。 */
class SupplierNuclearQualityPlanImportTest
{
    @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }

    @Test void importsAllProvidedWordExamplesWithoutWorkflowDependencies() throws Exception
    {
        String directory = System.getProperty("supplier.fixture.dir");
        Assumptions.assumeTrue(directory != null, "真实案例目录通过Maven属性提供");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServletPath("/planManagement/supplierNuclearQualityPlan/import/cgn");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        SfNuclearQualityPlanServiceImpl service = new SfNuclearQualityPlanServiceImpl();
        int count = 0;
        try (var files = Files.walk(Path.of(directory)))
        {
            for (Path file : files.filter(path -> path.toString().endsWith(".docx") && !path.getFileName().toString().startsWith("~$")).toList())
            {
                MockMultipartFile input = new MockMultipartFile("file", file.getFileName().toString(),
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document", Files.readAllBytes(file));
                boolean cnnc = file.toString().contains("中核");
                JSONObject result = cnnc ? service.importCnncProcessRows(input) : service.importCgnProcessRows(input);
                if (file.getFileName().toString().contains("阳江"))
                {
                    JSONObject data = result.getJSONObject("data");
                    assertEquals("2026-11-03", data.getString("coverDate"));
                    assertEquals("Q0.934.2071", data.getString("internalFileNo"));
                    assertTrue(data.getString("planTitle").contains("阳江"));
                    assertFalse(data.getString("participant2").isBlank());
                }
                if (cnnc)
                {
                    JSONObject data = result.getJSONObject("data");
                    assertEquals("中核国电漳州能源有限公司(ZGZEC)", data.getString("participantD"));
                    assertEquals(2, data.getJSONArray("externalSignatureRows").size());
                }
                boolean coverOnly = file.getFileName().toString().contains("封面");
                assertEquals(coverOnly, result.getBooleanValue("coverOnly"), file.toString());
                if (coverOnly || cnnc)
                    com.liangyu.system.utils.NuclearQualityPlanCoverWord.validate(com.liangyu.system.utils.SupplierNuclearWordSource.clean(Files.readAllBytes(file)), cnnc);
                if (!coverOnly)
                {
                    JSONObject preview = service.previewSupplierWord(input);
                    assertEquals(cnnc ? 1 : 0, preview.getIntValue("templateType"));
                    if (file.getFileName().toString().startsWith("FYY31890"))
                    {
                        assertEquals(25, preview.getIntValue("total"));
                        assertEquals("漳州核电厂", preview.getJSONObject("data").getString("projectName"));
                    }
                    if (file.getFileName().toString().contains("20250523"))
                    {
                        assertEquals(20, preview.getIntValue("total"));
                        assertEquals("励磁系统", preview.getJSONObject("data").getString("process"));
                        assertEquals("A", preview.getJSONObject("data").getString("coverRev"));
                        assertEquals("Q0.934.1871", preview.getJSONObject("data").getString("qualityPlanNo"));
                    }
                    assertTrue(preview.getJSONArray(cnnc ? "qualityRows" : "processRows").stream()
                        .noneMatch(value -> "section".equals(((JSONObject) value).getString("rowType"))));
                    assertFalse(result.getJSONArray(cnnc ? "qualityRows" : "processRows").isEmpty(), file.toString());
                    assertEquals(cnnc || file.toString().contains("阳江") ? "4" : "3",
                            result.getJSONObject("data").getString("participantCount"), file.toString());
                }
                count++;
            }
        }
        assertEquals(5, count);
    }
}
