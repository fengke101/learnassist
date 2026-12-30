# 问渠智学 Android 版（Capacitor）

现有 Vue 3 前端的安卓封装：**Capacitor 6 + Android WebView**，默认连接公网服务 `https://111.228.17.185:8443`，并支持扫码/手动连接电脑端「掌上服务」或切换到任意 HTTPS/HTTP 服务地址。

## 关键文件

| 位置 | 说明 |
|---|---|
| `frontend/capacitor.config.ts` | appId `com.learnassist.app`、webDir `dist-mobile`、`androidScheme: 'http'`、`cleartext: true`、`android.allowMixedContent: true` |
| `frontend/android/` | Capacitor 生成的 Android 工程（manifest 增加 `usesCleartextTraffic`、`CAMERA` 权限） |
| `frontend/src/api/base.ts` | 运行时 API 基址：`la-server-url`（localStorage）→ `VITE_API_BASE` → 原生默认公网地址 |
| `frontend/src/views/MobileConnectView.vue` | 路由 `/mobile-connect`：扫码连接电脑、手动地址+配对码、切换公网服务 |
| `frontend/src/api/client.ts` / `sse.ts` / `stats.ts` / `localModelAssets.ts` | 请求统一使用运行时基址（axios、SSE、CSV 导出、模型代理） |
| `frontend/src/main.ts` | 原生端跳过 Service Worker 与本地免登录尝试 |
| `frontend/src/views/LoginView.vue`、`SettingsView.vue` | 仅原生端显示「扫码连接电脑 / 更换服务器」入口 |
| `frontend/scripts/post-mobile-build.mjs` | 移动构建后从 `dist-mobile` 剔除 `ort/`、`tesseract/`（约 120MB 本地推理静态资源） |

## 功能

- 首次启动默认使用公网服务，使用云账号登录（线上普通账号；演示环境为 `root/123456`）。
- 「扫码连接电脑」：使用 `@capacitor/camera` 拍照后用 `jsqr` 本地解码电脑端掌上服务二维码（`learnassist://pair?url=...&code=...`）。
- 「手动连接」：输入电脑显示的服务地址（如 `http://192.168.1.23:19090`）与 6 位配对码；先请求 `/api/health` 校验，再 `POST /api/lan/pair` 换设备令牌并自动登录（令牌有效期 7 天）。
- 配对成功后将电脑地址保存为 `la-server-url`，之后全部请求与 SSE 都发往电脑；「切换到公网服务并重新登录」会清除自定义地址与令牌并回到登录页。
- 手机上切换服务器后不会混用 token：切换时清除旧 token，重新登录或配对。

## 构建环境（本机已验证）

- Node.js 20+、npm；JDK 17（`D:\java\java17`）
- Android SDK：将 SDK 放在**纯英文路径**（本次为 `E:\android-sdk`），已通过 `sdkmanager` 安装 `platforms;android-34`、`build-tools;34.0.0`（并接受许可）
- Gradle：Capacitor 6 工程默认下载 `gradle-8.2.1-all.zip`；`services.gradle.org` 在本网络超时，已将 `frontend/android/gradle/wrapper/gradle-wrapper.properties` 的 `distributionUrl` 改为腾讯云镜像 `https://mirrors.cloud.tencent.com/gradle/gradle-8.2.1-all.zip`
- `frontend/android/local.properties` 指向 `sdk.dir=E\\:\\\\android-sdk`（本机生成，按惯例不入库）

## 构建步骤

