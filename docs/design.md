# SDR Pro 整体设计方案

版本：v0.7（设计基线）
日期：2026-12-25
目标平台：Android 8.0+（arm64-v8a 为主），后续可延伸桌面
核心硬件：ADALM-Pluto / NanoSDR（AD9363 / AD9364 / AD80305），兼容 Pluto+、LibreSDR、ANTSDR；RTL-SDR 作为独立接收设备一等支持

---

## 1. 产品定位

**一句话定位：便携 SDR 工作站** —— 一部手机 + 一根天线，就是一台能从"看"到"听"到"解"到"发"的完整电台工作台。

SDR Pro 是一款**面向 PlutoSDR 系硬件的安卓原生 SDR 工作站**：既不放弃 SDR++/SDRIAK 的通用频谱能力（瀑布、多 VFO、录音、解调），也不做 Mayhem 那种"一格格并排的专题应用"（飞机航图、寻呼、气象球），而是把它们全部收进一个**频谱主界面**——频谱是地图，模式是图层（详见第 5 章、第 6 章）。

它要补上这四家都没做好的三件事：

1. **安卓 USB OTG 直连 Pluto**（而不是靠 USB 网卡 + 固定 IP）
2. **完整中文界面**
3. **真正的收发一体**（Pluto 是低成本全双工硬件，现有安卓端基本只做接收）

不做的事：不做通用 HackRF 大杂烩（保留但非重点）、不追求 OnAir 那种 200 种模式的广度、不做云端账号与数据上传。

---

## 2. 技术底座与分层

### 2.1 底座选择

| 层 | 取自已 | 理由 |
| --- | --- | --- |
| C++ 核心（DSP、信号路径、模块体系） | SDRIAK | 唯一安卓工程现代化、已上架、模块最多；比 SDR++ 多 6 源 / 1 解码 / 1 输出 / 3 杂项 |
| Pluto 设备控制层 | Mayhem `PlutoSdr.kt` | 唯一在安卓上跑通 USB 直连 + 全双工的实现，协议细节注释完备 |
| 录音与元数据方案 | OnAir | SigMF 元数据 + MediaStore 落盘 + 分享，符合 SDR 生态惯例 |
| i18n 机制 | OnAir | 英文原文→译文纯文本目录，社区贡献成本最低 |
| 瀑布流渲染 | SDRIAK | 多点缩放、FFT 历史环形缓冲、colormap 体系、dBFS 标定 |
| UI 层 | MUI（新建） | 见 2.2 |

### 2.2 MUI 的架构现实与三个方案

必须说清一件事：**MUI（github.com/mui）是 React 生态的 Web 组件库**（Material UI + Base UI + Joy UI + MUI X），没有原生 Android 版本。所以"MUI 做安卓界面"必须先选一个承载方式：

| 方案 | 做法 | 优点 | 缺点 | 结论 |
| --- | --- | --- | --- | --- |
| A 混合 WebView | MUI/React 跑在 WebView；频谱/瀑布用原生 GL 渲染成独立 SurfaceView 叠加；数据经 JNI + 进程内 WebSocket/ArrayBuffer 传给 JS | 真正用上 MUI，页面开发快，主题统一 | 需要精心处理图层与事件穿透；不适合把 DSP 放 JS | **推荐** |
| B 原生复刻 | Jetpack Compose + Material 3，按 MUI 设计令牌 1:1 复刻 | 性能最好、最省电、无 WebView 开销 | 不是"MUI 库"，只是同一套视觉语言 | 备选（若 A 遇到性能墙） |
| C React Native | RN + react-native-paper（MUI 的 RN 对应物） | 一套代码多端 | 不是 MUI 本体；原生桥仍需自写 | 不推荐 |

**推荐方案 A 的具体形态**：

- **原生层（C++/Kotlin）**：USB 传输、DSP、FFT、瀑布 OpenGL 渲染、录音写盘、解码器。瀑布与频谱画在 `SurfaceView` 上，性能与 SDRIAK 桌面端同源。
- **MUI 层（WebView）**：所有常规页面——设备连接、设置、模式选择、录音管理、航图、关于、i18n 文案。背景透明或纯色，只在实际控件区域接收触摸。
- **桥接**：`WebMessagePort` 传控制命令（JSON，低频）与频谱数据（ArrayBuffer，高频）。预算：4096 bins × 4 B = 16 KB/帧，30 fps 约 480 KB/s，远低于 WebView 桥上限；8192 bins/60 fps 也只有约 2 MB/s，仍安全。
- **降级策略**：若某些机型 WebView 版本过旧或性能不足，自动切到方案 B 的原生壳（同一套设计令牌，两套实现）。

### 2.3 三层架构

```
┌──────────────────── MUI (WebView, React) ────────────────────┐
│ 设备 / 频谱控制 / 航图 / 录音 / 模式 / 设置 / 关于           │
└───────────────▲──────────────────────────┬──────────────────┘
                │ ArrayBuffer (频谱帧)      │ JSON (命令)
┌───────────────┴──────────────────────────▼──────────────────┐
│ Kotlin 壳：USB 权限与热插拔、前台服务、存储、分享、手势       │
└───────────────▲──────────────────────────┬──────────────────┘
                │ JNI                        │
┌───────────────┴──────────────────────────▼──────────────────┐
│ C++ 核心：信号路径 / DSP / FFT / 解码器 / 记录器              │
│  ├─ IIioTransport（抽象）                                     │
│  │    ├─ IioUsbTransport   ← 安卓，移植 Mayhem 协议           │
│  │    └─ IioLibiioTransport ← 桌面，走 libiio                 │
│  └─ PlutoSource（模块，对上暴露统一 SDR 接口）                 │
└──────────────────────────────────────────────────────────────┘
```

---

## 3. Mayhem Pluto 控制层代码提取

源文件：`sources/mayhem-mobile-main/app/src/main/java/com/rocketgod/mayhem/usb/PlutoSdr.kt`（1307 行，70,987 字节）

> **已抽取归档**：`SDR Pro 源码参考/` 目录内有 6 个原文文件（PlutoUsb 控制层、UsbRequests、
> RadioChoice、AdsbDecoder、AdsbMap、Tx），外加 `README.md`（结构地图 + 外部依赖替换表 + 三条移植路线）。
> 本章 3.1~3.11 是对这些源码的**语义化提炼**，用于写 C++ 重写或做接口对齐；两者配合阅读即可直接开工。

### 3.1 对外状态（UI 写、驱动读）

| 成员 | 类型 | 默认 | 语义 |
| --- | --- | --- | --- |
| `targetFreqHz` | Long | 100 MHz | 期望 RX 中心频率 |
| `targetRateHz` | Int | 2 MHz | 期望采样率（驱动会吸附到硬件可达值） |
| `targetGainDb` | Int | 40 | 单一下标增益（LNA+VGA 合成） |
| `hwAgc` | Boolean | false | 使用芯片 slow_attack AGC |
| `ppm` | Int | 0 | 频偏校正，LO = f/(1+ppm/1e6) |
| `loopback` | Boolean | false | 数字环回（TX 数据直接进 RX，关 LO） |

### 3.2 对外状态（驱动写、UI 读）

| 成员 | 语义 |
| --- | --- |
| `running` | 会话是否在跑 |
| `limits: Radio.Limits` | 频率/速率/增益能力，bringUp 后替换为芯片实测值 |
| `label` / `hwModel` / `firmware` / `model` | 例如 `PlutoSDR · AD9364`、`Analog Devices PlutoSDR Rev.B (Z7010-AD9364)`、`ad9363`/`ad9364` |
| `gainRangeDb` | 当前频段的增益范围（随频段变化） |
| `appliedFreq` / `rateHz` | 实际生效值 |
| `txActive` / `blocksOut` | 发射中；已交付采样块计数（扫描用） |

### 3.3 对外方法

| 方法 | 用途 |
| --- | --- |
| `isPluto(d)` | 识别 `0456:b673` |
| `run(ctx, device, onStatus)` | 主入口：占接口、开管道、bringUp、进入流循环 |
| `abort()` | 请求停止 |
| `clampGain(db)` / `gainDb` | 按当前频段范围钳制增益 |
| `transmit(job)` / `abortTx()` / `retuneTx(hz)` | 发射控制 |
| `tuneBoth(hz): Long` | RX/TX 同步调谐，返回块计数（扫描分块用） |

### 3.4 线程与管道模型

| 线程 | 职责 |
| --- | --- |
| 调用线程 | `run()` 内跑 bringUp 与 stream 主循环 |
| pump 线程 | 唯一在连接上收割 USB 完成事件，按管道分发 |
| ctl 线程（单线程池） | 调谐/增益/带宽写入，不阻塞采样 |
| TX 线程（最高优先级） | 发射填充与写缓冲 |

管道分配（`claim()` 从 IIO 接口取成对的 bulk 端点）：

- **pipe 0**：命令/控制（READ/WRITE 属性）
- **pipe 1**：发射（`TX_PIPE_ID = 1`）
- **最后一个 pipe**：接收流（注释明确：流跑在最后一条 pipe，不是 pipe 1；因为被 kill 的 libiio 工具会在 pipe 1 留线程，下次 open 会永久等待）

管道开关用厂商请求：`PIPE_RESET=0`、`PIPE_OPEN=1`、`PIPE_CLOSE=2`，走 `controlTransfer(0x41, req, pipe, iface, null, 0, 1000)`。

### 3.5 协议层

行式 ASCII，CRLF 结尾，回复是"有符号数字行 + 数据体"。

| 命令 | 形式 | 说明 |
| --- | --- | --- |
| `VERSION` | — | 取守护进程版本 |
| `PRINT` | — | 取 context XML（设备/通道/属性全集） |
| `READ` | `READ <dev> <dir> <chan> <attr>` | 回复长度，再读 `len+1` 字节（含 NUL） |
| `WRITE` | `WRITE <dev> <dir> <chan> <attr> <len>` + 独立一次传输写值 | **必须两次传输**，否则守护进程吞掉值 |
| `OPEN` | `OPEN <id> <samples> <mask>` | 开缓冲，回复通道掩码 |
| `READBUF` | `READBUF <id> <bytes>` | **同一时刻只允许一个未完成** |
| `WRITEBUF` | `WRITEBUF <id> <bytes>` | 随后一次传输发样本 |
| `CLOSE` | `CLOSE <id>` | 关缓冲 |
| `TIMEOUT` | `TIMEOUT <ms>` | 设置守护进程侧超时 |

### 3.6 接收路径

```
run()
 └ claim()          取 IIO 接口、成对 bulk 端点、按 pipe 编号建 Pipe
 └ startPump()      单线程收割 USB 完成事件
 └ bringUp()
    ├ pipeCmd(RESET/OPEN) × N
    ├ VERSION
    ├ PRINT → readContext(xml)   解析 phy/stream/DMA 设备名、固件、型号、频率/速率/带宽范围
    └ setRate(targetRateHz)      写 sampling_frequency（必要时整数倍超采样）+ rf_bandwidth
 └ stream()         OPEN 缓冲 → 循环 READBUF → IqOut 解码 → 回调给 DSP
```

- 缓冲大小 `bufSamples()`：`clamp(hwRate × 25 ms, 32768, 262144)`，即约 25 ms 一块，保证停止响应及时。
- 采样格式：芯片 12 bit I/Q 装在 16 bit 字里，`IqOut` 右移 4 bit 转 8 bit，使 AGC 与削顶告警和 HackRF 口径一致。
- 低速处理：低于约 2.08 Msps 时 AD936x 必须加载 FIR 才能采样，本实现改为"芯片按整数倍采样 + 自研低通抽取"，避免搬 FIR 系数。
- 突发模式：超过干净速率时按 `BURST_BUDGET = 4 Mbps` 预算限制交付，防止链路积压；发射时预算进一步下调到 `max(1e6, clean - hwRate)`。

### 3.7 调谐 / 增益 / 速率语义

- 写入在 ctl 线程执行，`snapshot()` 与 `applied` 比较，只有变化才下发（`pending()`），避免每条采样都打扰芯片。
- 每次重调谐后**重读 `hardwaregain_available`**——AD936x 的增益范围随频段变（100 MHz 73 dB、2.4 GHz 71 dB、5.5 GHz 62 dB）。
- `hwAgc` 切换写 `gain_control_mode = slow_attack | manual`；手动模式写 `hardwaregain`。
- 速率：`clampRate()` 先夹到 `limits.rates`，再算整数倍 `hw = rate × ceil(hwMin/rate)`；射频带宽取芯片范围与速率中的较小值。

### 3.8 发射路径（全双工）

```
transmit(job) → 起 TX 线程
 doTransmit():
  1. 若 job.rateHz > 当前 hwRate，先抬采样率（收发共用同一时钟）
  2. hardwaregain = -89.75（静音）→ 写 altvoltage1 频率 → 写 rf_bandwidth
  3. loopback ? 写 debug loopback=1 : altvoltage1 powerdown=0
  4. pipeCmd(OPEN, 1) → TIMEOUT 4000 → OPEN 缓冲（约 20 ms）
  5. 循环：TxFeed 产生样本 → 写满一次缓冲 → WRITEBUF
  6. 末尾补一缓冲静音（防止 DMA 残留信号）
  7. finally：静音 → powerdown=1 → CLOSE → 关 pipe → onDone(err)
```

- `TxFeed` 用 Catmull-Rom 把生成器速率重采样到芯片速率（收发共用时钟，不能为 TX 改时钟）。
- 衰减映射 `txAttenDb = clamp(txVgaDb + (amp?14:0) - 61, -89.75, 0)`，把 HackRF 的增益口径映射到 AD936x 衰减。
- Android 9 以下单次 bulk 传输上限 16 KB，`writeBuf()` 内做分片。

### 3.9 错误模型

| 异常 | 含义 | 处理 |
| --- | --- | --- |
| `IioRefused` | 芯片返回负状态（如不支持的属性） | 管道仍同步，可继续，仅记录 |
| `IOException` | 超时 / USB 失败 / 掉线 | 回复无法与请求配对，结束会话并 `recoverPipes()` |
| `Pipe.stalls` | 读回 0 字节（STALL） | 发 `CLEAR_FEATURE(ENDPOINT_HALT)` 后继续 |

### 3.10 移植到 C++ 的接口建议

```cpp
class IIioTransport {
public:
    virtual ~IIioTransport() = default;
    virtual bool open(const std::string& uri) = 0;      // usb:... 或 ip:...
    virtual void close() = 0;
    virtual std::string version() = 0;
    virtual std::string contextXml() = 0;               // PRINT
    virtual std::string readAttr(const std::string& dev, const std::string& dir,
                                 const std::string& chan, const std::string& attr) = 0;
    virtual void writeAttr(const std::string& dev, const std::string& dir,
                           const std::string& chan, const std::string& attr,
                           const std::string& value) = 0;
    virtual void setSampleSink(std::function<void(const int8_t* iq, size_t frames)> sink) = 0;
    virtual bool startStream(int rateHz) = 0;
    virtual void stopStream() = 0;
    virtual bool startTx(const TxJob& job) = 0;         // 全双工
    virtual void stopTx() = 0;
};
```

安卓实现 `IioUsbTransport` 复用 SDRIAK 已有的 `backend::UsbDeviceLease` 拿 fd 与设备，其余逻辑照 3.5~3.9 实现；桌面实现 `IioLibiioTransport` 保留 libiio。两条实现对上暴露同一个 `PlutoSource` 模块，UI 无感。

### 3.11 必须保留的坑（照抄，不要"优化"）

1. 一次 bulk 传输 = 一行命令，`WRITE` 的命令行与值必须分两次传输。
2. 同一时刻只允许一个 `READBUF` 未完成，否则回复里会混入重复的通道掩码。
3. 守护进程会周期性重复 8 位十六进制掩码行；在期待字节数的位置要能识别并跳过。
4. 缓冲区必须是主机读长度的整数倍（512 B 对齐），否则最后一段半包会永久等待。
5. 流跑在最后一条 pipe；pipe 1 留给发射。
6. 拔出前不做 `pipeCmd(CLOSE)` 会留下守护进程侧悬挂，下次打开可能超时。

---

## 4. 功能设计

### 4.1 接收

- 解调：AM / NFM / WFM（含立体声与 RDS）/ USB / LSB / CW / 原始 IQ。
- 前端：中心频率、采样率（吸附到硬件可达值）、射频带宽、增益（手动 dB 或芯片 AGC）、PPM 校正。
- 中频处理：可变带宽滤波、AGC（手动/自动/快慢档）、静噪（含迟滞）、噪声抑制（LogMMSE/OMLSA，取自 SDRIAK）。
- 多 VFO：同一 IQ 内多个解调通道，可分别设频率/模式/带宽/音量（航空波段"全塔台同时听"就用这个）。
- 扫描：频率表扫描、功率门限停靠、`tuneBoth()` 分块保证调谐与采样对齐。
- 过载提示：ADC 削顶、AGC 饱和、USB 丢包率三个实时指示灯。

### 4.2 频谱与瀑布（对齐 SDRIAK 效果）

- 渲染：OpenGL ES 纹理逐行滚动 + FFT 历史环形缓冲（`WaterfallHistory`），支持回看与"冻结"。
- 缩放：双指捏合（以手指下频率为锚点）、水平拖拽平移、双击复位；缩放倍率与 VFO 最小带宽联动，避免 VFO 被压成一条线。
- 显示：FFT 窗可选（7 种）、dBFS 标定、可调 dB 范围、峰值保持、平均/最大保持。
- Colormap：沿用 SDRIAK 的 JSON 定义体系（inferno / magma / plasma / turbo / viridis / gqrx / websdr 等），并增加色盲友好档。
- 叠加层：VFO 标记、带宽框、书签、解码目标标记（飞机/船舶/探空仪）、噪声底与 SNR 读数、时间轴。

### 4.3 飞机航图（ADS-B）

参照 Mayhem `AdsbDecoder` + `AdsbMap`（oSMDroid + 深色瓦片滤镜）重做：

