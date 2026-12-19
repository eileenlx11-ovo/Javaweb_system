# 第三方依赖

[根项目 POM](pom.xml) 固定 Java 依赖版本。运行库由 Maven 解析，源码目录内没有手工提交的 JAR。

| Maven 坐标 | 用途与打包范围 |
| --- | --- |
| [jakarta.servlet:jakarta.servlet-api:6.0.0](https://jakarta.ee/specifications/servlet/6.0/) | 由 Tomcat 10.1 提供，provided |
| [com.mysql:mysql-connector-j:8.4.0](https://dev.mysql.com/doc/connector-j/en/) | MySQL JDBC 驱动，随 WAR 分发，排除不使用的 protobuf-java |
| [com.google.code.gson:gson:2.13.2](https://github.com/google/gson/tree/gson-parent-2.13.2) | 请求和响应 JSON，随 WAR 分发，排除编译期注解包。[Apache 2.0 许可](docs/licenses/gson-Apache-2.0.txt) |
| [org.junit.jupiter:junit-jupiter:5.11.4](https://junit.org/junit5/docs/5.11.4/user-guide/) | 仅运行测试，test |

[浏览器端依赖](src/main/webapp/vendor/) 保留本地 jsPDF 4.2.1（[MIT](src/main/webapp/vendor/jsPDF-LICENSE.txt)）和 Noto Sans SC 2.04 静态字体（[SIL Open Font License 1.1](src/main/webapp/vendor/Noto-OFL.txt)），供点名册和周课表 PDF 导出使用。

[登录页插画、标题和校徽](src/main/webapp/assets/) 取自项目提供的登录页原画，按桌面与手机布局导出为 WebP，用于本地教学演示。
