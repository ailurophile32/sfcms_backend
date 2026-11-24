package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.apache.poi.xwpf.usermodel.Document;

/** 流程图复用正文JSON和业务附件存储；保存及导出均校验真实图片。 */
public final class NuclearQualityPlanFlowImage
{
    public static final String FIELD = "ddpProcessFlowImage";
    private NuclearQualityPlanFlowImage() { }
    public record Image(byte[] bytes, int type, int width, int height) { }

    /** 缺省沿用；null表示删除。非正文编辑节点及历史版本不可修改。 */
    public static void preserve(SfNuclearQualityPlan incoming, SfNuclearQualityPlan current, boolean editable, boolean explicitlyCleared)
    {
        JSONObject previous = JSON.parseObject(current.getFormJson());
        JSONObject next = JSON.parseObject(incoming.getFormJson());
        if (next == null) next = new JSONObject();
        if (editable && explicitlyCleared) next.remove(FIELD);
        else if (!editable || !next.containsKey(FIELD))
        {
            next.remove(FIELD);
            if (previous != null && previous.containsKey(FIELD)) next.put(FIELD, previous.get(FIELD));
        }
        incoming.setFormJson(next.toJSONString());
    }

    public static Image read(JSONObject form)
    {
        Object value = form.get(FIELD);
        if (value == null) return null;
        if (!(value instanceof JSONObject image) || !(image.get("fileName") instanceof String fileName))
            throw new ServiceException("工序流程图格式不正确");
        String prefix = "/profile/upload/";
        if (!fileName.startsWith(prefix) || fileName.contains("\\") || !fileName.toLowerCase(Locale.ROOT).matches(".*\\.(png|jpe?g)$"))
            throw new ServiceException("工序流程图必须为上传的PNG或JPEG图片");
        try
        {
            Path root = Path.of(LiangYuConfig.getUploadPath()).toAbsolutePath().normalize().toRealPath();
            Path path = root.resolve(fileName.substring(prefix.length())).normalize();
            if (!path.startsWith(root) || !Files.isRegularFile(path)) throw new ServiceException("工序流程图文件不存在或路径无效，请重新上传");
            path = path.toRealPath();
            if (!path.startsWith(root)) throw new ServiceException("工序流程图路径无效");
            long size = Files.size(path);
            if (size == 0 || size > FileUploadUtils.DEFAULT_MAX_SIZE) throw new ServiceException("工序流程图必须为非空图片且不能超过10MB");
            byte[] bytes = Files.readAllBytes(path);
            try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes)))
            {
                var readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) throw new ServiceException("工序流程图不是有效图片，请重新上传");
                var reader = readers.next();
                try
                {
                    String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                    boolean png = fileName.toLowerCase(Locale.ROOT).endsWith(".png");
                    if (!(png ? format.equals("png") : format.equals("jpeg"))) throw new ServiceException("工序流程图实际格式与扩展名不一致");
                    reader.setInput(input);
                    int width = reader.getWidth(0), height = reader.getHeight(0);
                    // 限制解码内存，避免很小的压缩文件展开为超大位图。
                    if ((long) width * height > 40_000_000) throw new ServiceException("工序流程图分辨率不能超过4000万像素");
                    if (reader.read(0) == null) throw new ServiceException("工序流程图无法解码，请重新上传");
                    return new Image(bytes, png ? Document.PICTURE_TYPE_PNG : Document.PICTURE_TYPE_JPEG, width, height);
                }
                finally { reader.dispose(); }
            }
        }
        catch (ServiceException error) { throw error; }
        catch (Exception error) { throw new ServiceException("工序流程图无法读取，请重新上传图片"); }
    }
}