- 解码：1090ES（DF17/18）与 UAT 978，输出 ICAO 地址、呼号、高度、地速、航向、垂直速率、位置（CPR 全局/局部解码）、Squawk、紧急状态。
- 地图：深色底图 + 飞机三角标（按航向旋转、按高度着色）+ 尾迹（可保存最近 N 点）+ 距离环 + 机场/导航台图层 + 本机位置（仅本地使用）。
- 列表：按距离/高度/呼号/信号强度排序，点击联动地图与"跳转到该机频率"（121.5 / 紧急 / 扇区）。
- 离线：底图瓦片可预下载区域，无网络也能用；默认不联网。
- 导出：CSV / GeoJSON / KML，便于复盘。
- 扩展：同一套地图组件复用到 AIS 船舶、APRS、气象球、卫星（SDRIAK 已有卫星跟踪）。

### 4.4 发射（Pluto 全双工 / 图片与音频）

- 图片发射：系统文件选择器选 JPG / PNG，先预览并编码为 SSTV（Martin / Scottie / Robot 等）或 ATV，再按当前频段与带宽发射。
- 音频发射：选 WAV / FLAC / Ogg / Opus 文件，显示波形、时长与峰值，通过 SSB / AM / FM / NFM 当前模拟调制播放；也可继续使用外接麦克风。
- 能力：CW / FM / AM / SSB 语音、任意 IQ 波形文件回放、信号源（单音/双音/扫频/白噪）。
- 参数：频率、功率（衰减 -89.75~0 dB）、调制深度/频偏、CW 速度、PTT 逻辑。
- 双工：RX 不停流，TX 走独立 pipe 与 DMA；支持"边听边发"与数字环回自测（`loopback`）。
- 图片 / 音频预检：发射前先完成文件解码、编码时长、峰值 / 过载、频段白名单、功率与最长时长检查；长按 PTT 才启动，松手立即停止。
- **安全门禁（必须有）**：
  - 默认 TX 关闭，需在设置里显式开启并确认"已了解本地法规"。
  - 频段白名单校验：ISM/业余频段可选，航空/应急/蜂窝频段直接拦截并说明原因。
  - 功率上限、单次最长发射时长、冷却间隔、连续发射累计时长限制。
  - 发射日志留痕（时间/频率/功率/时长），便于自查。
  - 首页与 TX 页常驻合规提示条。
- 说明：Pluto 的 TX 衰减是数字域 + 芯片衰减，实测杂散与谐波需自行滤波；文档里要写明"建议外接低通/带通"。

### 4.5 录音与回放

- 首页直录：HUD 常驻 REC 键，单击开始/停止，长按设置 IQ / 音频、采样率、目录与容量上限；不进入独立录制页。
- IQ 录制：CS16（16 bit I/Q，默认）/ CF32；**SigMF 元数据**（`.sigmf-meta` + `.sigmf-data`），记录中心频率、采样率、增益、时间戳、设备型号、软件版本。
- 音频录制：WAV（24 bit）/ FLAC / Opus，随解调输出。
- 容量控制：上限可选 256 MB / 512 MB / 1 GB / 2 GB / 4 GB，接近上限提示，磁盘不足自动停止并写明原因（对齐 OnAir 的 `IqRecording` 语义）。
- 落盘与分享：应用私有外部目录（免权限）+ MediaStore 导出到 `Download/SDRPro` + 系统分享。
- 计划录制：定时开始/结束（配合频率表，"凌晨 2 点录 121.5"）。
- 回放：IQ 文件走 `file_source` 进入同一信号路径，可重复解调；音频文件直接播放。

### 4.6 模式与设置

- 模式表（借鉴 OnAir `ModeDef`）：每条包括 索引 / 分组 / 子模式 / 默认带宽 / 默认解调 / 备注，供 UI 生成列表与自动参数。
- 设备配置档：每台设备（按 `vid:pid:serial`）独立保存频率、增益、带宽、PPM、天线口。
- 校准向导：PPM 校准（选一个已知载波，自动扫频找峰并给出 ppm）、增益基准（记录噪声底曲线）。
- 主题与语言：暗色默认、强光模式；中/英；字体含 CJK。
- 诊断页（差异化功能）：**IIO 调试台**——直接列出 context XML 里的设备/通道/属性、实时读取任意属性、显示固件与型号、USB 端点与管道状态、丢包与重传计数。排障价值极高，也是"专业版"的卖点。

### 4.7 其他建议补充（容易被忽略但会决定口碑）

| 功能 | 为什么需要 |
| --- | --- |
| 前台服务 + 屏幕常亮 + 后台录音 | 安卓会杀后台，长时间录制/解码必须前台化 |
| 热与功耗管理 | 6 Msps 持续接收手机会热；提供"省电档"（降 FFT 帧率、降采样率、关地图动画） |
| 温度显示 | AD936x 与 SoC 温度可在 UI 上给出，过热自动降级 |
| USB 热插拔与断线恢复 | 拔插后自动重连上次设备，恢复频率/增益 |
| 定时任务与自动化 | 定时录、定时扫、定时解码（无网也能跑） |
| 数据导出 | CSV / KML / GeoJSON / SigMF，分析闭环 |
| 网络源 | rtl_tcp / SpyServer / KiwiSDR / SDR++ Server 客户端，覆盖"没有 Pluto 也能用"的场景 |
| 多语言与无障碍 | TalkBack 标签、大字号、色盲 colormap、对比度 |
| 崩溃日志与诊断包 | 一键导出 logcat + 设备信息 + 配置（脱敏） |
| 隐私声明 | 无账号、无上传；位置仅本地用于距离计算 |
| 平板/横屏布局 | 双栏（上瀑布下控制）或三栏，避免大屏浪费 |
| 快捷操作 | 音量键步进调谐、耳机键 PTT、通知栏快捷录制 |
| 应用内更新检查 | 可选，仅查 GitHub Release，不上传任何信息 |
| 帮助与示例 | 内置频率表（航空/业余/气象/卫星）、操作引导、FAQ |

---

## 5. 频谱主界面（工作台主屏）

### 5.1 为什么主页必须是频谱

定位是**便携 SDR 工作站**，那么"工作台"的隐喻只有一个：**频谱是地图，其余一切都是图层**。
所谓"各种模式"不是一格格并排的入口，而是"这个频段 + 这套解调/解码链 + 这块面板"的组合。

由此得出三条硬性设计约束：

1. **只有一个主页**，就是频谱主界面。切模式时频谱不重建、频率不丢、瀑布历史保留。
2. **模式是图层，不是页面**。开一个解码器 = 在频谱上加一条解调链 + 底部面板多一页，不产生页面跳转。
3. **反例要避免**：Mayhem 的 launcher 网格和 SDR++ 的模块面板都是"先选功能再看信号"，现场追踪目标时会不断打断。

### 5.2 竖屏单页布局

| 区域 | 高度 | 内容 | 可折叠 |
| --- | --- | --- | --- |
| 状态条 | 28 dp | 设备型号 / 连接方式（OTG·IP）/ 采样率 / LO / 过载指示 / 温度 / 电量 / 录制红点 | 否 |
| 频谱窗 | 2 单位（可 0 / 1 / 2） | FFT 主线 + 峰值保持 + 平均线 + 标记 ΔdB | 是（可收到 0） |
| 瀑布 | 2 单位（可 1 / 2 / 3） | 时间轴向下、独立 colormap、历史环形缓冲 | 是 |
| 模式轨道 | 44 dp | 横向滑动"模式胶囊"，一屏 5 个，长按拖动排序 | 否 |
| 解码面板 | 抽屉三档：隐藏 / 40% / 90% | 解码记录列表、详情卡、频谱联动高亮 | 是 |

悬浮层：VFO 游标（可多点）、PTT（仅发射类模式出现）、视图预设切换条。频率旁固定 `[◀] [频率] [▶] [⌨]`，小键盘只打开首页内浮层；REC 键常驻 HUD，不新增录制页或调谐页。

### 5.3 五档视图预设

顶部左右滑动即可切换，也支持快捷键手势（三指上/下）：

| 预设 | 频谱:瀑布 | 主要用途 |
| --- | --- | --- |
| 双窗（默认） | 1:1 | 常态观察 |
| 全瀑布 | 0:1 | 找跳频、突发、间歇信号 |
| 全频谱 | 1:0 | 精确调谐、量带宽、看邻道 |
| 零跨度 zero-span | 单频时间序列 | 看调制包络、测占空比、听感对齐 |
| 3D 瀑布 | 透视堆叠 | 展示与教学（可关闭以省电） |

### 5.4 多 VFO：一套 IQ 喂多个解调器

这是"工作站"与"收音机 App"的分界线。单次采样的 IQ 同时进 N 条解调链，每条链独立做 DC 去除、IQ 不平衡校正、AGC、抽取与滤波。

| 项 | 规格 |
| --- | --- |
| 并行路数 | 默认 2 路，上限 6 路（受 CPU 与采样率约束，见第 8 章） |
| 每路独立 | 频率偏移、带宽、模式、静噪、音量/声像、录制开关、输出设备 |
| 频谱表现 | 每路画自己的带宽括号 + 彩色标签，点标签选中、双击重命名、拖边缘改带宽 |
| 典型组合 | 一路 NFM 听塔台 + 一路全带宽跑 ADS-B + 一路 IQ 录制，互不干扰 |
| 资源保护 | 超限时提示"降采样率或减路数"，不静默丢帧 |

### 5.5 解码器与频谱的三种绑定

| 绑定方式 | 含义 | 例子 | 频谱上的视觉 |
| --- | --- | --- | --- |
| 频点绑定 | 订阅某个 VFO 的解调输出 | NFM→语音、AM→空管、SSB→业余 | 该 VFO 的带宽括号内嵌解码器图标 |
| 全带宽绑定 | 直接吃原始 IQ，不经过音频链 | ADS-B（≥2.4 Msps）、AIS、LoRa | 顶栏"全带宽"徽标 + 全频谱底色微亮 |
| 扫描绑定 | 解码器自带频率计划，驱动自动跳频 | POCSAG/FLEX 信道轮询、Airband 全信道、CB 40 信道 | 游标自己移动 + 目标信道闪烁 |

### 5.6 布局自适应

| 形态 | 布局 |
| --- | --- |
| 竖屏手机 | 第 5.2 节的上下五段 |
| 横屏手机 | 频谱瀑布主区 + 右侧检视栏 + 底部 46 dp iOS 悬浮 dock |
| 平板 / 折叠展开 | 频谱瀑布主区 + 320 dp 详情栏 + 底部 56 dp 悬浮 dock，分隔条可拖 |
| 单手模式 | 旋钮、PTT、视图切换统一下移到拇指可达区 |

### 5.7 主界面必须做对的 8 个细节

1. **频率刻度双行**：主刻度 MHz，副刻度信道号（航空 8.33 kHz、海事 25 kHz、CB 10 kHz）。
2. **长按频谱出十字准星**：实时显示该点频率与功率，并给"在此新建 VFO / 挂解码器"。
3. **点瀑布即截图**：把该时刻的频谱快照存成图片，自动带频率、时间、增益水印。
4. **过载必须可见**：ADC 削顶要在状态条闪红，否则用户永远在听失真还以为是信号差。
5. **因果提示**：切到需要更高采样率的模式时，明确提示"将占用更多 USB 带宽并更耗电"。
6. **全状态持久化**：模式、频率、布局比例、抽屉高度、colormap 全部记住。
7. **会话（Session）**：整套现场配置一键存/取，可导出 `.sdrpro` 分享给别人复现。
8. **前台服务**：锁屏后继续录制与解码，屏幕常亮可手动开关（现场用）。

---

## 6. 模式与解码矩阵

### 6.1 三层模式模型

| 层 | 定义 | 输出 | 实时性 | 代表 |
| --- | --- | --- | --- | --- |
| L1 解调 | 连续把 IQ 变成音频或符号流 | 音频 / 符号 | 必须实时 | AM、NFM、WFM、SSB、CW、GFSK、PSK |
| L2 解码 | 把符号流变成结构化记录 | `DecodeRecord` | 准实时（毫秒~秒级） | ADS-B、AIS、APRS、POCSAG、LoRa |
| L3 分析 | 不出音频，出图像与数值 | 图 / 表 | 可离线 | 频谱仪、零跨度、星座图、驻波、微多普勒 |

一个界面同时容纳三层，是"工作站"而不是"播放器"的关键。

### 6.2 L1 解调模式（底座已具备）

来源：`sources/sdriak-master/core/src/dsp/demod/`（8 个头文件，即 8 类解调器）。

| 模式 | 实现文件 | 关键参数 | 最小带宽 | 典型用途 | 优先级 |
| --- | --- | --- | --- | --- | --- |
| AM | `am.h` | 包络/同步检波、边带选择 | 6–10 kHz | 航空、广播、业余 | P0 |
| NFM | `fm.h` | 鉴频增益、去加重 50/75 µs、静噪 | 8–15 kHz | 对讲、公共安全、海事 | P0 |
| WFM | `broadcast_fm.h` | 立体声导频、RDS 解码 | 150–200 kHz | 调频广播 | P0 |
| USB / LSB | `ssb.h` | 边带、BFO 偏移、带宽 | 1.8–3 kHz | 业余 HF、HFDL、军事 | P0 |
| CW | `cw.h` | 音调频率、带宽、陷波 | 200–500 Hz | 摩斯 | P0 |
| GFSK | `gfsk.h` | 符号率、频偏、BT | 依符号率 | BLE、DMR、寻呼 | P1 |
| PSK | `psk.h` | 星座阶数、RRC、载波恢复 | 依符号率 | M17、卫星、ADS-B 类 | P1 |
| Quadrature | `quadrature.h` | 直接 I/Q 输出 | 全带宽 | 送 L2 解码器、录音 | P0 |

底座没有、需要新写的：**DSB / ISB**（P2，广播监测用）、**FSK 多符号率预设库**（P1，把 GFSK 参数化成"模式"而非手填数字）。

### 6.3 L2 解码器清单

来源以 Mayhem（`core/apps`、`core/sonde`、`core/sat`、`core/cell` 等）与 SDRIAK（`decoder_modules`）为主。
优先级：P0 = 首发必须有，P1 = 首个大版本，P2 = 锦上添花。

| 类别 | 解码器 | 参考实现 | 输入要求 | 输出 | P |
| --- | --- | --- | --- | --- | --- |
| 航空 | ADS-B 1090ES | Mayhem `AdsbDecoder.kt` | 原始 IQ ≥ 2.4 Msps | 航图打点、呼号/高度/速度/航向 | P0 |
| 航空 | UAT 978 | Mayhem `core/uat` | ≥ 2 Msps @978 MHz | 小飞机 + FIS-B 气象 | P1 |
| 航空 | ACARS (VHF/HF) | Mayhem `AcarsDecoder.kt` | AM/PSK 音频或符号 | 报文、按机号分组 | P0 |
| 航空 | VDL Mode 2 | Mayhem `Vdl2Decoder.kt` | 136.1–136.975 扫描 | 报文、按机号分组 | P1 |
| 航空 | HFDL | Mayhem `core/Hfdl` | HF SSB + 频表 | 越洋报文 | P2 |
| 航空 | 空管全信道 | Mayhem `Airband.kt` | 118–137 / 225–400 AM | 多信道并行语音 + 活动指示 | P1 |
| 海事 | AIS | Mayhem `AisDecoder.kt` | 161.975 / 162.025 | 船位、MMSI、航速 | P0 |
| 业余 | APRS (AX.25) | Mayhem `AprsDecoder.kt` | 144.8 NFM 1200/9600 Bd | 位置、气象、消息 | P0 |
| 业余 | JS8 / FT8 | Mayhem `Js8Screen` + 新写 | HF SSB，15 s 窗口 | 通联文本、信噪比 | P2 |
| 业余 | M17 | SDRIAK `m17_decoder` | 4FSK 符号 | 语音 + 文本 | P1 |
| 业余 | SSTV | SDRIAK `kg_sstv_decoder` | SSB/FM 音频 | 图像 | P2 |
| 寻呼 | POCSAG | Mayhem `core/pager/PocsagDecoder.kt` | 多档速率 512–2400 Bd | 地址 + 消息文本 | P0 |
| 寻呼 | FLEX | Mayhem `core/pager/FlexDecoder.kt` | 1600/3200/6400 | 地址 + 消息 | P1 |
| 物联网 | LoRa / Meshtastic / MeshCore / LoRaWAN | Mayhem `MeshDecoder.kt`（88 KB） | 全带宽 IQ | 节点、消息、位置 | P1 |
| 气象 | 无线电探空仪 RS41/RS92/DFM/M10/Met/Meisei | Mayhem `core/sonde/*` | 400–406 MHz | 温度/湿度/气压/风、轨迹 | P1 |
| 气象 | NOAA APT / Meteor LRPT | SDRIAK `weather_sat_decoder`、`meteor_demodulator` | 137 MHz / 137.9 MHz | 云图 | P1 |
| 气象 | ATSC 电视 | Mayhem `core/atsc` + SDRIAK `atv_decoder` | ≥ 6 Msps VSB | 节目表、图像 | P2 |
| 卫星 | SGP4 跟踪 + 多普勒校正 | Mayhem `core/sat/Sgp4.kt` | 离线 TLE | 自动补偿频偏 | P1 |
| 卫星 | Inmarsat / EGC / Aero | Mayhem `core/sat` | L 波段 | 海事/航空报文 | P2 |
| 蜂窝 | LTE 小区信息 | Mayhem `core/cell` | ≥ 5 Msps | PCI、频点、信号质量 | P2 |
| 短距 | BLE 广播 | Mayhem `BtleDecoder.kt` | 2.4 GHz GFSK | 设备名、地址、RSSI | P2 |
| 短距 | Wi-Fi / Zigbee | Mayhem `core/wlan` | 2.4 GHz ≥ 10 Msps | 网络、客户端 | P2 |
| 表计 | ERT / R900 / ORION / M-Bus | Mayhem `ErtDecoder.kt` | 900 MHz ISM | 表号 + 读数 | P2 |
| 铁路 | EOT / PTC | Mayhem `core/trains` | 铁路频段 | 车尾装置状态 | P2 |
| 专用 | Falcon 9 遥测 | SDRIAK `falcon9_decoder` | 2.2 GHz | 遥测帧 | P2 |
| 专用 | VOR 导航台 | SDRIAK `vor_receiver` | 108–118 MHz AM | 径向方位、识别音 | P2 |
| 专用 | Radiosonde / RYFI / DAB | SDRIAK 同名模块 | 各自频段 | 对应数据 | P2 |

