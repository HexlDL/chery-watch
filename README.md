# chery-watch

基于奇瑞车云协议（NTSP / DTSP / STSP / 智云互联 / 捷途）的 Android 手机 + Wear OS 手表客户端，以及可独立复用的 `cherysdk` 车云 SDK。

> ⚠️ **非官方项目**：本项目为个人学习与技术研究用途，与奇瑞汽车及其关联公司无关。接口协议可能随时变更，使用产生的账号、车辆及法律风险由使用者自行承担。请勿用于商业或非法用途。

## 功能特性

### 手机端（`mobile`）

- **登录与会话**：账号密码登录、短信验证码登录（腾讯滑块验证码）、会话续期与本地加密存储
- **首页概览**：车辆状态、续航与电量、胎压监测、最近指令结果
- **快捷控制**：锁车 / 解锁、闪灯鸣笛、车窗、尾门、前除霜、预约出行、车辆位置
- **车辆位置**：高德地图展示当前车辆坐标、逆地理地址与经纬度，支持手动刷新定位
- **车辆功能**：空调、座椅加热 / 通风、天窗、哨兵模式
- **行程**：按天与单次行程记录、日汇总（里程 / 时长 / 能耗）、轨迹图；支持高德地图查看、全屏放大地图与一键恢复视野、起终点标记
- **我的**：车辆切换、自定义车名、设备与会话信息、退出登录
- **消息中心**：最近下发指令与回执记录
- **桌面小组件**：基于小米小部件协议的 5 种尺寸组件（车况 4×2、状态条 4×1、四宫格 2×2、动作条 2×1、快捷 1×1）
- **首次启动引导**：通知、忽略电池优化、桌面快捷方式等权限申请
- **深浅色主题**：统一的自定义配色，不依赖动态取色

### 手表端（`wear`）

- 手机端登录后通过 Wear Data Layer 同步会话，手表无需重复登录
- 在手表上查看车况并执行常用车控
- 手机退出登录时自动清理手表本地会话

### SDK（`cherysdk`）

- 原生 Android Library（AAR），无第三方运行时依赖
- 覆盖 NTSP、DTSP、STSP、智云互联、捷途账号等多平台登录、车况、权限、控制与回执查询
- 内置腾讯滑块验证码能力（WebView 弹层 / 无 WebView 方案）
- 详细的接入与协议说明见 [`cherysdk/README.md`](cherysdk/README.md)

## 界面预览

以下截图来自 `mobile` 真机（测试车辆为 T1Q-BEV，部分数据为离线缓存/本地估算）。

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/01-home.png" width="200" alt="首页"><br><sub>首页：车况与快捷控制</sub></td>
    <td align="center"><img src="docs/screenshots/02-aircon.png" width="200" alt="远程空调"><br><sub>远程空调</sub></td>
    <td align="center"><img src="docs/screenshots/03-seat.png" width="200" alt="座椅加热"><br><sub>座椅加热 / 通风</sub></td>
    <td align="center"><img src="docs/screenshots/04-vehicle-location.png" width="200" alt="车辆位置"><br><sub>车辆位置</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/05-travel-reservation.png" width="200" alt="预约出行"><br><sub>预约出行</sub></td>
    <td align="center"><img src="docs/screenshots/06-trips.png" width="200" alt="行程列表"><br><sub>行程与当天汇总</sub></td>
    <td align="center"><img src="docs/screenshots/07-trip-detail.png" width="200" alt="行程详情"><br><sub>行程详情与轨迹</sub></td>
    <td align="center"><img src="docs/screenshots/08-trip-map.png" width="200" alt="全屏轨迹地图"><br><sub>全屏轨迹地图</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/09-mine.png" width="200" alt="我的"><br><sub>我的：账号与车辆</sub></td>
    <td align="center"><img src="docs/screenshots/10-widgets.png" width="200" alt="桌面小组件"><br><sub>桌面小组件</sub></td>
  </tr>
</table>

## 项目结构

