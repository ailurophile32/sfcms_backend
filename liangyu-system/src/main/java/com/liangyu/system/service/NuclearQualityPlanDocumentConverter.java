package com.liangyu.system.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** 同一份完整Word刷新目录/分页后交付Word或PDF；不启动常驻转换服务。 */
@Service
public class NuclearQualityPlanDocumentConverter
{
    @Value("${liangyu.document-converter.command:}")
    private String command = "";

    // ponytail: WPS COM按单实例串行处理；并发量增加时再改为独立转换服务。
    /** 刷新完整Word的目录和分页，输出指定格式；只清理本次创建的目录及进程。 */
    public synchronized byte[] convert(byte[] word, String format)
    {
        Path directory = null;
        try
        {
            if (!List.of("word","pdf").contains(format)) throw new ServiceException("导出格式仅支持Word或PDF");
            directory = Files.createTempDirectory("sfjz-nuclear-document-");
            Path input = directory.resolve("source.docx"), output = directory.resolve(format.equals("pdf") ? "result.pdf" : "result.docx");
            Files.write(input, word);
            if (command.isBlank() && System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win"))
            {
                Path script = directory.resolve("render.ps1");
                try (var resource = new org.springframework.core.io.ClassPathResource("templates/nuclear-document-render.ps1").getInputStream())
                { Files.write(script,resource.readAllBytes()); }
                ProcessBuilder builder = new ProcessBuilder("powershell.exe", "-NoLogo", "-NoProfile", "-NonInteractive",
                        "-WindowStyle", "Hidden", "-ExecutionPolicy", "Bypass", "-File", script.toString());
                builder.environment().put("SFJZ_DOCUMENT_INPUT",input.toString());
                builder.environment().put("SFJZ_DOCUMENT_OUTPUT",output.toString());
                builder.environment().put("SFJZ_DOCUMENT_WORD",directory.resolve("result.docx").toString());
                builder.environment().put("SFJZ_DOCUMENT_FORMAT",format);
                builder.environment().put("SFJZ_DOCUMENT_PIDS",directory.resolve("office-pids.json").toString());
                run(builder,directory);
            }
            else
            {
                String executable = command.isBlank() ? "soffice" : command;
                Path layout = Files.createDirectory(directory.resolve("layout"));
                run(office(executable,directory,"docx",layout,input),directory);
                Path refreshed = layout.resolve("source.docx");
                if (format.equals("word")) Files.copy(refreshed,output);
                else
                {
                    Path pdf = Files.createDirectory(directory.resolve("pdf"));
                    run(office(executable,directory,"pdf:writer_pdf_Export",pdf,refreshed),directory);
                    Files.copy(pdf.resolve("source.pdf"),output);
                }
            }
            if (!Files.isRegularFile(output) || Files.size(output) == 0) throw new ServiceException("文档排版引擎没有生成有效文件");
            byte[] bytes = Files.readAllBytes(output);
            if (format.equals("pdf") && (bytes.length < 5 || !new String(bytes,0,5,StandardCharsets.US_ASCII).equals("%PDF-")))
                throw new ServiceException("文档排版引擎返回的文件不是有效PDF");
            if (format.equals("word") && org.apache.poi.poifs.filesystem.FileMagic.valueOf(bytes) != org.apache.poi.poifs.filesystem.FileMagic.OOXML)
                throw new ServiceException("文档排版引擎返回的文件不是有效Word");
            return bytes;
        }
        catch (ServiceException error)
        { logConversionFailure(directory,format,error); throw error; }
        catch (InterruptedException error)
        {
            Thread.currentThread().interrupt();
            logConversionFailure(directory,format,error);
            throw new ServiceException("文档转换已中断，请重试");
        }
        catch (Exception error)
        {
            logConversionFailure(directory,format,error);
            ServiceException wrapped = new ServiceException("完整文档排版或PDF转换失败，请检查服务器Office能力或liangyu.document-converter.command配置");
            wrapped.initCause(error); throw wrapped;
        }
        finally
        {
            if (directory != null)
            {
                cleanupOffice(directory.resolve("office-pids.json"));
                try (var paths = Files.walk(directory))
                { for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path); }
                catch (Exception error) { org.slf4j.LoggerFactory.getLogger(getClass()).warn("文档转换临时目录清理失败：{}", directory, error); }
            }
        }
    }

