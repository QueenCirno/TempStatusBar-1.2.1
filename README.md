# 状态栏温度 · TempStatusBar

面向一加 / OPPO **ColorOS 14–17** 的 LSPosed 模块：把 **CPU 温度** 与 **电池温度** 显示在状态栏上。

- 单行 / 双行两种布局
- 单行可调「CPU / 电池」前后顺序，双行可调「CPU / 电池」上下顺序
- 温度单位：摄氏度（℃）、华氏度（℉）、开尔文（K），可隐藏单位符号
- 字号、字重、双行模式的行间距、左 / 右对齐、占位宽度均可调
- 字体目标为 **Consolas**：可使用你自行授权的 `consola.ttf`，系统自带 Consolas 时自动使用；出于版权原因未内置 Consolas，未导入时回退到内置的 Inconsolata（SIL OFL 1.1）
- 额外提供：CPU / BAT 名称标签开关、左侧（时钟后）/ 右侧（系统图标旁）位置切换、深浅壁纸实时预览

## v1.2.1 更新

- **修正双行模式温度顺序第二个按钮文案**：由错误的「电池在下」改为「CPU 在下」。该按钮选中时表示 CPU 在下、电池在上。
- 版本号 1.2.0 → 1.2.1（versionCode 4）；其余功能与数据保持兼容，可直接覆盖安装。

## v1.2.0 更新

- **占位宽度**：28–160 dp → **0–160 dp**。0 dp 时温度块宽度为 0，不绘制文字，也不保留外侧 2 dp 间距。
- **字体大小**：8.0–18.0 dp → **5.0–18.0 dp**。
- **双行行间距**：-2.0–+8.0 dp → **-10.0–+8.0 dp**。
- 版本号 1.1.0 → 1.2.0（versionCode 3）；其余设置与数据保持兼容，可直接覆盖安装。

## v1.1.0 更新

- **新增双行行间距**：仅在双行模式启用，范围 -2 dp ~ +8 dp（步进 0.5 dp），0 为原来的默认间距，负值收紧、正值加大；状态栏与预览同步生效。

  ![双行行间距预览（示例 2.5 dp）](docs/screenshots/main-line-spacing.png)
- **修复导入字体不生效的可能路径**：字体文件改为优先通过 LSPosed remote file 从应用传给 SystemUI（不再依赖 SystemUI 重启后还能启动设置应用的 Provider 进程），Provider 保留为回退；字体读取接口也放宽为不校验调用方 UID。日志会明确打印字体通过 remote file 还是 provider 加载。
- 版本号 1.0.0 → 1.1.0（versionCode 2）；设置数据保持兼容，可直接覆盖安装。

