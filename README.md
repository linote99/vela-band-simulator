# Vela 手环模拟器

在安卓手机上模拟小米 Vela 手环，导入 `.rpk` 快应用直接打开界面测试，不用真手环也能看排版、点按、滑动。

当前版本：**v1.3.1**（versionCode 5，包名 `com.linote.velasimulator`，Android 8.0+）

## 功能

- **导入 rpk 测试**：点「导入 .rpk 安装」选文件，装好自动打开界面；也可在文件管理器用本 App 打开 .rpk。已装应用在模拟主页点图标打开，长按看信息/卸载。
- **型号选择**：小米手环 9/10 Pro 方屏 336×480、手环 9/10 窄屏 192×490、Watch S3/S4/S5 圆屏 466×466、Redmi Watch 宽屏 432×514，边框形状/比例随型号变，选择会保存，运行中切换按新型号重开当前应用。
- **日志栏**：带边框卡片，框内可上下滚动翻阅（带滚动条），新日志自动滚到底、上翻查看时不强制拉回；可导出为文本文件或系统分享。
- **界面**：AirSIM MIUI 深色配色（黑底 #000000、卡片 #1C1C1E、强调蓝 #0079FF）。
- **系统接口模拟**：router（页面跳转/返回）、app（退出/信息）、storage、vibrator（真震动）、device（按型号报屏幕）、prompt、file、fetch、brightness、sensor/health（模拟值）。

## 使用说明

1. 安装 `release/Vela手环模拟器-v1.3.1.apk`（也可从 Releases 下载）。
2. 顶部选择要模拟的型号。
3. 点「导入 .rpk 安装」选择快应用包，装好后自动打开界面；界面里可点按、上下滑动、输入。
4. 下方「返回」先退快应用页面栈，退完回模拟主页；「主页」直接退出快应用。
5. 日志在下方框内滚动查看，「导出日志」保存为 txt，「分享」走系统分享。

详细说明见 [使用说明.md](使用说明.md)。

## 原理

内置 Vela 页面运行时（WebView，`assets/runtime.html`）：解包 .rpk，执行编译后的页面 JS（`aiot.__ce__/__ci__/__cf__` 模板 + 样式表），按所选型号屏幕渲染，数据变化/定时器/点击滑动都会刷新界面。页面文件直接从 .rpk 内存读取。

## 构建

需要 JDK 17 + Android SDK（build-tools 35.0.0、platform android-35），无 Gradle，纯命令行构建：

```bash
export ANDROID_SDK_ROOT=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk17
export KEYSTORE_PASS=你的签名密码   # 首次构建自动生成 build/release.keystore
bash build.sh
```

产物在 `build/vela-simulator.apk`。签名密钥 `build/release.keystore` 不进仓库（见 .gitignore），自己保管，覆盖安装必须同签名。

## 已知限制

- **media query 不生效**：快应用里的 `@media` 样式在模拟器里不应用，窄屏/圆屏适配需用默认布局包验证，媒体查询分支以真机为准。
- **圆屏左右裁切**：圆屏模式下按方屏宽度渲染的应用内容左右会被圆边裁掉，暂未修（用圆屏默认布局包可避开）。
- **无互联**：interconnect 没有手机插件连接，依赖插件推送的应用（如网络面板）会显示无数据/模拟展示状态，属预期行为。
- 字体、像素级布局、动画帧率、健康/传感器真实数据与真机有差异，最终以真手环为准。