**移植策略**：P0 全部来自 Mayhem 的纯 Kotlin 实现，可逐文件移植且不依赖 UI；P1 中符号级重的（LoRa、sonde）建议保留 Kotlin 先跑通再考虑下沉 C++；P2 直接作为"可选模块"由社区认领。

### 6.4 统一解码输出模型

所有 L2 解码器只负责产出同一种记录，其余（列表、详情、地图、导出、通知）全部复用：

```
DecodeRecord {
  time: Long            // 单调时钟 ms
  freq: Long            // Hz（该条记录所属中心频率）
  mode: String          // 产生它的解调/解码器 id
  level: Float          // 信噪比或 RSSI，dB
  confidence: Float     // 0..1，CRC 通过 + 字段合法性加权
  key: String?          // 目标标识：ICAO / MMSI / 呼号 / 表号
  fields: Map<String,String>   // 展示用字段（已本地化）
  raw: ByteArray?       // 原始帧，供详情卡十六进制查看
}
```

统一模型带来的四个"免费"能力：统一列表（排序/过滤/固定列）、统一详情卡（字段表 + 原始帧）、统一导出（CSV/JSON/KML/GeoJSON）、统一通知规则（"出现新呼号就震动"）。

### 6.5 解码可靠性设计（决定了口碑）

| 阶段 | 措施 |
| --- | --- |
| 前置 | DC 去除、IQ 不平衡校正、AGC、ADC 过载检测 |
| 中置 | CRC / FEC（BCH、Viterbi、RS），失败帧计入 FER 指标 |
| 后置 | 时间窗去重（同目标 5 s 内合并）、地理合理性过滤（速度/高度跳变丢弃） |
| 可见 | 每个解码器显示帧率、成功率、最后成功时间——坏了要能看出是信号弱还是解码器错 |

### 6.6 便携工作站定位带来的额外要求

| 维度 | 要求 |
| --- | --- |
| 功耗 | 低功耗档：瀑布 15 fps → 5 fps、解码器降采样、后台只保留 PTT 与录制 |
| 散热 | 连续解码 10 分钟以上给出降频提示，避免烫手与降频抖动 |
| 供电 | 支持 USB-C Hub + PD 同时给手机与 Pluto 供电，界面显示充电与总功耗估算 |
| 户外 | 阳光高对比主题、大按钮、单手可达、全离线（瓦片/星历/呼号库/频段计划） |
| 记录 | 会话包 `.sdrpro` = 配置 + 解码记录 + 可选 IQ 片段，可分享复现 |

---

## 7. UI 设计（MUI）

> **已被第 13 章取代的部分**：本章 7.1 的配色、7.4 的主界面布局为 v1 稿；配色、玻璃质感与底栏形态请以第 13 章为准，可视化见 `SDR Pro 界面设计 v2.html`。本章保留的价值是组件映射（7.3）与航图/发射等页面规格（7.4）。

### 7.1 设计令牌

| 令牌 | 值 | 用途 |
| --- | --- | --- |
| `--bg` | `#0B0F14` | 页面底色（近黑，减少 OLED 功耗） |
| `--surface` | `#131A22` | 卡片/面板 |
| `--surface-2` | `#1B242E` | 悬浮层/输入框 |
| `--primary` | `#22D3A6` | 主色（青绿，频谱上辨识度高） |
| `--secondary` | `#4FA8FF` | 次色（VFO/选中态） |
| `--warning` | `#FFB020` | 告警（TX、过载） |
| `--error` | `#FF5C5C` | 错误/紧急 |
| `--text` | `#E6EDF3` | 主文字 |
| `--text-dim` | `#8B98A5` | 次要文字 |
| 圆角 | 12 / 16 / 20 dp | 卡片 / 面板 / 底部弹层 |
| 字阶 | 12 / 14 / 16 / 20 / 28 sp | 说明 / 正文 / 控件 / 标题 / 大数字 |
| 字体 | Inter + Noto Sans SC 回退 | 中英文混排 |

### 7.2 信息架构

**频谱工作台 + 四个常驻入口**：底栏只负责“去哪”，右上角胶囊菜单负责“这一页怎么看”。两者不混用，避免把视图设置塞进全局导航。

1. **频谱**（主界面：频率、专业频谱、瀑布、VFO、状态与解码叠加层；右上角菜单切换视图与图层）
2. **模式**（412 个模式预设，按分组、收藏、最近使用和搜索组织；选择后只改变工作台参数，不离开频谱）
3. **解码**（解码矩阵、统一记录列表、地图/图像/表格三种输出）
4. **设置**（连接、设备信息、外观、诊断日志、关于与开源地址）

“录制”是频谱工具菜单和模式预设里的动作，不占底栏；“发射”只对 `canTx=true` 的设备出现，以模式轨道内的 PTT 形式存在，不设独立底栏入口。飞机航图、AIS 海图、DTMB 视频、SSTV 图片等都是解码输出视图，不拆成互不相干的专题应用。

### 7.3 MUI 组件映射

| 场景 | MUI 组件 |
| --- | --- |
| 底部导航 | `BottomNavigation` + `BottomNavigationAction` |
| 频率输入 | `TextField` + 自定义数字键盘 `Dialog` |
| 增益/带宽滑块 | `Slider`（带 `marks` 与数值气泡） |
| 模式选择 | `Tabs` + `List`；大列表用 MUI X `DataGrid` |
| 飞机列表 | MUI X `DataGrid`（可排序、列宽可调） |
| 设备卡片 | `Card` + `Chip`（状态）+ `LinearProgress`（信号） |
| 录音列表 | `List` + `ListItemSecondaryAction`（分享/删除） |
| 告警条 | `Alert` / `Snackbar` |
| 发射确认 | `Dialog` + 二次确认 + 长按按钮 |
| 设置项 | `List` + `Switch` / `Select` / `Slider` |
| 主题 | `createTheme` 暗色 + 自定义 palette（对齐 5.1） |

### 7.4 关键界面规格

**主界面（频谱）**

- 分区布局见 5.2，必须做对的细节见 5.7，这里只定控制条规格。
- 顶部：设备名 + 频率大字 + 模式/带宽芯片 + 过载指示灯。
- VFO：可拖拽标记，带带宽半透明框；双指缩放，单指平移。
- 底部控制条：增益、带宽、静噪、音量、录制 五个常用滑块/按钮（横屏时改为右侧竖排）。
- 右下悬浮：频段表与视图预设；发射类模式出现 PTT。

**航图**

- 全屏地图，深色底图；飞机三角标按航向旋转、按高度着色（低=青，高=紫）。
- 顶部浮层：在线机数 / 最大距离 / 接收消息速率。
- 底部抽屉（可上拉）：飞机列表（呼号、高度、地速、距离、信号）。
- 点击飞机：底部卡片显示详情 + "跟随" + "复制 ICAO"。

**发射页**

- 顶部红色告警条（"发射需遵守当地法规"）。
- 中部：TX 波形/功率条 + 当前衰减 dB + 频段合法性状态。
- 大号 PTT 按钮（长按发射，松手停止），旁边"环回自测"开关。
- 底部：调制方式、频偏、CW 速度、最长发射时长。

**录音页**

- 顶部：录制大按钮 + 计时 + 已写大小 / 上限。
- 中部：实时音柱 + IQ 速率 + 剩余空间。
- 下部：最近文件列表（名称、时长、大小、SigMF 标记），支持分享/导出/删除。
- 计划任务入口。

**设置中心**

- 固定五组：连接 / 设备信息 / 外观 / 诊断 / 关于。
- 连接组负责设备扫描、当前设备、自动重连和发射合规入口；设备信息组按设备能力动态展示频率范围、采样率、增益、PPM、Bias-T 等。
- 外观组提供系统 / 白天 / 夜间分段开关、液态玻璃性能开关与瀑布色阶；诊断组提供实时指标、可读日志与脱敏导出；关于组显示版本、许可证和开源地址。
- RTL-SDR 只显示接收控制项并明确标注“仅接收”；Pluto 才出现发射衰减与双工相关设置。

### 7.5 交互与手势

- 双指捏合缩放瀑布（锚定手指下频率）、单指拖动平移、双击回到全带宽。
- 长按频谱打标记（书签），长按 VFO 弹出快捷参数。
- 音量键：短按步进调谐，长按连续。
- 屏幕左缘右滑返回，底部上滑切主入口。

---

## 8. 性能与资源预算

| 指标 | 目标 |
| --- | --- |
| 接收采样率 | 稳定 6 Msps（USB 2.0 实测干净上限，8 Msps 起丢样） |
| USB 带宽占用 | 6 Msps × 4 B（16 bit IQ）≈ 24 MB/s；降为 8 bit 后送 DSP 约 12 MB/s |
| FFT | 4096 bins 默认、8192 可选；30~60 fps |
| 桥接带宽 | 4096×4 B×30 fps ≈ 480 KB/s（WebView 安全区） |
| 冷启动到出图 | ≤ 3 s（不含 USB 授权 dialog） |
| 内存 | 常驻 ≤ 350 MB（含 WebView）；瀑布历史按屏高分配 |
| 功耗 | 连续接收 30 min 机身温度上升 ≤ 12 ℃（需实测校准） |
| 多 VFO 成本 | 每增加一路解调约 +3~5% CPU（NFM/AM 量级）；上限 6 路需 ≥ 8 核且采样率 ≤ 2.4 Msps |
| 解码器成本 | P0 解码器中 ADS-B 最重（约 +8% CPU @2.4 Msps）；其余 ≤ 3%；同一时刻建议最多 2 个全带宽解码器 |
| 帧率保护 | 解码器负载升高时先降瀑布 fps，再降 FFT bins，最后才提示减路数 |

---

## 9. 工程结构

```
sdrpro/
├─ core/                  C++17：信号路径、DSP、FFT、解码器、记录器
├─ source_modules/
│   ├─ pluto_source/      IIioTransport 抽象 + PlutoSource 模块
│   └─ file_source/       回放
├─ decoder_modules/       adsb / ais / pager / dab / sats ...
├─ i18n/                  en.txt zh.txt（英文原文→译文）
├─ android/
│   ├─ app/               Kotlin 壳：USB、服务、存储、JNI、WebView 宿主
│   └─ ui/                React + MUI 工程（Vite 构建，产物打包进 assets）
└─ docs/                  本设计文档、协议说明、构建说明
```

构建：CMake（C++）→ Gradle（Android）→ Vite（MUI）产物作为 assets 注入；CI 产出 arm64 APK 与 universal APK。

---

## 10. 路线图

| 阶段 | 目标 | 验收 |
| --- | --- | --- |
| M0 骨架 | sdriak 核心可编译、MUI 壳与 JNI 桥打通、假数据出瀑布 | 手机能看到模拟频谱 60 fps |
| M1 主界面 | Pluto USB 直连、调谐/增益/带宽、**频谱主界面 v1**（单 VFO、双窗、五档预设、过载指示） | 6 Msps 连续 30 min 不丢流；手势调节不掉帧 |
| M2 工作台 | 多 VFO（2→6 路）、**L1 全解调模式**、录音（SigMF）、回放、中文界面 | 录音可在桌面 SDR++ 复现；两路并行互不干扰 |
| M3 解码 | **统一 `DecodeRecord` + P0 解码器**（ADS-B、AIS、APRS、ACARS、POCSAG） | 每个 P0 解码器有帧率/成功率显示，能导出 CSV |
| M4 航图 | ADS-B 地图 + 列表 + 轨迹 + 导出 | 实机收到 ≥ 20 架飞机并正确绘制 |
| M5 发射 | TX 通道、门禁、环回自测、合规日志 | 环回自测通过；非法频段被拦截 |
| M6 扩展 | P1 解码器（VDL2、FLEX、LoRa、探空、NOAA/Meteor、UAT、空管全信道） | 至少 4 个 P1 解码器进主界面且不破坏 60 fps |

---

## 11. 风险

1. **WebView 性能**：极端机型 WebView 老版本可能卡顿；保留 Compose 复刻的降级路径。
2. **USB 兼容性**：不同手机 OTG 供电与枚举行为差异大，需建立机型兼容表。
3. **发热与降频**：长时间高采样率会导致 SoC 降频，需动态降 FFT 帧率。
4. **发射合规**：这是法律风险而非技术风险，必须默认关闭 + 白名单 + 日志。
5. **许可证**：整体 GPL-3.0；吸收 OnAir 代码需保留其 §7(b) 署名条款；"SDR Pro" 名称需查重。
6. **协议脆弱性**：IIO 文本协议对时序敏感，任何"优化"都可能引入死锁，须保留原始约束与自测用例。

---

## 12. 与现有方案的能力对照

| 能力 | SDR++ | SDRIAK | Mayhem | OnAir | SDR Pro 目标 |
| --- | --- | --- | --- | --- | --- |
| 安卓 Pluto USB 直连 | 否 | 否 | 是 | 否 | 是 |
| 全双工收发 | 否 | 否 | 是 | 桌面是 | 是 |
| 瀑布流体验 | 好 | 好 | 一般 | 一般 | 好 |
| 飞机航图 | 否 | 否 | 是 | 桌面是 | 是 |
| 录音（SigMF） | 部分 | 部分 | 是 | 是 | 是 |
| 中文 | 否 | 否 | 否 | 是 | 是 |
| 触摸优先 UI | 一般 | 好 | 好 | 好 | 好（MUI） |
| IIO 调试台 | 否 | 否 | 否 | 否 | 是 |
| 单页频谱工作台 | 部分 | 部分 | 否 | 否 | 是（频谱即主页） |
| 多 VFO 并行解调 | 是 | 是 | 否 | 桌面是 | 是（≤6 路） |
| 统一解码记录模型 | 否 | 否 | 否 | 否 | 是（`DecodeRecord`） |
| 内置解码器数量（含 P2） | 11 模块 | 13 模块 | 30+ | 20+ | 首批 5 / 一年内 14 / 长期 24+ |

---

## 13. 界面系统 v2（液态玻璃 / 双主题 / 悬浮底栏）

> 可视化样稿：`SDR Pro 界面设计 v2.html`（6 张手机样稿 + 可实时切换的昼夜主题）。本章是该文档的设计依据，第 7 章的配色与布局以本章为准。

### 13.1 推翻上一版的六个理由

1. 底色平铺纯色 → 玻璃没有可折射的内容，质感无从谈起。
2. 层级靠 1px 描边硬切 → 越描越碎。
3. 实体底栏压住瀑布 → 画面被切断，且暗示"瀑布到底"。
4. 只有夜间一种气质 → 白天户外不可读。
5. 模式只列 AM/NFM 这类解调名 → 用户不知道"听 433 门铃"该点哪。
6. 默认人人有 Pluto → RTL-SDR 用户占多数，却没有对应形态。

### 13.2 配色（重新选）

从青绿换成**蓝紫渐变**（iOS 26 玻璃体系最常见的冷光组合），语义色只留给状态：

| 令牌 | 夜间 | 白天 | 用途 |
| --- | --- | --- | --- |
| --bg0/1/2 | #06080E / #0A0E1A / #111A2E | #EDF1F9 / #F7F9FD / #E3EAF7 | 画布三层 |
| --glass / --glass2 | 白 6.5% / 10.5% | 白 52% / 74% | 玻璃填充（下浅上亮） |
| --text / --dim / --dimmer | #F2F5FB / #98A5BA / #63708A | #0E1524 / #525E76 / #7A8698 | 文字三级 |
| --pri → --pri2 | #7E9DFF → #A78BFA | #4C63F0 → #8B5CF6 | 品牌渐变 |
| --ok / --warn / --dan | #4ADE80 / #FBBF24 / #FB7185 | #12A150 / #C2740A / #DC2749 | 仅表状态 |
| --spec / --spec2 | #8FC2FF / #C0A6FF | #2C63EF / #7C3AED | 频谱与瀑布色阶 |

### 13.3 液态玻璃的四个必要条件

1. **必须有可透的背景**（色斑 / 频谱），纯色底上模糊等于灰块。
2. **填充用渐变**（上亮下暗，差 4~5%），纯半透明白会显平。
3. **内侧高光 + 外侧长投影**：inset 0 1px 0 rgba(255,255,255,.30) + 60~80px 负扩散投影。
4. **模糊带饱和**：lur(30px) saturate(180%)，只模糊不提饱和会发灰。

性能红线：单屏最多 3 层玻璃（顶栏、底栏、抽屉），模糊 ≤ 34px，**瀑布不做模糊**（它是内容不是背景）。

### 13.4 iOS 式悬浮底栏

- 几何：左右底各 12 dp，高 64 dp，圆角 32 dp，内边距 7 dp，单项高 50 dp / 圆角 25 dp。
- 选中态：实心品牌渐变胶囊 + 内高光，不是下划线也不是换色文字。
- 行为：上滑浏览时下移 8 dp 并降透明度；抽屉到 90% 时缩成 4 个圆点；点当前 tab 回顶部；长按出快捷菜单。
- 入口：频谱 / 模式 / 解码 / 设置 四项常驻；“频谱”页右上角另有视图菜单。**"发射"仅在 canTx=true 时作为工作台模式与 PTT 出现**，RTL-SDR 上不存在发射入口。

### 13.5 布局：全屏内容 + 浮层

z 轴分层：z0 色斑 → z1 频谱 → z2 瀑布（铺到屏幕底，被浮层遮住是故意的） → z3 VFO 游标 → z6 顶部信息浮层（只有文字投影，无整块底板） → z7 VFO 卡片滑轨 → z8 解码抽屉 → z9 悬浮底栏。

### 13.6 模式库（模式 = 预设包）

ModePreset { id, name, group, freq, span, demod, decoder, step, gain, minRate, needsTx }。
首版 26 类，含国内最常用的 **433 / 315 ISM**（门铃、车库门、遥控、气象站、TPMS、无线抄表）、409 公众对讲、PMR446、空管、ADS-B、AIS、寻呼、LoRa、探空仪等。
模式卡片带 minRate 与 
eedsTx 校验：设备不满足时**置灰并写明原因**，不做静默降级。