    /** 清理临时目录前记录异常链及引擎输出，诊断读取失败不能覆盖原始异常。 */
    private void logConversionFailure(Path directory, String format, Exception error)
    {
        String diagnostic = "（未生成排版引擎日志）";
        try
        {
            if (directory != null && Files.isRegularFile(directory.resolve("engine.log")))
            {
                // 部分Windows引擎混用编码；用替换字符保留可读内容，避免解码异常掩盖真正错误。
                String output = new String(Files.readAllBytes(directory.resolve("engine.log")),StandardCharsets.UTF_8);
                diagnostic = output.substring(Math.max(0,output.length()-6000));
            }
        }
        catch (Exception diagnosticError) { diagnostic = "读取排版引擎日志失败：" + diagnosticError; }
        String os = System.getProperty("os.name", "");
        String engine = command.isBlank()
                ? (os.toLowerCase(Locale.ROOT).contains("win") ? "Windows COM: Word.Application / powershell.exe" : "soffice")
                : command;
        org.slf4j.LoggerFactory.getLogger(getClass()).error(
                "完整文档转换失败：format={}，engine={}，os={}，user={}，directory={}，engineOutput={}",
                format,engine,os,System.getProperty("user.name", ""),directory,diagnostic,error);
    }

    private ProcessBuilder office(String executable, Path directory, String format, Path output, Path input)
    {
        return new ProcessBuilder(executable,"-env:UserInstallation=" + directory.resolve("profile").toUri(),"--headless",
                "--nologo","--nodefault","--nofirststartwizard","--convert-to",format,"--outdir",output.toString(),input.toString());
    }

    private void run(ProcessBuilder builder, Path directory) throws Exception
    {
        Process process = builder.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(directory.resolve("engine.log").toFile())).start();
        org.slf4j.LoggerFactory.getLogger(getClass()).info("启动本次文档排版进程pid={}",process.pid());
        try
        {
            if (!process.waitFor(120, TimeUnit.SECONDS)) throw new ServiceException("完整文档转换超过120秒，请重试或联系管理员检查排版引擎");
            if (process.exitValue() != 0)
            {
                ServiceException error = new ServiceException("完整文档排版失败，请检查模板及服务器排版引擎");
                error.initCause(new IllegalStateException("排版进程非正常退出：pid=" + process.pid() + "，exit=" + process.exitValue()));
                throw error;
            }
        }
        finally
        {
            List<ProcessHandle> children = new ArrayList<>(process.descendants().toList());
            for (ProcessHandle child : children) if (child.isAlive()) child.destroy();
            if (process.isAlive()) process.destroy();
            if (!process.waitFor(3,TimeUnit.SECONDS)) process.destroyForcibly();
            for (ProcessHandle child : children) if (child.isAlive()) child.destroyForcibly();
        }
    }

    /** COM子进程经DCOM启动，只有本次记录的PID及开始时间均匹配时才清理。 */
    private void cleanupOffice(Path record)
    {
        try
        {
            if (!Files.isRegularFile(record)) return;
            String json = Files.readString(record,StandardCharsets.UTF_8).replace("\uFEFF","").strip();
            JSONArray items = json.startsWith("[") ? JSON.parseArray(json) : JSONArray.of(JSON.parseObject(json));
            for (int i = 0; i < items.size(); i++)
            {
                JSONObject item = items.getJSONObject(i);
                ProcessHandle.of(item.getLongValue("pid")).filter(ProcessHandle::isAlive).ifPresent(process -> {
                    var info = process.info();
                    Instant expected = Instant.parse(item.getString("startedAt"));
                    if (info.startInstant().isPresent() && Math.abs(Duration.between(expected,info.startInstant().get()).toMillis()) < 1000
                            && info.commandLine().orElse("").matches("(?is).*(?:/Automation|-Embedding).*$"))
                    {
                        process.destroy();
                        try { process.onExit().get(3,TimeUnit.SECONDS); } catch (Exception ignored) { if (process.isAlive()) process.destroyForcibly(); }
                        if (process.isAlive()) org.slf4j.LoggerFactory.getLogger(getClass()).error("本次Office进程清理未完成pid={}",process.pid());
                    }
                });
            }
        }
        catch (Exception error) { org.slf4j.LoggerFactory.getLogger(getClass()).warn("本次Office进程退出核验失败",error); }
    }
}
