# 测试设备：Xiaomi Pad 7 Pro

> 采集时间：2026-12-11
> 采集方式：adb（USB 调试）

## 基本信息

| 项目 | 值 |
| --- | --- |
| 设备名称 | Xiaomi Pad 7 Pro（小米平板 7 Pro） |
| 厂商 / 品牌 | Xiaomi |
| 型号 | `24091RPADC` |
| 设备代号 | `muyu` |
| adb 连接 | USB 调试连接正常（`device`） |

## 硬件规格

| 项目 | 值 |
| --- | --- |
| SoC | Qualcomm Snapdragon 8s Gen 3（`SM8635`） |
| 平台 | `pineapple` / `qcom` / QTI |
| CPU 架构 | `arm64-v8a`（仅 64 位） |
| 内存 | 11,786,852 kB ≈ 11.24 GiB（12 GB） |
| 存储 | 479 GiB 总量，402 GiB 可用（512 GB） |
| GPU 接口 | OpenGL ES 3.2 |
| 内核 | 6.1.157-android14-11-g2de7246565ac-mi |
| 屏幕尺寸 | 2136 × 3200 px |
| 屏幕密度 | 440 dpi（≈ 777 × 1164 dp） |
| 物理 DPI | 332.441 × 340.511 |
| 刷新率 | 30 / 48 / 50 / 60 / 90 / 120 / 144 Hz（默认 120 Hz） |
| HDR | HDR10 / HDR10+，最大亮度 420 nits |
| 屏幕圆角 | 48 px |

## 系统信息

| 项目 | 值 |
| --- | --- |
| Android 版本 | Android 17 |
| API 级别 | 37（出厂 API 35） |
| 系统 | HyperOS 4.0（`OS4.0.4.0.XOYCNXM`，UI `V816`） |
| 构建号 | `CP2A.260605.016` |
| 安全补丁 | 2026-10-01 |

## 开发建议

- `compileSdk` / `targetSdk`：37
- `minSdk`：26（沿用项目规划）
- `abiFilters`：真机只需 `arm64-v8a`；使用模拟器时追加 `x86_64`
- 屏幕宽度约 777dp，属于 `Expanded` 窗口尺寸，应优先实现平板双栏布局
- 支持最高 144Hz 刷新率，注意列表滚动与缩略图加载性能
- 设备无 SD 卡槽，但仍需支持 OTG U 盘与 SAF 外部存储

## 信息采集命令

```bash
adb shell getprop ro.product.manufacturer
adb shell getprop ro.product.model
adb shell getprop ro.product.device
adb shell getprop ro.soc.model
adb shell getprop ro.build.version.release
adb shell getprop ro.build.version.sdk
adb shell getprop ro.product.cpu.abilist
adb shell wm size
adb shell wm density
adb shell cat /proc/meminfo | head -3
adb shell df -h /data
```
