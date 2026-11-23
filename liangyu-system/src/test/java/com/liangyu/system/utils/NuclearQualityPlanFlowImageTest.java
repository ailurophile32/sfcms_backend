package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.service.impl.SfNuclearQualityPlanServiceImpl;
import java.awt.Color;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

class NuclearQualityPlanFlowImageTest
{
    @TempDir Path directory;
    private String profile;
    @BeforeEach void setup() throws Exception
    {
        profile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(directory.toString());
        Files.createDirectories(directory.resolve("upload"));
    }
    @AfterEach void restore() { new LiangYuConfig().setProfile(profile); }

    private JSONObject image(boolean png, int width, int height) throws Exception
    {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        graphics.setColor(Color.WHITE); graphics.fillRect(0, 0, width, height);
        graphics.setColor(new Color(0x225588)); graphics.setFont(new Font("SansSerif", Font.PLAIN, 24));
        for (int i = 0; i < 3; i++)
        {
            int y = 30 + i * (height / 3);
            graphics.drawRect(20, y, width - 40, height / 4);
            graphics.drawString("Process " + (i + 1), 30, y + 35);
        }
        graphics.dispose();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        String extension = png ? "png" : "jpg";
        ImageIO.write(image, extension, bytes);
        Files.write(directory.resolve("upload/flow." + extension), bytes.toByteArray());
        return JSONObject.of("uid", "1", "name", "流程图." + extension, "fileName", "/profile/upload/flow." + extension, "size", bytes.size());
    }
    private SfNuclearQualityPlan plan(JSONObject form)
    {
        var plan = new SfNuclearQualityPlan(); plan.setFormJson(form.toJSONString()); plan.setTemplateType(1); plan.setPlanScope(0);
        return plan;
    }

    @Test void optionalImagePreservesOmittedValueAndAllowsExplicitDeletionOnlyWhenEditable() throws Exception
    {
        var form = JSONObject.of(NuclearQualityPlanFlowImage.FIELD, image(true, 100, 200));
        var saved = plan(form);
        var incoming = plan(new JSONObject());
        NuclearQualityPlanFlowImage.preserve(incoming, saved, true, false);
        assertEquals(form, JSON.parseObject(incoming.getFormJson()));
        incoming = plan(JSONObject.of(NuclearQualityPlanFlowImage.FIELD, null));
        NuclearQualityPlanFlowImage.preserve(incoming, saved, true, true);
        assertFalse(JSON.parseObject(incoming.getFormJson()).containsKey(NuclearQualityPlanFlowImage.FIELD));
        assertNull(NuclearQualityPlanFlowImage.read(JSON.parseObject(incoming.getFormJson())));
        NuclearQualityPlanFlowImage.preserve(incoming, saved, false, true);
        assertEquals(form, JSON.parseObject(incoming.getFormJson()));
        assertNull(NuclearQualityPlanFlowImage.read(new JSONObject()));
    }

