# 澜言 · LanYan

> 一个原生 Android AI 聊天客户端，界面按 [DeepSeek 官方开源 chat-demo](https://github.com/deepseek-ai/chat-demo) 定制，支持多模型、图片理解、会话级人设与 Agent 记忆。

<p align="center">
  <img src="docs/screenshots/home.jpg" width="300" alt="澜言首页" />
</p>

![Platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Version](https://img.shields.io/badge/version-1.24.1-blue)
![License](https://img.shields.io/badge/license-MIT-green)

---

## 📸 界面预览

| 记忆中心 | 设置 · 外观 | 关于 |
|---|---|---|
| <img src="docs/screenshots/memories.jpg" width="230" alt="记忆中心：长期记忆与会话摘要分层管理" /> | <img src="docs/screenshots/settings-appearance.jpg" width="230" alt="设置：头像、主题风格与聊天背景" /> | <img src="docs/screenshots/settings-about.jpg" width="230" alt="关于：版本信息、检查更新与高级选项" /> |

---

## ✨ 功能

- **流式对话**：OpenAI 兼容接口，支持 DeepSeek / OpenAI / 通义兼容 / 本地 Ollama，SSE 实时输出、随时停止
- **多模型**：最多配置 4 个模型，新对话首页显示当前模型卡片并可切换；对话开始后模型锁定，避免上下文串味
- **会话模型固定**：每个会话在创建的那一刻就绑定具体模型，首页切换模型只影响之后的新对话，老对话的模型不会再跟着变；早期版本没绑定模型的老会话会在启动时自动补上绑定
- **后台任务跟随会话模型**：自动摘要、标题、长期记忆整理和自动/手动生成大纲，都使用该会话绑定的那个模型配置，不会错用设置页当前选中的模型
- **模型品牌图标**：自动识别 DeepSeek、OpenAI、Claude、Gemini、Qwen（通义）、智谱 GLM、豆包、Kimi、文心、混元、Grok、MiniMax、Mistral、Llama、Ollama，首页大图标、顶栏和切换列表同步显示；不认识时用通用 AI 图标
- **思考型模型空正文兼容**：后台摘要/大纲不沿用思考强度；正文为空时自动把 `max_tokens` 加倍重试；测试连接改用流式请求并把输出额度从 16 提到 512
- **DeepSeek chat-demo 界面**：侧栏、顶栏、消息气泡与输入框按官方 chat-demo 重做；保留提示词、头像、大纲、长期记忆等全部入口与设置
- **长会话大纲**：对话超过 30 轮自动生成；24k 分块 3 路并发生成，失败分块跳过但不提前熔断。「较早内容的完整记录」随本轮问题一起注入，并明确要求模型在涉及历史时先查记录；刷新只整理新增的部分，不再每次重读整段对话；原文转录在页签里分页读取
- **历史提示词可编辑**：对话设置里同一个提示词框分成「人设」和「历史提示词」两段，两段都能直接改；历史提示词改过之后按你写的原样注入，不再被自动措辞覆盖（下次自动重新生成大纲时会被覆盖，保存时会提示）
- **稳定前缀，缓存命中率高**：系统提示词只放人设（整段对话都不变），摘要/大纲与长期记忆都挂到最后一条用户消息末尾 —— 摘要每 10~12 条消息就会重写一次，放在系统提示词里会让整段历史的前缀缓存全部失效（命中价约为未命中价的 1/50）；最近的原文始终完整保留，不再只剩 4 条
- **锚定窗口，缓存不再白丢**：每轮请求的原文窗口起点固定在摘要边界上、之后只增不减，请求前缀与上一轮逐字一致，DeepSeek 的前缀缓存才能持续命中；以前是滑动窗口，每轮丢掉最前面几条历史，前缀整体错位，缓存几乎全部落空（DeepSeek 官方文档把「客户端裁剪时删掉最前面的历史」列为缓存未命中的首要原因）
- **Token 与缓存命中率可见**：每条助手消息下方显示本轮输入/输出 token；DeepSeek 官方端点还会显示缓存命中数与命中率，一眼看出这次贵是因为缓存没命中还是请求变长了
- **长会话性能**：界面只加载最近 60 条消息，更早的按页追加（关键集分页，不使用 OFFSET）；全量读取在事务里分页物化，单行体积有上限（正文 4 万字符、思考过程 1.2 万、摘要 8000），避免结果集超出 CursorWindow 时在并发写入下崩溃
- **老设备友好**：启动时的存量修复串行并延后到首帧之后，不再和界面抢 IO；存档用的原文转录不再每次重读长文本附件；消息列表按 id 索引查会话，不再逐条线性扫
- **切换对话不闪主页**：切换会话时显示加载态而不是主页，第一批消息到了再呈现；消息流按会话 id 校验，快速连点也不会把旧会话的消息写进新会话
- **流式输出更跟手**：界面推送合并到约 15 帧/秒，生成过程中先按纯文本渲染、结束后再切 Markdown，避免「先卡住再一起吐出来」
- **写入侧单行上限**：用户与助手消息正文都过 4 万字符上限（超出自动转附件，内容不丢）；思考过程 1.2 万、摘要 8000、注入提示词 9000。编辑长消息先写新附件成功再删旧数据，失败不会丢原文
- **摘要不再被图片卡死**：带图片/附件的消息不再让普通摘要永久停止推进；摘要计数与消息列表下标口径统一
- **附件预算最新优先**：旧的历史附件不能再把 8 万字符预算吃干、挤掉刚上传的附件；预算用完时保留文件名占位
- **思考参数跟随会话模型**：会话绑定哪个模型就用那个 profile 的思考强度/风格（之前会拿设置页当前激活的模型）；Anthropic thinking 预算自动压到 max_tokens 以内
- **编辑后的旧大纲降级措辞**：修改消息后、后台重建完成前，旧摘要/大纲会标明「可能已过期，仅供参考」，与最近消息冲突时以最近消息为准；重建成功后恢复权威措辞
- **更新包安全校验**：只允许 https + GitHub/githubusercontent 域名的下载链接（每一跳重定向都校验）；下载后检查 ZIP 魔数；安装前校验包名和签名证书与本机版本一致；没有 APK 资产的版本不再给出下载按钮
- **云备份隐私**：聊天数据库、附件、聊天图片、原文转录、崩溃日志排除出 Android 云备份（`allowBackup` 只保留设置）；设备间直传仍保留完整数据，API Key 始终不参与备份
- **流式响应更健壮**：兼容只发单个换行的 SSE 网关；流被提前掐断（没有 `[DONE]`/`finish_reason`）会明确报错而不是把半截回答当完整回复；用户点「停止生成」不再把消息标成错误
- **归档更完整**：导出/导入保留思考过程、思考耗时、完整转录和大纲上下文；导出改分页读取；导入在事务里写入，附件用随机文件名不再撞名，复制失败会提示；同名文件的 ZIP 条目不再重复
- **记忆更干净**：检索要求关键词有重叠才注入（不再每轮塞 5 条无关记忆并刷使用次数）；「我的名字是不是重点」这类句子不再被抓成姓名；维护任务按会话隔离，跨会话连发不再取消别会话的标题/摘要/记忆提取
- **其它**：附件阅读单文件 3MB 上限防 OOM；上传超时提到 120 秒
- **自动整理**：DeepSeek 分享导入、聊天归档导入后自动整理；修改消息时旧摘要/大纲保留到新内容生成成功
- **主题风格**：内置澜言与 DeepSeek 风格，默认使用官方 demo 配色与布局；支持自定义配色、圆角、侧边栏与设置页风格（功能在所有主题下保持一致）
- **配色来源与动态取色**：设置 → 外观 可选「自动 / 系统取色 / 应用内取色 / 固定配色」；应用内取色直接从聊天背景图（没有则读系统壁纸）提取代表色并用 OKLab 生成整套 Material 色调，专治部分 ROM 系统壁纸取色不生效的问题；系统取色走 Material You（Android 12+），圆角统一 Material 3 圆润造型；自定义主题里写死的配色不受影响，老版开关配置自动迁移
- **品牌 logo**：侧边栏顶部的「澜言」文字换成去蓝底的澜言标记（圆环 + 水波，与桌面图标同形），深浅主题都清晰
- **Android 17 风格设置页**：顶部大胶囊搜索栏（真实按功能名、关键词与当前状态过滤），首页是彩色圆角图标徽章 + 标题 + 当前状态副标题的分组圆角卡片；点进分类平滑切换子页，支持系统返回手势逐级退回，所有原有设置项保留
- **弹窗与过渡动画统一**：所有弹窗统一 28dp 大圆角 + 主题容器色，进出带缩放淡入淡出；侧边栏会话菜单展开/收起带缩放动画；Snackbar 改为深色不刺眼的圆角胶囊；下拉菜单圆角加大；页面切换带轻微滑动 + 淡入淡出
- **分段破折线进度条**：下载更新、重新生成大纲/摘要（含分段填充与准备阶段的接力流动）和自动整理大纲顶部横幅，统一改为 Android 16/17 风格的圆头短节进度条，节间留缝、不再是一整条实心线
- **LanYan Sans 字体**：内置基于开源 Noto Sans SC 裁剪常用汉字的三个字重（SIL OFL 1.1，许可证见 `app/src/main/assets/licenses/OFL-NotoSansSC.txt`），全局统一现代黑体与字距，生僻字自动回退系统字体
- **思考强度**：可为支持推理的模型设置默认 / 低 / 中 / 高，自动适配各家不同的参数格式
- **顶栏思考强度**：模型框旁边直接改档位，对话开始之后也能随时调，改完下一轮就生效，只影响这一条对话（同模型的其他对话不受影响）；模型不接收思考参数时控件置灰并说明原因
- **思考过程展示**：推理模型的思考内容以可折叠区块显示，点击展开 / 收起，并标注耗时
- **多模态**：一次最多发送 3 张图片，原图上传，点击可全屏查看（需支持视觉的模型）
- **文件附件**：一次最多附加 3 个文本类文件（源码、Markdown、CSV、JSON、日志等），内容自动提取并注入对话
- **Markdown 渲染**：表格、代码块（带复制按钮）、嵌套列表、可点击链接、删除线
- **会话级人设**：每个对话可单独设置 AI 头像、用户头像、系统提示词；也可以在新对话开始前预设
- **消息编辑**：点击消息显示复制 / 修改，修改后自动重新生成回复；长回复可一键回到底部
- **长期记忆开关**：输入框内可临时开关本机的长期记忆，不修改全局设置
- **聊天背景**：设置 → 外观 可选择一张图片作为聊天页背景，自动叠加半透明蒙层保证可读性
- **聊天记录导入导出**：单个对话可导出为 zip（含图片与附件）到系统下载目录，也可导入恢复为新会话
- **DeepSeek 分享导入**：粘贴 DeepSeek 分享链接，直接把那份对话转成澜言会话，**图片一并下载**；导入后立刻进入对话，历史整理在后台进行并显示实时进度（可跳过），整理期间发消息会等整理完成，避免第一轮只看到最近几条
- **整理不会卡死**：后台整理的每个阶段都有总时限（单次调用 3 分钟、分块整轮 10 分钟、合并 4 分钟），超时自动降级 —— 已完成的分块照常保留，合并超时就直接按要点拼接收尾；界面显示「已用多久」，随时可以跳过
- **群组模式（Beta）**：选取 2–4 个已有对话作为智能体，拉进同一个群聊依次发言
- **Agent 记忆**：短期上下文 + 长期用户记忆 + 会话摘要三层结构，自动提取偏好与事实，可手动管理
- **体验细节**：AI 生成首页开场问题（本地缓存省 Token）、自动会话标题、深浅色主题、启动动画、头像裁剪

## 📱 环境

| 项目 | 要求 |
|---|---|
| 最低系统 | Android 8.0（API 26） |
| 目标版本 | Android 15（API 35） |
| 编译工具 | JDK 17、Android SDK 35、Gradle 8.9（wrapper 已内置） |

## 🚀 下载与安装

[![Download APK](https://img.shields.io/badge/下载-LanYan--1.24.1.apk-2ea44f?logo=android&logoColor=white)](https://github.com/hailuo2456/LanYan/releases/latest)

点击上方按钮前往 [Releases](https://github.com/hailuo2456/LanYan/releases) 下载最新的 `LanYan-1.24.1.apk`，源码压缩包也在同一页面提供。

> 想体验旧版？见 [历史版本归档（1.0.0 – 1.4.0）](https://github.com/hailuo2456/LanYan/releases/tag/legacy-builds)（已废弃的液态玻璃 Beta 未收录）。

> 当前为调试签名版本，安装时系统可能提示"未知来源"，选择继续安装即可。

## 🧱 从源码构建

```bash
git clone https://github.com/hailuo2456/LanYan.git
cd LanYan

# 确保已安装 JDK 17 与 Android SDK 35
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

Windows 下把 `./gradlew` 换成 `gradlew.bat`。

## 🔑 配置模型

1. 打开澜言，点击左上角菜单 → **设置** → **模型服务**
2. 填写 **API 地址**、**API 密钥**、**模型名称**
3. 点「测试连接」确认可用，再保存

以 DeepSeek 为例：

| 字段 | 值 |
|---|---|
| API 地址 | `https://api.deepseek.com/v1` |
| API 密钥 | 在 <https://platform.deepseek.com/> → 左侧 **API Keys** 创建 |
| 模型名称 | `deepseek-chat`（或 `deepseek-reasoner`） |

- 最多可添加 4 个模型，每个模型的**名称必须唯一**；同一供应商可以配置多个不同模型
- 新对话首页会显示当前模型卡片（品牌图标 + 模型名 + 切换），点它或顶栏的模型名都可切换；切换后首页大图标随之更新
- **对话开始后不能更换模型**，此时点击会提示开启新对话
- 本地服务（如 Ollama）：地址填 `http://<局域网IP>:11434/v1`，密钥留空

## 🧠 记忆与隐私

- 短期：最近 N 条消息原文
- 长期：自动提取姓名、偏好、项目、事实等，按关键词 + 中文 bigram + 重要性 + 时间衰减检索
- 摘要：每 12 条未摘要消息合并一次，保留最近 4 条原文
- API 密钥通过 Android Keystore 加密，仅存本机；聊天记录、图片、记忆均保存在本地数据库与私有目录
- 发送的文字和图片会传给所配置的模型服务商，按其隐私政策处理

## 🛠 技术栈

| 分类 | 使用 |
|---|---|
| 语言 | Kotlin 2.0.21 |
| UI | Jetpack Compose + Material 3 |
| 架构 | 单 Activity + Compose Navigation + ViewModel + Repository |
| 本地存储 | Room（KSP）、DataStore Preferences |
| 安全 | EncryptedSharedPreferences / Android Keystore |
| 网络 | OkHttp 4.12（SSE 流式解析） |
| 序列化 | kotlinx.serialization |
| 图片 | Coil、AndroidX Photo Picker |

## 📂 项目结构

```text
app/src/main/java/com/lanyan/chat/
  LanYanApplication.kt        Application 与手动依赖容器
  MainActivity.kt             单 Activity + Compose Navigation
  data/
    local/                    Room 实体、DAO、设置/图片/头像存储
    model/                    ApiSettings、ModelProfile、PromptMessage
    remote/                   OpenAI 兼容客户端（含多模态）
    repository/               ChatRepository、MemoryRepository
  domain/                     记忆引擎、记忆整理、检索、开场问题生成
  ui/                         ViewModel、聊天/设置/记忆页面、通用组件
app/src/test/                 单元测试
app/schemas/                  Room 各版本 schema
docs/                         开发文档与截图
```

更细的模块说明、数据库迁移链与构建环境见 [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)。

## 🗺 Roadmap

- [x] 多模型配置与对话内切换
- [x] 图片消息（原图）
- [x] 会话级 AI / 用户头像与系统提示词
- [x] 群组模式（Beta）
- [x] 会话导出与导入
- [x] 文件附件
- [x] 思考强度
- [x] 从 DeepSeek 分享链接导入
- [x] 检查更新
- [ ] 群组模式正式版：指定发言人、成员互相接话
- [ ] 消息重新生成 / 删除
- [ ] 发布版签名
- [ ] 向量化记忆检索

## 🤝 贡献

欢迎提交 Issue 与 Pull Request。提交前请确保：

- `./gradlew testDebugUnitTest lintDebug assembleDebug` 通过
- 新功能尽量补充单元测试
- 代码风格与现有实现保持一致（Kotlin + Compose，中文文案）

## ⚠️ 说明

- 本项目与 DeepSeek、OpenAI 等服务商无任何关联
- 模型品牌图标来自 Lobe Icons（MIT）与 Simple Icons（CC0），详见 [模型图标来源](docs/模型图标来源.md)；商标归各品牌所有
- 使用需要自备模型 API Key，产生的费用由对应服务商收取
- AI 生成内容可能存在错误，请自行核对重要信息

## 📄 License

本项目基于 [MIT License](LICENSE) 开源，Copyright (c) 2026 hailuo2456。
