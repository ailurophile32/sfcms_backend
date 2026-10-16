package com.liangyu.common.license;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * 与桌面运行时一致的设备指纹 V1 计算规则。这里只接收本机采集结果，不接收环境变量或客户端摘要。
 */
public final class DeviceFingerprintV1
{
    private static final Iterable<String> PRIMARY =
            Arrays.asList("systemUuid", "biosSerial", "baseboardSerial");
    private static final Iterable<String> FALLBACK =
            Arrays.asList("systemVolumeSerial", "machineGuid");
    private static final String WINDOWS_POWERSHELL =
            "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe";
    private static final String WINDOWS_QUERY =
            "$ErrorActionPreference='Stop';"
            + "[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false);"
            + "$system=Get-CimInstance Win32_ComputerSystemProduct;"
            + "$bios=Get-CimInstance Win32_BIOS;"
            + "$baseboard=Get-CimInstance Win32_BaseBoard;"
            + "$systemDrive=(Get-CimInstance Win32_OperatingSystem).SystemDrive;"
            + "$volume=Get-CimInstance Win32_LogicalDisk|Where-Object{$_.DeviceID -eq $systemDrive};"
            + "$machineGuid=(Get-ItemProperty -LiteralPath 'HKLM:\\SOFTWARE\\Microsoft\\Cryptography').MachineGuid;"
            + "$values=[ordered]@{systemUuid=[string]$system.UUID;biosSerial=[string]$bios.SerialNumber;"
            + "baseboardSerial=[string]$baseboard.SerialNumber;systemVolumeSerial=[string]$volume.VolumeSerialNumber;"
            + "machineGuid=[string]$machineGuid};"
            + "$values.GetEnumerator()|ForEach-Object{"
            + "[Console]::Out.WriteLine($_.Key+'='+[Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes([string]$_.Value)))}";

    private DeviceFingerprintV1()
    {
    }

    public static Result collectWindows(String productCode)
    {
        return calculate(productCode, collectWindowsComponents());
    }

    public static Map<String, String> collectWindowsComponents()
    {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows"))
        {
            throw new IllegalStateException("设备指纹采集仅支持 Windows");
        }
        try
        {
            Path windowsRoot = Path.of("C:\\Windows").toRealPath();
            Path executable = Path.of(WINDOWS_POWERSHELL).toRealPath();
            if (!executable.startsWith(windowsRoot.resolve("System32")))
            {
                throw new IllegalStateException("Windows PowerShell 不在可信系统目录中");
            }
            Process process = new ProcessBuilder(executable.toString(), "-NoProfile", "-NonInteractive",
                    "-ExecutionPolicy", "Bypass", "-Command", WINDOWS_QUERY).start();
            if (!process.waitFor(20, TimeUnit.SECONDS))
            {
                process.destroyForcibly();
                throw new IllegalStateException("读取设备标识超时");
            }
            String stdout = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            String stderr = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
            if (process.exitValue() != 0)
            {
                throw new IllegalStateException("读取设备标识失败：" + stderr.trim());
            }
            Map<String, String> values = new LinkedHashMap<>();
            for (String line : stdout.split("\\R"))
            {
                int separator = line.indexOf('=');
                if (separator <= 0)
                {
                    continue;
                }
                String key = line.substring(0, separator);
                if (!Arrays.asList("systemUuid", "biosSerial", "baseboardSerial",
                        "systemVolumeSerial", "machineGuid").contains(key))
                {
                    throw new IllegalStateException("设备采集返回未知分量：" + key);
                }
                values.put(key, new String(Base64.getDecoder().decode(line.substring(separator + 1)),
                        StandardCharsets.UTF_8));
            }
            return values;
        }
        catch (IOException error)
        {
            throw new IllegalStateException("无法启动 Windows 设备采集", error);
        }
        catch (InterruptedException error)
        {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("读取设备标识被中断", error);
        }
    }

    public static void requireMatch(Result local, String claimedDeviceIdentityKey)
    {
        if (local == null || claimedDeviceIdentityKey == null
                || !MessageDigest.isEqual(local.deviceIdentityKey.getBytes(StandardCharsets.US_ASCII),
                        claimedDeviceIdentityKey.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII)))
        {
            throw new IllegalArgumentException("运行租约中的设备指纹与后端本机采集结果不一致");
        }
    }

    public static Result calculate(String productCode, Map<String, String> raw)
    {
        if (productCode == null || productCode.trim().isEmpty() || raw == null)
        {
            throw new IllegalArgumentException("产品代码和设备分量不能为空");
        }

        Map<String, String> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : raw.entrySet())
        {
            normalized.put(entry.getKey(), normalize(entry.getValue()));
        }

        Map<String, String> componentHashes = new LinkedHashMap<>();
        int primaryCount = 0;
        for (String key : PRIMARY)
        {
            String value = normalized.get(key);
            if (value != null && !value.isEmpty())
            {
                primaryCount++;
                componentHashes.put(key, sha256Hex(value));
            }
        }
        if (primaryCount < 2)
        {
            for (String key : FALLBACK)
            {
                String value = normalized.get(key);
                if (value != null && !value.isEmpty())
                {
                    componentHashes.put(key, sha256Hex(value));
                }
            }
        }
        if (componentHashes.size() < 2)
        {
            throw new IllegalArgumentException("无法取得足够的设备标识");
        }

        StringBuilder stableMaterial = new StringBuilder();
        for (Map.Entry<String, String> entry : new TreeMap<>(componentHashes).entrySet())
        {
            if (stableMaterial.length() > 0)
            {
                stableMaterial.append('|');
            }
            stableMaterial.append(entry.getKey()).append(':').append(entry.getValue());
        }
        return new Result(
                sha256Hex(productCode + "|" + stableMaterial),
                Collections.unmodifiableMap(componentHashes));
    }

    static String normalize(String value)
    {
        String normalized = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        for (String invalid : Arrays.asList("TO BE FILLED", "DEFAULT STRING", "UNKNOWN", "NONE", "NULL"))
        {
            if (normalized.contains(invalid))
            {
                return "";
            }
        }
        return normalized;
    }

    private static String sha256Hex(String value)
    {
        try
        {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte item : digest)
            {
                result.append(String.format(Locale.ROOT, "%02x", item & 0xff));
            }
            return result.toString();
        }
        catch (NoSuchAlgorithmException impossible)
        {
            throw new IllegalStateException("JVM 不支持 SHA-256", impossible);
        }
    }

    public static final class Result
    {
        private final String deviceIdentityKey;
        private final Map<String, String> componentHashes;

        private Result(String deviceIdentityKey, Map<String, String> componentHashes)
        {
            this.deviceIdentityKey = deviceIdentityKey;
            this.componentHashes = componentHashes;
        }

        public String getDeviceIdentityKey()
        {
            return deviceIdentityKey;
        }

        public Map<String, String> getComponentHashes()
        {
            return componentHashes;
        }
    }
}
