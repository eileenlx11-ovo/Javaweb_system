# 选课平台 · Ubuntu 24.04 x86-64

本包运行在现有 Caddy 后面。Tomcat 只监听本机 8080。先内测，再由管理员决定开放域名。不要把上传目录或数据库目录设为网站根目录。

## 首次部署

1. 在独立目录解压，以包外给出的 SHA-256 核对压缩包。进入解压出的 student-registration 目录，运行 `sha256sum -c SHA256SUMS` 和 `python3 release.py verify`。校验失败请重新上传。
2. 由管理员安装 Ubuntu 的 openjdk-17-jre-headless 和 Python 3，准备 [Apache Tomcat 9 官方发行包](https://tomcat.apache.org/download-90.cgi)，核对官方 SHA-512 后安装到 /opt/tomcat9。使用独立、不可登录的系统用户和同名组 student-reg。/opt/tomcat9 的程序由 root 管理，服务用户仅可读取。无需安装 Maven、Docker 或 Nginx。
3. 确认 8080、18281 未占用，现有系统目录不重名。保留 Caddyfile 及其备份，保留 Hermes。新环境只选以下一种方式。第一次设置的管理员为 A001，在本人终端输入两遍独立密码，12 到 64 位。不要发给云助手或写进脚本。

   - 使用空白业务库时运行 `sudo python3 release.py install`。保留示例课程、培养方案、学期与批次，教师档案默认禁用，没有预填选课。管理员需检查学期与批次日期，为需要授课的教师设置独立密码后再启用，创建或导入学生。
   - 要保留原记录，在原服务已正常关闭后，通过受控通道单独传递 v5 课堂库的离线副本，运行 `sudo python3 release.py install --from-copy /私有目录/student-registration.mv.db`。禁止对运行中的库直接复制。仅处理副本，重新设置 A001，撤销原登录会话，禁用仍用演示密码的其他账号，保留原选课与数据库日志。原操作日志文本单独归档在非公开目录。先核对迁移前后的选课记录，再对外开放。

4. 启动检查输出 HEALTH OK 后，对现有 Caddyfile 追加一次下列顶层导入。保留原站点。用原配置路径校验整份配置，校验成功后平滑重载，无需停止 Caddy。

```caddyfile
import /etc/student-registration/site.caddy
```

5. 在服务器本机核对 `http://127.0.0.1:18281/` 及 `/student-registration/api/health`。首页应无演示入口，健康接口 release 要与 web/release.txt 一致。仅在本机或通过本人已有 SSH 连接转发 18281 端口验收。8080 和 18281 都不要加入公网放行列表。检查登录、查课、选课、退出，查看 /var/log/student-registration/operation.log。首次设置和部署出现错误时先检查服务日志与路径，不要再次建库。

## 对外开放前

确认域名归属、备案接入、DNS 记录和云防火墙后再切换。将 /etc/student-registration/site.caddy 首行地址换为实际子域名（无路径），删除该站点内的 `bind 127.0.0.1` 行，并把 /etc/student-registration/origin 设为对应的完整 HTTPS 来源，如 `ORIGIN=https://xk.example.com`，末尾不带斜杠。重启 student-registration 服务使来源生效。校验整个 Caddyfile 后平滑重载，检查证书、HTTPS、登录和操作日志中的客户端地址。配置假设 Caddy 直接面向用户，前面没有 CDN 或其他代理。保留其他站点和管理端口的原有策略。只使用有权公开的校名、课程及学生数据。

## 发布与回退

每次在新的空目录解压并核对 SHA-256。只有同一数据库结构兼容的版本可直接切换。避开选课高峰，先用独立副本测试新版，再运行 `sudo python3 release.py update`。脚本会在短暂停服期间备份 H2，切换 /opt/student-registration/current，检查后端版本和数据库连通性。启动失败时尝试切回原程序，成功后可用 `sudo python3 release.py rollback` 切回上一版本。回退只换程序，不回写旧库。/var/lib/student-registration/db 和日志独立于版本。检查当前网页、登录和原选课记录。需要变更数据结构或服务单元时单独安排迁移。备份在 /var/lib/student-registration/backups，定期进行异机备份并留意磁盘余量。

本包不会操作 DNS、修改防火墙、安装系统依赖或修改已有 Caddyfile。站点配置在首次安装时复制，后续如有变化，需核对域名及现有配置后单独合并。