---

## 14. 设备兼容：RTL-SDR 作为一等公民

### 14.1 能力模型

所有 UI 分支由 DeviceCaps 驱动，关键字段：reqMin/Max、ateMin/Max/Default、itDepth、canTx、ullDuplex、gainMode、hasBiasTee/DirectSample/OffsetTune/Ppm。
canTx=false 是"发射 tab 不存在"的唯一依据——不是把按钮置灰。

### 14.2 控制项覆盖（目标：librtlsdr 能做的全给到）

中心频率（24–1766 MHz）、采样率（0.25–2.4 Msps 稳定）、**29 档离散增益表**（0–49.6 dB）、AGC、PPM 校正、Offset 调谐、Direct Sampling（HF 14–28 MHz）、Bias-T（V3/V4）、多设备按序列号、RTL-TCP 网络源、8-bit 直通 IQ。

### 14.3 与 Pluto 的界面差异

| 项 | RTL-SDR | Pluto | 界面处理 |
| --- | --- | --- | --- |
| 动态范围 | ~48 dB | ~72 dB | 频谱纵向量程随设备切换，RTL 默认 50 dB 窗口 |
| 过载 | 极易饱和 | 较宽容 | RTL 的 ADC 提示阈值更低、出现更早 |
| 中心直流 | 明显，需 offset | 轻微 | RTL 默认开 offset，直流区画阴影 |
| USB 带宽 | 4.8 MB/s | 24 MB/s | 状态条显示实际占用 |
| 功耗/散热 | 低 | 高 | 功耗提示只对 Pluto 出现 |
| 发射 | 无 | 全双工 | RTL 时无 PTT、无发射页 |

### 14.4 增益必须画成档位而不是滑条

R820T2 是 29 个离散档（0.0 / 0.9 / 1.4 … 48.0 / 49.6 dB），滑条会让用户以为能调到 33.3 dB，实际驱动会吸附。用轮盘或刻度条把真实档位画出来，"差 0.3 dB 收不到"才有解释。



---

## 15. 模式库全集（412 个模式）

> 上游基线为 OnAir 的 `MODES.md`（412 条，机械生成，不允许手改）。本节把它转成 SDR Pro 的模式库规格，并补齐电视、轮船、卫星、导航、雷达、HF 与测量仪表等品类。

### 15.1 规模与优先级

| 项 | 数量 |
| --- | --- |
| 模式总数 | 412 |
| P0 首发必须有 | 47 |
| P1 首个大版本 | 289 |
| P2 可选 / 需外接设备 / 仅检测 | 76 |
| 需要宽带宽设备 | 18 |
| 分组数 | 36 |

优先级定义：P0 = 首发必须，全部可在 Pluto 或 RTL-SDR 上跑通；P1 = 首个大版本补齐；P2 = 需外接天线/碟形/LNA、或上游明确"仅检测不解码"、或标注实验性。

### 15.2 分组总表

| 分组 | 数量 | P0 | 代表模式 |
| --- | --- | --- | --- |
| 气象卫星高速 | 38 | 0 | HRPT / AHRPT、NOAA HRPT、NOAA GAC、Meteor HRPT |
| 对讲与集群 | 24 | 8 | DMR、Digital voice (auto)、NXDN、P25 |
| 电视 | 20 | 3 | DVB、TV (auto)、ATSC、ATSC 3.0 |
| 立方星与小卫星 | 20 | 0 | Geoscan、Lucky-7、Spino、Erminaz |
| 业余文本 | 19 | 2 | Passband signal classifier、Throb、PSK31、MT63 |
| 业余弱信号 | 18 | 3 | QRSS grabber、DFCW grabber、FSK441、JT6M |
| Mesh与LoRa | 17 | 4 | LoRaWAN、LR-FHSS、Meshtastic、MeshCore |
| HF电报与FSK | 17 | 0 | STANAG 4481 FSK、Piccolo Mk VI、Coquelet-8、CIS-36-50 / 50-50 (BEE) |
| 测量仪表 | 17 | 0 | Modulation quality (MER) meter、Carrier frequency accuracy meter、PTT and duty-cycle logger、SDR input health meter |
| 移动与数据卫星 | 16 | 0 | Inmarsat-C、Inmarsat Aero、Iridium、Orbcomm |
| HF数据 | 16 | 0 | PACTOR-II、PACTOR-III、PACTOR-IV、MIL-STD-188-110 serial |
| 科学与探测 | 15 | 0 | Radio Jove bursts、Beacon propagation monitor、Fading analyser、Sferics (lightning) |
| 气象卫星低速 | 13 | 0 | Meteor-M LRPT、GOES HRIT、Elektro-L、GK-2A LRIT |
| 航空数据链 | 12 | 4 | ADS-B、Mode A/C、ACARS、VDL2 |
| 蜂窝与铁路 | 12 | 0 | End of train (AAR EOT/HOT)、Cell towers、5G NR cells、NB-IoT cells |
| 智能设备与RFID | 12 | 2 | EM4100 LF RFID (125 kHz)、UHF RFID reader (EPC Gen2)、Qi wireless charging、OOK / ASK pulse analyser |
| 广播 | 11 | 3 | DAB / DAB+、FM、DRM、HD Radio |
| 航模遥控 | 11 | 0 | RC model PPM (72 MHz)、Motorola DTR (900 MHz FHSS)、ExpressLRS、MAVLink (SiK radio) |
| 业余语音与分组 | 11 | 2 | Simplex FM、CATS、FreeDV、M17 |
| 导航台与雷达 | 9 | 3 | Airband、VOR、ILS、NDB |
| 无线网络 | 8 | 2 | Auracast、Bluetooth LE、BLE tracker detector、ESP-NOW |
| HF监测 | 8 | 0 | EFR teleswitch、UVB-76 buzzer monitor、VLF MSK transmitter monitor、Datawell Buoy HF Link |
| 干扰查找 | 8 | 0 | Power-line noise locator、Spectrum occupancy monitor、Intermodulation finder、Spur and image finder |
| 雷达 | 7 | 0 | Mode S uplink、Marine radar (detect)、Weather radar (detect)、GRAVES meteor echoes |
| 海事 | 7 | 5 | AIS、VDES、NAVTEX、DSC |
| 无人机与轻型航空 | 6 | 0 | Drone Remote ID、FANET、OGN tracker、FLARM |
| 卫星导航 | 6 | 0 | GNSS、DGPS beacon、GNSS interference detector、NavIC |
| 气象与探空 | 6 | 1 | NOAA Weather Radio SAME、Radiosonde、Horus balloons、Time signals |
| 寻呼 | 6 | 2 | ERMES paging、MOBITEX、POCSAG、FLEX |
| 自定义模式Kris | 6 | 0 | KAAL、KAVB、KAIT、KAPP |
| 搜救与追踪 | 5 | 0 | COSPAS-SARSAT 406 MHz、Argos、GOES DCS、Meteosat HRDCP |
| 接收机与频谱仪 | 4 | 2 | Signal workbench、General receiver、Spectrum explorer、Spectrum analyser |
| 车辆与道路 | 3 | 0 | DSRC road toll (EN 12253)、802.11p V2X (ITS-G5, DSRC)、C-V2X (structure) |
| 业余图像与数据 | 2 | 1 | SSTV、HamDRM |
| 插件 | 1 | 0 | Plugins |
| 自定义模式 | 1 | 0 | Mode Builder |

### 15.3 P0 清单（首发范围）

- **对讲与集群**：DMR、Digital voice (auto)、P25、dPMR / PMR446、CB radio、FRS / GMRS、PMR446 analog、TETRA
- **电视**：DVB、ATSC、DTMB
- **业余文本**：RTTY、CW
- **业余弱信号**：FT8、FT4、WSPR
- **Mesh与LoRa**：LoRaWAN、Meshtastic、Zigbee / 802.15.4、LoRa (raw)
- **航空数据链**：ADS-B、ACARS、VDL2、UAT
- **智能设备与RFID**：ISM sensors、Sub-GHz sensors
- **广播**：DAB / DAB+、FM、AM broadcast
- **业余语音与分组**：M17、APRS (AFSK)
- **导航台与雷达**：Airband、VOR、ILS
- **无线网络**：Bluetooth LE、Wi-Fi networks
- **海事**：AIS、NAVTEX、DSC、Weather fax、Marine VHF
- **气象与探空**：Radiosonde
- **寻呼**：POCSAG、FLEX
- **接收机与频谱仪**：General receiver、Spectrum analyser
- **业余图像与数据**：SSTV

### 15.4 数据模型

```kotlin
enum class ModeTier { P0, P1, P2 }

data class OnAirMode(
    val id: String,          // 稳定标识，进入会话与书签
    val title: String,       // 上游原名，同时作为 i18n key
    val category: String,    // 中文分组
    val categoryEn: String,  // 上游原分组
    val summary: String,     // 一句话说明
    val tier: ModeTier,
    val wideband: Boolean,   // 是否需要宽带宽设备
)
```

落地位置：`core/src/main/kotlin/com/sdrpro/catalog/OnAirModes.kt`，生成脚本 `_tools/gen_onair.mjs`，原始数据 `core/src/main/resources/modes/onair-modes.json`。

### 15.5 模式如何进入界面

| 场景 | 行为 |
| --- | --- |
| 从模式库点选 | 一次性写入频率、带宽、解调、解码器、步进、采样率，主界面立即切换 |
| 设备能力不足 | 卡片置灰并写明原因（带宽不足 / 频率超范围 / 不支持发射），不静默降级 |
| 宽带宽模式在 RTL-SDR 上 | 明确提示需要 Pluto 或更宽设备，不给"降级到 2.4 Msps 试试"这种假选项 |
| P2 模式 | 默认折叠在"更多"里，打开时提示所需外设 |
| 手动改过参数 | 模式标记为"已修改"，可一键还原为预设 |

### 15.6 全量清单

#### 气象卫星高速（38）

- HRPT / AHRPT（P2 · 宽带宽） — HRPT / AHRPT: MetOp AVHRR pictures at 1.7 GHz (needs a dish and a fast radio)
- NOAA HRPT（P2） — NOAA HRPT: AVHRR pictures at 1.7 GHz (retired 2025, recordings)
- NOAA GAC（P2） — NOAA GAC: AVHRR tape dump (retired 2025, recordings)
- Meteor HRPT（P2） — Meteor HRPT: MSU-MR pictures at 1.7 GHz (needs a dish)
- AWS L-band（P2） — AWS: microwave sounder pictures on 1707 MHz (needs a dish)
- MSG Raw Data（P2） — MSG Raw Data: SEVIRI discs from Meteosat at 1686.83 MHz (needs a dish)
- HimawariCast（P2） — HimawariCast: Himawari full-disc pictures by C-band DVB-S2 (needs a dish)
- GeoNetCast（P2 · 宽带宽） — GeoNetCast: weather product files by C-band DVB-S2 (needs a dish and 52 Msps)
- GOES GRB（P2 · 宽带宽） — GOES GRB: ABI / SUVI / GLM rebroadcast (needs a dish, 12 Msps)
- GOES GVAR（P2） — GOES GVAR: imager broadcast of EWS-G2 (needs a dish)
- GOES CDA（P2） — GOES CDA: telemetry frames at 1693 MHz (needs a dish)
- GOES MDL（P2） — GOES MDL: multi-use data link frames (needs a dish)
- GK-2A UHRIT（P2 · 宽带宽） — GK-2A UHRIT: xRIT files at X-band (dish, 28 Msps)
- GK-2A CDAS（P2 · 宽带宽） — GK-2A CDAS: frames (needs a dish, 8 Msps)
- S-band CCSDS — S-band CCSDS: satellite table, frames (needs a tracking dish)
- JPSS HRD (NPP, NOAA-20)（P2） — JPSS HRD (NPP, NOAA-20): X-band direct downlink, needs a dish; recordings
- JPSS HRD (NOAA-21)（P2） — JPSS HRD (NOAA-21): X-band direct downlink, needs a dish; recordings
- EOS DB (Aqua, Aura)（P2） — EOS DB (Aqua, Aura): X-band direct downlink, needs a dish; recordings
- EOS DB (Terra)（P2） — EOS DB (Terra): X-band direct downlink, needs a dish; recordings
- MetOp X-band dump（P2） — MetOp X-band dump: X-band direct downlink, needs a dish; recordings
- MetOp-SG DDB（P2） — MetOp-SG DDB: X-band direct downlink, needs a dish; recordings
- Landsat 8/9 X-band（P2） — Landsat 8/9 X-band: X-band direct downlink, needs a dish; recordings
- Landsat 8/9 S-band（P2） — Landsat 8/9 S-band: satellite direct downlink, needs a dish; recordings
- Proba S-band dump（P2） — Proba S-band dump: satellite direct downlink, needs a dish; recordings
- Proba-V X-band dump（P2） — Proba-V X-band dump: X-band direct downlink, needs a dish; recordings
- GCOM-W1（P2） — GCOM-W1: X-band direct downlink, needs a dish; recordings
- GCOM-C1（P2） — GCOM-C1: X-band direct downlink, needs a dish; recordings
- STEREO high rate（P2） — STEREO high rate: satellite direct downlink, needs a dish; recordings
- Oceansat-2 DB（P2） — Oceansat-2 DB: X-band direct downlink, needs a dish; recordings
- Oceansat-3 L-band（P2） — Oceansat-3 L-band: satellite direct downlink, needs a dish; recordings
- Saral L-band（P2） — Saral L-band: satellite direct downlink, needs a dish; recordings
- Oceansat-3 X-band dump（P2） — Oceansat-3 X-band dump: X-band direct downlink, needs a dish; recordings
- Saral X-band dump（P2） — Saral X-band dump: X-band direct downlink, needs a dish; recordings
- Kanopus-V（P2） — Kanopus-V: X-band direct downlink, needs a dish; recordings
- DMSP RTD（P2） — DMSP RTD: satellite direct downlink, needs a dish; recordings
- FY-3 AHRPT（P2 · 宽带宽） — FY-3 AHRPT: Fengyun-3 VIRR / MERSI pictures at 1.7 GHz (needs a dish and a fast radio)
- FY-3 MPT（P2 · 宽带宽） — FY-3 MPT: Fengyun-3 MERSI pictures in X-band (needs a dish, a down-converter and a very fast radio)
- GOES SD（P2） — GOES SD: raw imager data of EWS-G2 on 1676 MHz (needs a dish)

#### 对讲与集群（24）

