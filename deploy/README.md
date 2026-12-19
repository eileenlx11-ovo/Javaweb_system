# 部署单个 WAR

常规部署遵循 [根目录说明](../README.md)。使用 JDK 17+、Maven 3.9+，标准产物为 `target/student-registration.war`。应用由 Tomcat 10.1 托管，连接独立的 MySQL 8.0 服务。前端和 API 使用同一上下文 `/student-registration/`。构建原样打包页面模块和 WebP 插画，首页预加载校名，首次导出时再加载 PDF 组件和字体。

## 上线准备

1. 在外部 MySQL 8.0.19+ 数据库按 [初始化说明](../db/README.md) 执行表结构和公共目录脚本，创建首位管理员，检查实际学期、教师和批次。生产库不要执行演示脚本。旧文件库不会被应用读取或自动迁移，保留历史数据需要单独转换和核对。
2. 为 Tomcat 进程提供 `COURSE_DB_URL`、`COURSE_DB_USER`、`COURSE_DB_PASSWORD` 以及 `COURSE_APP_MODE=prod`。使用私有环境配置，避免把数据库密码放在应用包或启动参数中。生产环境按实际数据库证书配置 TLS。
3. 运行 `mvn clean package`，在测试环境确认首页、图片、登录、选课和日志。可用 `python deploy/release.py verify` 核对本地 WAR 完整性和版本标记。转移到服务器时保留 `deploy/` 与 `target/student-registration.war` 的相对位置，单独比对可信的 SHA-256 摘要。

## 可选的 Ubuntu 24.04 单实例模板

`release.py` 的安装、更新和回退只供服务器管理员在已准备好的 Linux 环境执行。使用独立的非 root 用户及同名组 `student-reg`、`/opt/tomcat10` 下的 Tomcat 10.1 和 `/usr/lib/jvm/java-17-openjdk-amd64`。安装脚本不管理数据库、DNS、防火墙和现有 Caddy 配置。

- 在 `/etc/student-registration/student-registration.env` 配置上述进程变量，每行一个 `名称=值`，限制为管理员可读。服务默认将操作日志写到 `/var/log/student-registration/operation.log`。
- 首次安装使用 `sudo python3 deploy/release.py install`。脚本检查端口和容器，安装服务并检查当前学期是否可读。模板只监听回环地址。先验证 `http://127.0.0.1:8080/student-registration/`。如使用 Caddy，可在已有站点配置中导入 `/etc/student-registration/site.caddy`，核对配置后通过 `http://127.0.0.1:18281/student-registration/` 验收。用真实站点域名时需要同时检查转发的协议、主机和端口是否与浏览器来源一致。
- 更新前自行备份外部数据库并检查表结构兼容性。使用 `sudo python3 deploy/release.py update` 切换程序，健康检查失败会尝试切回原版本。`sudo python3 deploy/release.py rollback` 可回到上一个兼容的 WAR。切换程序不会回滚或覆盖外部数据库。