> 本模块目前**没有在实体 ColorOS 手机上完成最终视觉验收**。代码按 AOSP 14–16 SystemUI 与公开的 ColorOS 17 状态栏结构实现，并附有 Debug 注入测试台、单元测试和模拟器验证；真机首次使用请阅读[兼容性与已知限制](#兼容性与已知限制)。

![主界面](docs/screenshots/main-default.png)

## 安装与激活

1. 从 [dist/TempStatusBar-v1.2.1.apk](dist/TempStatusBar-v1.2.1.apk) 安装 APK（从旧版本升级可直接覆盖）。Release 包使用调试签名，方便直接安装和后续覆盖升级。
2. 在 LSPosed 管理器中启用「状态栏温度」。
3. 作用域只需、并且应该只勾选 **系统界面**（`com.android.systemui`）。模块声明为静态作用域，管理器不会把它应用到其他应用。
4. 首次启用请重启系统界面（或直接重启手机）；之后在应用里改设置是即时生效的，无需再次重启。
5. 打开应用检查配置。应用里的「LSPosed 服务」一行只表示设置应用与 LSPosed 管理器的通信状态，不代表 SystemUI 已成功加载模块；确认模块是否注入请看[日志排查](#日志排查)。

### 对 LSPosed 的要求

本模块使用现代的 libxposed API 101（模块元数据见 APK 内 `META-INF/xposed/module.prop` 与 `scope.list`），不是旧的 XposedBridge API 82。请使用支持现代 API 的 LSPosed（2025 年之后的正式版）并只作用于 SystemUI。旧版只支持 API 82 的框架无法识别本模块。

## 设置项

| 设置项 | 取值 | 默认值 | 说明 |
| --- | --- | --- | --- |
| 启用状态栏温度 | 开 / 关 | 开 | 关闭后从状态栏移除占位，并暂停 CPU 轮询 |
| 显示方式 | 单行 / 双行 | 单行 | 单行显示为两个温度并排；双行上下各一个温度 |
| 温度顺序 | CPU 在前 / 电池在前（单行）；CPU 在上 / CPU 在下（双行） | CPU 前 / 上 | 切换显示方式时按钮文字自动改为前 / 后或上 / 下 |
| 显示单位 | 开 / 关 | 开 | 只控制是否显示单位符号；数值仍按所选温度单位换算 |
| 温度单位 | ℃ / ℉ / K | ℃ | 整数显示；K = °C + 273.15，℉ = °C × 9/5 + 32 |
| 显示名称标签 | 开 / 关 | 关 | 关闭时为「45℃ 37℃」；开启时为「CPU 45℃ BAT 37℃」；双行逐行对齐 |
| 显示位置 | 右侧 · 图标旁 / 左侧 · 时钟后 | 右侧 | 右侧插在系统图标之前；左侧插在时钟容器之后 |
| 对齐方式 | 左对齐 / 右对齐 | 左对齐 | 相对「占位宽度」形成的矩形框左 / 右边缘对齐 |
| 占位宽度 | 0–160 dp，步进 1 dp | 64 dp | 即需求图中黑框的宽度；框外不绘制边框，预览用虚线框表示占位。0 dp 时完全隐藏且不计外侧间距 |
| 字体大小 | 5.0–18.0 dp，步进 0.5 dp | 12 dp | 使用 dp 而非 sp，不随系统字体缩放变化 |
| 字体粗细 | 300–900，步进 100 | 500（中等） | 变量字体按 `wght` 轴调节；静态字体在 ≥600 时使用合成加粗，低于常规字重不会变细 |
| 双行行间距 | -10.0–+8.0 dp，步进 0.5 dp | 0 dp | 仅双行模式生效；0 为原默认间距，负值收紧、正值加大，两行围绕中心对称调整。过大的负值可能使两行重叠 |
| 字体 | 导入的字体 → 系统 Consolas → 内置 Inconsolata | 内置 Inconsolata | 见下方「字体与版权」 |

默认值即需求图最接近的布局：不加标签、单行、开单位、左对齐；默认放在右侧是为了避开 ColorOS 17 左侧时钟 / 通知叠放分支，详见兼容性说明。

**占位宽度说明**：宽度是温度文字块本身的宽度；为了不与相邻内容贴住，注入到系统状态栏时会在其外侧各留 2 dp 间距，这 2 dp 不计入占位宽度。宽度不足时文字会按对齐方向被裁切（不会自动缩小字号）；可在应用的实时预览中直接看到。

## 字体与版权

- **Consolas 是 Microsoft 的商业字体**，本项目不包含、不下载、不内嵌 Consolas 字体文件。
- 应用提供「导入 Consolas 字体」按钮，选择你自行授权的 `consola.ttf`（或 `.otf`）后，文件会被复制到应用的设备保护私有目录。随后应用会通过 **LSPosed remote file** 把字体推送到框架存储（`tempstatusbar-imported-font.ttf`），SystemUI 直接读取并缓存；这条通道不依赖 SystemUI 重启后还能启动设置应用的 Provider 进程。LSPosed 服务不可用时，回退到模块的只读 `ContentProvider`（`/font`）。导入后状态栏和预览都会使用该字体。
- 字体读取接口不校验调用方 UID（只读、非敏感数据的字体文件）；配置查询 `get_settings` 仍只接受 SystemUI / root / shell / 模块自身 UID。
- 若字体仍未生效，可查看 `adb logcat -s TempStatusBar`：应出现 `Imported font synced to LSPosed remote file`（应用侧）与 `Imported font ready via LSPosed remote file` 或 `... via module provider`（SystemUI 侧）。如两侧日志都没有，请把日志发给开发者。
- 若系统固件自带 Consolas（`/system/fonts/Consolas.ttf`、`Consolas-Regular.ttf`、`consola.ttf` 等），即使不导入也会自动使用。
- 两者都没有时使用内置的 **Inconsolata**（Commons/OFL 1.1）。它是 Consolas 风格的开源等宽字体，也是未导入 Consolas 时的唯一回退。许可证见 [assets/fonts/OFL.txt](app/src/main/assets/fonts/OFL.txt)。
- 很多拉丁等宽字体（包括 Consolas 和 Inconsolata）缺少 `℃`（U+2103）与 `℉`（U+2109）预组合字形，但包含 `°` 和 `K`。模块会检测字形：缺字时只把单位符号改用系统无衬线字体绘制，数字和标签仍使用 Consolas，因此既能显示 `℃/℉`，又保持数字的等宽外观。

## 温度从哪里来

- **电池温度**：系统 `ACTION_BATTERY_CHANGED` 广播的 `EXTRA_TEMPERATURE`（单位为 0.1 ℃），外加粘性广播作为初始值。无需额外权限。
- **CPU 温度**：
  1. 优先调用 `HardwarePropertiesManager.getDeviceTemperatures(DEVICE_TEMPERATURE_CPU, TEMPERATURE_CURRENT)`。SystemUI 作为平台应用通常持有 `DEVICE_POWER` 权限；该 API 通过 Thermal HAL 读取厂商提供的 CPU 温度（多值取最高有效值）。
  2. 若 API 被拒绝、返回空值或无效值，则回退扫描 `/sys/class/thermal/thermal_zone*/type` 与 `/sys/class/thermal/thermal_zone*/temp`，按 CPU > 集群/SoC/AP > 通用热区 的置信度选组，同组取最高值；电池、GPU、充电、皮肤等热区会被排除。
  3. 某些 ColorOS 版本会通过 SELinux 拒绝 SystemUI 读取热区，如果 Thermal HAL 也没有 CPU 类型读数，CPU 一侧会显示 `--`。应用预览里的 45 ℃ / 37 ℃ 是固定示例值，不是真机数据。
- **刷新**：CPU 每 2 秒采样一次；电池通过广播更新；显示关闭时跳过 CPU 采样；用户关闭模块显示时也暂停 CPU 采样；屏幕点亮后的下一次采样会恢复。
- **数值**：显示为整数，四舍五入；温度不可用时显示 `--`，单位开启时仍带单位（例如 `--℃`）。

## 状态栏颜色

模块没有单独的文本颜色设置。注入的视图会让文字颜色实时跟随**原生状态栏时钟**的当前文字颜色；在深色壁纸（白色时钟）与浅色壁纸（深色时钟）下自动对应。测试台里切换模拟壁纸深浅时已验证这一行为。如果某个 ROM 的主题不通过时钟文字颜色表达状态栏图标色，温度文字会跟随时钟而不是系统图标。

## 兼容性与已知限制

1. **没有实体 ColorOS 真机验收**：当前开发环境未连接一加 ColorOS 14/15/16/17 手机。已经完成的验证包括：JUnit 单元测试、Android 15 AOSP 模拟器上的设置界面 / Provider / 字体导入 / Debug 注入测试台；未完成的是 ColorOS 真机上的 SystemUI 注入、颜色跟随、流体云场景与锁屏验收。`app/src/debug` 里的测试台只在 Debug 包中，不进入 Release 包。
2. **注入锚点**：模块 hook `com.android.systemui.statusbar.phone.PhoneStatusBarView` 的构造函数，随后在真实状态栏视图树中按 ID 查找：
   - 时钟：`clock`（ColorOS 17 为 `StatClock`，位于 `clock_for_fake` FrameLayout 中）
   - 右侧：`status_bar_end_side_content`、`system_icons`、`statusIcons`
   - 左侧：`notification_icon_area`、`status_bar_start_side_except_heads_up` 等
   - 旧版 `StatusBarWindowView` 仅在没有 `PhoneStatusBarView` 的未来 ROM 上作为兜底启用，避免误命中控制中心的 fake 状态栏。
   如果某个 ROM 完全改了这些 ID，模块不会崩溃，但可能不显示。日志会给出是否找到锚点。
3. **ColorOS 17 左侧**：公开资料显示 ColorOS 17 的左侧使用 `status_bar_start_side_content` FrameLayout 中时钟分支与通知分支的叠放结构。模块的左侧注入会把温度块放进时钟所在的水平 LinearLayout（`status_bar_start_side_except_heads_up`），依赖该容器按水平 LinearLayout 布局。若宽度较大或通知很多，可能与通知分支/流体云胶囊重叠；此时请改用**右侧**（默认）或在预览中减小占位宽度。右侧的 `EndSideContentLayout` 如果被 OEM 改成非标准布局，则回退到 `system_icons` / `statusIcons` 所在行。
4. **锁屏不支持**：本模块只处理解锁后的收起状态栏（`PhoneStatusBarView`）。ColorOS 锁屏状态栏使用 `KeyguardStatusBarView` / 定制的 FixedKeyguardStatusBarView，布局与主状态栏不同，当前版本未注入。通知栏完全展开或控制中心可能使用 fake 状态栏，模块也不会注入那里。
5. **流体云 / 实时胶囊**：ColorOS 17 在状态栏左侧显示胶囊时会自行调整图标位置和可见性。模块未注册到 Oplus Seedling 协调器；左侧显示时胶囊出现期间可能与温度块发生位移或遮挡；右侧通常不受影响。
6. **字体**：未导入 Consolas 且系统没有 Consolas 时，回退到 Inconsolata；这不是 Consolas 本体。静态字体无法真正变细，字重滑块在低值区间对它可能没有视觉效果。v1.1.0 起导入字体优先经 LSPosed remote file 传输；如果设备上的 LSPosed 服务未连接、remote file 不可用，且 ColorOS 又阻止读取模块 Provider，字体仍会回到回退字体，此时日志会显示 `Imported font unavailable via LSPosed remote file/provider`。
7. **CPU 温度**：取决于 Thermal HAL 是否上报 CPU 类型或 SELinux 是否允许读热区。若两者都不可用，CPU 显示 `--`；电池温度不受影响。预览中的 CPU 数值是示例。
8. **设置与字体同步**：设置通过两个通道同步到 SystemUI：模块的 `ContentProvider`（支持 ContentObserver 即时更新）与 LSPosed remote preferences（应用打开时通过 LSPosed 服务写入，供系统界面在提供器进程不可用时读取）。字体文件优先通过 LSPosed remote files 传输，Provider 作为回退。如果 LSPosed 服务未连接且 ColorOS 又阻止自动启动模块的 Provider，设置可能回到默认配置、字体可能回到回退字体；重新打开一次应用并查看日志。应用里的「LSPosed 服务」状态用于判断 remote preferences / remote files 通道是否可用。增加、收紧行间距在极端字号或较矮状态栏上可能造成上下行被裁切；请以应用内预览为准并适当降低字号或行间距。
9. **分辨率 / 密度 / 旋转**：宽度和字号使用 dp；状态栏重建（旋转、字体与密度变化、主题切换）会重新构造 `PhoneStatusBarView`，构造函数 hook 会重新注入。若只有密度变化而视图未重建，占位宽度可能沿用旧像素值直到下一次重建。

## 验证情况

- **单元测试**：24 个 JVM 单元测试全部通过（`gradlew :app:testDebugUnitTest`）。覆盖：
  - 温度格式化：单 / 双行、前后 / 上下顺序、℃ / ℉ / K 换算、单位隐藏、标签、不可用占位、无障碍文本
  - 设置模型：默认值、范围与步进归一化（占位宽度 0–160 dp、字号 5–18 dp、双行行间距 -10~+8 dp 与 0.5 dp 步进）
  - CPU 热区选择：CPU / GPU / 电池 / PMIC 热区区分，置信度排序，毫摄氏度与摄氏度解析，非法值过滤
  - 字体指纹
- **Android 15 AOSP（x86_64 模拟器）**：
  - `assembleRelease` 安装与启动；浅色 / 深色主题截图
  - `content call ... get_settings` 验证设置读取
  - 通过系统文件选择器真实导入 `consola.ttf`，检查 `font_rev` 指纹与状态栏字体；验证 Provider 回退路径日志 `Imported font ready via module provider`
  - 用 Debug 测试台的 `--ez fake_remote_font true` 参数模拟 LSPosed remote file 的 ParcelFileDescriptor，验证新字体传输路径 `Imported font ready via LSPosed remote file`
  - Debug 注入测试台（模拟 AOSP 风格状态栏布局，与真实 `StatusBarInjector` 共用代码）：验证左 / 右注入位置、右 / 左对齐、双行、64→120 dp 宽度变化、双行行间距 6.5 dp 在注入视图与预览中的实际渲染、Fahrenheit 与标签预览、时钟颜色深浅切换、导入字体后的实际渲染、通过 Provider 即时切换位置
  - 单行模式下双行行间距滑块禁用；切换到双行后启用，调节后 Provider 返回 `line_spacing=6.5` 且重启后保持
  - 单行 / 双行切换时顺序按钮文案在前 / 后与上 / 下之间变化
  - v1.2.0：在真实界面上把三个滑块调到端点，Provider 分别返回 `box_width=0.0`、`font_size=5.0`/`18.0`、`line_spacing=-10.0`/`8.0`；`box_width=0.0` 时应用预览与 Debug 注入视图都完全不显示温度块，并且不占用时钟与通知之间的间距
  - v1.2.1：单行模式顺序按钮仍为「CPU 在前 / 电池在前」；切换双行后，第二个按钮正确显示「CPU 在下」
- **尚未验证**：实体 ColorOS 14/15/16/17 机型上的 LSPosed 加载、SystemUI 实际布局、HPM CPU 温度、电池温度在状态栏中的真实刷新、流体云与锁屏场景，以及真实 LSPosed remote file 链路（本环境无机内 LSPosed；仅以模拟 ParcelFileDescriptor 验证了 SystemUI 侧读取、指纹校验、缓存与回退代码）。首次在真机测试时请以 `TempStatusBar` 日志为准。

![外观与字体设置](docs/screenshots/main-appearance.png)

![Debug 注入测试台](docs/screenshots/debug-harness.png)

（Debug 测试台运行在应用 UID 下，没有 SystemUI 的 `DEVICE_POWER` 权限，也无法读热区，所以截图里 CPU 显示 `--`、电池显示 25 ℃；在真正的 SystemUI 中 CPU 走 HardwarePropertiesManager 或热区回退。）

## 日志排查

```powershell
adb logcat -c
# 此时切换一次模块开关，或重启系统界面
adb logcat -s TempStatusBar
```

正常情况下应看到：

- `Installed N PhoneStatusBarView constructor hook(s)` — 模块已挂上状态栏根视图（N 为构造函数数量）
- `Temperature view injected into LinearLayout via clock row/end side content ...` — 找到锚点并注入
- `CPU temperature is read from HardwarePropertiesManager` 或 `CPU temperature is read from thermal zones` — CPU 温度来源
- `Settings update: source=provider/remote-prefs, ..., layout=..., placement=..., font=imported/default` — SystemUI 最终采用的设置来源与字体状态
- `Imported font ready via LSPosed remote file` / `Imported font ready via module provider` / `Using imported font: ...` — 字体加载路径
- `Using bundled fallback font (Inconsolata)` — 没有可用导入字体时的回退
- 应用侧导入字体后应有 `Imported font synced to LSPosed remote file`（需要 LSPosed 服务已连接且 remote preferences 可用）
- 如果只看到 `No known status bar root class...`：当前模块包未在 SystemUI 中加载，检查 LSPosed 作用域 / 是否重启系统界面 / LSPosed 是否支持现代 API
- 如果看到 `Status bar anchors are not inflated yet` 多次：锚点未匹配；请记录机型、ColorOS 版本、模块版本与完整 `TempStatusBar` 日志
- CPU 一直 `--`：日志中通常会有 `HardwarePropertiesManager CPU temperature denied` 和 `No readable thermal zones`（SELinux 拒绝）

应用内「激活与使用」卡片也提供了同样的日志命令。完整排查请同时抓一份：

```powershell
adb shell dumpsys activity top | Out-File top.txt
adb logcat -d -s TempStatusBar > tempstatusbar.log
```

## 构建

环境要求：JDK 17；Android SDK Platform **37.0**；Build-Tools **37.0.0**。Gradle Wrapper 固定为 9.6.0；为避免国内网络访问 `services.gradle.org` 失败，`gradle/wrapper/gradle-wrapper.properties` 使用腾讯镜像（校验和仍为 Gradle 官方 SHA-256，可自行改回官方地址）。

```powershell
$env:JAVA_HOME = 'C:\JAVA\java17'
$env:ANDROID_HOME = 'C:\Android\Sdk'
$env:ANDROID_SDK_ROOT = 'C:\Android\Sdk'

# 本目录的 local.properties 已写入 sdk.dir=C:\\Android\\Sdk；换机器时请修改或删除后由环境变量提供
# 任意路径（含中文路径）均可构建 APK：
.\gradlew.bat :app:assembleRelease

# 运行单元测试（源码位于纯英文路径时；本次验证还执行了 :app:lintRelease）：
.\gradlew.bat :app:testDebugUnitTest :app:lintRelease
```

产物：`app/build/outputs/apk/release/app-release.apk`。

> **中文路径的 Windows 构建注意事项**：`assembleRelease` 可以在包含中文的目录中正常完成（本次交付包已在一个中文工作目录中复现构建）。但 Gradle 的 JVM 单元测试 worker 在 Windows 上通过 `@argfile` 传递 classpath；当项目路径含中文时，JVM 可能按系统 ANSI 代码页读取 UTF-8 参数文件，出现 `Could not execute test class ...`。运行 `testDebugUnitTest` 请先把源码复制到纯英文路径（例如 `D:\TempStatusBar-1.2.1`）。本次 24 项测试全部通过的结果也是在纯英文路径 `D:\tempstatusbar` 上获得的。仅构建 APK 时无需处理这个限制。

- Release 关闭了压缩和资源裁剪（反射、Provider、`META-INF/xposed` 入口需要保留），并使用 Android 调试签名签名，仅用于个人侧载。
- `assembleDebug` 额外包含 Debug 测试台，可通过 `adb shell am start -n dev.tempstatusbar.oneplus/.hook.InjectionHarnessActivity` 打开；它与正式模块共用 `StatusBarInjector`，但不需要 LSPosed，用于排查注入逻辑。加 `--ez fake_remote_font true` 可模拟 LSPosed remote file 传输字体（用于验证 v1.1.0 的字体读取路径；先删除 `temp_sb_imported.ttf` 缓存后再启动可强制走传输路径）。
- 重新编译并自行签名时，如果签名与当前安装包不同，需要先卸载；卸载会清除设置和已导入的字体。

### 应用 ID 与 Provider

- 应用 ID：`dev.tempstatusbar.oneplus`
- 只读 Provider：`content://dev.tempstatusbar.oneplus.settings`（`get_settings` 返回配置 Bundle；路径 `/font`、`/builtin-font` 提供字体文件）
- `get_settings` 仅允许 SystemUI（UID 1000）、root（UID 0）、shell（UID 2000，供 adb 诊断）与模块自身 UID 访问；字体路径 `/font`、`/builtin-font` 为只读且不校验调用方 UID（避免 ColorOS 重启 SystemUI 后跨进程调用身份变化导致字体读取失败）
- 字体同时通过 LSPosed remote files 传输：`tempstatusbar-imported-font.ttf`、`tempstatusbar-builtin-font.ttf`
- 导入字体保存在应用设备保护目录，不联网上传

## 目录结构

```text
TempStatusBar/
├─ app/
│  ├─ build.gradle
│  └─ src/
│     ├─ main/
│     │  ├─ java/dev/tempstatusbar/oneplus/
│     │  │  ├─ app/          # 设置应用、Provider、字体与配置同步
│     │  │  ├─ core/         # 共享设置模型、格式化、TempBlockView、热区选择
│     │  │  └─ hook/         # LSPosed 入口、SystemUI 注入、温度读取、字体与配置读取
│     │  ├─ res/             # 中文 Material 3 风格设置界面
│     │  ├─ assets/fonts/    # Inconsolata 变量字体与 OFL 许可
│     │  └─ resources/META-INF/xposed/  # 现代 libxposed 模块元数据
│     ├─ debug/              # 仅 Debug：InjectionHarnessActivity 注入测试台
│     └─ test/               # JVM 单元测试
├─ docs/screenshots/
├─ dist/TempStatusBar-v1.2.1.apk
├─ build.gradle
├─ settings.gradle
├─ gradle/wrapper/
└─ README.md
```

## 许可与第三方

- 本项目代码：MIT，见 [LICENSE](LICENSE)
- Inconsolata 字体：SIL Open Font License 1.1，许可证随 APK 放在 `assets/fonts/OFL.txt`
- [libxposed/api](https://github.com/libxposed/api) 102.0.0（compileOnly）与 [libxposed/service](https://github.com/libxposed/service) 102.0.0（模块应用内使用）：Apache-2.0
- AndroidX AppCompat / Core、Google Material Components：Apache-2.0
- Gradle Wrapper：Apache-2.0
- Consolas 是 Microsoft 的商标与商业字体；本项目未包含该字体文件，导入请使用你本人合法授权的副本

完整声明见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 反馈时需要提供的信息

如果真机上没有显示或显示异常，请提供：

1. 一加机型、ColorOS 版本（14 / 15 / 16 / 17）、Android 版本
2. LSPosed 版本与模块版本（1.2.1）
3. 应用截图 + 状态栏截图（最好包含左侧时钟附近与右侧图标区域）
4. `adb logcat -d -s TempStatusBar` 的完整输出
5. 是否使用了流体云胶囊、是否在锁屏 / 控制中心 / 通知栏展开状态观察到问题

有了这些信息就可以按实际 ROM 的视图树补锚点或调整分支策略。
