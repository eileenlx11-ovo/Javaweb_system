# 依赖来源

本项目直接使用 JDBC 数据库驱动与 JSON 序列化库，不使用应用框架。以下原始 JAR 放在 `backend/src/main/webapp/WEB-INF/lib`，运行时无需下载：

| 库 | 版本 | SHA-256 |
| --- | --- | --- |
| H2 Database | 2.5.252 | `90b11dc413da82070ef15fc943282c1408e6ffd34fa68998335fea8603b5ff20` |
| Gson | 2.13.2 | `dd0ce1b55a3ed2080cb70f9c655850cda86c206862310009dcb5e5c95265a5e0` |

下载源为 Maven Central 的 `com/h2database/h2/2.5.252` 和 `com/google/code/gson/gson/2.13.2` 发布目录，未修改 JAR。原始 JAR 的清单包含许可证引用，许可证副本另附在同目录的 `licenses/` 中。H2 采用 MPL 2.0 / EPL 1.0 双许可证，Gson 采用 Apache 2.0；免责条款见各许可证正文。

Gson 许可证来自对应版本标签 `gson-parent-2.13.2` 的 LICENSE；H2 副本来自其官方许可证页面。H2 源码：[version-2.5.252](https://github.com/h2database/h2database/tree/version-2.5.252)，Gson 源码：[gson-parent-2.13.2](https://github.com/google/gson/tree/gson-parent-2.13.2)。

官方资料：[H2](https://www.h2database.com/html/main.html)、[H2 许可证](https://www.h2database.com/html/license.html)、[Gson](https://github.com/google/gson)。Servlet API 由自行安装的 Tomcat 9 提供，不随 webapp 打包。

PDF 导出使用本地 jsPDF 4.2.1（MIT），分发文件与许可证位于 frontend/vendor。中文字体基于 Noto Sans SC 2.04（SIL Open Font License 1.1），随包提供常规字重的静态 TTF 和原许可证。导出时只将文档使用的字形嵌入 PDF。

- [jsPDF 发布包](https://www.npmjs.com/package/jspdf/v/4.2.1)
- [Noto Sans SC 字体许可证](https://github.com/google/fonts/blob/main/ofl/notosanssc/OFL.txt)

登录页的校园插画 `frontend/assets/campus.png` 来自本项目提供的登录页原图，用于本地教学演示。
