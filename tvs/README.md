# tvs/ — 本 fork 的整机归档

本目录是本 fork 自用的整机归档，**不属于**上游 [Gathin23/cleanyourtv](https://github.com/Gathin23/cleanyourtv)
的目录结构（上游只收 `examples/` 与 `docs/devices/`）。每个子目录是一台电视的完整项目记录。

| 目录 | 说明 |
|---|---|
| [`hisense-55e3nd-pro/`](hisense-55e3nd-pro/README.md) | 海信 55E3ND Pro（JuUI 9 / Android 11）：36 包精简、Home 键进聚好看的根因与 `isStockHomeAlias` 补丁、我的桌面快捷方式、天气、壁纸与桌面设置、主题配置 |

同一台电视的上游格式文件（可直接对照或提给上游）：

- 精简清单：[`examples/hisense-55e3nd-pro/debloat.txt`](../examples/hisense-55e3nd-pro/debloat.txt)
- 列表元数据：[`examples/hisense-55e3nd-pro/tv.json`](../examples/hisense-55e3nd-pro/tv.json)
- 设备报告（英文，含补丁说明）：[`docs/devices/hisense-55e3nd-pro.md`](../docs/devices/hisense-55e3nd-pro.md)

脱敏：本目录不含局域网 IP、个人路径与用户名、账号凭据、屏幕截图和设备备份（`backup/`、`shots/`
已被 `.gitignore` 排除）；壁纸 JPG 已检查，无 EXIF/XMP/GPS 元数据。

署名：诊断、补丁、fork 的桌面改动与文档由 **Qoder**（AI 编程助手）在 2026-12 的会话中协助完成，
机主在电视上实测并确认（含整机重启验证）。