    @Test void rejectsInvalidTypePathMissingEmptyOversizedAndDisguisedFiles() throws Exception
    {
        var metadata = image(true, 100, 200);
        var form = JSONObject.of(NuclearQualityPlanFlowImage.FIELD, metadata);
        assertEquals(100, NuclearQualityPlanFlowImage.read(form).width());
        for (Object invalid : List.of("not an object", JSONObject.of("fileName", "https://example.com/flow.png"),
                JSONObject.of("fileName", "/profile/upload/../outside.png"), JSONObject.of("fileName", "/profile/upload/missing.png"),
                JSONObject.of("fileName", "/profile/upload/flow.gif"), JSONObject.of("fileName", "/profile/upload/..\\flow.png")))
            assertThrows(ServiceException.class, () -> NuclearQualityPlanFlowImage.read(JSONObject.of(NuclearQualityPlanFlowImage.FIELD, invalid)));
        Path file = directory.resolve("upload/flow.png");
        Files.write(file, new byte[0]);
        assertThrows(ServiceException.class, () -> NuclearQualityPlanFlowImage.read(form));
        Files.write(file, new byte[10 * 1024 * 1024 + 1]);
        assertThrows(ServiceException.class, () -> NuclearQualityPlanFlowImage.read(form));
        Files.writeString(file, "not a picture");
        assertThrows(ServiceException.class, () -> NuclearQualityPlanFlowImage.read(form));
        image(false, 100, 200);
        Files.copy(directory.resolve("upload/flow.jpg"), file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        assertThrows(ServiceException.class, () -> NuclearQualityPlanFlowImage.read(form));
    }

    @Test void imageIsDraftContentAndStableSnapshotAndSurvivesCopyAndUpgrade() throws Exception
    {
        var metadata = image(true, 100, 200);
        var form = JSONObject.of(NuclearQualityPlanFlowImage.FIELD, metadata);
        var saved = plan(form);
        var service = new SfNuclearQualityPlanServiceImpl();
        assertEquals(true, ReflectionTestUtils.invokeMethod(service, "hasDraftContent", saved));
        var before = SfNuclearQualityPlanSnapshot.capture(saved);
        metadata.put("uid", "new-ui-id"); metadata.put("url", "http://other-host/profile/upload/flow.png");
        saved.setFormJson(form.toJSONString());
        assertEquals(before, SfNuclearQualityPlanSnapshot.capture(saved));
        String copied = ReflectionTestUtils.invokeMethod(service, "copyFormJson", saved, "COPY-1", "复制计划");
        String upgraded = ReflectionTestUtils.invokeMethod(service, "upgradeFormJson", saved, "B", "升版", "alice", true, true);
        assertEquals(metadata, JSON.parseObject(copied).getJSONObject(NuclearQualityPlanFlowImage.FIELD));
        assertEquals(metadata, JSON.parseObject(upgraded).getJSONObject(NuclearQualityPlanFlowImage.FIELD));
        var removed = plan(JSONObject.of(NuclearQualityPlanFlowImage.FIELD, null));
        assertNotEquals(before, SfNuclearQualityPlanSnapshot.capture(removed));
        var changes = WorkflowBusinessFormAudit.diff(com.liangyu.system.enums.BusinessFormKey.NUCLEAR_QUALITY_PLAN,
                WorkflowBusinessFormAudit.capture(saved), WorkflowBusinessFormAudit.capture(removed));
        assertFalse(changes.isEmpty());
        assertTrue(changes.stream().allMatch(change -> change.getLabel().contains("工序流程图")));
    }

    @ParameterizedTest @CsvSource({"true,true,true", "true,false,true", "false,true,true", "false,false,true",
            "true,true,false", "true,false,false", "false,true,false", "false,false,false"})
    void embedsExactImageAtEndWithAspectRatioAndKeepsSourceUnchanged(boolean cnnc, boolean manual, boolean png) throws Exception
    {
        int width = png ? 400 : 1800, height = png ? 2400 : 600;
        var metadata = image(png, width, height);
        var form = NuclearQualityPlanDocumentWordTest.form(cnnc);
        form.put(NuclearQualityPlanFlowImage.FIELD, metadata);
        byte[] source = NuclearQualityPlanDocumentWordTest.template(cnnc);
        byte[] original = source.clone();
        var revisions = NuclearQualityPlanDocumentWordTest.revisions();
        byte[] word = NuclearQualityPlanDocumentWord.generate(source, cnnc, form, manual, revisions,
                revisions.get(0).signatures().get(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN));
        assertArrayEquals(original, source);
        try (var document = new XWPFDocument(new ByteArrayInputStream(word)))
        {
            var paragraphs = document.getParagraphs();
            var heading = paragraphs.get(paragraphs.size()-2);
            assertEquals("工艺流程图", heading.getText());
            assertTrue(heading.isPageBreak());
            if (cnnc)
            {
                var boundary = paragraphs.get(paragraphs.size()-3);
                assertTrue(boundary.getCTP().getPPr().isSetSectPr());
                assertTrue(boundary.getRuns().isEmpty(), "保留分节，但不能重复手工分页");
            }
            var run = paragraphs.get(paragraphs.size()-1).getRuns().get(0);
            var pictures = run.getEmbeddedPictures(); assertEquals(1, pictures.size());
            assertArrayEquals(NuclearQualityPlanFlowImage.read(form).bytes(), pictures.get(0).getPictureData().getData());
            var extent = run.getCTR().getDrawingArray(0).getInlineArray(0).getExtent();
            assertEquals((double) width / height, (double) extent.getCx() / extent.getCy(), 0.00001);
            assertTrue(extent.getCx() <= (cnnc ? 9014L : 14853L) * 635); assertTrue(extent.getCy() <= (cnnc ? 11558L : 7521L) * 635);
            assertEquals(cnnc ? 3 : manual ? 4 : 5, document.getTables().size());
        }
        Path evidence = Path.of("target/nuclear-flow-image-evidence"); Files.createDirectories(evidence);
        Files.write(evidence.resolve((cnnc ? "cnnc" : "cgn") + (manual ? "-manual-" : "-source-") + (png ? "tall" : "wide") + ".docx"), word);
    }
}
