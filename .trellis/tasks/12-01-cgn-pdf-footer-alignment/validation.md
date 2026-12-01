# 广核页码修复验收

## 交付范围

- 后端：完整广核模板只改 `word/footer1.xml`、`word/footer2.xml`，统一右对齐并清除行内定位制表符；正文、图片、分节和字段不变。
- 广核导出副本同步规范化旧原件页码段落；输入原件只读。PDF 按首页/普通页脚、分节边距、段落缩进/段后距及西文字体计算位置。
- 前端无改动，无接口、数据库、权限、依赖或部署调整。当前分支实施，未提交、推送或创建 PR。

## 自动化验证

命令（后端根目录，JDK 21 / Maven 3.9.9）：

```powershell
mvn.cmd -pl liangyu-system -am '-Dtest=NuclearQualityPlanDocumentFooterTest,NuclearQualityPlanDocumentPdfTest,NuclearQualityPlanDocumentWordTest,NuclearQualityPlanDocumentConverterTest,SfNuclearQualityPlanDocumentServiceTest' '-Dsurefire.failIfNoSpecifiedTests=false' '-Dnuclear.document.outputDir=D:/liangyu/code/sfjzcms/.trellis/tasks/12-01-cgn-pdf-footer-alignment/evidence' test -q
```

77 项，75 通过，0 失败，0 错误，2 项既有环境用例跳过：未指定 `nuclear.document.referenceWord`、`nuclear.cover.templateDir`。日志见 `tests.txt`。

新增回归覆盖旧原件/手工路线的页脚规范化、输入字节不变、12 磅内嵌无衬线字体、每页唯一页码、实际总页数、首页及横版右边界；合成分节样例验证不同首页页脚、字号、左缩进、段后距和字体下降量参与纵向定位。

## 逐页页脚检查

使用 bundled Python 的 pypdf 读取实际页码文字、字号、字体及坐标，pypdfium2 按 96 DPI 渲染；已查看两条广核路线及两条中核路线的全部页脚，并查看广核封面和横版完整页面。

- 广核手工路线 5 页，原件路线 8 页；全部使用 `Page X of Y`、12 磅黑色、内嵌 `SFJZDocumentSans-Regular`。
- 广核封面右边界为页面宽度减 36pt；横版页为页面宽度减 42.55pt。封面基线距页底约 53.06pt，横版约 31.96pt，随模板页脚距离和实际字体下降量计算。
- 中核手工 6 页、原件 11 页，保留封面/目录无页码、正文从 `- 1 -` 接续编号的规则。既有中核长表格个别页的正文底边靠近页脚属于原排版行为，本轮未扩展到表格排版。
- 指标见 `evidence/footer-metrics.json`，逐页页脚图见 `evidence/*-footer-review.png`。

仅修改页码；PDF 仍采用既有免费替代字体，未承诺正文和 Word 的整份分页或字形逐像素一致。未进行浏览器验收或业务数据库联调，未部署后端。

## 进程与文件

仅启动必要 Maven 编译/测试进程；观测到测试 JVM PID 30240、41000，运行结束后均已退出。未启动开发服务器、Office 或浏览器，未关闭已有 Java 进程。

`git diff --check` 通过。保留正式回归测试、任务记录和必要样例/页脚证据。

建议后端提交信息：`修复广核导出PDF页码样式与位置`。前端无 diff，无需提交。
