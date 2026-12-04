# Bypass 抢票 · Android 版（Kotlin）

对 `Bypass.exe`（分流抢票 1.1.9.9）做功能复刻的 Android 工程。
原程序是 **.NET WinForms + DNGuard HVM** 保护的（详见 [`../REPORT.md`](../REPORT.md)），
静态拿不到可读 C#，所以这里不是"编译转换"，而是按它的功能结构重写：
**WebView 登录 + 12306 余票查询 + 后台轮询提醒 + 可选 SOCKS5 分流**。

> 工程只含源码，未包含任何构建产物；用 Android Studio 直接打开即可。

---

## 1. 目录结构

```
android/
├─ settings.gradle.kts
├─ build.gradle.kts                # AGP 8.5.2 + Kotlin 1.9.24
├─ gradle.properties
├─ app/
│  ├─ build.gradle.kts             # compileSdk 34 / minSdk 24 / Compose
│  ├─ proguard-rules.pro
│  └─ src/main/
│     ├─ AndroidManifest.xml
│     ├─ res/values/{strings,themes}.xml
│     └─ java/cn/bypass/ticket/
│        ├─ App.kt                 # 通知渠道 + 代理配置注入
│        ├─ MainActivity.kt        # 三个页面切换
│        ├─ net/Http.kt            # OkHttp + WebView 共享 Cookie + 代理
│        ├─ data/Models.kt         # Station / TrainRow
│        ├─ data/Settings.kt       # 代理、间隔、席别等本地配置
│        ├─ data/StationRepository.kt  # 车站电报码表（12306 station_name.js）
│        ├─ data/TicketApi.kt      # 余票查询 + 结果解析
│        ├─ service/GrabService.kt # 前台服务轮询 + 有票通知
│        └─ ui/LoginScreen.kt      # WebView 登录
│           ui/QueryScreen.kt      # 查询 / 列表 / 开始监控
│           ui/SettingsScreen.kt   # 代理与参数
└─ README.md
```

## 2. 构建

**Android Studio（推荐）**

1. `File → Open` 选 `android/` 目录（不是仓库根目录）；
2. 首次同步会自动生成 Gradle Wrapper 并下载依赖；
3. 直接 `Run 'app'`，或 `Build → Generate Signed Bundle / APK` 出安装包。

**命令行**

```bash
cd android
# 本机没有 wrapper 时先生成（需要已安装 Gradle 8.x）
gradle wrapper --gradle-version 8.7

./gradlew :app:assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

环境要求：JDK 17、Android SDK Platform 34、Build-Tools 34.x。

## 3. 已实现

| 功能 | 实现方式 |
|---|---|
| 登录 | `WebView` 打开 `https://kyfw.12306.cn/otn/resources/login.html`，滑块/扫码/账密都能过；登录后 cookie 由 `CookieManager` 与 OkHttp 共享 |
| 车站解析 | 拉 `station_name.js`，支持中文名 / 电报码 / 全拼 / 简拼解析（如 `北京南` / `VNP` / `beijingnan` / `bjn`） |
| 余票查询 | `/otn/leftTicket/query*`，多个灰度路径自动回退 |
| 结果解析 | 竖线分隔字段按固定下标解析车次、时刻、历时、各席别余票 |
| 后台监控 | 前台服务按间隔轮询，命中即发高优先级通知（带车次与席别摘要） |
| 分流代理 | 可选 SOCKS5 / HTTP 代理，走标准 `Proxy` + `Proxy-Authorization` |
| 配置持久化 | SharedPreferences（代理、间隔、席别、上次车站） |
| **下单链路** | OrderApi：checkUser → submitOrderRequest → initDc → getPassengerDTOs → checkOrderInfo → getQueueCount → confirmSingleForQueue → queryOrderWaitTime → resultOrderForDcQueue；OrderScreen 逐步打日志，遇验证码回登录页人工过滑块 |

## 4. 关键接口

### 4.1 车站表

```
GET https://kyfw.12306.cn/otn/resources/js/framework/station_name.js
→ var station_names ='@bjb|北京北|VAP|beijingbei|bjb|0|0357|北京|...';
字段：0=简拼 1=中文名 2=电报码 3=全拼 4=首字母
```

### 4.2 余票查询

```
GET https://kyfw.12306.cn/otn/leftTicket/query
    ?leftTicketDTO.train_date=2026-01-01
    &leftTicketDTO.from_station=VNP
    &leftTicketDTO.to_station=AOH
    &purpose_codes=ADULT

Headers:
  Referer: https://kyfw.12306.cn/otn/leftTicket/init
  X-Requested-With: XMLHttpRequest
```

响应：`data.result[]` 每项是 `|` 分隔字符串，`data.map{}` 是 电报码→中文站名。

**字段下标**（`TicketApi.SEAT_SLOTS` 可改）：

| 下标 | 含义 | 下标 | 含义 |
|---|---|---|---|
| 0 | secretStr（下单用，未登录为空） | 21 | 高级软卧 |
| 2 | train_no | 22 | 其他 |
| 3 | 车次（G1） | 23 | 软卧 |
| 6 | 出发站电报码 | 24 | 软座 |
| 7 | 到达站电报码 | 25 | 特等座 |
| 8 | 发车时间 | 26 | 无座 |
| 9 | 到达时间 | 27 | 动卧 |
| 10 | 历时 | 28 | 硬卧 |
| | | 29 | 硬座 |
| | | 30 | 二等座 |
| | | 31 | 一等座 |
| | | 32 | 商务座 |

