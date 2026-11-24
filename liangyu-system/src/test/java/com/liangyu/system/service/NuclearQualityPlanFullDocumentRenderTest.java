package com.liangyu.system.service;

import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.service.impl.SfNuclearQualityPlanServiceImpl;
import com.liangyu.system.utils.NuclearQualityPlanCoverWord.Revision;
import com.liangyu.system.utils.NuclearQualityPlanDocumentWord;
import com.liangyu.system.utils.NuclearQualityPlanDocumentWordTest;
import com.liangyu.system.utils.NuclearQualityPlanWorkflowSignatures;
import com.liangyu.system.utils.SupplierNuclearWordSource;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.mock.web.MockMultipartFile;

/** 显式指定输出目录时交付两种模板的实物验收文件；Word/PDF 均只在 JVM 内生成。 */
@EnabledIfSystemProperty(named="nuclear.document.outputDir",matches=".+")
class NuclearQualityPlanFullDocumentRenderTest
{
    @Test void completeWordAndPdfForBothTemplatesAndSourceModes() throws Exception
    {
        Path output=Files.createDirectories(Path.of(System.getProperty("nuclear.document.outputDir")));
        var converter=new NuclearQualityPlanDocumentConverter();
        var signature=NuclearQualityPlanDocumentWordTest.revisions().get(0);
        for(boolean cnnc:new boolean[]{true,false}) for(boolean manual:new boolean[]{true,false})
        {
            JSONObject form=NuclearQualityPlanDocumentWordTest.form(cnnc);
            byte[] source=NuclearQualityPlanDocumentWordTest.template(cnnc);
            if(!manual)
            {
                String directory=System.getProperty("nuclear.document.templateDir","");
                if(!directory.isBlank())
                {
                    source=SupplierNuclearWordSource.clean(Files.readAllBytes(Path.of(directory,cnnc ? "中核模板.docx" : "广核模板.docx")));
                    var file=new MockMultipartFile("file","原导入.docx","application/vnd.openxmlformats-officedocument.wordprocessingml.document",source);
                    JSONObject imported=cnnc ? new SfNuclearQualityPlanServiceImpl().importCnncProcessRows(file)
                            : new SfNuclearQualityPlanServiceImpl().importCgnProcessRows(file);
                    imported.getJSONObject("data").putIfAbsent("rev",form.getJSONObject("data").get("rev"));
                    form=imported;
                }
                else source=NuclearQualityPlanDocumentWord.generate(source,cnnc,form,true,List.of(signature),
                        signature.signatures().get(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN));
            }
            JSONObject data=form.getJSONObject("data");
            var revision=new Revision(data.getString(cnnc ? "rev" : "coverRev"),data.getString("state"),"本次完整导出验收",signature.signatures());
            byte[] word=NuclearQualityPlanDocumentWord.generate(source,cnnc,form,manual,List.of(revision),
                    signature.signatures().get(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN));
            String name=(cnnc ? "中核" : "广核")+"-"+(manual ? "空模板路线" : "原件路线");
            Path raw=output.resolve(name+"-raw.docx");
            Files.write(raw,word);
            byte[] docx=converter.convert(word,"word");
            Files.write(output.resolve(name+".docx"),docx);
            try(var document=new XWPFDocument(new ByteArrayInputStream(docx)))
            { assertTrue(document.getTables().size()>=(cnnc ? 3 : 4)); }
            byte[] pdf=converter.convert(word,"pdf");
            assertEquals("%PDF-",new String(pdf,0,5,java.nio.charset.StandardCharsets.US_ASCII));
            Files.write(output.resolve(name+".pdf"),pdf);
            Files.delete(raw);
        }
    }
}
