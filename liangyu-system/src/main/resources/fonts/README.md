# PDF 中文字体

字体随应用打包，PDFBox 按文档实际字形内嵌子集；运行时不访问网络、不读取操作系统字体。

- `SfjzDocumentSans-Regular.ttf`：Noto Sans SC 派生，匹配黑体/无衬线类样式，许可见 `OFL.txt`。
- `SfjzDocumentSerif-Regular.ttf`：Noto Serif SC 派生，匹配宋体类样式，许可见 `OFL-Serif.txt`。来源：[Google Fonts / Noto Serif SC](https://github.com/google/fonts/tree/main/ofl/notoserifsc)。源可变字体 SHA-256：`050080d9255a86808f2945bffac582b31ef32bc36411ce29563b4961670c66f9`。
- `Tinos-Regular.ttf`：匹配 Times New Roman 西文字符宽度，原样分发，许可见 `OFL-Tinos.txt`。来源：[Google Fonts / Tinos](https://github.com/google/fonts/tree/main/ofl/tinos)。PDFBox 按字符选用，避免英文标题、日期与文件编号被错误换行。

- 上游：[Google Fonts / Noto Sans SC](https://github.com/google/fonts/tree/main/ofl/notosanssc)
- 原始文件：`NotoSansSC[wght].ttf`，SHA-256：`a3041811a78c361b1de50f953c805e0244951c21c5bd412f7232ef0d899af0da`。
- 许可：同目录 `OFL.txt`，SIL Open Font License 1.1；保留版权声明与许可证。
- 本项目派生方式：FontTools 4.68.0 `instantiateVariableFont(font, {'wght': 400}, inplace=True)`，实例化为静态 TrueType；将 name 表 ID 1/3/4/6/16/17 改为 SFJZ Document Sans 对应名称，避免使用上游保留名称。
- 对共用轮廓的 Unicode 别名分配独立字形，避免 PDFBox 2 的 ToUnicode 将汉字提取成康熙部首。构建脚本见本轮任务 `build-pdf-font.py`；正式测试逐字断言 PDF 提取内容，不只验证肉眼显示。
- Serif 通过同一脚本的第三参数 `Serif` 派生；两种 CJK 字体都用自身的方框和勾添加 `U+2610/U+2611`，保留模板 Wingdings 勾选状态，不引入外部商业字形。
- 字体只需随 JAR 分发，无需部署时额外安装。Maven 已将 `ttf` 列为不参与资源过滤的二进制格式。

字体不覆盖的字符明确报错并给出 Unicode 编号，不能用空白或问号静默替换业务文字。