> 12306 改版时席别下标会平移，解析不对就调这张表；`TrainRow.seats` 是 `席别名 → 余票串`，值可能是 `有`、数字、`*`、`无`。

### 4.3 下单链路（已实现：`data/OrderApi.kt` + `ui/OrderScreen.kt`）

```
GET  /otn/leftTicket/init                      # 拿站点/初始化
POST /otn/login/checkUser                      # 校验登录态
GET  /otn/confirmPassenger/initDc              # 拿 token / 乘车人列表
POST /otn/confirmPassenger/checkOrderInfo      # 校验订单（含 secretStr）
POST /otn/confirmPassenger/getQueueCount       # 排队人数
POST /otn/confirmPassenger/confirmSingleForQueue  # 确认下单
GET  /otn/confirmPassenger/queryOrderWaitTime  # 轮询排队结果
POST /otn/confirmPassenger/resultOrderForDcQueue  # 出票结果
```

扩展时把 `TrainRow.secretStr`、乘车人、席别编码（如 `O`=二等座、`M`=一等座、`9`=商务座）
按表单提交即可。注意这条链路必然涉及**滑块验证码**（`/otn/passcodeNew/*`），
所以设计成"前台人工确认"，没有做全自动。

## 5. 与 PC 版 Bypass 的差异

| 能力 | Bypass.exe | 本工程 |
|---|---|---|
| 登录 | WebView2 | WebView（等价） |
| 分流代理 | 内置 HttpToSocks5Proxy + 服务端票据 | 只支持标准 SOCKS5/HTTP，**票据换取协议未复刻**（藏在 DNGuard 里，需抓包才能补） |
| 余票查询 | ✔ | ✔ |
| 下单/抢票 | ✔ | ✘（只给接口清单，见 4.3） |
| 证书安装 | 会装 `Bypass.cn Root CA` | 不需要，除非你继续走它的 MITM 代理 |
| 通知 | 托盘气泡/声音 | 通知渠道 + 高优先级 |

## 6. 已知限制

1. **必须人工登录**：12306 登录带滑块，WebView 里点一下最快，别指望程序化过验证码；
2. **风控**：`RAIL_DEVICEID` / `RAIL_EXPIRATION` 由 12306 下发，换设备/清 cookie 会重新下发，
   高频轮询可能被临时限制，间隔建议 ≥5 秒；
3. **接口灰度**：查询路径会在 `query / queryG / queryZ / queryA / queryO` 间切换，代码已做顺序回退，
   若全部失败请更新路径列表；
4. **未做下单**：真要抢票，建议把监控结果配合官方 App 手动下单，或按 4.3 自行扩展；
5. **代理**：只支持标准代理，Bypass 自家节点需要它的票据接口（未逆向，属对方商业服务）。

## 7. 调试建议

- 查 cookie 是否带过来：`LoginScreen` 里"登录完成"按钮会检查 `JSESSIONID` / `tk=`；
- 想看原始响应：在 `TicketApi.query()` 里把 `body` 打日志，或接 Charles/mitmproxy（手机装证书）；
- 席别对不上：直接看 `result` 第一条按 `|` 切开的数组，从下标 20 往后逐个对照。

## 8. 许可

仅供个人学习与自用（自己的 12306 账号）。接口来自 12306 公开 Web 端，
请自行控制请求频率，别把账号跑进风控。

## 9. CI 与签名

`.github/workflows/android.yml`：

| 步骤 | 说明 |
|---|---|
| Unit tests | `gradle :app:testDebugUnitTest`，覆盖 `leftTicket` 解析、席别映射、乘客串拼装、车站表解析（5 个用例） |
| Lint | `gradle :app:lintDebug`，非阻塞（只看报告） |
| Generate release keystore | CI 里用 `keytool` 现生成临时 keystore（别名 `release`，口令 `android`） |
| Build | `assembleDebug` + `assembleRelease` 同时产出 |
| Upload | artifact `apk`（两个 APK）+ `test-report` |

本地构建时没有 `RELEASE_STORE_FILE` 环境变量 → release 自动回退成 debug 签名，保证能装；
要出正式签名包就设：

```bash
export RELEASE_STORE_FILE=/path/to/release.keystore
export RELEASE_STORE_PASSWORD=***
export RELEASE_KEY_ALIAS=release
export RELEASE_KEY_PASSWORD=***
./gradlew :app:assembleRelease
```

> CI 生成的 keystore 是临时的，每次构建签名都不同：只适合内部安装测试；
> 要长期升级覆盖安装，请自备 keystore 并放进 Secrets（`RELEASE_STORE_BASE64` + 解码步骤）。

## 10. 下单流程的实测注意点

1. `submitOrderRequest` 必须先于 `initDc`，否则 `initDc` 拿不到 `REPEAT_SUBMIT_TOKEN`；
2. `checkOrderInfo` 返回 `ifShowPassCode=Y` 或 messages 里带“验证码”时，必须人工过滑块，
   本工程会跳回登录页（同域 cookie 共享），过完再点提交；
3. `getQueueCount` 只是展示排队人数，真正决定成败的是 `confirmSingleForQueue` 的 `submitStatus`；
4. `queryOrderWaitTime` 返回 `waitTime<0` 表示失败，`orderId` 出现才算出票；
5. 席别编码见 `SeatCode`：O=二等座、M=一等座、9=商务座、1=硬座、3=硬卧、4=软卧、5=无座；
6. 一次提交多个乘车人时，`passengerTicketStr` 用 `_` 连接，`oldPassengerStr` 直接串接（尾缀 `1_`）。
