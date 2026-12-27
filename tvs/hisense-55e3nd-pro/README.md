# 海信 55E3ND Pro（JuUI 9 / Android 11）精简与桌面替换项目

> 本目录是这台电视的整机归档（fork 专属）。上游格式的对应文件：
> [`examples/hisense-55e3nd-pro/debloat.txt`](../../examples/hisense-55e3nd-pro/debloat.txt)、
> [`examples/hisense-55e3nd-pro/tv.json`](../../examples/hisense-55e3nd-pro/tv.json)、
> [`docs/devices/hisense-55e3nd-pro.md`](../../docs/devices/hisense-55e3nd-pro.md)（英文设备报告）。
> 上游仓库：[Gathin23/cleanyourtv](https://github.com/Gathin23/cleanyourtv)，本 fork：<https://github.com/bbzgcb/cleanyourtv>。

## 电视信息

| 项目 | 值 |
|---|---|
| 机型 | 海信 55E3ND Pro（`ro.product.hisense.model` = `55E3N-PRO`） |
| 系统 | Android 11（SDK 30），JuUI 9，无 GMS |
| 固件 | `RD2A.211001.002.07.02.70.202408292247`（2024-08-29），`ro.build.description` = `E3NPRO-user 11 RD2A.211001.002 07.02.70.202408292247 release-keys` |
| 指纹 | `Hisense/VIDAA_TV/T963D4:11/RD2A.211001.002/07.02.70.202408292247:user/release-keys` |
| `ro.product.model` / `.device` | `VIDAA_TV` / `T963D4`（板 `calla`，平台 `t5m`，`ro.hardware` `amlogic`） |
| ABI / 内存 / 显示 | `armeabi-v7a`（仅 32 位）/ 3 GB / 1920x1080 @ 320 dpi |
| 安全补丁 | `2021-10-01` |
| `ro.adb.secure` | `1`（打开 USB 调试后 5555 端口可连，电视弹“允许 USB 调试”确认；**每次重启后都要重新确认**） |
| `persist.sys.start_source` | `0` |
| 预装包 | 112 个，出厂未停用任何包 |

## 成果一览

- **36 个预装包停用**（只 `pm disable-user`，从不卸载）：广告 2、遥测 3、推送 1、卖场/酒店/会议室/开机向导 4、
  预装娱乐 13、厂商账号与支付 2、语音助手链 8、后台杂项 3。
- **Home 键回到自建桌面**：`HomeKeyService` 的 `isStockHomeAlias` 补丁（**重点，见下节**）。
- **“我的桌面”入口**：JuUI“我的应用”列表里的快捷方式（`activity-alias`，不是 HOME 活动）。
- **简洁桌面设置**入口（`launcher_settings_button: true`）+ 12 张壁纸 + 桌面设置里的壁纸轮播选项。
- **天气**：星期几后面显示天气（Open-Meteo 预报；自动定位或设置里选城市；离线有缓存）。
- 主题配置 `theme/config.json`：`stock_home_redirect`、信号源面板、`power_on_home`、桌面设置入口、壁纸、天气。

## 目录

| 路径 | 内容 |
|---|---|
| `debloat.txt` | 精简清单（与 `examples/hisense-55e3nd-pro/debloat.txt` 完全相同，带分组的完整注释头） |
| `batches/b1…b5-*.txt` | 实际分批执行的 5 个批次（b1 广告+遥测+推送 6 个 → b5 语音链 8 个） |
| `disabled-after-b4.txt`、`disabled-after-all.txt` | 每阶段执行后 `pm list packages -d` 快照（28 / 36 个） |
| `packages.txt` | 停用前的全量包列表（112 个） |
| `packages-3rd.txt` | 其中的第三方应用（23 个，全部保留） |
| `packages-disabled-before.txt` | 停用前已停用列表（空：出厂没有停用包） |
| `theme/config.json` | 这台电视实际使用的主题配置 |
| `theme/wallpaper.jpg`、`theme/wallpapers/01…12-*.jpg` | 主题默认壁纸 + 12 张轮换壁纸 |

未上传（按要求脱敏，且上游 `.gitignore` 已排除）：`backup/`（getprop、settings、包与 HOME 查询快照）、
`shots/`（屏幕截图，含天气城市）。

## Home 键为什么进聚好看（重点）

### 现象

装好新桌面并停用 36 个包之后，按遥控器 Home（或系统“回到主页”）时画面仍落在海信自带的
**聚好看桌面**（`com.jamdeo.tv.vod`），不会回到新桌面。主题里已经配了
`"stock_home_redirect": "com.jamdeo.tv.vod"`，无障碍服务 `com.gathin.tvhome/.HomeKeyService`
也已绑定、配置也已读到（`loadConfig pkg=com.jamdeo.tv.vod stockHome=[com.ju.main.launcher.LauncherActivity]`），
但就是不回跳。

背景：这台固件不能直接停用聚好看——`set-home-activity` 改成新桌面后，海信 AppSwitch（silo 机制）
会把 Home 重新抢回 `com.jamdeo.tv.vod`；而同系 JuUI 9 机型（见上游 `docs/devices/hisense-65d62qh.md`）
停用 vod 后冷启动没有任何东西拉起 Home，会黑屏。所以做法是 **vod 保持启用，新桌面叠在它上面**
（`stock_home_redirect`）：聚好看的主页窗口一出现，`HomeKeyService` 就把它送回新桌面。

### 根因：窗口类名是“别名”，不是清单里声明的 HOME 活动

- `stockHome` 集合只收**包里声明的 HOME 活动**：`com.ju.main.launcher.LauncherActivity`
  （`dumpsys package` 解析 HOME 也是它，`dumpsys activity` 里的 `ActivityRecord` 也是它）。
- 但系统发给无障碍服务的窗口事件，类名却是 **`com.ju.homepage.launcher.LauncherActivity`**
  （包仍然是 `com.jamdeo.tv.vod`）：

  ```text
  win pkg=com.jamdeo.tv.vod cls=com.ju.homepage.launcher.LauncherActivity match=false stockPkg=com.jamdeo.tv.vod stockSet=[com.ju.main.launcher.LauncherActivity]
  ```

  聚好看进程自己的日志也证实运行的是这个类：`Matrix.AppMethodBeat: [at] com.ju.homepage.launcher.LauncherActivity@…, isFocus = true`。
- 两个类**简单类名相同**（都叫 `LauncherActivity`），只是子包不同（`main` vs `homepage`）；
  `com.ju.homepage.launcher.LauncherActivity` 在包清单里查不到（`getActivityInfo` 抛
  `NameNotFoundException`），是海信 silo 框架在窗口层换了名字。

于是 `onAccessibilityEvent` 里：`stockHome.contains(cls)` 为 **false**；`isActivity(pkg, cls)` 为 false，
不走深链分支；`isStockHomePanel(pkg, cls)` 为 **true**（同包、非活动）——被当成聚好看的视图/弹窗，
**不安排回跳**。所以 Home 键永远停在聚好看。

### 补丁：`isStockHomeAlias`

文件：`launcher/app/src/main/java/com/gathin/tvhome/HomeKeyService.java`（本 fork）。

`onAccessibilityEvent` 改一处：

```java
if (stockHome.contains(cls.toString()) || isStockHomeAlias(pkg, cls)) {
```

在 `isStockHomePanel` 旁新增两个方法：实例包装 + 供单元测试调用的纯静态函数（已提上游 PR
[#5284](https://github.com/Gathin23/cleanyourtv/pull/5284)，分支 `juui-stock-home-alias`，代码完全一致）：

```java
/**
 * Hisense JuUI 9 (Android 11) shows its stock home in a silo window whose class name is not the declared HOME
 * activity: the window reports com.ju.homepage.launcher.LauncherActivity while com.jamdeo.tv.vod declares
 * com.ju.main.launcher.LauncherActivity in its manifest (same simple class name; the reported class is not an
 * activity of the package, so getActivityInfo throws NameNotFoundException). Such a window counts as the
 * stock home too.
 */
private boolean isStockHomeAlias(CharSequence pkg, CharSequence cls) {
    if (pkg == null || cls == null || !stockHomePackage.contentEquals(pkg)) return false;
    return stockHomeAlias(pkg.toString(), cls.toString(), stockHomePackage, stockHome, isActivity(pkg, cls));
}

/**
 * The pure half of isStockHomeAlias: a window of the stock home package whose class is not in stockHome and
 * not an activity of the package (declaredActivity), but has the simple class name of one of stockHome.
 */
static boolean stockHomeAlias(String pkg, String cls, String stockHomePackage, Set<String> stockHome,
        boolean declaredActivity) {
    if (stockHome.isEmpty() || !stockHomePackage.equals(pkg)) return false;
    if (stockHome.contains(cls) || declaredActivity) return false;
    String simple = cls.substring(cls.lastIndexOf('.') + 1);
    for (String stock : stockHome) {
        if (simple.equals(stock.substring(stock.lastIndexOf('.') + 1))) return true;
    }
    return false;
}
```

新增的 4 个单测（`HomeKeyServiceTest`）：`aStockHomeWindowClassAliasCountsAsTheStockHome`、
`anAliasNeedsTheSimpleNameOfADeclaredStockHome`、`aDeclaredActivityOrAnotherPackageIsNoAlias`、
`theDeclaredStockHomeIsNoAliasAndNoStockHomeMeansNoAlias`。本地跑 `HomeKeyServiceTest` 共 **31 个测试全过（0 失败）**。

判定条件（同时满足才算聚好看主页窗口）：

1. 包名就是 `stock_home_redirect` 配置的包（`com.jamdeo.tv.vod`）；
2. 不在 `stockHome` 里、且不是该包真实存在的 Activity（真实活动和对话框/面板仍走原来的逻辑）；
3. 类名的简单类名与该包某个已声明 HOME 活动的简单类名相同（`LauncherActivity`）。

其余逻辑一律不变：Assistant / launcherx 深链例外、150 ms 延时、1200 ms 后复查两次，全是上游原有行为。

### 实测结果（带临时诊断日志的版本）

- 新桌面在前台时按 Home：`win pkg=com.jamdeo.tv.vod cls=com.ju.homepage.launcher.LauncherActivity … alias=true`
  → `redirectFromStockHome` → `openHome stays=true` → `startActivity returned` → 新桌面 `MainActivity`
  窗口事件出现，焦点回到 `com.gathin.tvhome/.MainActivity`，**全程不到 0.4 秒**。
- 在别的应用（Plex）里按 Home：`alias=true` → `openHome` → 焦点落在新桌面。
- 在当贝桌面里按 Home：回跳已触发，但最终焦点落在当贝自己弹出的更新框上（当贝自身也是 HOME 类启动器，
  与补丁无关）。
- 诊断日志显示注入的 `input keyevent 3` 不进 `onKeyEvent`，回跳完全靠窗口事件这条路径——补丁打通的正是它。
- 去掉诊断日志、装正式版后整机重启：**机主确认 Home 正常回到新桌面、36 个禁用包仍然生效**
  （重启后 `ro.adb.secure=1` 需要重新在电视上确认调试授权，未再用 adb 复读包列表）。

实机截图（1920×1080，`screencap` 直出；第二张右上角的 Wi-Fi 名称已打码）：

![新桌面首页（55E3ND Pro 实机）](../../docs/devices/hisense-55e3nd-pro-home.png)

![桌面设置页（酷9 主题 + 底栏）；右上角 Wi-Fi 名称已打码](../../docs/devices/hisense-55e3nd-pro-settings.png)

### 生效所需的整套配置

1. 主题 `config.json`（完整文件见 `theme/config.json`）：

   ```json
   {
     "source_panel_service": "com.hisense.tv.inputs/com.hisense.tv.InputsUIService",
     "source_panel_action": "com.hisense.tv.start_inputs",
     "handle_view_inputs": true,
     "stock_home_redirect": "com.jamdeo.tv.vod",
     "power_on_home": true,
     "power_on_home_always": true,
     "launcher_settings_button": true,
     "wallpaper": true,
     "weather": true
   }
   ```

2. 启用 `HomeKeyService`（安装脚本 `HOME_KEY_SERVICE=1` 会自动做，或手动）：

   ```sh
   settings put secure enabled_accessibility_services <原有列表>:com.gathin.tvhome/.HomeKeyService
   settings put secure accessibility_enabled 1
   ```

   注意保留原有列表（用 `settings get secure enabled_accessibility_services` 先读出再拼接）。

3. **不要停用 `com.jamdeo.tv.vod`**（它是 `stock_home_redirect` 的宿主，也是系统 Home）。
4. 不要再启用第二个按键过滤类无障碍服务（同系 JuUI 9 上两个服务同时滤键曾把输入冻住，见
   `docs/devices/hisense-65d62qh.md`）；本机在停用语音/广告包之后，列表里残留的旧厂商条目指向已停用包，不生效。

## “我的桌面”快捷方式

JuUI 的“我的应用”列表只列 `MAIN` + `CATEGORY_LAUNCHER` 的活动，而 `MainActivity` 只声明了
`LEANBACK_LAUNCHER`，所以默认在新桌面里看不到它。fork 在 `AndroidManifest.xml` 里加了一个别名
（不是 HOME 活动）：

```xml
<!-- "我的桌面": shortcut in the TV's own app list (Hisense JuUI lists MAIN + CATEGORY_LAUNCHER
     only) that opens this launcher even when the Home key does nothing. Not a HOME activity. -->
<activity-alias
    android:name=".LauncherShortcut"
    android:targetActivity=".MainActivity"
    android:label="@string/shortcut_name"
    android:exported="true">
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
    </intent-filter>
</activity-alias>
```

`shortcut_name` 在 `values/` 和 `values-zh-rCN/` 里都是“我的桌面”。Home 键万一失效，可以从聚好看的
“我的应用”里点它回到新桌面。

## 桌面源码改动清单（fork，相对上游 b329a1d）

共 19 个文件：

| 文件 | 改动 |
|---|---|
| `launcher/app/src/main/java/com/gathin/tvhome/HomeKeyService.java` | **JuUI 窗口别名补丁 `isStockHomeAlias`**（本文重点） |
| `launcher/app/src/main/AndroidManifest.xml` | 加 `INTERNET` 权限（天气）；加 `.LauncherShortcut` 别名（我的桌面） |
| `launcher/app/src/main/java/com/gathin/tvhome/Weather.java` | 新增：Open-Meteo 预报 + 公网 IP 定位（pconline，GBK；ipinfo 兜底）+ 离线 324 城市表 + 缓存/刷新节流 + 图标映射 |
| `launcher/app/src/main/java/com/gathin/tvhome/MainActivity.java` | 天气行（星期几后面）：`weatherTick()` / `showWeather()`，读缓存与定时刷新 |
| `launcher/app/src/main/java/com/gathin/tvhome/Config.java` | 新配置键：`weather`、`wallpaper_rotation_minutes`（设置覆盖）、`weather_enabled`、`weather_city` |
| `launcher/app/src/main/java/com/gathin/tvhome/LauncherSettingsActivity.java` | 设置界面新增“天气”开关、“天气城市”（自动/选省→选市）、“壁纸轮播”（30 分/1h/3h/6h/每天/主题值） |
| `launcher/app/src/main/res/layout/activity_main.xml`、`res/layout-iw/activity_main.xml` | 天气文本/图标控件；`dateColumn` id |
| `launcher/app/src/main/res/layout/activity_launcher_settings.xml` | 新设置行 |
| `launcher/app/src/main/res/values/strings.xml`、`values-zh-rCN/strings.xml` | 新文案（默认与简中，`shortcut_name` 均为“我的桌面”） |
| `launcher/app/src/main/res/drawable/ic_weather_{sun,partly,cloud,fog,rain,snow,thunder}.xml` | 新增 7 个矢量天气图标 |
| `launcher/settings.gradle` | 阿里云 Maven 镜像（google/public/gradle-plugin）放在上游仓库之前，方便国内构建；上游仓库保留为后备 |

## 天气功能

- 数据源：Open-Meteo 预报接口（无需 key）；城市定位：默认自动——pconline 按公网 IP 返回城市名（GBK 编码），
  在内置的离线城市表（324 个城市，含省份）里换成经纬度；失败再用 ipinfo 兜底。
- 也可在“简洁桌面设置”里手动选：省份 → 城市（存 `weather_city = "城市|纬度|经度"`），或“自动定位”。
- 缓存：最近一次读数存 SharedPreferences，离线也能显示；30 分钟内不重复请求，失败 5 分钟后重试。
- 7 个矢量图标（晴/多云/阴/雾/雨/雪/雷）。
- 为什么只在 fork：上游核心明确不持有 `INTERNET` 权限（离线桌面）；上游的天气是独立 add-on
  （`addons/weather`），内置联网天气进不了上游核心，所以留在 fork。
- 隐私：只请求天气（open-meteo）与 IP 定位（pconline / ipinfo）接口，不向任何服务器上报本机信息。

## 复现步骤（另一台同型号）

```sh
# 0) 电视：设置里打开 USB 调试；第一次连接时在电视上确认“允许 USB 调试”（5555 端口）

# 1) 停用 36 个包（只 disable-user，可 restore）
TV_HOST=<tv ip> tools/disable.sh examples/hisense-55e3nd-pro/debloat.txt

# 2) 构建/安装桌面。上游脚本方式（会启用 HomeKeyService，且不停用原桌面）：
STOCK_LAUNCHER=none HOME_KEY_SERVICE=1 TV_HOST=<tv ip> launcher/build-and-install.sh
#    或者自行构建 APK 后 adb install -r，再手动执行“生效所需的整套配置”第 2 步的两条 settings 命令

# 3) 推主题（config.json + 壁纸）
TV_HOST=<tv ip> tools/theme.sh tvs/hisense-55e3nd-pro/theme

# 4) 验证
#   settings get secure enabled_accessibility_services   → 含 com.gathin.tvhome/.HomeKeyService
#   dumpsys accessibility | grep -i gathin               → 已绑定
#   从别的应用按 Home → 焦点回到 com.gathin.tvhome/.MainActivity
#   整机重启 → 再按 Home 验证

# 5) 收尾：电视设置里关掉 USB 调试，并确认 5555 已关闭
tools/adb-closed.py <tv ip>
```

## 脱敏说明

- **未上传**：`backup/`（getprop、settings global/secure/system、Wi-Fi、包列表等快照）、`shots/` 里的原始截图
  ——上游 `.gitignore` 已排除 `backup/`、`shots/`。
- **公开的 2 张实机截图**（`docs/devices/hisense-55e3nd-pro-home.png`、`hisense-55e3nd-pro-settings.png`，
  随上游 PR #5284 附件公开）：首页图无个人信息；设置页图右上角 Wi-Fi 名称已做马赛克。
- **已逐项检查**：本目录文本文件、fork 的 19 个 launcher 改动文件——无局域网 IP、无用户名/本机路径、
  无账号凭据/token；天气默认不写死城市（自动定位）。
- **壁纸 JPG**：已检查 JPEG 段，只有 JFIF 与 ICC 色彩配置，**无 EXIF/XMP/GPS**。
- 文中出现的公网地址只有代码里用到的公开接口：open-meteo.com、whois.pconline.com.cn、ipinfo.io、
  maven.aliyun.com。

## 已验证 / 未验证

- 已验证：别名补丁（诊断版日志 + 焦点实测）、正式版安装、“我的桌面”快捷方式、简洁桌面设置入口、
  天气、壁纸、36 个包停用、整机重启后机主确认效果。
- 未再验证：重启后的 `pm list packages -d`（ADB 授权重启后需重新确认，未复读）；
  `source_panel_service` 配的厂商信号源面板未单独用物理“信号源”键复核。

## 致谢

本项目的故障诊断、`isStockHomeAlias` 补丁、fork 的桌面改动（天气、快捷方式、轮播设置）以及全部文档，
由 **Qoder**（AI 编程助手）在 2026 年 12 月的会话中协助完成；机主在电视上实际部署、测试并确认
（含整机重启验证）。
