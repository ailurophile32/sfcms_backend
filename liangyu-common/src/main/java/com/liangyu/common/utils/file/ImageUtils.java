package com.liangyu.common.utils.file;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Path;
import com.liangyu.common.utils.http.HttpEndpointPolicy;
import com.liangyu.common.utils.http.HttpUtils;
import java.util.Arrays;
import org.apache.poi.util.IOUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.utils.StringUtils;

/**
 * 图片处理工具类
 *
 * @author liangyu
 */
public class ImageUtils
{
    private static final Logger log = LoggerFactory.getLogger(ImageUtils.class);

    public static byte[] getImage(String imagePath)
    {
        InputStream is = getFile(imagePath);
        try
        {
            return IOUtils.toByteArray(is);
        }
        catch (Exception e)
        {
            log.error("图片加载异常 {}", e);
            return null;
        }
        finally
        {
            IOUtils.closeQuietly(is);
        }
    }

    public static InputStream getFile(String imagePath)
    {
        try
        {
            byte[] result = readFile(imagePath);
            result = Arrays.copyOf(result, result.length);
            return new ByteArrayInputStream(result);
        }
        catch (Exception e)
        {
            log.error("获取图片异常 {}", e);
        }
        return null;
    }

    /**
     * 读取文件为字节数据
     * 
     * @param url 地址
     * @return 字节数据
     */
    public static byte[] readFile(String url)
    {
        InputStream in = null;
        try
        {
            if (url.startsWith("http"))
            {
                URL urlObj = HttpEndpointPolicy.requireAllowed(url, HttpUtils.getAllowedOrigins()).toURL();
                URLConnection urlConnection = urlObj.openConnection();
                if (urlConnection instanceof HttpURLConnection httpConn)
                {
                    httpConn.setInstanceFollowRedirects(false);
                }
                urlConnection.setConnectTimeout(30 * 1000);
                urlConnection.setReadTimeout(60 * 1000);
                urlConnection.setDoInput(true);
                in = urlConnection.getInputStream();
            }
            else
            {
                Path baseDir = Path.of(LiangYuConfig.getProfile()).toAbsolutePath().normalize();
                String relative = StringUtils.stripStart(StringUtils.substringAfter(url, Constants.RESOURCE_PREFIX), "/\\");
                Path downloadPath = baseDir.resolve(relative).normalize();
                if (!downloadPath.startsWith(baseDir))
                {
                    throw new IllegalArgumentException("非法文件路径");
                }
                in = new FileInputStream(downloadPath.toFile());
            }
            return IOUtils.toByteArray(in);
        }
        catch (Exception e)
        {
            log.error("获取文件路径异常 {}", e);
            return null;
        }
        finally
        {
            IOUtils.closeQuietly(in);
        }
    }
}