```bash
cd learnassist/frontend
npm install
# 1) 构建移动端前端（输出 dist-mobile，并移除 ort/ 与 tesseract/）
npm run build:mobile
# 2) 同步到 Android 工程（如改了 web 代码或 capacitor 配置后都要重新执行）
npx cap sync android
# 3) 编译 debug APK
cd android
set JAVA_HOME=D:\java\java17
set ANDROID_HOME=E:\android-sdk
gradlew.bat assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

交付副本：
- `E:/project/rcporject/android-release/LearnAssist-Android-1.0.0-release.apk`（release 签名，13,382,056 字节，SHA-256 `792b6b0f57db556016edbfa662ca76164c00341df736d501816a9f1c7b5337ee`）
- `E:/project/rcporject/android-release/LearnAssist-Android-1.0.0-debug.apk`（debug 签名，16,525,858 字节，SHA-256 `6e92c77662f31f83a73f3ffe26c91fc895da18b84552bf4fa6a2b6e0cb2330e4`）

发布签名：`./gradlew.bat assembleRelease` 生成 `app/build/outputs/apk/release/app-release.apk`。签名从 `frontend/android/keystore.properties` 读取（字段 storeFile/storePassword/keyAlias/keyPassword，文件与 `*.jks` 已加入 .gitignore）；密钥文件位于 `_desktop_build/android-keystore/learnassist-release.jks`。

## 网络与安全约定

- Capacitor Android 使用 `http://localhost` 作为资源页（`androidScheme: 'http'`，`cleartext: true`，WebView 允许混合内容），因此可以访问局域网 HTTP 的电脑端；访问公网 HTTPS 也可用。
- 后端 CORS 需放行 `http://localhost` 与 `https://localhost`：
  - 源码默认值已包含（`SaTokenConfig`：`http://localhost,https://localhost,http://localhost:*,http://127.0.0.1:*`）；
  - 线上部署已通过 `LEARNASSIST_CORS_ALLOWED_ORIGINS` 生效并验证 OPTIONS 预检（2026-12-30）。
- Android 清单已加入 `android:usesCleartextTraffic="true"` 与 `<uses-permission android:name="android.permission.CAMERA" />`。
- 电脑端掌上服务是可选配对的局域网接入；公网服务需要登录账号。两端数据互相独立。

## 验证记录（2026-12-30，雷电模拟器 9 / Android 9 / WebView 91.0.4472.114）

- 构建：`gradlew.bat assembleDebug` 与 `assembleRelease` 均成功；`versionName 1.0.0`、`versionCode 1`。
  - debug：`app/build/outputs/apk/debug/app-debug.apk`（16,525,858 字节；含相册选码与旧 WebView 解析修复），交付副本 SHA-256 `6e92c77662f31f83a73f3ffe26c91fc895da18b84552bf4fa6a2b6e0cb2330e4`。
  - release：`app/build/outputs/apk/release/app-release.apk`（13,382,056 字节）；`apksigner verify` 通过 v1/v2 签名，证书 DN `CN=LearnAssist`、SHA-256 `573d5db33509e30817d23de7ea3bdb2708b24d91010c8d0e84b33acb96ae4d4b`；交付副本 SHA-256 `792b6b0f57db556016edbfa662ca76164c00341df736d501816a9f1c7b5337ee`。
- `aapt dump badging`：`package com.learnassist.app`，`sdkVersion 22`，`targetSdkVersion 34`，label `问渠智学`，权限 `INTERNET`/`CAMERA`。APK 包含 `MobileConnect` 页面 chunk、内置前端资源与 Capacitor 配置（http scheme / cleartext / allowMixedContent），不包含 `ort/`、`tesseract/`。
- 模拟器实测（雷电模拟器 9 实例：Android 9 / WebView 91.0.4472.114）：
  - debug 与 release APK 均安装、启动成功；登录页渲染正常，原生入口「扫码连接电脑 / 更换服务器」可见。
  - 手动连接：登录页进入 `/mobile-connect`，填写电脑地址 `http://10.45.10.83:19090` 与配对码，配对成功并写入 `la-server-url`/`la-token`，进入电脑端工作台；电脑端掌上服务设备列表出现 `Android 手机`。
  - 相册扫码：把电脑端配对二维码推送到模拟器（DCIM/Camera 并触发媒体扫描），连接页点击「从相册选二维码」→ 系统 DocumentsUI 选图 → `jsqr` 解码 → 解析 `learnassist://pair?...` → 自动配对进入工作台。过程中发现并修复旧版 WebView 解析自定义 scheme 时 `hostname` 为空（`pathname='//pair'`）的兼容问题。
  - 公网服务：在连接页点击「切换到公网服务并重新登录」→ 登录页加载正常 → 输入演示账号 `root/123456` 登录成功 → 工作台显示 13 份资料；HTTPS（IP 证书）、CORS 与登录接口在 WebView 91 中均可用。
  - release 包（WebView 调试关闭）使用模拟器真实触摸/键盘事件完成 `root/123456` 登录并进入工作台（见 `_desktop_build/emu-release-home.png`）。
