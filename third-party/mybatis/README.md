# MyBatis 安全修订构件

后端根 POM 固定使用 `org.mybatis:mybatis:3.5.19-sfjz.1`。仓库内的 Maven 文件仓库位于 `.mvn/vendor-repository`，普通 Maven 构建可直接读取。若 CI 强制将所有仓库重定向到私服，可将同一 JAR 和 POM 发布到该私服，保留坐标和 SHA-256。

上游为 `https://github.com/mybatis/mybatis-3.git` 的 `mybatis-3.5.19` 标签，提交为 `ee0d4f4831ffdd311b0183c202f4ad6492a3f404`。本目录的补丁修改 Maven 构件版本及 OGNL 依赖，将内嵌 OGNL 升至 3.4.16。保留上游的类重定位配置和 Javassist 3.30.2-GA，应用继续使用 PageHelper 6.1.1。

## 从源码构建

在 Windows、JDK 21 和 Maven 3.9.15 下执行以下 PowerShell 命令。Maven 设置中应显式配置绝对路径的 `localRepository`，上游测试使用该路径加载 Java agent。

```powershell
$patch = (Resolve-Path third-party/mybatis/upstream.patch).Path
git clone --branch mybatis-3.5.19 --depth 1 https://github.com/mybatis/mybatis-3.git mybatis-build
git -C mybatis-build rev-parse HEAD
git -C mybatis-build apply --check $patch
git -C mybatis-build apply $patch
mvn -B -ntp -f mybatis-build/pom.xml "-Dlicense.skip=true" "-Drewrite.skip=true" package
Get-FileHash mybatis-build/target/mybatis-3.5.19-sfjz.1.jar -Algorithm SHA256
```

核对提交、测试结果和仓库内的 `.jar.sha256`。两个跳过参数分别关闭构建时批量改写许可证年份和源码的工具。发布时保留 MyBatis、OGNL、Javassist 的归属声明。Javassist 选用上游提供的 Apache-2.0 选项，随应用发布的文件位于 `liangyu-admin/src/main/resources/META-INF/third-party/mybatis/`。

后续扫描同时覆盖内部坐标、原始 MyBatis 3.5.19 血缘和实际内嵌的 OGNL、Javassist 版本。更新或切回官方构件时，重新验证动态 SQL、权限过滤、分页总数及顺序，并复核发布包组件清单。