```text
.
├── cherysdk/          # 奇瑞车云 Kotlin SDK（Android Library）
├── mobile/            # Android 手机端 App（Jetpack Compose）
├── wear/              # Wear OS 手表端 App（Wear Compose）
├── docs/screenshots/  # README 界面截图
├── gradle/            # 版本目录与 Gradle Wrapper
├── build.gradle.kts
└── settings.gradle.kts
```

## 技术栈

| 类别 | 选型 |
| --- | --- |
| 语言 | Kotlin 2.2.10 |
| UI | Jetpack Compose Material 3 / Wear Compose |
| 架构 | MVVM + StateFlow + Coroutines |
| 网络 | Retrofit + OkHttp + Gson |
| 安全存储 | AndroidX Security Crypto |
| 地图 | 高德 Android 地图 SDK 3D `10.0.600` |
| 构建 | AGP 9.5.3 / Gradle 9.6.0 / JDK 21 |

- 手机端 `minSdk 32`、`compileSdk / targetSdk 37`，包名 `com.hexl.chery.watch`
- 手表端同样使用 `com.hexl.chery.watch`，依赖手机端同步会话

## 快速开始

### 1. 环境准备

- 安装 Android Studio（支持 AGP 9.5）与 Android SDK 37
- 配置 `JAVA_HOME`（JDK 21，例如 Android Studio 自带的 JBR）
- 准备一台 Android 12+ 手机；手表端需要 Wear OS 设备或模拟器

### 2. 敏感配置（本地注入）

仓库**不包含**高德 API Key 及云端 `app_secret`。在项目根目录 `local.properties`（已被 `.gitignore` 忽略）中追加：

```properties
AMAP_API_KEY=你的高德 Android 地图 Key
NTSP_APP_SECRET=你的 NTSP app_secret
STSP_APP_SECRET=你的 STSP app_secret
```

也支持通过同名环境变量提供。

- `mobile` 通过 `manifestPlaceholders` 将 `AMAP_API_KEY` 注入 `AndroidManifest.xml` 的 `com.amap.api.v2.apikey`
- `cherysdk` 构建时生成 `sdk_secrets.json` 资产，供 `Config.bundled()` 合并到协议配置
- 未配置时仍可编译，但地图与对应云端接口不可用

> 高德 Key 需在高德开放平台绑定包名 `com.hexl.chery.watch` 及对应签名的 SHA1。调试与发布使用不同签名时，请分别绑定或切换 Key。

### 3. 构建与运行

```bash
# 手机端 Debug APK
./gradlew :mobile:assembleDebug

# 手表端 Debug APK
./gradlew :wear:assembleDebug

# 运行单元测试
./gradlew :mobile:testDebugUnitTest :cherysdk:testReleaseUnitTest
```

产物位于各模块的 `build/outputs/apk/` 下，可通过 `adb install` 或 Android Studio 安装到真机。

## 脱敏与安全说明

- `local.properties`、签名文件（`chery` / `*.jks` / `*.keystore`）、发布产物与 APK 均已在 `.gitignore` 中排除
- `AndroidManifest.xml` 中的高德 Key 使用 `${AMAP_API_KEY}` 占位符，不保存明文
- `cherysdk/src/main/assets/protocol_defaults.json` 与 `stsp_defaults.json` 中的密钥字段已置空
- 请勿在 Issue、截图或日志中暴露账号、验证码、Token、Key 或签名文件
- 高德 Key 与 `app_secret` 仅用于本地构建，如曾意外提交请立即到对应平台轮换

## 说明与限制

- 车控指令**不会自动重试**；回执不明确时保留票据并等待人工确认，避免重复下发
- 高德地图加载失败或超时时，界面会回退为本地绘制的轨迹图 / 坐标占位
- 部分协议映射（如 STSP 高级功能、座椅加热 / 通风等）仅经过离线测试，实车支持情况需自行验证
- 行程耗电为基于当前电量与续航的本地估算，仅供参考

## 免责声明

本项目按「现状」提供，不附带任何明示或暗示的担保。作者不对因使用本项目导致的账号封禁、数据丢失、车辆异常或其他任何直接或间接损失负责。使用前请确认你拥有所操作车辆的合法授权，并遵守相关服务条款与法律法规。