- 内置公网中继：模拟器调试版通过相册扫描「公网中继二维码」→ 自动解码并配对 → `la-server-url` 为 `https://111.228.17.185:8443/relay/...` → 进入电脑工作台；电脑端设备列表显示 `Android 手机 / relay`。
- 线上服务 CORS：`http://localhost` 与 `https://localhost` 的 OPTIONS 预检返回 200 并回显来源；`GET /api/health` 从公网可达。
- 说明：本次验证覆盖真实 Android WebView、原生 Camera 插件的 Photos 模式与系统文件选择器；未在实体手机上测试。

## 已知限制

- 实时相机扫码（`CameraSource.Camera`）未在带摄像头的实体手机上验证；模拟器通过「从相册选二维码」验证了二维码解码、配对与切服全链路，建议发布前在实体机复测实时扫码。
- 交付包含 release（发布密钥签名）与 debug 两种 APK。发布密钥位于 `_desktop_build/android-keystore/learnassist-release.jks`，签名配置为 `frontend/android/keystore.properties`（均被 git 忽略）；请妥善保存该密钥，丢失后无法升级已安装的 release 应用。
- 为控制体积，移动端不打包浏览器本地推理资源（`ort`、`tesseract`）；本地模型/离线 OCR、ASR、本地向量能力在 Android 上不可用（对话的本地语义向量会自动回退服务端检索）。应用图标与启动屏已替换为问渠智学图标。
- 电脑外网访问已由桌面端内置公网中继提供（默认自动连接，扫码即可用）；仍保留「公网地址」手工隧道入口作为备用。中继可用性依赖 111.228.17.185 服务器与网络。
- 线上 IP 证书续期与校园网/外网可达性仍需在目标手机上实测。


## 本地推理资源处理建议（分析）

当前 Android 构建已从 `dist-mobile` 移除 `ort/`、`tesseract/`，release APK 为 13,382,056 字节；本地模型数据目录 `backend/data/models` 约 64MB（all-MiniLM 约 23MB、whisper-tiny 约 41MB），线上服务由 `/models/**` 提供，不随 APK 打包。

资源体积参考：

| 资源 | 当前大小 | 说明 |
|---|---:|---|
| `frontend/public/ort` | 约 99MB | onnxruntime-web 多个 wasm 变体；推理实际通常只需 `ort-wasm-simd-threaded`（约 14MB） |
| `frontend/public/tesseract` | 约 21MB | worker + 多个 SIMD core + 中文语言包（`chi_sim.traineddata.gz` 约 1.7MB） |
| MiniLM 句向量 | 约 23MB | 本地语义检索（不可用时已会自动回退服务端检索） |
| Whisper tiny | 约 41MB | 浏览器端语音转写 |

| 方案 | APK 增量 | 离线能力 | 实现成本 | 手机体验 |
|---|---:|---|---|---|
| 内置全部 | +120MB 以上（按需裁剪后仍约 +60~90MB） | 完整 | 低（把资源放回 dist-mobile） | WebView 上 Whisper/OCR 慢、耗内存，使用率低 |
| App 内可选下载（推荐的技术形态，若必须） | 默认 0 | 下载后可用 | 高：Capacitor 资源构建期打包，`workers` 将 `localModelPath=/models/`、`ort-wasm` 路径写死为同源；需要原生插件下载/解压到私有目录并改造 WebView 静态资源服务（或做远端 wasm/模型托管 + CORS/版本管理） | 下载后可离线使用，但手机性能仍受限 |
| 不内置、不提供 App 内下载（**当前建议**） | 0 | 无（依赖网络/电脑） | 最低 | 与现在一致；手机默认走公网/电脑服务端模型 |
| 单独「离线增强版」APK | 约 +45~60MB（仅 MiniLM + Tesseract，剔除 Whisper 与未使用 wasm 变体） | 部分离线（向量、OCR） | 中（独立构建配置/渠道） | 面向确实需要的用户，不拖累主包 |

**结论与建议**：默认版 App 保持不内置、也暂不做 App 内可选下载。理由：当前本地推理是浏览器端 WASM，Capacitor 下静态资源需要重新做下载/解压/拦截服务；而手机上 Whisper/OCR 推理体验差，需求有限。手机默认使用公网服务或电脑端内置中继，把本地模型留在 PC 桌面端/Web 端；若后续确有离线刚需，再提供独立的「离线增强版 APK」（仅 MiniLM + Tesseract），或改用原生 ONNX Runtime 实现。