- DMR（**P0**） — DMR (Digital Mobile Radio), two-slot TDMA
- Digital voice (auto)（**P0**） — Digital voice, automatic: every system in the span found from the signal itself, with how sure
- NXDN — NXDN: unit IDs, talkgroups, status and short data, site information
- P25（**P0**） — P25: talkgroups, unit IDs, trunking sites and channels, voice grants (receive only; encrypted calls are only reported)
- P25 Phase 2 — P25 Phase 2: two time slots, talkgroups, unit IDs, voice channel grants, site status (receive only; encrypted calls are only reported; AMBE+2 voice ne
- dPMR / PMR446（**P0**） — dPMR: own and called IDs, colour codes, status and short messages, PMR446 channel scan
- CB radio（**P0**） — CB radio: channel 9 and 19, AM / FM / USB / LSB per transmission, a busy-channel list, call log and recording (receive only)
- FRS / GMRS（**P0**） — FRS / GMRS: channels 1 to 22, the CTCSS / DCS tone heard on each, call log and recording (receive only)
- PMR446 analog（**P0**） — PMR446 analog: channels 1 to 16, the CTCSS / DCS tone heard on each, call log and recording (receive only)
- FM (two-way radio) — FM two-way radio: PMR446, FRS / GMRS, MURS and business channels, in the general receiver (narrow FM, squelch on)
- MDC-1200 — MDC-1200: unit ID, opcode and argument of each burst, with the carrier it came on (receive only; Kenwood FleetSync is a separate mode)
- Wireless mic finder（宽带宽） — Wireless mic finder: candidates in the microphone bands, analog FM or not, audio of the one you pick (needs a wide radio)
- Kenwood FleetSync — Kenwood FleetSync: fleet and unit number of each burst, with the carrier it came on (receive only)
- Tone decoders (CTCSS, DCS, DTMF, selcall) — Tone decoders: CTCSS, DCS, DTMF, ZVEI / CCIR / EEA selcall, SELCAL and two-tone pages from FM audio or a sound card
- TETRA（**P0**） — TETRA: the public broadcast information of TETRA cells
- TETRAPOL — TETRAPOL: system information and clear-call voice (receive only)
- MPT1327 trunking — MPT1327 trunking: the control channel messages of analog trunked radio systems
- LTR trunking — LTR trunking: the subaudible control words of an analog trunked system
- Motorola Type II — Motorola Type II trunking: SmartNet and SmartZone control channels and voice calls
- TETRA DMO — TETRA Direct Mode: DSB and DNB bursts, DM-SETUP and the calls
- OpenSky identifier — OpenSky: identification only, the channel is measured and nothing is decoded
- EDACS trunking — EDACS trunking: control channel frames, calls and analog voice following of a trunked system
- Voice inversion scrambler — Voice inversion scrambler: detection and descrambling of full-band inversion
- DCR (Japan digital convenience radio) — DCR: user codes, call signs, calls and data (351 MHz channel scan)

#### 电视（20）

- DVB（**P0**） — DVB-T2 and DVB-T, automatic (Europe, Middle East, Africa, Asia, Australia)
- TV (auto) — TV, automatic: the standard and its parameters are measured from the signal
- ATSC（**P0**） — ATSC 1.0, 8-VSB (US, Canada, Mexico, South Korea)
- ATSC 3.0 — ATSC 3.0, NextGen TV
- ISDB-T — ISDB-T (Japan, Brazil, South America)
- ISDB-TSB（宽带宽） — ISDB-TSB: Japanese narrow-band broadcasting of one or three ISDB-T segments (430 kHz or 1.3 MHz). Tune the centre of the band, 2 Msps
- DVB-S/S2（P2） — DVB-S / S2 / S2X satellite television, needs a dish and an LNB
- DVB-NIP — DVB-NIP: internet data over DVB-S2, service lists and files (receive only)
- Internet TV (IPTV) — Internet TV: playlists and stream addresses (HLS, MPEG-TS, UDP, RTP), no radio needed
- TV sat beacon decoder — TV sat beacon decoder: carrier level, offset and drift, with telemetry frames and a decoded view when the beacon carries data
- DTMB（**P0**） — DTMB digital terrestrial television (China, Hong Kong, Macau, Cuba, Pakistan)
- ISDB-S (BS) — ISDB-S, BS satellite TV of Japan (ARIB STD-B20), clear streams only
- DVB-SH — DVB-SH: satellite and terrestrial mobile TV (S band 2170 - 2200 MHz, also UHF and L band), OFDM and TDM forms
- DVB-C2 — DVB-C2 second generation digital cable television (OFDM), needs the cable network as the input (not an antenna)
- DVB-C — DVB-C digital cable television, needs the cable network as the input (not an antenna)
- Analog TV — Analogue television (PAL, SECAM, NTSC)
- FPV video (analog) — Analog FPV video (frequency modulated PAL / NTSC, 5.8 GHz bands A / B / E / F / Raceband / Low race and 1.2 GHz): every channel with its level, a scan
- MAC — MAC/packet satellite TV: picture, 4:3 / 16:9, channel name, digital sound, EuroCrypt detected
- MUSE — MUSE Hi-Vision: the 1125-line 16:9 analogue HDTV of the Japanese BS satellites, FM, about 27 MHz wide; picture and digital sound
- CMMB — CMMB, the Chinese mobile multimedia broadcasting channel (GY/T 220.1-2006): beacon, OFDM, RS and LDPC, transport stream out

#### 立方星与小卫星（20）

- Geoscan — Geoscan cubesats: 9k6 FSK frames on 70 cm
- Lucky-7 — Lucky-7 cubesat: 4k8 FSK frames
- Spino — Spino cubesat: 2k4 FSK frames
- Erminaz — Erminaz cubesat: 9k6 FSK CCSDS frames
- QO-100 — QO-100: the amateur satellite's transponders with exact frequencies from its beacons
- Satellite Doppler curve logger — Doppler logger: TCA, Doppler span, slope, carrier
- CubeSat telemetry — CubeSat telemetry: frames from amateur satellites, named and dumped
- AX100 Mode 5 — AX100 Mode 5 (ASM + Golay): GOMspace satellite frames, CSP packets
- AX100 Mode 6 — AX100 Mode 6 (Reed-Solomon): GOMspace satellite frames, CSP packets
- USP — USP (Sputnix): satellite frames with CRC
- NGHam — NGHam: satellite frames with Reed-Solomon
- U482C — U482C (AFSK 4800): GOMspace satellite frames
- BEESAT / Mobitex — BEESAT (Mobitex): satellite frames from TU Berlin cubesats
- Zombie satellites — Zombie satellite carriers: found and checked against their orbits
- What satellite is this? — Names an unknown satellite carrier from its Doppler curve (mystery satellite hunter)
- TDRS carriers — TDRS forward link carriers
- Tiangong / Shenzhou carriers — Chinese crewed spacecraft carriers
- Space station — ISS downlinks, automatic per pass
- LoRa satellites — LoRa satellites: LoRa frames with the Doppler shift and its rate followed
- PSK demodulator (experimental)（P2） — PSK demodulator: blind symbol rate and order, constellation, bits

#### 业余文本（19）

- Passband signal classifier — Passband: what each signal in 48 kHz is
- Throb — Throb: two-tone keyboard mode, six variants found automatically, receive only
- PSK31 — PSK31: keyboard chat, every signal in the passband
- MT63 — MT63: robust keyboard chat on 64 carriers
- FSQ — FSQ: directed keyboard chat on 33 tones
- IFKP — IFKP: keyboard chat on 33 tones, three speeds
- SITOR — SITOR: the text of CCIR 476 FEC broadcasts (SITOR-B) and ARQ links (SITOR-A / AMTOR), found automatically
- ARDOP — ARDOP: Winlink HF modem frames, monitor only
- JS8Call — JS8Call: weak-signal messages, heartbeats and relays
- RTTY（**P0**） — RTTY: radio teletype text
- CW（**P0**） — CW: Morse code from every signal in the window, speed and callsigns
- Olivia — Olivia: text that gets through noise
- Contestia — Contestia: Olivia's faster cousin
- MFSK — MFSK: error-corrected keyboard text
- THOR — THOR: robust keyboard text
- DominoEX — DominoEX: keyboard text that ignores tuning
- CP16 — CP16: Chinese characters drawn on the waterfall by 16 carriers (CRAC)
- Hellschreiber — Hell: text drawn as a picture
- ROS (HF) — ROS (HF): detects the ROS weak-signal mode and its sub-mode, marks it on the waterfall; text decoding partial (needs a public spec)

#### 业余弱信号（18）

- QRSS grabber — QRSS: very slow Morse read from a spectrogram, receive only
- DFCW grabber — DFCW: slow Morse with a frequency for dots and one for dashes, receive only
- FSK441 — FSK441: meteor scatter pings, 441 baud 4-FSK, receive only
- JT6M — JT6M: 6 m meteor and ionospheric scatter, 44-tone FSK, receive only
- Moon echo (EME) test — Moon echo test: delay, Doppler shift, level and spread of your own signal reflected from the Moon (receive only)
- Aurora / Es / TEP beacons — Beacon events: openings of a VHF beacon logged with time, S/N, Doppler width and a character class (aurora / TEP / sporadic-E like)
- ISCAT — ISCAT: 42-tone scatter mode, A and B found automatically, receive only
- PI4 — PI4: microwave beacon mode, 27 s frames with an 8 character message, receive only
- FT8（**P0**） — FT8: weak-signal amateur contacts
- FT4（**P0**） — FT4: fast weak-signal amateur contacts
- FT2 — FT2: the fastest of the FT modes
- WSPR（**P0**） — WSPR: weak-signal propagation reports
- JT65 — JT65: weak-signal amateur contacts and EME
- JT9 — JT9: narrow weak-signal amateur contacts
- Q65 — Q65: weak-signal, EME and scatter contacts
- FST4 — FST4: slow weak-signal contacts and FST4W beacons
- MSK144 — MSK144: meteor scatter bursts
- JT4 — JT4: EME and weak-signal contacts

#### Mesh与LoRa（17）

- LoRaWAN（**P0**） — LoRaWAN: IoT devices around you, from the headers every gateway receives
- LR-FHSS — LR-FHSS: long-range hopping LoRa uplinks, with hop pattern, DevAddr and frame counter
- Meshtastic（**P0**） — Meshtastic: LoRa mesh network nodes and messages
- MeshCore — MeshCore: LoRa mesh network nodes and messages
- Zigbee / 802.15.4（**P0**） — Zigbee / 802.15.4: networks and devices from the headers every sniffer sees (receive only, no decryption; needs a fast 2.4 GHz radio)
- WirelessHART — WirelessHART: networks, devices and packet types from the link and network headers (payloads encrypted)
- Thread — Thread: networks and devices from beacons and 802.15.4 headers, 6LoWPAN where sent in the clear (receive only, encrypted traffic is shown as encrypted
- Wi-Fi HaLow (802.11ah) — Wi-Fi HaLow / 802.11ah: the long-range sub-GHz networks around you from their beacons (receive only, no decryption)
- Amazon Sidewalk — Amazon Sidewalk: sub-GHz FSK beacons and frame headers, payloads encrypted
- Wi-SUN FAN — Wi-SUN FAN: smart meter and street light mesh networks, nodes and links (receive only, no decryption)
- LoRa (raw)（**P0**） — LoRa (raw): point-to-point LoRa frames as hex and text, SF / bandwidth set or searched (receive only, no decryption)
- Sigfox — Sigfox: uplink device IDs, counters and payloads at 868 / 902 MHz (receive only, no keys)
- LoRaWAN (all channels) — LoRaWAN (all channels): every channel of a regional plan at once, headers only
- Reticulum (RNode) — Reticulum / RNode: LoRa mesh network monitor. Tune the channel and pick bandwidth and spreading factor under Advanced, or leave the automatic search o
- mioty（宽带宽） — mioty: telegram-splitting LPWAN for sensors (868 MHz in Europe). Tune the channel centre (868.18 MHz), 1 Msps or more. Uplink only
- DECT NR+（宽带宽） — DECT NR+ (ETSI TS 103 636): the license-exempt 1.9 GHz mesh standard. Tune the channel centre (1881.792 MHz and up in 0.864 MHz steps), 4 Msps. Contro
- Flipper Zero Sub-GHz chat — Flipper Zero Sub-GHz chat: talk to Flippers on 433.92 MHz, plain or AES-encrypted (receive and send)

#### HF电报与FSK（17）

- STANAG 4481 FSK — STANAG 4481 FSK: naval broadcast, single or 16-channel FSK, plain text shown
- Piccolo Mk VI — Piccolo Mk VI: HF MFSK teleprinter
- Coquelet-8 — Coquelet-8: HF MFSK teleprinter
- CIS-36-50 / 50-50 (BEE) — CIS-36-50 / CIS-50-50 (BEE): message framing of the Russian Navy FSK system, characters as hex (receive only)
- CIS-14 — CIS-14: 96 Bd FSK, 14-bit frames shown raw (receive only)
- CIS-12 (MS5) — CIS-12 (MS5): 12-carrier PSK modem, pilot and phase steps (physical layer only)
- CIS-36 (MFSK) — CIS-36 MFSK: identification only
- CIS OFDM HDR — CIS OFDM HDR (CIS-45 / 60 / 93): identification only
- CIS-128 — CIS-128: identification only
- CIS-3000 — CIS-3000: identification only
- FSK modems (Bell 103, V.21, V.23, Bell 202) — FSK modems: Bell 103, V.21, V.23 and Bell 202 bytes
- XPA (10 / 20 Bd) — XPA: five-figure groups of the 10 / 20 Bd MFSK number sender
- XPA2 — XPA2: five-figure groups of the 7.8 Bd MFSK number sender
- CROWD36 — CROWD36: characters of the 34-tone 40 Bd MFSK
- FSK200/500 (F01) — FSK200/500 (F01): figure groups of the 200 Bd FSK
- FSK200/1000 (F06, F06a) — FSK200/1000 (F06, F06a): blocks, figure groups and files
- GW FSK (100 Bd) — GW FSK: Globe Wireless channel markers, ship packets and positions

#### 测量仪表（17）

- Modulation quality (MER) meter — Modulation quality meter: the MER and EVM of a BPSK, QPSK or 8-PSK carrier found blind (symbol rate, order, carrier offset, roll-off), 300 baud to abo
- Carrier frequency accuracy meter — Carrier frequency accuracy meter: tune a carrier of a known frequency (a time-signal or broadcast station, a GPS-locked beacon) and read the radio's e
- PTT and duty-cycle logger — PTT and duty-cycle logger for one 12.5 kHz channel: every transmission with its start, length, strength and the gap since the one before; kerchunks (k
- SDR input health meter — SDR input health meter: the level of the samples that reach the program (RMS, peak, crest factor, dB re full scale), clipping, the DC offset, and the 
- Phase noise meter — Phase noise meter: the single-sideband phase noise of a carrier (a generator, an oscillator, a beacon) in dBc/Hz at 10 Hz to 100 kHz offsets, the spur
- SSB transmitter test meter — SSB transmitter test meter: tune the dial frequency while the transmitter sends one test tone or two: carrier leak, opposite sideband and audio harmon
- FM SINAD meter — FM SINAD meter: a carrier modulated with a test tone (1 kHz) read through the radio: SINAD in 300 - 3000 Hz (flat weighting), THD, peak deviation and 
- FSK parameter analyser — FSK parameter analyser for an unknown FSK or GFSK signal: the symbol rate, 2 or 4 levels, the shift, the modulation index (MSK is 0.5), the centre fre
- Noise figure (Y-factor) meter — Noise figure (Y-factor) meter: switch a noise source on and off in front of the receiver and read the step in the middle 200 kHz of the capture: Y in 
- CW keying quality meter — CW keying quality meter for a keyed carrier within 1.5 kHz of the tuned frequency: speed in wpm (PARIS), dit and dah lengths and their ratio (ideal 3)
- Noise floor logger — Noise floor logger for a wide capture: the noise floor in 16 sub-bands, once a second, over hours (the median bin power, so narrow signals do not coun
- Narrowband FM deviation and CTCSS meter — Narrowband FM deviation and CTCSS meter for two-way radio: the voice peak deviation (300 - 3000 Hz), the CTCSS tone (frequency, nearest of the 50 stan
- AFSK (TNC) tone tuner — AFSK tone tuner for 1200 baud packet (Bell 202, APRS, AX.25) on FM: for each burst the mark and space tones (error against 1200 and 2200 Hz), the twis
- Transmitter frequency stability meter — Transmitter frequency stability meter for one channel: for every transmission of a second or more the frequency at the start and at the end, the key-u
- Crest factor (PAPR / CCDF) meter — Crest factor meter: the distribution of the instantaneous power of the captured signal against its mean: crest factor, and the levels exceeded 10, 1, 
- Occupied bandwidth meter — Occupied bandwidth meter (ITU-R SM.328): for the strongest signal of a wide capture, the 99 percent occupied bandwidth, the bandwidths at 3, 6, 20 and
- SDR stream glitch detector（P2） — SDR stream glitch detector, for debugging a radio link or a driver: dropped and repeated samples (a phase step of the strongest steady tone, with the 

#### 移动与数据卫星（16）

- Inmarsat-C — Inmarsat-C: satellite safety and news broadcasts, needs an L-band antenna
- Inmarsat Aero — Inmarsat Aero: aircraft satellite data link, needs an L-band antenna
- Iridium — Iridium satellite downlink bursts, needs an L-band antenna
- Orbcomm — Orbcomm satellite downlinks: satellite IDs, positions, channel assignments, messages
- Thuraya — Thuraya: spot beams, system information, paging, assignments, calls (receive only)
- Globalstar — Globalstar: channel activity and Doppler (content is not decoded)
- UHF SATCOM skimmer（P2） — Active channels on UHF military satellites (detection only)
- Fleet Broadcast (UHF SATCOM)（P2） — Fleet Broadcast: 16 x 75 Bd UHF SATCOM multiplex, framing and channel activity (receive only, nothing decoded)
- Thuraya GMR-1 channels（P2） — Active Thuraya channels, detection only
- Starlink detector（P2） — Starlink frame detection, no decoding
- OneWeb detector（P2） — OneWeb frame detection, no decoding
- Tsikada / Parus — Russian navigation satellite carriers
- Gonets（P2） — Gonets downlink bursts, no decoding
- Tiantong signalling（P2） — Tiantong activity, no decoding
- Inmarsat (all carriers)（P2 · 宽带宽） — Inmarsat: all Aero P and Inmarsat-C carriers at once, needs an L-band antenna and a wide radio (needs a user test)
- Inmarsat BGAN（P2） — Inmarsat BGAN: forward carriers, bearer types, spot beams and network from the broadcast signalling (needs a user test, signalling only)

#### HF数据（16）

- PACTOR-II — PACTOR-II: HF D-PSK carriers, symbols and frame structure (physical layer, PACTOR-II text unvalidated)
- PACTOR-III — PACTOR-III: HF multi-carrier D-PSK, carrier set and frame structure (physical layer only; no text)
- PACTOR-IV — PACTOR-IV: HF 1800 baud single carrier, detection and constellation estimate (physical layer only; no text)
- MIL-STD-188-110 serial — MIL-STD-188-110: serial tone HF data modem with STANAG 5066 framing
- STANAG 4285 — STANAG 4285: NATO HF data modem with STANAG 5066 framing
- STANAG 4539 — STANAG 4539: MIL-STD-188-110C high-rate HF data modem, 3200 to 12800 bit/s
- 3G-ALE — 3G-ALE: third-generation HF link setup, traffic management and HDL / LDL data bursts BW0 to BW4
- Link 11 CLEW（P2） — Link 11 CLEW: message detector and frame structure, no data
- ARQ-E — ARQ-E: HF duplex ARQ teleprinter
- ARQ-N — ARQ-N: HF duplex ARQ teleprinter
- AUTOSPEC — AUTOSPEC: HF FEC teleprinter
- SPREAD — SPREAD: HF FEC teleprinter with bit spreading
- G-TOR — G-TOR: HF ARQ monitor
- Robust Packet (RPR, needs a user test)（P2） — Robust Packet: HF AX.25 packet, 8 OFDM carriers, speed level and bursts (physical layer only, needs a recording)
- HF ALE — HF ALE: who calls whom, soundings and AMD messages
- PACTOR-I (experimental)（P2） — PACTOR-I: HF ARQ and FEC packets of both stations, monitor only (experimental)

#### 科学与探测（15）

- Radio Jove bursts — Radio Jove: burst list
- Beacon propagation monitor — Beacon monitor: path class, level, Doppler spread
- Fading analyser — Fading: K-factor, fade rate and depth, Doppler spread
- Sferics (lightning) — Sferics: lightning strikes counted from their radio crackle
- Lightning position (network) — Lightning position: strikes located from several stations' arrival times
- Schumann resonance monitor — Schumann resonances: ELF peaks near 7.83 Hz, a spectrogram, the fundamental over time and transient events (needs an ELF sensor input)
- Whistler and tweek detector（P2） — Whistlers and tweeks: VLF lightning-launched tones found in a spectrogram, with time and dispersion (needs a VLF audio input)
- Radio Jove — Radio Jove: bursts and the background at 20.1 MHz in a spectrogram, with an event list and CSV (receive only)
- e-CALLISTO solar bursts — e-CALLISTO style solar bursts: spectrogram, burst list with drift rate, CSV (one capture of the radio, no frequency sweep)
- SuperSID (VLF) — SuperSID: VLF station levels and the sudden changes of solar flares, receive only
- Riometer — Riometer: ionospheric absorption from the cosmic noise level, receive only
- Pulsar folding（P2） — Pulsar folding: dedisperse and fold a record to find a pulsar, needs a dish or array
- Meteor scatter — Meteor scatter: pings of meteor trails reflecting a distant beacon, counted and logged
- Ionospheric sounders — Ionospheric sounders: chirp ionosondes and the ionogram they give
- Radio astronomy — Radio astronomy: the hydrogen line of the Milky Way

#### 气象卫星低速（13）

- Meteor-M LRPT — Meteor-M LRPT: weather satellite pictures as the satellite passes
- GOES HRIT（P2） — GOES HRIT: geostationary weather images and EMWIN text (needs a dish and an LNA)
- Elektro-L（P2） — Elektro-L: geostationary weather images (HRIT / LRIT) and GGAK (needs a dish and an LNA)
- GK-2A LRIT（P2） — GK-2A LRIT: Korean geostationary weather pictures (needs a dish and an LNA, KMA keys for the pictures)
- GK-2A HRIT（P2 · 宽带宽） — GK-2A HRIT: Korean geostationary weather pictures, 3 Msym/s QPSK (needs a dish, an LNA and a fast radio)
- FY-4 LRIT（P2） — FY-4 LRIT: geostationary weather pictures from FengYun-4A or 4B (needs a dish and an LNA)
- FY-4A HRIT-II/III（P2） — FY-4A HRIT: full-resolution geostationary pictures from FengYun-4A (needs a dish and an LNA)
- FY-2 S-VISSR（P2） — FY-2 S-VISSR: full-disk scan-line pictures from FengYun-2 (needs a dish and an LNA)
- NOAA APT — NOAA APT: 137 MHz analogue weather pictures (retired 2025, recordings)
- NOAA DSB（P2） — NOAA DSB: TIP telemetry and HIRS at 137 MHz (retired 2025, recordings)
- Elektro-L RDAS（P2 · 宽带宽） — Elektro-L RDAS: MSU-GS discs at X-band (dish, 40 Msps)
- Arktika-M RDAS（P2 · 宽带宽） — Arktika-M RDAS: MSU-GS discs at X-band (dish, 40 Msps)
- Arktika-M GGAK（P2） — Arktika-M GGAK (experimental): space-weather telemetry on 1703 MHz

#### 航空数据链（12）

- ADS-B（**P0**） — ADS-B aircraft position and identity reports
- Mode A/C — Mode A/C: squawks and altitudes of aircraft answering secondary radar
- ACARS（**P0**） — ACARS: short messages between aircraft and the ground
- VDL2（**P0**） — VDL Mode 2: ACARS and ATN messages between aircraft and ground stations, positions on a map
- VDL4 — VDL Mode 4: synchronization and DLS bursts, CPR positions when decoded in the clear
- VDL3 — VDL Mode 3: management, voice and data bursts on a 25 kHz VHF channel, receive only
- HFDL — HFDL: ACARS, squitters and positions of aircraft over oceans and remote areas, on HF
- UAT（**P0**） — UAT 978 MHz: ADS-B, FIS-B weather and TIS-B relay
- LDACS (structure)（P2） — LDACS: L-band data link, structure only
- AeroMACS (structure)（P2） — AeroMACS: airport data link, structure only
- ADS-L — ADS-L: light aircraft conspicuity on 868 and 869.5 MHz
- ASTERIX — ASTERIX: radar and ADS-B surveillance data from UDP or a file

#### 蜂窝与铁路（12）

- End of train (AAR EOT/HOT) — End of train: US freight train telemetry
- Cell towers — Cell towers: the public broadcast information of LTE cells
- 5G NR cells — 5G NR cells: the public broadcast of NR cells (PSS / SSS / PBCH, MIB)
- NB-IoT cells — NB-IoT cells: the public broadcast information of narrowband IoT carriers (receive only)
- GSM-R — GSM-R: the public broadcast information of railway GSM cells
- KLW — KLW: railway end-of-train data
- TDCS — TDCS: railway train dispatch data
- LBJ — LBJ: railway train warning broadcasts (821 MHz)
- UMTS cells — UMTS: 3G cells by primary scrambling code
- CDMA2000 cells — CDMA2000: base stations by pilot PN, SID / NID and system time from the Sync Channel
- TD-SCDMA cells — TD-SCDMA: cells by SYNC-DL code and cell parameter
- EBICab / Eurobalise (needs a user test)（P2） — Balise up-link: Eurobalise telegrams (SUBSET-036); EBICab bursts listed only (needs a user test)

#### 智能设备与RFID（12）

- EM4100 LF RFID (125 kHz) — EM4100 tags: ID and modulation depth
- UHF RFID reader (EPC Gen2) — UHF RFID: reader commands, Tari and tag rate
- Qi wireless charging — Qi: packets from the phone to the charger
- OOK / ASK pulse analyser — OOK analyser: modulation, bits, timings, repeats
- ISM sensors（**P0**） — ISM sensors: weather stations, TPMS, remotes and meters around you (the rtl_433 idea)
- Sub-GHz sensors（**P0**） — Sub-GHz sensors: the rtl_433 decoders with a live sensor list, history, export and an unknown signal analyser (RTL-SDR or HackRF at 250 kHz and up)
- ANT+ sensors — ANT+ sensors: heart rate, bike speed, cadence, power and footpod data on 2457 MHz
- DECT cordless phones — DECT: cordless phone base stations and carriers on 1880 - 1900 MHz (no voice)
- Wireless M-Bus (meters) — Wireless M-Bus: the utility meters around you, their IDs and readings (encrypted data stays encrypted)
- NFC / RFID 13.56 MHz — NFC / RFID 13.56 MHz: ISO 14443 A/B and ISO 15693 frames, tag UIDs and NDEF (receive only, nothing cloned)
- Z-Wave — Z-Wave: smart home networks, nodes and commands from the headers (receive only, encrypted payloads stay encrypted)
- SCADA radio telemetry (Modbus, DNP3) — SCADA telemetry: Modbus RTU and DNP3 over utility data radios (receive only; check local law)

#### 广播（11）

- DAB / DAB+（**P0**） — DAB and DAB+ digital radio
- FM（**P0**） — FM broadcast radio with stereo and RDS
- DRM — DRM digital radio: DRM30 below 30 MHz, DRM+ in the VHF bands
- HD Radio — HD Radio: the digital part of hybrid FM and AM stations
- AM broadcast（**P0**） — AM broadcast: medium wave 531 - 1602 kHz and the shortwave broadcast bands, in the general receiver (AM mode)
- AM stereo (C-QUAM) — AM stereo: C-QUAM on medium wave, stereo found by its 25 Hz pilot
- CDR — CDR: China's digital radio in the FM band
- FM modulation monitor — FM monitor: deviation, pilot, RDS, MPX power
- STL link (studio-to-transmitter) — STL link: composite or mono analogue studio-to-transmitter audio
- DARC — FM 76 kHz data subcarrier
- AM modulation monitor — AM monitor: depth, peaks, hum, bandwidth

#### 航模遥控（11）

- RC model PPM (72 MHz) — RC model PPM: channel count and stick values
- Motorola DTR (900 MHz FHSS) — DTR 900 MHz hopsets, dwell and hop map
- ExpressLRS — ExpressLRS: open-source RC link. Receive only. Tune the middle of the hop plan (EU868 866.4 MHz) with a wide sample rate
- MAVLink (SiK radio) — MAVLink over SiK telemetry radios (ArduPilot, PX4). Receive only. A wider capture covers more hop channels
- FrSky RC (D8 / D16) — FrSky ACCST D8 / D16: 2.4 GHz RC link monitor, receive only. Needs a 2.4 GHz SDR
- FlySky RC (AFHDS / 2A) — FlySky AFHDS / AFHDS 2A: 2.4 GHz RC link monitor, receive only. Needs a 2.4 GHz SDR
- Futaba RC (S-FHSS) — Futaba S-FHSS: 2.4 GHz RC link monitor, receive only. Needs a 2.4 GHz SDR
- Spektrum RC (DSM2 / DSMX)（宽带宽） — Spektrum DSM2 / DSMX: 2.4 GHz RC link monitor, receive only. 8 Msps or more around 2.44 GHz
- TBS Crossfire — TBS Crossfire: long-range RC link recognised and measured (protocol not public)
- wfb-ng / OpenHD（P2 · 宽带宽） — wfb-ng / OpenHD: open digital video links for drones (Wi-Fi radios in monitor mode). Receive only. 20 Msps. Video stays encrypted, structure only
- nRF24L01 (needs a user test)（P2） — nRF24L01: Enhanced ShockBurst frames of mice, sensors and remotes on one 2.4 GHz channel (needs a 2.4 GHz SDR)

#### 业余语音与分组（11）

- Simplex FM — Simplex FM: amateur voice on 2 m, 70 cm and 10 m, in the general receiver (narrow FM, squelch on)
- CATS — CATS: balloon packet radio, 9600 bd 2-FSK, callsign, position, altitude, comment
- FreeDV — FreeDV: open digital voice on HF
- M17（**P0**） — M17: open digital voice, text messages and positions on VHF / UHF
- D-STAR — D-STAR: callsigns, repeaters, messages and D-PRS positions on VHF / UHF
- Yaesu Fusion — Yaesu Fusion: source / destination callsigns, repeater, call mode and slow data (voice only with a codec you install)
- APRS (AFSK)（**P0**） — APRS and AX.25 packet radio, 1200 bd AFSK on VHF (not LoRa APRS)
- LoRa APRS — LoRa APRS: APRS stations over LoRa on 433 MHz
- MeshCom — MeshCom: amateur LoRa mesh messages and positions on 433 MHz
- Ham FM repeaters — Ham FM repeaters: 2 m and 70 cm outputs with offsets, the tone heard on each, call log and recording (receive only)
- HF packet 300 Bd — HF packet 300 Bd: AX.25 frames, full decode

#### 导航台与雷达（9）

- Airband（**P0**） — Airband: tower, ground and ATIS voice on several channels at once
- VOR（**P0**） — VOR: your bearing from a navigation beacon, its Morse identification and voice
- ILS（**P0**） — ILS: left / right of the runway centreline and above / below the glide path
- NDB — NDB: the Morse identification of a long-wave navigation beacon
- SELCAL (aircraft tone call) — SELCAL: which aircraft is being called on the channel
- GBAS VDB — GBAS VDB: burst structure of satellite landing data
- DME — DME: distance measuring equipment beacons, pulse pairs and ident
- eLoran / Loran-C — eLoran / Loran-C: 100 kHz hyperbolic navigation pulses, GRI and station arrival times
- ILS marker beacons (75 MHz) — ILS marker beacons: outer, middle and inner marker tones and keying

#### 无线网络（8）

- Auracast — Auracast: Bluetooth LE Audio broadcasts, with name, language and LC3 sound
- Bluetooth LE（**P0**） — Bluetooth LE: the advertising packets devices broadcast openly
- BLE tracker detector（P2） — BLE tracker detector: item trackers around you, and an alert for one that follows you
- ESP-NOW — ESP-NOW: ESP8266 / ESP32 packets on a 2.4 GHz Wi-Fi channel, devices and payloads (receive only; needs 20 MHz of bandwidth)
- Bluetooth Classic — Bluetooth Classic: devices and piconets by LAP, discoverable devices with address and class of device (receive only)
- Wi-Fi networks（**P0**） — Wi-Fi networks: the access points around you, from the beacons they broadcast
- New Packet Radio (NPR-70)（宽带宽） — New Packet Radio (NPR-70): 4GFSK IP modems on 70 cm. Tune the channel centre, 4 Msps. Sync words and network ID only
- WINMOR（P2） — WINMOR: Winlink HF sound card modem, retired in 2020. Tune the dial frequency (upper sideband), any sample rate. Pilot detection only

#### HF监测（8）

- EFR teleswitch — EFR: DCF49 / DCF39 radio teleswitch telegrams
- UVB-76 buzzer monitor — UVB-76: buzz rate and breaks
- VLF MSK transmitter monitor — VLF MSK: carrier, bit rate, on / off
- Datawell Buoy HF Link — Datawell Buoy HF Link: wave heights, periods and spectra from wave buoys on HF (receive only)
- Shortwave — Shortwave listening with one-click decoders: retune and they follow
- HF waveform ID — HF waveform ID: what kind of HF data signal this is (an estimate; identification only)
- HF beacons — HF beacons: what is open from here, band by band
- HFGCS / HF voice — HFGCS / HF voice: USB on the HFGCS and VOLMET frequencies, VOLMET minute schedules, a scan that steps through them (receive only)

#### 干扰查找（8）

- Power-line noise locator — Power-line and impulse noise analyser: finds the impulses in a band and measures their rate and level, and tells a repetition at twice the mains frequ
- Spectrum occupancy monitor — Spectrum occupancy monitor: the whole captured span in 25 kHz channels, judged busy or idle every 10 ms against a noise floor that follows the quietes
- Intermodulation finder — Intermodulation finder for a wide capture: finds the strong signals and the peaks at 2 f1 - f2, 2 f2 - f1 and f2 - f1, and tests whether such a peak f
- Spur and image finder — Spur and image finder for your own SDR: the DC spike, the mirror image of each strong signal at -f (image rejection in dB and the gain or phase mismat
- Frequency-hopper analyser — Frequency-hopper analyser for a wide capture: the hop rate, dwell and guard time, the number of channels, their spacing and the span of one hopper (th
- Persistent carrier (birdie) finder — Persistent carrier finder for a wide capture: the narrow, steady carriers (birdies, spurs, switching supplies, a neighbour's equipment) present most o
- Burst finder — Burst finder for a wide capture: every short transmission wherever it is in the span, with frequency, length, bandwidth (narrow or wide) and level, ma
- Spectral kurtosis RFI finder — Spectral kurtosis RFI finder (the estimator used in radio astronomy) for a wide capture: which frequencies hold something that is not Gaussian noise, 

#### 雷达（7）

- Mode S uplink — Mode S uplink: interrogators, rotation periods, aircraft asked for registers, TCAS coordination
- Marine radar (detect) — Marine radar: rotation and pulse pattern
- Weather radar (detect) — Weather radar: scan pattern and pulse timing
- GRAVES meteor echoes — GRAVES: meteor echo list
- Radar pulse analyser — Radar pulses: PRI, width, stagger, antenna turn
- CODAR / HF ocean radar — CODAR / HF ocean radar: the coastal radar chirps on the HF bands (receive only)
- SSR interrogations (1030 MHz) — SSR interrogations: which modes the radars around you ask, and how often

#### 海事（7）

- AIS（**P0**） — AIS: ship positions and identities
- VDES — VDES: ASM frames decoded, VDE-TER bursts logged and classified
- NAVTEX（**P0**） — NAVTEX: safety messages for ships on 518 and 490 kHz
- DSC（**P0**） — DSC: digital selective calling between ships and coast stations
- Weather fax（**P0**） — Weather fax: HF radiofax charts for ships
- Marine VHF（**P0**） — Marine VHF: channel picker, scan, 16 watch, whole-span activity list, recording; regional plans (ITU, Europe, Baltic, USA, Canada)
- ATIS (inland waterways) — ATIS: identity of the ship that just stopped talking (country, call sign, name), message list, stations heard, narrow FM audio of the channel

#### 无人机与轻型航空（6）

- Drone Remote ID — Drone Remote ID: drones and their operators, from the identification every drone must broadcast
- FANET — FANET: paragliders and gliders over LoRa
- OGN tracker — OGN tracker: gliders broadcasting on 868 MHz
- FLARM — FLARM aircraft: gliders and light aircraft on 868 MHz
- PilotAware P3i — PilotAware P3i aircraft on 869.525 MHz
- DJI drones — DJI drones: OcuSync / Lightbridge-like signals by shape, and DroneID packets decoded

#### 卫星导航（6）

- GNSS — GNSS: satellite tracking and position fix
- DGPS beacon — DGPS beacons: the differential correction stations that broadcast GPS corrections
- GNSS interference detector（P2） — GNSS interference: class, level, sweep
- NavIC — NavIC navigation message, L5
- SBAS — SBAS: the correction messages of the geostationary augmentation satellites
- RTK radio (RTCM3) — RTK radio links: RTCM 3 corrections, base position and message counts (receive only)

#### 气象与探空（6）

- NOAA Weather Radio SAME — NOAA Weather Radio SAME: weather and emergency alerts, decoded and explained (receive only)
- Radiosonde（**P0**） — Radiosonde weather balloons: position, altitude and weather data
- Horus balloons — Horus Binary and RTTY high-altitude balloons: position, altitude, temperature, voltage, satellites (receive only)
- Time signals — Time signals: the time stations and your computer clock against them
- e-Czas (225 kHz, Poland) — e-Czas: Polish official time on 225 kHz long wave, decoded; needs a long-wave capable radio or an upconverter
- SSDV pictures — SSDV: balloon and satellite pictures, built up packet by packet

#### 寻呼（6）

- ERMES paging — ERMES: European paging on 169 MHz
- MOBITEX — MOBITEX: packet data frames from base stations (receive only)
- POCSAG（**P0**） — POCSAG pager messages
- FLEX（**P0**） — FLEX pager messages
- Golay paging (GSC) — GSC pager messages
- Multitone Paging（P2） — Multitone Paging: tone and FFSK pagers for hospitals and sites, detector only (receive only)

#### 自定义模式Kris（6）

- KAAL — KAAL: digital voice with a station beacon, receive and transmit
- KAVB — KAVB: KAAL video link, 1-2 MHz wide (no video decoder in this build)
- KAIT — KAIT: pictures in 10 s bursts, receive and transmit
- KAPP — KAPP: KAAL packet data, 100 kHz wide
- KAFT — KAFT: KAAL file transfer, 200 kHz to 1 MHz wide
- KAWS — KAWS: HF weak-signal chat and beacons, 2.4 kHz

#### 搜救与追踪（5）

- COSPAS-SARSAT 406 MHz — COSPAS-SARSAT: 406 MHz distress beacon messages decoded, with the country and position on a map (receive only; test and self-test beacons are marked)
- Argos — Argos: PTT uplink IDs and data at 401.65 MHz, or the 465.9875 MHz satellite downlink with its Doppler (receive only)
- GOES DCS — GOES DCS: river gauges, weather stations and buoys reporting through the GOES and Meteosat satellites
- Meteosat HRDCP — Meteosat HRDCP: high rate weather and hydrology platforms reporting through Meteosat
- ELT 121.5 MHz — ELT 121.5 MHz: swept-tone detection

#### 接收机与频谱仪（4）

- Signal workbench — Signal workbench: analyse, demodulate and read any recording
- General receiver（**P0**） — General receiver: NFM, WFM, AM, USB, LSB and CW anywhere
- Spectrum explorer — Spectrum explorer: look, measure and sweep
- Spectrum analyser（**P0**） — Spectrum analyser: fast wide sweeps with markers and band labels

#### 车辆与道路（3）

- DSRC road toll (EN 12253)（P2） — Road toll beacons: frame structure only
- 802.11p V2X (ITS-G5, DSRC) — 802.11p: vehicle safety messages on 5.9 GHz
- C-V2X (structure)（P2） — C-V2X: LTE sidelink, structure only

#### 业余图像与数据（2）

- SSTV（**P0**） — SSTV: slow-scan television pictures
- HamDRM — HamDRM: digital SSTV pictures (EasyPal, QSSTV DRM)

#### 插件（1）

- Plugins — Plugins: manage the decoder and action plugins you installed

#### 自定义模式（1）

- Mode Builder — Mode Builder: decoders built from a description, and the custom modes you registered

---

## 16. 首页就地调频

### 16.1 不新增“调谐页”

调频是首页动作，不是独立路由。频率大字所在的一行固定为 `[◀] [433.920 MHz] [▶] [⌨]`：步进键贴着频率两侧，小键盘键紧跟其后。点击小键盘键只在当前频谱上叠出紧凑输入层，频谱、瀑布、VFO 与当前会话都留在原处；确认后原地更新 VFO，返回键只收起键盘。

| 方式 | 触发 | 适用 | 关键行为 |
| --- | --- | --- | --- |
| 就地输入 | 频率旁的小键盘键 | 已知确切频率 | 首页叠出紧凑键盘，支持 `433.92` / `433920k` / `1090M` / `7.074 MHz` / `145 500 000`；确认后原地更新 VFO |
| 步进 | 频率两侧 ◀ ▶ 或音量键 | 顺着频段找信号 | 1 Hz – 1 MHz 可选；长按连续步进；松手吸附到步进网格 |
| 手势 | 拖频谱 / 双指捏合 | 粗略定位 | 松手吸附到当前步进，不停在 433.918 这种半格 |

输入层不覆盖频率读数与录制状态。竖屏时它是频谱上方的玻璃浮层；横屏时改为右侧紧凑键盘或底部停靠层，主频谱仍完整可见。取消、点外部或返回键都只关闭输入层，不改变当前频率。

### 16.2 解析规则（必须宽容）

| 输入 | 结果 | 说明 |
| --- | --- | --- |
| `433.92` | 433 920 000 Hz | 无单位按当前单位（默认 MHz） |
| `433920k` | 433 920 000 Hz | k / K / kHz / 千 等价 |
| `1090M` | 1 090 000 000 Hz | M / mhz / 兆 等价 |
| `145 500 000` | 145 500 000 Hz | 空格自动剔除，纯数字按位数判单位 |
| `7,074` | 7 074 000 Hz | 逗号、中文句号当小数点 |
| `99999` | 报错 | 给出设备真实上下限，不静默截断 |
| `abc` | 报错 | 保留原输入便于改错 |

纯数字歧义规则：1–3 位当 MHz，4–6 位当 kHz，7 位以上当 Hz。`145`、`145500`、`145500000` 都得到 145.5 MHz。

### 16.3 步进档位

| 业务 | 默认步进 | 理由 |
| --- | --- | --- |
| 航空 VHF 118–137 | 8.33 kHz | 欧洲已改 8.33，国内仍 25 kHz，两者都要能切 |
| 航空 UHF 225–400 | 25 kHz | 军航信道间隔 |
| 海事 VHF 156–174 | 25 kHz | ITU 海事信道表 |
| CB 26.965–27.405 | 10 kHz | 40 信道正好铺满 |
| 业余 2m / 70cm | 12.5 kHz | 中继信道间隔 |
| HF 短波 | 1 kHz | 广播与业余通联习惯 |
| ISM 433 | 25 kHz | 门铃遥控载频离散 |

### 16.4 长按加速与越界

- 长按 ◀ ▶ 超过 600 ms 进入连续步进，速度 1× → 4× → 16×；反向立即回 1×。
- 到设备边界停住并轻震，不跳回另一端（跳回会让人以为换台）。
- 调谐请求进队列，扫描/发射进行中也不丢弃。

### 16.5 首页录制键

首页 HUD 常驻红色 REC 键，与调频按钮同属一级操作，不藏进工具页：

- 单击开始或停止录制；录制中显示红色脉冲点、已录时长与剩余空间。
- 长按打开本次录制设置：IQ / 音频、采样率、保存目录、SigMF 元数据与容量上限。
- 录制与调频互不抢占：录制期间仍可用 ◀ ▶ 或就地键盘改频率，元数据在改频点写入事件标记。
- 录制状态由前台服务持有，旋转、切主题或打开解码叠加层都不中断。

### 16.6 失败与回滚

输入解析成功但设备拒绝调谐时，保留原频率、恢复原 VFO，并在输入层底部显示设备原始错误。只有采样率切换、调谐与解调参数全部提交成功才关闭输入层；失败不会让界面停在一个“看起来已生效”的频率上。

实现：`core/src/main/kotlin/com/sdrpro/model/Tuning.kt`（`TuneStep` / `FrequencyInput`）。

---

## 17. 专业频谱工作台

### 17.1 参数表

| 参数 | 取值 | 默认 | 作用 |
| --- | --- | --- | --- |
| Span | 10 kHz – 61.44 MHz | 2.4 MHz | 决定采样率需求与每像素 Hz 数 |
| FFT 点数 | 1024 / 2048 / 4096 / 8192 / 16384 | 4096 | 越大分辨率越高、每帧越慢 |
| 参考电平 | −120 – +20 dBm | −30 dBm | 频谱顶格对应功率 |
| 纵向范围 | 20 – 120 dB | 80 dB | 一屏动态范围 |
| 检波器 | 采样 / 正峰 / 负峰 / RMS / 平均 | RMS | 一个像素代表什么统计量 |
| 窗函数 | 矩形 / 汉宁 / 布莱克曼-哈里斯 / 平顶 | 布莱克曼-哈里斯 | 抑制泄漏，影响幅度准确度 |
| 平均次数 | 1 / 2 / 4 / 8 / 16 | 4 | 压噪声看弱信号 |
| 峰值保持 | 开 / 关 / 无限 | 开 | 找间歇与跳频 |
| 最小保持 | 开 / 关 | 关 | 看噪声底被抬高多少 |

### 17.2 RBW 必须算出来

`RBW = Span ÷ FFT点数 × 窗函数ENBW`。4096 点、2.4 MHz、布莱克曼-哈里斯下 RBW ≈ 1.11 kHz。界面直接显示 RBW 与 VBW，用户才知道两个靠得很近的载波为什么分不开。

### 17.3 五种检波器

| 检波器 | 取什么 | 什么时候用 | 副作用 |
| --- | --- | --- | --- |
| 采样 | 瞬时值 | 看调制包络、追刷新率 | 帧间跳变明显 |
| 正峰 | 最大值 | 找毛刺、瞬态、跳频 | 噪声尖峰被读高 2–3 dB |
| 负峰 | 最小值 | 看噪声底、陷波深度 | 弱信号被压低 |
| RMS | 均方根 | 功率测量、占空比 | 峰值读数低于正峰 |
| 平均 | 算术平均 | 截图与汇报 | 瞬态被抹掉 |

### 17.4 标记与测量

| 能力 | 说明 | 触发 |
| --- | --- | --- |
| M1–M4 常规标记 | 频率 + 功率，可拖可改 | 长按频谱放置 |
| Δ 相对标记 | 相对参考标记的频率差与幅度差 | 选中标记切 Δ |
| 噪声底 | 取中位数画虚线并标数值 | 默认常显 |
| 信道功率 | 两标记之间功率积分 | 拖出区间 |
| 占用带宽 OBW | 含 99% 能量的宽度 | 一键测量 |
| 峰值表 | 前 8 个峰，按突出度过滤，可点跳转 | 常驻检视栏 |
| SNR | 峰值减噪声底 | 随峰值表 |

峰值搜索的突出度取左右谷底中较高者，避免宽带信号肩上的小鼓包被当成独立载波。

### 17.5 性能护栏

顺序固定：先降平均次数 → 再降瀑布 fps → 最后才降 FFT 点数。因为点数一变，RBW 与用户读数都会变，不能悄悄改。

实现：`core/src/main/kotlin/com/sdrpro/model/Spectrum.kt`（`SpectrumSettings` / `PeakSearch` / `TraceMath`）。

---

## 18. 频段搜索

### 18.1 两种扫描

| 方式 | 原理 | 适合 | 代价 | 界面表现 |
| --- | --- | --- | --- | --- |
| 逐信道 | 按步进跳，每格停留 dwell 测电平 | 已知信道间隔：空管 8.33/25、海事 25、CB 10、对讲 12.5 | 慢；切换有建立时间 | 游标自走，命中闪一下并进列表 |
| 全带找峰 | 一次采整段做峰值搜索 | 未知信号、找干扰、看占用 | 需设备带宽覆盖整段；弱信号可能被强信号压住 | 频谱一次画完，命中打标签列表 |

### 18.2 参数

| 参数 | 默认 | 范围 | 说明 |
| --- | --- | --- | --- |
| 起始 / 终止 | 按预设 | 设备范围内 | 支持 118M / 136.975M 写法 |
| 步进 | 25 kHz | 1 kHz – 1 MHz | 逐信道模式必填 |
| 驻留 dwell | 120 ms | 20 – 2000 ms | 太短漏语音，太长扫得慢 |
| 静噪门限 | −80 dBm | −120 – −20 dBm | 高于门限算命中 |
| 命中动作 | 记录 | 记录 / 停下播放 / 记录并继续 | 现场监听选停下播放 |
| 循环 | 开 | 开 / 单次 | 单次适合占用统计 |

### 18.3 内置预设

空管 VHF 118.000–136.975 @8.33k、空管 UHF 225–400 @25k、409 公众 409.750–410.000 @12.5k、PMR446 446.006–446.194 @12.5k、433 ISM 433.050–434.790 @25k、CB 26.965–27.405 @10k、海事 156.050–162.025 @25k、业余 2m 145.000–145.800 @12.5k、业余 70cm 430–440 @12.5k、寻呼 138–174 @12.5k、铁路 450–470 @12.5k、FM 广播 87.5–108 全带找峰、2.4G 2400–2483.5 全带找峰。

### 18.4 交互要求

- 门限必须可见：当前信道电平与门限并排显示，频谱上同步画门限虚线。
- 命中结果按频率排序，可导出 CSV，可一键全部加入会话。
- 扫描期间调谐请求排队不丢弃；点停止 100 ms 内响应。
- 全带找峰下一次 FFT 就出结果，不等整段采完。

实现：`core/src/main/kotlin/com/sdrpro/model/BandScan.kt`（`ScanPlan` / `ScanRun` / `ScanPresets`）。

---

## 19. 横屏与多形态布局

### 19.1 三种形态

| 形态 | 结构 | 频谱:瀑布 | 导航位置 | 解码面板 |
| --- | --- | --- | --- | --- |
| 竖屏手机 | 上下五段 | 1 : 1 | 底部悬浮胶囊 | 抽屉 0 / 45% / 90% |
| 横屏手机 | 中间频谱瀑布 + 右 150 dp 检视栏 + 底部 46 dp 悬浮 dock | 1 : 1.1 | 底部 iOS 悬浮胶囊 | 右侧常驻，不遮瀑布 |
| 平板 / 折叠 | 主区 + 320 dp 详情栏 + 底部 56 dp 悬浮 dock | 1 : 1.2 | 底部悬浮胶囊 | 右侧详情 + 底部记录 |

### 19.2 横屏要重排的六件事

1. 频率大字从顶部移到主区左上，字号 30 → 22。
2. 底栏不改成侧边 rail，而是压成 46 dp 高的 iOS 悬浮 dock，图标横排 4–5 个；保留拇指可达性，也不切断瀑布。
3. 参数抽屉改为右侧常驻检视栏（FFT / RBW / 检波 / 平均 / 底噪 / 峰值 / SNR / OBW / 解码状态）。
4. 瀑布权重上调到 1.1，用更多历史行数换一点频谱高度。
5. 频率旁直接放 ◀ ▶ 与小键盘，横屏不再打开独立调谐页；键盘以侧边浮层出现，主频谱仍完整可见。
6. REC 常驻主区频率条，和桌面 SDR++ 一样无需进入菜单；录制状态、计时与剩余空间直接回写到按钮。

横屏的信息密度参考 SDR++ 工作台：中间频谱与瀑布、右侧参数/解码检视栏、底部 iOS 悬浮 dock，顶部保留频率、步进、输入和录制。触控目标按手机放大，不照搬桌面端的小按钮。

### 19.3 旋转时的状态保持

旋转只触发重新布局，不重建频谱、不重连设备、不丢瀑布历史；DSP 管线与环形缓冲继续跑，重算的只有 canvas 尺寸与 DPR。

### 19.4 自适应字号与布局

| 形态 | 字号 | 底栏 / 面板 | 约束 |
| --- | --- | --- | --- |
| 手机竖屏 360–430 dp | 频率 22–24 sp；正文 12–14 sp；辅助 9–11 sp | 64 dp 悬浮底栏；抽屉 0 / 45% / 90% | 触控目标不小于 44 dp，标签不截断 |
| 手机横屏 640–930 dp | 频率 18–20 sp；正文 11–13 sp；辅助 8–10 sp | 46 dp 底部 dock；右侧检视栏 150–180 dp | 短边决定字号，横屏不放大成平板字号 |
| 平板 / 折叠展开 | 频率 24–28 sp；正文 13–15 sp | 56 dp 底栏；右侧详情栏 280–320 dp | 多出的宽度给地图与参数，不拉长行宽 |
| 系统字体 85%–130% | 跟随系统字体缩放 | 底栏高度随字体略增，按钮只换行不裁切 | 极限缩放时关闭装饰性小字，保留频率与 PTT |

自适应不是把整个界面等比缩小：频率与 PTT 永远优先；空间不足时依次收起辅助标签、降低检视栏宽度、缩短底栏文字，最后才减小主字号。横屏、竖屏与折叠切换只重排布局，不重建 DSP。

实现：`core/src/main/kotlin/com/sdrpro/model/Layout.kt`（`Layouts.forSize` 返回 `LayoutSpec`）。

---

## 20. 解码矩阵：从频谱直接进入结果

解码不是底栏里的一个孤立工具，而是工作台上的“结果层”。用户选中解码器后，系统负责给出合法频率、带宽与采样率；用户只需要确认频道，或者继续手动改频率。**自动匹配不等于偷偷改频率**：任何会改变当前调谐的请求都必须先预览，再一键应用。

### 20.1 首批解码器

| 解码器 | 典型频率 | 最小带宽 | RTL-SDR | Pluto | 主要输出 |
| --- | --- | --- | --- | --- | --- |
| DTMB 国标电视 | UHF 470–862 MHz | 8 MHz | 不支持（稳定采样率不足） | P0 | 视频、音频、节目表、码流 |
| DVB-T / T2 | VHF / UHF | 6 / 7 / 8 MHz | 不支持 | P0 | 视频、音频、节目表 |
| ATSC | VHF / UHF | 6 MHz | 不支持 | P1 | 视频、音频、节目表 |
| 模拟电视 | VHF / UHF | 6 / 7 / 8 MHz | 不支持 | P1 | 视频、伴音 |
| ADS-B 1090ES | 1090 MHz | 2.4 MHz | P0 | P0 | 飞机航图、航班表 |
| UAT 978 | 978 MHz | 2 MHz | P0 | P0 | 航图、气象与状态 |
| ACARS | 129–137 MHz | 25 kHz | P0 | P0 | 报文流 |
| AIS | 161.975 / 162.025 MHz | 25 kHz | P0 | P0 | 船舶海图、船位表 |
| NAVTEX | 518 / 490 kHz | 500 Hz | P1 | P0 | 海事电文 |
| SSTV | 短波与 2 m 常用频点 | 3 kHz 音频 | P0 | P0 | 图像、解码进度 |
| APT / 气象卫星 | 137 MHz 附近 | 50 kHz | P0 | P0 | 卫星云图 |
| Wi-Fi 管理帧 | 2.4 / 5 GHz | 20 MHz 起 | 仅检测，不做完整解码 | P1 | 网络、信道、管理帧 |
| 蓝牙 / BLE | 2402–2480 MHz | BLE 2 MHz；经典蓝牙按信道 | BLE 可做广播帧，经典蓝牙受限 | P1 | 设备、广播、链路事件 |
| GSM | 850 / 900 / 1800 / 1900 MHz | 200 kHz | P1 | P0 | 小区信息、同步与测量 |
| LTE 小区搜索 | 常见 FDD / TDD 频段 | 1.4–20 MHz | 仅有限带宽与测量 | P0 | PCI、频点、带宽、RSRP / SNR |

表中“支持”表示计划实现并允许用户启动，不表示所有协议都能完整还原载荷。Wi-Fi、蓝牙和蜂窝尤其如此：受加密、跳频、带宽与设备前端限制，产品文案必须区分“发现 / 测量 / 解码 / 完整协议解析”，不能把能量检测写成解码成功。RTL-SDR 的接收链路和增益控制全部保留，但需要大于其稳定采样率的解码器会在启动前明确说明原因，并推荐切换 Pluto。

### 20.2 自动匹配频率

每个解码器都带一个 `DecoderProfile`，最少包含：适用频段、候选频点、频道间隔、最小与推荐带宽、推荐采样率、解调前置、设备能力要求和输出类型。选择解码器后按以下顺序匹配：

1. **当前 VFO 优先**：当前频率落在该解码器的任一候选窗口内，且设备能提供所需带宽，则直接使用，不打断接收。
2. **最近成功记录**：从本机历史中按当前设备、地区和模式挑选最近成功过的频点。
3. **内置频道表**：例如 DTMB UHF 频道、ADS-B 1090、AIS 双信道、Wi-Fi 1 / 6 / 11、LTE 常用频段。
4. **一键确认**：面板显示“建议 666.000 MHz · 8 MHz · Pluto”，用户点“切换并开始”才执行；设置里可开启“记住自动应用”，但仍显示可撤销提示。

应用参数必须作为一个事务提交：先检查设备范围与采样率，再切换采样率、中心频率、增益、解调和解码器，失败则恢复原状态。用户随时可以直接改中心频率；手动输入只做范围校验和邻近频道提示，不强行吸附。多信道业务（DTMB 频道、Wi-Fi 信道、LTE 频段）使用带频率列表的选择器，而不是让用户猜一个中心频率。

### 20.3 解码输出形态

统一记录模型只规定“时间、频率、设备、来源、类型、置信度、原始数据、展示数据”，具体结果按类型进入不同视图：

| 结果类型 | 默认视图 | 可保留内容 | 导出 |
| --- | --- | --- | --- |
| 航迹 / 船位 | 地图 + 表格 | 呼号或 MMSI、位置、速度、航向、时间 | GeoJSON、CSV |
| 电视 / 模拟视频 | 视频播放器 | 频道、节目表、音频、截帧 | 录制片段、截图 |
| SSTV / APT | 图像查看器 | 行进度、同步质量、原图 | PNG、原始音频 |
| 报文 | 时间线 | 地址、内容、校验状态 | 文本、CSV、SigMF 元数据 |
| Wi-Fi / 蓝牙 | 设备与事件表 | 地址、信道、RSSI、帧类型 | PCAP（可用时） |
| 蜂窝 | 小区表 | 频点、PCI、带宽、RSRP / SNR | CSV、JSON |

所有解码器共用环形缓冲、时间戳和背压策略。视频与图像解码不能阻塞 FFT；主频谱始终保有最高调度优先级。解码器异常只停自己，不拖垮接收链路，并在状态条显示“失锁 / 重试 / 不支持 / 权限不足”。

### 20.4 首发边界

- **P0**：ADS-B、AIS、ACARS、SSTV、APT、DTMB（Pluto）、FM / NFM / AM / SSB 解调与录音。
- **P1**：DVB-T、模拟电视、NAVTEX、BLE、Wi-Fi 管理帧、LTE 小区搜索。
- **P2**：ATSC、经典蓝牙链路分析、GSM 与更多蜂窝制式、完整 PCAP 输出。

首发验收不按“界面里出现了多少按钮”计算，而按每条链路的闭环计算：自动匹配、设备能力判断、解调锁定、结果展示、导出、失败提示六项全部通过才算完成。

---

## 21. 菜单体系：底栏导航与页面菜单分工

### 21.1 两层结构

- **底栏回答“去哪”**：频谱 / 模式 / 解码 / 设置，位置稳定，不随模式变化。
- **右上角胶囊回答“这一页怎么看”**：在频谱页展开视图、模式、叠加层、工具和布局。它是锚定在右上角的液态玻璃浮层，不改变当前页面。

菜单打开时仍保留当前频率与瀑布可见；点击外部、下滑或返回键关闭。横屏时浮层改为右侧固定宽度的检视面板，不与底部手势冲突。

### 21.2 五个分区

| 分区 | 内容 | 关键约束 |
| --- | --- | --- |
| 视图 | 双窗、全频谱、全瀑布、零跨度、解码分屏 | 切换只重排画布，不重建 DSP |
| 模式 | 最近 6 个、收藏、按分组浏览、搜索全部 412 个模式 | 选中后保留当前频率，除非用户确认应用预设频率 |
| 叠加层 | 航图、海图、网格、标记、门限、基站、图像 | 多叠加层有数量与 GPU 预算 |
| 工具 | 搜索、录制、标记、导出、校准 | 当前设备不支持的项隐藏或解释原因 |
| 布局 | 竖屏 / 横屏、面板比例、字号、液态玻璃开关 | 旋转时保持频率、VFO 与瀑布历史 |

### 21.3 五种视图预设

1. **双窗**：频谱 42%、瀑布 58%，日常默认。
2. **全频谱**：隐藏瀑布，适合测量与找峰。
3. **全瀑布**：频谱压缩为顶部读数，适合长时间观察占用。
4. **零跨度**：中心频率固定，只显示时间波形与解调质量，适合 CW、FSK 和校准。
5. **解码分屏**：上方保留频谱，下方给航图、图像、报文或电视，比例可拖动。

### 21.4 手势与可达性

底栏上滑展开模式轨道，左右滑动在四个入口间切换；频谱内双指缩放、单指平移，长按打标记。菜单中的每一项都同时提供图标和文字，触控目标不小于 44 dp。液态玻璃可以关闭，关闭后保留层级与对比度，不依赖模糊表达选中状态。

---

## 22. 设置中心

“设备”页升级为设置中心。它不再只是设备卡片，而是所有连接、外观、诊断和版本信息的唯一入口；设备相关字段仍由 `DeviceCaps` 驱动，RTL-SDR 与 Pluto 不共用一套假装通用的表单。

### 22.1 五个固定分组

| 分组 | 内容 | 说明 |
| --- | --- | --- |
| 连接 | 当前设备、扫描新设备、已保存设备、自动重连、断开连接 | 显示 USB / 网络、设备型号和连接状态；Pluto 可保存 URI |
| 设备信息 | 频率范围、采样率、增益模式与档位、PPM、Bias-T、Offset 调谐、直接采样、AGC、发射衰减 | 只显示当前设备真实能力；RTL-SDR 明确写“仅接收” |
| 外观 | 跟随系统 / 白天 / 夜间、液态玻璃、瀑布色阶、界面密度、字号 | 分段开关即时生效并持久化 |
| 诊断 | USB 吞吐、丢样、ADC 饱和、温度、FFT 耗时、解码状态、日志级别 | 日志可暂停、搜索、清空和脱敏导出 |
| 关于 | 版本、构建号、GPL v3、第三方声明、开源地址、问题反馈 | 开源地址固定指向 `https://github.com/chang2005/SDRPRro` |

### 22.2 RTL-SDR 控制覆盖

接收侧尽量覆盖 librtlsdr 能提供的控制：设备索引与序列号、采样率、中心频率、频率校正 PPM、RTL AGC、Tuner AGC、手动增益的离散档位、Offset / Direct Sampling、Bias-T、测试模式与 EEPROM 信息的只读展示。增益使用档位选择器并标明每档 dB 值，不用一条看似连续的滑条伪装硬件能力。任何写操作失败都显示原始错误与可执行建议。

### 22.3 Pluto 控制覆盖

连接 URI 与扫描、采样率、中心频率、接收增益、接收带宽、频率校正、发射衰减、双工与收发状态、设备温度。发射设置只在 `canTx=true` 且用户通过合规确认后可见；切换设备时发射状态必须回到安全值。

### 22.4 诊断与隐私

诊断页默认只在本机保留最近 500 条环形日志，字段包括时间、模块、级别和消息。导出前自动去掉设备序列号、IP、MAC、精确位置和文件路径中的用户名，并生成一份设备能力快照。日志里不记录音频内容与解码载荷正文。

### 22.5 状态持久化

外观、最近设备、增益、采样率、收藏模式、视图比例和日志级别分别保存；调谐频率与录音状态只在会话中恢复，避免应用重开后意外开始发射或录制。设置项修改采用“立即生效、失败回滚”，并在底部给出一次可撤销提示。

---

## 23. 设计验收清单

- 底栏四项固定为频谱 / 模式 / 解码 / 设置；旧“设备”入口不再出现。
- 频谱页右上角可以打开五分区菜单，切换五种视图不重建 DSP。
- 选择任一解码器都会给出候选频率、所需带宽和设备可用性；确认后频率仍可手动修改。
- DTMB、电视、ADS-B、AIS、SSTV、APT、Wi-Fi、蓝牙、蜂窝都在解码矩阵中，能力限制写清楚。
- 白天 / 夜间 / 跟随系统切换即时生效；液态玻璃可关闭；RTL-SDR 无发射入口。
- 设置中心完整包含连接、设备信息、外观、诊断、关于和开源地址。
- 频率旁固定 ◀ ▶ 与小键盘，输入层覆盖在当前首页上；不存在独立调谐页，返回键只收起键盘。
- 首页 HUD 常驻 REC 键，单击录制/停止，长按设置，不依赖独立录制页。
- 横屏采用频谱瀑布主区 + 右侧检视栏 + 底部 iOS 悬浮 dock，频率条内嵌步进、输入与 REC。
- 竖屏、横屏、平板布局保持同一会话，旋转不重连、不丢瀑布历史。
- 飞机与船舶使用俯视剪影而不是箭头；实线历史轨迹、虚线预测路径、95% 不确定椭圆和开源地图署名都可见。
- 解码页明确列出可复用的 Mayhem 模块、GPL 署名和移植边界，不把“计划复用”写成“已经接入”。
- 发射页可在图片与音频之间切换，显示编码 / 波形预览；只有可发射设备显示入口。
- 页面在 360–430 dp 竖屏、640–930 dp 横屏与平板下无横向溢出，系统字体 130% 仍可操作频率、REC 与 PTT。

---

## 24. 解码资产复用（Mayhem Mobile）

Mayhem Mobile 的协议层已经在安卓端实验验证，SDR Pro 直接复用协议实现，不再重复造轮子。复用范围与边界如下。

| 模块 | 源码文件 | 输入 | SDR Pro 输出 |
| --- | --- | --- | --- |
| ADS-B | `core/AdsbDecoder.kt` | 1090 MHz RAW IQ，2.0 Msps | 飞机位置、高度、地速、航向、呼号、历史航迹 |
| AIS | `core/apps/AisDecoder.kt` | 161.975 / 162.025 MHz NFM 判别输出 | MMSI、船名、船型、位置、SOG、COG、航行状态 |
| ACARS | `core/apps/AcarsDecoder.kt` | 航空 VHF 音频 / FSK | 航班报文、注册号、位置、目的地与时间 |
| VDL2 | `core/apps/Vdl2Decoder.kt` | 航空数据链 IQ | 飞机地址、地面站、报文与位置 |
| POCSAG / FLEX | `core/apps/PocsagDecoder.kt`、`FlexDecoder.kt` | 寻呼频点 NFM 判别输出 | 地址、消息文本、页码与时间 |
| APRS | `core/apps/AprsDecoder.kt` | 144.390 MHz AFSK | 呼号、位置、天气、状态与地图点 |
| BLE / ERT / Mesh | `BtleDecoder.kt`、`ErtDecoder.kt`、`MeshDecoder.kt` | 2.4 GHz / 表计 / Mesh 信道 | 设备事件、表计读数、Mesh 节点 |

### 24.1 移植方式

1. 保留每个解码器的协议解析、位同步、CRC、字段表和单元测试。
2. 去掉与 Mayhem `SdrEngine`、Compose 页面和 `PacketLog` 的界面耦合，统一包成 `IqProcessor`。
3. 输入由 SDR Pro 的 DSP / 调谐层提供；输出统一为 `DecodeRecord`，供地图、列表、通知和导出复用。
4. 实时 IQ、SigMF 回放、真实抓包三类回归都通过后，才在 UI 中标记“可用”。
5. 代码与衍生作品继续使用 GPL-3.0，保留原作者署名、许可证与 NOTICE。

### 24.2 统一接口

```kotlin
interface IqProcessor {
    val id: String
    fun configure(config: DecoderConfig)
    fun process(iq: FloatArray, sampleRate: Int)
    fun flush()
}
```

解码器只认识 IQ 与配置，不认识 Activity、地图或数据库；地图和列表订阅 `DecodeRecord`。这样同一解码器可以同时服务实时接收、文件回放和自动化测试。

---

## 25. 开源地图与目标显示

### 25.1 地图技术栈

| 用途 | 方案 | Key | 说明 |
| --- | --- | --- | --- |
| 在线矢量底图 | MapLibre GL JS + OpenFreeMap | 不需要 | OpenStreetMap 数据，支持 Liberty / Bright / Dark 样式 |
| 离线地图包 | PMTiles + Protomaps | 不需要 | 按省 / 国家下载，一个文件离线使用，也可导出 MBTiles |
| OSM 标准栅格 | OpenStreetMap tile server | 不需要 | 仅作低流量回退，遵守 tile usage policy，不批量抓取 |
| 版权署名 | `© OpenStreetMap contributors` | — | 在线与离线地图都保留可点击署名 |

应用以 WebView + MUI 为主时使用 MapLibre GL JS；如果地图性能成为瓶颈，再把地图容器换成 MapLibre Native Android，数据层与图层协议不变。

参考入口：MapLibre GL JS `https://maplibre.org/maplibre-gl-js/docs/`；OpenFreeMap `https://openfreemap.org/`；PMTiles `https://docs.protomaps.com/pmtiles/`；Protomaps Basemaps `https://docs.protomaps.com/basemaps/`；OSM tile usage policy `https://operations.osmfoundation.org/policies/tiles/`。

### 25.2 飞机与船舶图标

- 飞机使用原创俯视客机剪影，按航向旋转；选中目标放大 1.3×。不复制 Flightradar24 的品牌素材。
- 船舶使用原创俯视船体剪影，按 COG 旋转；锚泊目标显示小圆环，AIS-SART / MOB 使用红橙语义色。
- 飞机按高度着色（低空青、中空蓝、高空紫）；船舶按船型或航行状态着色。颜色之外同时提供标签，避免只靠颜色区分。
- 实线是历史轨迹，琥珀虚线是预测路径，半透明“幽灵”图标是预测位置；预测不伪装成最新实测。
- 地图保留测距环、经纬网、地面站、离线区域包和图层开关；默认最多叠加 3 个重图层。

### 25.3 地图交互

点击图标选中并弹出底部卡片，再次点“跟随”才锁定中心；拖动地图立即解除跟随。选中目标可查看呼号 / MMSI、高度 / 船型、地速 / SOG、航向、信号质量、最后更新时间和轨迹。支持 CSV、GeoJSON、KML、GPX 导出，以及按呼号、ICAO、MMSI、紧急代码或距离设置本地提醒。

---

## 26. 航迹预测与不确定度

OnAir 的 `position-estimation` 方案可作为飞机预测的实现参考：它不是简单把最后一个点按速度延长，而是用交互多模型（IMM）滤波。

### 26.1 预测模型

- 水平状态使用位置、速度与转弯率；CV（匀速）、CT（协调转弯）、MAN（机动）三个模型按似然混合。
- 高度与垂直速度单独用两状态 IMM：平飞模型和爬升 / 下降模型。
- 测量可以来自位置、地速 / 航向、坡度、高度与垂直速度；不同数据源有不同位置噪声与时间延迟。
- 对长时间没有新位置的 ACARS / VDL2 / HFDL 目标，按最后速度与航向推算，并让不确定度随间隔增长。
- 如果报文给出目的地 / ETA，可把大圆航线作为弱先验；不能把航线先验当成真实飞行计划。

### 26.2 界面表达

预测位置画成半透明幽灵图标 + 虚线圆，默认显示“距上次位置 3 分钟，±4 NM”；可选 95% 不确定椭圆。预测只对当前时刻生效，时间回放时不能把未来数据画到过去。对稀疏报告的盘旋、等待航线要明确提示无法可靠预测。

### 26.3 船舶预测

船舶以 AIS 的 SOG / COG 做短时外推，显示 CPA（最近接近距离 / 时间）与不确定范围；锚泊或低速目标不做长距离直线预测。预测结果和实测位置用不同视觉层级，避免用户误判。

---

## 27. 图片与音频发射

### 27.1 图片链路

选择 JPG / PNG → 缩略图与尺寸预览 → 选择 SSTV（Martin / Scottie / Robot 等）或 ATV → 自动缩放、色彩空间转换与编码时长估算 → 频段 / 带宽 / 功率预检 → 长按 PTT 发射。页面显示编码进度、已发时长、剩余时间和实时功率。

### 27.2 音频链路

选择 WAV / FLAC / Ogg / Opus → 显示波形、时长、峰值和声道 → 选择 SSB / AM / FM / NFM → 预加重、带宽与峰值检查 → 长按 PTT 播放。循环次数、静音尾音、最长发射时长可配置；松手或超时立即停止。

### 27.3 合规与回退

- 只有 `canTx=true` 的设备出现发射入口；RTL-SDR 永远没有发射 tab。
- 发射前检查频率白名单、功率档位、驻波、最长时长和冷却间隔。
- 默认关闭发射，必须在设置中显式开启并确认当地法规；发射日志保存时间、频率、功率、时长和文件摘要。
- Pluto 可用低衰减环回自测：先让自身接收链路验证 SSTV 图像或音频可解，再决定是否接天线。
- 图片 / 音频源失败时保留预览与错误，不自动重复发射。

---

## 28. 额外建议与优先级

| 功能 | 价值 | 优先级 |
| --- | --- | --- |
| 目标关注列表与本地提醒 | 呼号、ICAO、MMSI、紧急代码出现时提醒，现场不必盯屏 | P0 |
| CPA / 最近接近 | 船舶避碰与航空跟踪的实用指标，必须带预测不确定度 | P1 |
| 离线区域包 | PMTiles 按省 / 国家下载，无网现场仍可用地图 | P0 |
| 时间机器 | SigMF 录制、解码记录与地图轨迹绑定同一条时间轴 | P1 |
| 天线与场地档案 | 保存天线、增益、馈线损耗、架设高度和位置 | P1 |
| 解码器插件与回归集 | 统一 `IqProcessor` 与 SigMF 测试包，社区可扩展 | P1 |
| 电池与热管理 | 自动降低瀑布帧率、轨迹密度和并发解码器 | P1 |
| 频谱书签 | 频率、模式、增益、天线与备注一键恢复 | P2 |
| 本地多语言与术语表 | 中文优先，专业缩写保留英文并给中文提示 | P2 |

这些功能都不应破坏三条底线：频谱始终是主界面；发射必须经过门禁；地图与预测必须标明数据来源、时间和不确定度。
