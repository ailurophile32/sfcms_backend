package com.liangyu.framework.config;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.FileSystemResource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.servlet.resource.ResourceHttpRequestHandler;
import com.liangyu.common.config.LiangYuConfig;

class ProfileResourceResolverTest
{
    @Test void staticHandlerCannotServePrivateFiles(@TempDir Path profile) throws Exception
    {
        String oldProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(profile.toString());
        try
        {
            for (String dir : java.util.List.of("upload", "download", "electronicSignature", "export-templates"))
                Files.writeString(Files.createDirectory(profile.resolve(dir)).resolve("secret.txt"), dir);
            var handler = new ResourceHttpRequestHandler();
            handler.setServletContext(new MockServletContext());
            handler.setLocations(java.util.List.of(new FileSystemResource(profile.toString() + "/")));
            handler.setResourceResolvers(java.util.List.of(new ProfileResourceResolver()));
            handler.afterPropertiesSet();
            var publicResponse = new MockHttpServletResponse();
            handler.handleRequest(request("upload/secret.txt"), publicResponse);
            assertEquals("upload", publicResponse.getContentAsString());
            for (String path : java.util.List.of("download/secret.txt", "electronicSignature/secret.txt",
                    "Download/secret.txt", "ELECTRONICSIGNATURE/secret.txt", "upload/../download/secret.txt",
                    "export-templates/secret.txt", "EXPORT-TEMPLATES/secret.txt"))
                assertThrows(NoResourceFoundException.class,
                        () -> handler.handleRequest(request(path), new MockHttpServletResponse()), path);
        }
        finally { new LiangYuConfig().setProfile(oldProfile); }
    }

    private MockHttpServletRequest request(String path)
    {
        var request = new MockHttpServletRequest("GET", "/profile/" + path);
        request.setAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE, path);
        return request;
    }
}
