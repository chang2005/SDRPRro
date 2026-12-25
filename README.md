# SDR Pro

便携 SDR 工作站（Android）。一部手机 + 一根天线，就是一台能看、能听、能解、能发的工作台。

## 状态

**v0.3 骨架**：设计系统与工程结构已定稿，驱动层与 DSP 尚未接入。当前仓库可编译出一个只显示设计稿的壳工程。

## 设计要点

- **频谱即主页**：单页工作台，模式是图层不是页面，切模式不重建频谱。
- **液态玻璃 + 双主题**：同一套设计令牌输出夜间/白天两套取值。
- **iOS 式悬浮底栏**：四项常驻（频谱 / 模式 / 解码 / 设备），设备支持发射时动态插入"发射"。
- **模式 = 预设包**：频率 + 带宽 + 解调 + 解码器 + 步进 + 采样率下限，按场景组织（433 ISM、对讲、航空、海事、业余、寻呼、卫星…）。
- **设备能力驱动 UI**：`DeviceCaps.canTx` 决定是否存在发射入口，不支持时模式卡片置灰并写明原因。

## 目录

```
app/                  Android 壳工程（WebView + 原生桥）
  src/main/assets/ui/ 前端资源落点
core/                 纯 Kotlin 领域模型（无 Android 依赖）
  model/              DeviceCaps / ModePreset / DecodeRecord
  catalog/            模式库（含 433 / 315 ISM 等预设）
web/                  MUI 前端源码（Vite + React + TypeScript）
docs/
  design.md           设计说明
  ui-design-v2.html   界面设计稿 v2（可直接用浏览器打开）
```

## 设计稿

直接用浏览器打开 `docs/ui-design-v2.html`，右上角可切换昼夜主题。样稿中的频谱与瀑布是按主题实时绘制的合成数据。

## 构建

```bash
# Android
./gradlew :app:assembleDebug

# 前端
cd web && npm install && npm run build   # 产物复制到 app/src/main/assets/ui/
```

## 路线图

| 阶段 | 内容 |
| --- | --- |
| M0 | 壳工程 + 前端构建管线 + 设计令牌单一来源 |
| M1 | USB 直连接收、频谱主界面 v1（单 VFO、五档视图预设） |
| M2 | 多 VFO（2→6）、全部模拟解调、SigMF 录制与回放、中文界面 |
| M3 | 统一解码记录模型 + 首批解码器（ADS-B / AIS / APRS / ACARS / POCSAG） |
| M4 | 航图（离线瓦片） |
| M5 | 发射通道（仅收发设备）、合规门禁、环回自测 |
| M6 | 扩展解码器与 433/315 ISM 系列 |

## 许可证

GNU General Public License v3.0，见 `LICENSE`。
