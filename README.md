# Campus（gxjtc-campus）

**Campus** 是一款面向**广西交通职业技术学院**学生的开源、无广告校园课表与一站式伴侣应用（Android 原生 App + Rust 纯课表命令行工具），同时完整兼容 **WakeUp 课程表 6.4.0** 的 5 行 JSON 备份格式，支持双向导入与导出。

- 最新版本：`v3.6.0`（Android `versionCode 27`）
- 安装包下载：请前往 [GitHub Releases](https://github.com/Twoleggedsheep/gxjtc-campus/releases) 获取已签名的 `Campus.apk`
- 开源协议：[MIT License](LICENSE)

---

## 核心功能

### Android 校园版（`android/`）

采用 Kotlin + Jetpack Compose + Material 3 构建，支持 Android 8.0+（`minSdk 26` / `targetSdk 34`），包含 **5 个主入口**与 **3 款原生桌面小组件**：

- **今日驾驶舱**：实时上课/下课倒计时与进度条、明日课程预告、南宁实时天气与穿衣/带伞提醒、宿舍电量余额与走势图、待办预览及今日时间轴。
- **周课表与智能换学期**：
  - 预置学校默认 12 节作息（每节 40 分钟，08:40 起），支持自定义作息与教学周周一校准。
  - **智能学期切换（v3.5.0）**：登录校园一站式平台后，自动检测新学期课表并弹窗预览，经用户确认后归档旧学期并建立新学期课表，保留原有手动修改，支持随时回看旧课表。
  - 兼容原版 WakeUp 5 行备份导入导出、ICS 日历导入、CSV 导入导出，以及多课表切换与最近一版课表恢复。
  - 自适应窄屏、大字号（≥130% 切换列表视图）、平板/折叠屏双栏显示。
- **学习中心**：学期进度统计、课程清单、作业与待办事项管理。
- **校园一站式服务**：内置共享登录态浏览器 + 校内接口直连，支持**我的课表**、**我的成绩**、**宿舍用电（绑定后免登录查询）**、**学生请假**、**网络报修**、**教务管理**等服务，支持启动及切回前台自动同步与一键全量刷新。
- **设置中心**：6 套明暗 / OLED 主题皮肤、作息与学期管理、备份导出恢复、桌面小组件一键添加、GitHub 最新版检测与一键更新（支持「不再提醒」）、退出并清理校园登录态。
- **桌面小组件**：原生 2×2 可缩放小组件，包含**今日课表**、**本周课表**、**下一节课倒计时**。

### Rust 纯课表命令行工具（`src/`）

轻量级本地命令行工具，聚焦纯课表数据计算与 WakeUp 6.4.0 备份格式互操作，支持 `init`、`add-course`、`list`、`today`、`week`、`delete-week`、`export`、`import` 子命令。

---

## 项目结构

```text
.
├── android/                  # Android 原生工程（Kotlin + Jetpack Compose）
│   └── app/src/
│       ├── main/java/com/campus/schedule/
│       │   ├── core/         # 课表模型、周次/校历算法、智能换学期、备份导入导出
│       │   ├── portal/       # 校园一站式接口客户端、宿舍电量、内置浏览器与课表解析
│       │   ├── ui/           # 今日、学习、设置页面与主题
│       │   └── widget/       # 3 款桌面小组件
│       └── test/             # 单元测试（JUnit）
├── src/                      # Rust 纯课表命令行工具源码
├── Cargo.toml
├── LICENSE
└── README.md
```

---

## 构建与测试

### Android 端

环境要求：JDK 17+、Android SDK（API 34）、Gradle 8.7。

```bash
cd android
# 运行单元测试
gradle testDebugUnitTest

# 构建 Debug APK
gradle assembleDebug

# 构建 Release APK（如需签名，请先放置 android/campus-release.jks 并设置环境变量）
# 环境变量：CAMPUS_STORE_PASS、CAMPUS_KEY_PASS、CAMPUS_KEY_ALIAS（默认 campus）
gradle assembleRelease
```

### Rust 命令行工具

环境要求：Rust（edition 2024）。

```bash
cargo test
cargo build --release
```

> 提示：Windows 下如未使用 MSYS2 UCRT64 的 `gcc.exe`，请根据本机工具链调整 `Cargo.toml` 中的 `[target.*]` 链接器配置。

常用命令示例：

```bash
./target/release/Campus init --data campus.json
./target/release/Campus add-course --data campus.json --name 高等数学 --weekday 1 --start 1 --end 2 --weeks 1-16 --room A101 --teacher 张三
./target/release/Campus today --data campus.json --date 2026-12-18
./target/release/Campus week --data campus.json --date 2026-12-18
./target/release/Campus export --data campus.json --out backup.txt
./target/release/Campus import --data campus.json --in backup.txt
```

---

## 隐私与免责声明

- **纯本地运行**：本应用无自有后端服务器，所有课表、作息、待办及校园缓存均仅保存在用户设备本地；校园相关请求仅直接与学校官方服务或公开天气服务（Open-Meteo）通信。
- **非官方声明**：本项目为学生社区开源工具，并非广西交通职业技术学院官方出品，仅供学习交流与日常校园生活便利使用。如学校系统接口调整导致部分功能异常，欢迎提交 Issue 或 Pull Request 共同维护。

---

## 开源协议

本项目基于 [MIT License](LICENSE) 开源。
