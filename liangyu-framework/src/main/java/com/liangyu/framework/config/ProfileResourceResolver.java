package com.liangyu.framework.config;

import java.io.IOException;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.resource.PathResourceResolver;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.SafeFilePaths;

/** 静态资源也遵守文件边界，避免绕过通用下载的私有目录与符号链接检查。 */
public class ProfileResourceResolver extends PathResourceResolver
{
    @Override
    protected Resource getResource(String resourcePath, Resource location) throws IOException
    {
        Resource resource = super.getResource(resourcePath, location);
        if (resource == null) return null;
        try
        {
            SafeFilePaths.publicProfileFile(resource.getFile().toPath());
            return resource;
        }
        catch (ServiceException | IOException exception)
        {
            return null;
        }
    }
}
