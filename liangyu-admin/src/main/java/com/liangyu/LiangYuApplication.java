package com.liangyu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;

/**
 * 启动程序
 * 
 * @author liangyu
 */
@SpringBootApplication(exclude = { DataSourceAutoConfiguration.class })
public class LiangYuApplication
{
    public static void main(String[] args)
    {
        // System.setProperty("spring.devtools.restart.enabled", "false");
        SpringApplication.run(LiangYuApplication.class, args);
        System.out.println("(♥◠‿◠)ﾉﾞ  上发监造CMS启动成功   ლ(´ڡ`ლ)ﾞ");
    }
}
