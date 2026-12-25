# SDR Pro

便携 SDR 工作站（Android）。一部手机 + 一根天线，就是一台能看、能听、能解、能发的工作台。

## 状态

**v0.7 设计基线**：产品范围、界面系统、412 个模式预设和领域模型已经落地；Android 壳工程与 MUI 前端骨架可继续开发，USB 驱动、DSP、真实解码与发射链路尚未接入，当前不提供可用 APK。

## 设计要点

- **频谱即主页**：专业 FFT 频谱、瀑布、RBW / VBW、检波器、标记与测量都围绕同一工作台；模式是图层，不是互不相关的页面。
- **首页就地调频**：频率旁固定 ◀ ▶ 与小键盘按钮，键盘只在首页叠出紧凑输入层，不新增独立调谐页。
- **首页直接录制**：HUD 常驻 REC 键，单击开始/停止，长按设置采样率、保存目录与 SigMF 元数据。
- **底栏管导航，菜单管视图**：底栏固定为频谱 / 模式 / 解码 / 设置；频谱页右上角胶囊打开视图、模式、叠加层、工具和布局菜单。
- **液态玻璃 + 双主题**：系统 / 白天 / 夜间即时切换，液态玻璃可关闭以节省 GPU。
- **设置中心**：连接、设备信息、外观、诊断日志、关于与开源地址集中管理，不再保留旧“设备”页。
- **专业解码矩阵**：DTMB、DVB-T、模拟电视、ADS-B、UAT、ACARS、AIS、NAVTEX、SSTV、APT、Wi-Fi、蓝牙与蜂窝；选择解码器后自动匹配候选频率、带宽和采样率，仍可手动改频。
- **设备能力驱动 UI**：RTL-SDR 完整覆盖接收控制并明确标注“仅接收”；Pluto 才显示发射与双工入口，采样率不足时解码器会解释原因。
- **412 个模式预设**：频率、带宽、解调、解码器、步进与采样率下限打包为可搜索、可收藏的模式，覆盖 433 / 315 ISM 等常用场景。
- **横屏不中断**：横屏保留频谱瀑布主区与右侧检视栏，频率条内嵌步进、输入与 REC；旋转不重连、不丢历史。
- **横竖屏统一悬浮底栏**：横屏不再使用左侧 rail，而是保留 iOS 式玻璃 dock；字号按屏幕短边、系统字体缩放与可用空间自适应。
- **开源地图雷达**：MapLibre GL JS + OpenFreeMap 在线底图，PMTiles / Protomaps 离线包；飞机与船舶使用原创俯视剪影，显示历史轨迹、预测路径、95% 不确定椭圆和测距环。
- **航迹预测**：参考 IMM（CV / CT / MAN）与高度 / 垂直速度双模型，预测位置以幽灵图标和虚线圆表示；稀疏报告明确提示不可靠。
- **图片与音频发射**：Pluto 发射页可选图片（SSTV / ATV）或音频（WAV / FLAC / Ogg / Opus），长按 PTT、预检、环回自测和合规门禁。
- **解码资产复用**：Mayhem 已验证的 ADS-B、AIS、ACARS、VDL2、POCSAG、FLEX、APRS、BLE 等 Kotlin 模块通过统一 `IqProcessor` 与 `DecodeRecord` 接入。

## 目录

```text
app/                  Android 壳工程（WebView + 原生桥）
  src/main/assets/ui/ 前端资源落点
core/                 纯 Kotlin 领域模型（无 Android 依赖）
  catalog/            412 个模式预设与索引
  model/              Tuning / Spectrum / BandScan / Layout / DecodeRecord 等
  src/main/resources/modes/onair-modes.json
web/                  MUI 前端源码（Vite + React + TypeScript）
docs/
  design.md           整体设计方案（v0.7）
  ui-design-v2.html   界面设计稿（v5，文件名保持兼容）
```

## 设计文档

- 直接打开 `docs/ui-design-v2.html`：包含八张全屏样稿、专业频谱、频谱菜单、设置中心与按主题实时绘制的合成频谱。
- 阅读 `docs/design.md`：包含产品定位、解码矩阵、自动频率匹配、菜单体系、设置中心、设备兼容、性能预算和路线图。
- 地图方案包含 MapLibre GL JS、OpenFreeMap、PMTiles / Protomaps 与 OSM 署名；发射方案包含图片 / 音频两条链路。

样稿中的频率、呼号、日志与解码结果均为界面示例，不代表真实接收或解码已经完成。

## 构建

```bash
# Android（需要 JDK 17 与 Android SDK 35）
./gradlew :app:assembleDebug

# 前端
cd web && npm install && npm run build
# 构建产物复制到 app/src/main/assets/ui/
```

## 路线图

| 阶段 | 内容 |
| --- | --- |
| M0 | 壳工程、前端构建管线、设计令牌与本地持久化 |
| M1 | USB 直连接收、专业频谱主界面、手输调频、五档视图与横屏 |
| M2 | 多 VFO、模拟解调、SigMF 录制回放、完整中文界面、RTL-SDR 控制 |
| M3 | 统一解码记录模型；ADS-B / AIS / ACARS / SSTV / APT 首批闭环 |
| M4 | DTMB、DVB-T、模拟电视与地图 / 视频 / 图像输出工作台 |
| M5 | 自动频段搜索、Wi-Fi / 蓝牙 / 蜂窝测量，以及设备能力门禁 |
| M6 | Pluto 发射通道、合规确认、环回自测与更多模式 |

## 许可证

GNU General Public License v3.0，见 `LICENSE`。

开源地址：<https://github.com/chang2005/SDRPRro>
