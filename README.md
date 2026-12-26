# 听屿（暂定名）— 第三方喜马拉雅客户端（学习测试）

HyperOS 风格、轻快简洁、Miuix 玻璃模糊。参考 bdFun 的形态
（大标题 + 气泡频道栏 + 浮动玻璃底栏）、XMPro 的接口分层思路，
代码全部自写。**仅供个人学习测试，不商用、不上架、不传播。**
只播账号本身有权听的内容，不做付费绕过/领听时/批量下载。

## 栈
Kotlin + Jetpack Compose + Miuix 0.9.4（含 miuix-blur 真 backdrop）+ Media3 1.9.0
（ExoPlayer + MediaSession 后台播放）。minSdk 33（玻璃模糊），
compileSdk/targetSdk 37，构建需 JDK 21（Miuix 字节码要求，同 Y cam）。

## 结构
```
app/src/main/java/com/lin/xmly/
├── api/      XmSign（xm-sign 签名）、XimalayaApi（网页端接口）、Models
├── data/     CookieStore（Cookie 登录，本机存储）
├── player/   PlaybackService（Media3）、PlayerController（UI 状态镜像）
└── ui/       Theme / Components（玻璃浮层、专辑行）/ Screens（首页/专辑/播放/我的）
mockups/      界面效果图（v1: 01–03；v2 打磨版: v2-01 首页 / v2-02 专辑 / v2-03 播放）
tools/        validate_api.py（接口验证）、seed_deps.py（依赖种子仓）
```

## 接口现状（2026-12-25 实测）
机房 IP、无登录 Cookie：
- `GET /revision/time` ✅
- `GET /revision/album?albumId=` ✅ 未登录可拿专辑详情
- `GET /revision/search/main` ⚠️ 返回 risk invalid（风控）
- `GET /revision/play/album` ⚠️ tracksAudioPlay 为空；
  `getTracksList` 报 webtk 缺失
- 结论：搜索→曲目→播放链需要**真机 + 登录 Cookie** 验证，
  这是下一步的第一件事。解析层已防御式写好，ret!=200 把平台
  msg 说人话展示。

## 断点云端回写调查（2026-12-26，未接通）
- 读：`GET /revision/track/history/listen` 带 Cookie 可读云端历史 +
  `breakSecond`（已接，0.2.2）。
- 写：网页端无上报接口。匿名实测 `POST/PUT /revision/track/history/listen`、
  `POST .../history/update|report|delete|clear`、
  `POST /revision/history/listen`、`/revision/play/history` 均 404；
  同路径 GET 未登录回 `ret=401 need login`，证明读接口存在、写方法不存在。
  公开第三方项目（dsh-ximalaya、mygo-ximalaya）结论一致：网页播放器
  代码与真实播放流量均无历史上报，历史由手机 App 私有签名接口写入。
- `mobile.ximalaya.com/mobile-user/*` 对任意路径（含不存在路径）统一
  401 鉴权拦截，匿名无法区分端点是否存在；要走这条需 App 私有签名/
  设备参数，属伪造官方 App 请求，有账号风控风险，未做。
- 现状：听屿断点只存本机（HistoryStore，5 秒节流 + 暂停/切集 flush），
  官方 App 听的进度能同步进来，听屿听的进度回不到官方。
  若以后拿到可验证的回写端点，挂点已现成：`PlayerController.onProgress`
  （节流）+ `onPositionFlush`（暂停/切集/结束立即上报），上报
  trackId/albumId/breakSecond 即可，不动播放链。

## 登录
「我的」页粘贴网页端 Cookie（只存本机）。扫码登录第二版再做。

## 构建
```bash
# 本机 Java 出网被代理拦，依赖先用 curl 种子到本地仓（已种子过可跳过）
python3 tools/seed_deps.py
GRADLE_USER_HOME=~/workspace/.gradle \
JAVA_HOME=~/workspace/android-tools/jdk21 \
~/workspace/android-tools/gradle-9.9.2/bin/gradle assembleDebug
```

## 路线
1. ✅ 骨架 + 效果图 + 接口层 + Cookie 登录 + Media3 播放链代码
2. ⏳ 真机装包，粘贴 Cookie，验证搜索→专辑→播放整链
3. 订阅/历史/断点续播（Room）、扫码登录
4. 定时关闭、音质选择、单集缓存

## UI v2（2026-12-25 界面打磨）
- 真玻璃：miuix-blur `rememberLayerBackdrop` 捕获内容层，浮动迷你
  播放器/底栏 `drawBackdrop` 实时模糊（24dp）+ 白色混色 + 饱和
  微增 + BloomStroke 高光描边；内容层内元素（搜索框/返回钮/播放
  页药丸）用降级玻璃，避免采样自身层反馈。
- 设计 token 统一在 Theme.kt：颜色/圆角/间距/字阶刻度，卡片发丝
  描边 + 极柔阴影，橙色渐变按钮带彩色柔影。
- 图标全换 miuix-icons（Home/Favorites/ContactsCircle/Search/Back/
  ExpandMore/ChevronForward/Music），播放/暂停/上下集/均衡器自绘
  字形，告别文本符号图标。
- 按压回弹（弹簧缩放、无水波纹）覆盖卡片/药丸/按钮/底栏。
- 迷你播放器加底部进度线；专辑页曲目收进白卡 + 发丝分隔 +
  正在播放均衡器；播放页封面强模糊背景 + 玻璃药丸 + 白边滑块。
- 效果图 `tools/make_mockups_v2.py` 真玻璃模拟渲染（裁切底图
  模糊混色），与代码 token 对齐。
- 未真机验证：backdrop 模糊强度/混色通透度、滚动帧率、按压手感。

## v0.2.0（2026-12-26 第一版上机）
- 修复搜索：改 `/revision/search?device=web`，旧 `/search/main` 会风控。
- 修复曲目：改网页播放器 `/revision/play/v1/show?ptype=0` + 现行 xm-sign，支持加载更多。
- 修复播放：免费集走 `m.ximalaya.com/tracks/{id}.json` 现解析；登录后尝试 baseInfo 明文地址；付费/VIP 无权限时人话提示，不绕过。
- 正常登录：喜马拉雅 App 扫码登录（二维码生成/轮询/过期刷新），Cookie 粘贴备用且先验证。
- 账号同步：昵称/uid/VIP、订阅专辑、喜欢的声音、关注主播；订阅页真实列表。
- 历史：0.2.2 起走 /revision/track/history/listen 只读同步账号云端收听历史（今天/昨天/更早 + breakSecond 云端断点续播）；听屿内播放另存本机记录。不回写官方历史。
- 错误提示人话化：未登录/失效、风控、下架、地区限制、网络超时分别说明。

## v0.2.1（2026-12-26 底栏修复 + 图标 C + 全界面复检）
- 底栏深灰根源：layerBackdrop 捕获层无不透明底色，父容器背景不在
  捕获范围内，透明区域模糊成深灰、白卡成白条。修复：捕获层内加
  background(Bg)、模糊半径按像素换算（原 24f 只是 24px）、玻璃加
  安全提亮层、底栏收薄。
- 图标：lin 选 C 播放音柱，白底抠透明作 adaptive 前景（安全区内），
  暖白渐变背景 + monochrome，圆形/圆角蒙版预览无裁切
  （mockups/icon-c-mask-preview.png）。
- 全界面复检：Robolectric 渲染 11 张（首页/订阅/我的未登录与已登录/
  迷你播放器/播放页/专辑/加载错误），本 App 无弹窗。复检另修：
  我的页登录按钮被底栏盖（二维码 210→168dp）、播放页空专辑药丸、
  进度滑块贴边、专辑曲目卡伸到底栏下。截图 mockups/audit-0.2.1/。
  注：Robolectric 编译不了 miuix-blur 的 RuntimeShader，渲染走降级
  玻璃；真 backdrop 效果待真机确认。

## v0.2.3（2026-12-26 播放修复）
- 根源：baseInfo 的 playUrlList[].url 是 AES-128-ECB 加密串，旧代码
  用 fixUrl 给它拼 imagev2 域名凑成假地址，ExoPlayer 静默失败，
  界面只剩 --:--。且旧请求 device=www2 + xm-sign，加密与网页端不同。
- 修复：baseInfo 改 device=web、不带 xm-sign（网页播放器同款），
  解密地址后播放；只播服务端按账号权限下发的地址，_preview_ 试听
  片段明确报错不假装播放。免费集保留 m 站明文地址兜底。
- PlayerController 接 onPlayerError、加载/错误状态上播放页、失败点
  播放重新解析重试、时长先用曲目时长占位、服务未连上时等连接。
- 实测（机房 IP 匿名）：免费集 baseInfo 解密出带 sign 的 m4a，
  Range 拉取 206 audio/mp4；《明朝那些事儿》第16集为付费集，
  匿名 baseInfo ret=927 地区限制，VIP 账号真机待验。

## HyperOS 超级岛适配（2026-12-26）
- 媒体播放上岛走官方「媒体通知」路线：标准 MediaSession +
  MediaStyle 通知，HyperOS 3 系统自动把正在播放的媒体通知放上
  超级岛，不需要焦点通知白名单审核。
- 已补齐：MediaItem 元数据（标题/专辑/主播/封面 artworkUri）、
  sessionActivity 点岛回 App、通知权限运行时申请、
  HyperOsMediaNotificationProvider 给通知加
  `miui.focus.param.media` shareData（岛上拖拽分享，官方 pId=2162）。
- 自定义焦点通知模板（miui.focus.param）不在此列：需小米开发者
  注册、应用在架、场景/方案审核、设备白名单联调、上线验证拿正式
  权限，学习测试包拿不到，未伪造接入。
- 待真机验证：小米 15 Pro 上播放后切后台，岛摘要态封面/播放状态、
  展开态控制、拖拽分享；系统设置里超级岛/通知权限需开启。

## 动效（2026-12-26，ui/Motion.kt）
- Miuix 0.9.4 自带动画家当：`anim.folmeSpring(damping, response)`
  HyperOS Folme 物理弹簧、`SinOutEasing`/`DecelerateEasing`，以及
  NavigationBar/TabRow/PullToRefresh/BottomSheet/Overscroll 等组件
  内建动画。底栏是自绘玻璃条（真 backdrop），换官方 NavigationBar
  会丢玻璃，故保留自绘、借 folmeSpring 手感。
- 页面转场（AnimatedContent + folmeSpring）：tab 横移淡入、专辑页
  push/pop（0.96/0.34、0.98/0.30）、播放器从底升起展开/落回收起，
  展开时迷你条+底栏同步滑出；系统返回键同动画。
- 卡片错峰入场（淡入+上浮+轻缩放，每张 +45ms 封顶 8 张，同条目
  进程内只播一次）：首页搜索/频道/Hero 大卡/热播榜、专辑曲目、
  订阅与我的订阅行。
- 底栏选中胶囊/图标颜色渐变 + 图标弹簧弹跳；频道药丸颜色渐变；
  Hero 页点宽度弹簧伸缩；按压回弹改 folmeSpring(0.80, 0.30)。
- 播放：封面播放时放大、暂停缩回；播放/暂停字形切换弹跳；均衡器
  三柱错峰跳动；迷你条首次升起展开、进度线 950ms 平滑补间；
  波形进度平滑推进；真封面到达淡入落位。
- 系统动画缩放=0 时全部瞬时完成。未真机验证：转场帧率与玻璃
  backdrop 同绘时的流畅度、弹簧手感参数。

## 轻量化（2026-12-26）
- Release 开 R8（minify + shrinkResources + optimize），Debug 38.96MB
  → Release 3.41MB（-91%）；单 dex 3.27MB，Miuix 图标库只留用到的 8 个。
- `resourceConfigurations = zh-rCN`：砍 core/media3 的 70+ 语言包，
  resources.arsc 335KB → 19KB。
- 图标 PNG → WebP（41KB → 14KB）；packaging 排除 META-INF/*.version，
  jniLibs 不解压落地；nonTransitiveRClass 开。
- Release 沿用 debug 签名（个人学习测试），可直接覆盖安装 Debug 版
  不清登录态；正式分发前换独立 keystore。
- 以后发版用 assembleRelease，不要再发 38MB 的 Debug 包。

## v0.3.0（2026-12-26 全部合并）
- 播放修复 + v3 美化（首页大卡/热播榜、我的 VIP 卡/继续收听/历史墙、
  播放声波进度）+ 超级岛媒体通知 + Miuix folmeSpring 动效 +
  Release 轻量包（约 3.3MB）一次合并。
- 全界面自查：Robolectric 渲染 11 张（mockups/audit-0.3.0/，
  contact-sheet.png），底栏亮度断言 + 播放地址解密单测通过；
  玻璃安全提亮层 0.30→0.45，迷你条下文字不再透清。
- 未真机验证：超级岛展开态、真 backdrop 通透度、转场帧率、
  《明朝那些事儿》付费集 VIP 账号播放。

## v0.3.1（2026-12-26 首页封面修复）
- 根源：首页精选是写死示例专辑且 coverUrl=null，从未向接口要真封面，
  大卡/热播榜全是橙色占位（迷你播放器封面正常，加载器本身没坏）。
- 启动与切回「推荐」时用专辑详情接口并发回填精选封面并缓存；
  搜索结果前 8 张缺封面同样回填（换频道后不覆盖当前列表）；
  点大卡播放按钮缺封面时先补详情封面。
- 封面字段统一 extractCoverUrl：认 cover_path/coverPath/cover/
  itemCoverUrl 等各接口叫法，空串不再挡住后面的字段。
- 图片加载带网页端 UA/Referer（xmcdn 无头偶尔 403）、校验状态码、
  降采样到 1400px 内、缓存加锁与上限。CoverUrlTest 覆盖字段解析。

## 设置页（2026-12-26）
- 入口：「我的」右上角「设置」药丸，独立 Route.Settings，返回回「我的」。
- 基础设置：外观（跟随系统/浅色/深色，与我的页同一 ThemeStore）、
  播放音质（高音质/标准/省流量，SettingsStore 持久化，XimalayaApi 按
  偏好挑 baseInfo playUrlList 与 m 站兜底码率，只选账号有权地址）、
  缓存管理（离线缓存集数/大小 + 本机历史条数，均二次确认清空，
  不动账号云端数据）。
- 软件介绍：听屿定位、功能概览、版本号（读包信息）、学习测试声明。
- Bug 反馈：文本框 + 草稿存本机（SettingsStore）；2026-12-26 已接
  服务器真提交（见文末「Bug 反馈接服务器」节）。
- 内容后期再完善（lin 定）。

## 在线更新（2026-12-26 服务器推送）
- 复用 Y cam 发版模式、独立路径：服务器 47.96.86.180（阿里云 ECS，
  nginx 静态发版），清单 `GET /api/v1/tingyu/latest`
  （/srv/tingyu-updates/latest.json），APK
  `GET /api/v1/tingyu/download/tingyu-<versionCode>.apk`
  （/srv/tingyu-updates/releases/）。不碰 Y cam 的 /api/v1/app/*。
- latest.json 字段与 Y cam 同款：version_code / version_name /
  apk_url / changelog / force / sha256 / size_bytes / released_at。
- App 启动约 0.9s 后检查（update/UpdateChecker.kt）：有新版弹自绘
  卡片（不用会全黑的 Miuix OverlayDialog），下载带进度、sha256
  校验、FileProvider 拉系统安装器，同签名覆盖安装不清登录态。
  force=false 时「以后再说」/遮罩/返回记下版本号不再弹（学 Y cam
  2026-12-24 教训）；force=true 不可关闭。检查失败静默不打扰。
- 服务器只有 HTTP：明文只对 47.96.86.180 放行
  （res/xml/network_security_config.xml），其余强制 HTTPS。
- 发版一条命令（先 assembleRelease）：
  `python3 tools/publish_update.py <apk> <versionCode> <versionName> <更新说明> [--force]`
  传 APK + 写清单 + 回读验证。首个带更新功能的版本需手动装，
  之后新版 App 内推送。

## v0.4.0（2026-12-26 离线缓存 + 评论 + 深色模式）
- 离线缓存：专辑页每集「缓存」/播放页「离线缓存」单集下载（进度%、
  可取消），文件存 filesDir/downloads，播放优先本地文件断网可播；
  「我的」离线缓存区列表/总大小/删除/清空。只缓存账号有权听的集，
  不做整专辑批量下载。
- 评论（只读）：专辑页「评论」看专辑评论、播放页「评论」看单集评论，
  mobile.ximalaya.com 评论端点（2026-12-26 实测匿名可读），
  头像/昵称/时间/地区/点赞/回复数/优质标，分页加载更多。
- 深色模式：「我的」外观 跟随系统/浅色/深色，token 全切换
  （深灰底/提亮卡/深色玻璃/反色播放键），状态栏图标同步，持久化。
- 自查：Robolectric 13 张渲染（新增评论页/深色首页/深色我的，
  深色底栏亮度断言）+ CommentParseTest，全部单测通过。
- 未真机验证：缓存下载与断网播放、评论真机加载、深色玻璃通透度。

## 基础功能全查（2026-12-26，未打包）
- 上一/下一集根因：历史/继续收听/喜欢/缓存单集入口只传单集队列；
  现先播当前集再后台补齐同专辑队列，补队列/分页期间点击不丢，
  播到已加载末尾自动接下一页，`STATE_ENDED` 自动下一集。
- 播放：解析新集立即停旧集，监听器/ticker 按 mediaId 校验；
  解析期间点播放只翻转意图，seek 先记下就绪后落位，波形横拖预览
  松手提交，暂停/seek/切集/定时/释放立即落断点；倍速与服务同步，
  睡眠定时显示剩余倒计时；Activity 重建后从 MediaSession 恢复
  当前集并补队列；通知/锁屏/超级岛切集回调 UI 队列且可用状态动态
  判断，封面加载带 UA/Referer。
- 缓存：取消/清空/删除用代次隔离，取消后重下旧协程不能复活或删
  新文件；启动对账删孤儿文件；截断/非音频/错误页不落盘；缓存文件
  播坏自动删除并改走在线重试一次；音质不一致优先在线新档。
- 评论/搜索/订阅/历史：评论首屏与加载更多失败都可见可重试，
  hasMore 缺 maxPageId 时按 total 推导，单集评论不带 Cookie；
  搜索空/失败清掉旧结果，清空关键词回精选，全部结果可达；
  订阅/喜欢/关注/云端历史多页同步且部分失败逐项说明，接口字段
  缺失不再静默清空；云端与本机继续收听合并，云端旧断点不回退
  本机更远断点，显式拖回 0 落盘。
- 登录/设置/更新：二维码刷新失败保留未过期旧码，过期码明确失效，
  扫码成功先验证当前用户再宣布登录，Cookie 不进云备份/设备迁移；
  设置反馈草稿输入不跳光标，手动检查更新可重开推迟版本，更新
  下载可取消且有总超时，清单只接受本站对应版本包路径；发版脚本
  先用 aapt 核对 APK 包名/版本，临时名上传+服务器 sha256 核对后
  原子改名，再更新清单。
- 自查：全量单测 24 个通过（队列/断点/评论分页/实体/音频头/
  更新清单/封面/解密/UI 渲染），`compileReleaseKotlin` 通过；
  Robolectric 渲染 25 张（mockups/audit-0.4.0/，含设置浅/深与
  滚到底、评论错误/加载更多错误、二维码过期、更新弹窗手动重开、
  小高度播放页），人工看图无新增截断/重叠/黑弹窗。匿名实测搜索、
  专辑详情、二维码生成、专辑评论接口可用。
- 未打包、未上传、未发布，版本号仍 0.4.0 / versionCode 8；
  等 lin 说「打包」再处理。真机待验：历史进入后上下集、自然播完
  自动下一集、100→101 分页、通知/超级岛切集、缓存断网播放、
  评论/登录同步/深色玻璃/在线更新安装。

## 真推荐流 + 真分类（2026-12-26，未打包）
- 首页不再用写死示例专辑：启动拉官网同款
  `/revision/explore/guessYouLike?page&pageSize`（登录带 Cookie
  按账号口味推；空/失败用 `/revision/explore/v2/getRecommend`
  首页分类推荐卡兜底，仍是真数据），大卡/热播榜/全部专辑
  都来自推荐流真封面真播放量。
- 频道栏走真分类：`/revision/category/v2/allCategory`
  （18 个一级分类按 orderNum 排，推荐+有声书/儿童/相声评书/
  音乐/历史/娱乐/外语/个人成长/商业财经/广播剧/有声图书/
  人文国学/热点/生活/…），点分类走
  `/revision/category/v2/albums?categoryId&sort=1`（官网默认
  排序），不再按频道词搜索冒充；旧「播客」频道官网一级分类
  没有，已去掉。分类接口回来前频道栏是同顺序占位，点了等
  真分类回来再切。
- 搜索清空回当前频道真数据；扫码/Cookie 登录成功后若停在
  推荐频道自动刷新个性化推荐。示例专辑只留测试渲染夹具，
  生产代码已无 SampleAlbums。
- 接口 2026-12-26 机房 IP 匿名实测 ret=200：guessYouLike
  （count=52）、getRecommend（5 张分类卡）、allCategory
  （18 类）、category albums（有声书 total=3000）。
- 自查：RecommendParseTest 覆盖推荐/分类字段解析（已删过滤、
  去重、封面 albumCoverPath、分类排序/隐藏过滤）；全量单测
  与 compileReleaseKotlin 结果见交付汇报。未打包，版本号
  仍 0.4.1 / versionCode 9，等 lin 说「打包」。
- 未真机验证：登录后个性化推荐是否明显变、分类横滑手感、
  真封面大卡填充（接口字段已实测带 albumCoverPath）。

## 同心圆角审计（2026-12-26，未打包）
- 规则落进 Theme.kt `concentricRadius`：内圆角 = 外圆角 − 内边距
  − 外描边，8dp 保底，留白 ≥32dp 脱钩按组件自身刻度。
- 修掉的别扭嵌套：精选大卡玻璃信息条 22→16（28−12）；行卡/
  离线/历史小封面 14→10（22−12−0.5≈9.5）；热播榜封面 12→10、
  关注主播头像 13→10；继续收听封面 18→9.5（24−14−0.5）；
  Cookie/Bug 反馈输入框 18/16→8 保底；二维码框 24→16
  （居中脱钩，内里二维码方角靠静区，不裁）；迷你播放器封面
  13→16（玻璃 30 内距左 10/上 8，同心值约 20 与封面方正感折中）。
- 本来就对的没动：曲目激活行 16（24−8−0.5=15.5）、外观分段
  药丸（外内同为全圆、内缩 4dp 半径差 4）、正在听卡封面与
  卡同为 20 齐边、独立大封面（专辑头图 20/播放页 32/历史墙 18）
  与圆形头像/药丸按钮（脱钩组件）。
- 自查：RadiusTest 3 个覆盖公式/保底/脱钩/token；全量单测
  29 个全过，compileReleaseKotlin 通过；Robolectric 25 张全界面
  渲染重跑并人工看拼图 + 首页/我的/设置/迷你条大图，无溢出
  重叠（mockups/audit-0.4.0/contact-sheet-radius.png）。
  未打包，版本号仍 0.4.1 / versionCode 9，等 lin 说「打包」。
  真机待验：真封面下大卡玻璃条与行卡封面的拐角观感。

## v0.5.0（2026-12-26 真推荐流 + 同心圆角，打包发版）
- versionCode 10，assembleRelease 成功（3,612,329 字节，
  sha256 0727b2af…730aa），已推服务器在线更新清单
  （force=false，清单回读 + 下载 200 验证），本地包
  ~/workspace/tingyu-0.5.0-release.apk，下载
  http://47.96.86.180/api/v1/tingyu/download/tingyu-10.apk。
- 内容：真推荐流/真分类（见上节）+ 同心圆角修复（见上节）。
- 未真机验证：个性化推荐变化、分类横滑、真封面大卡、
  圆角拐角观感、更新弹窗下载安装。

## 搜索历史（2026-12-26，未打包）
- 首页搜索框聚焦且输入为空时，在搜索框下方展示「搜索历史」
  词条（FlowRow 药丸换行）：点词直接搜，词条 × 删单条，
  右上角「清空」删全部；输入非空或失焦自动收起，不占首页版面。
- 只记用户在搜索框主动提交的词（键盘搜索键 / 「搜索」按钮 /
  点历史词条）；点关注主播名跳转的搜索不记，避免污染历史。
- 本机持久化 `data/SearchHistoryStore.kt`（SharedPreferences
  JSON）：新的在前，重复词（忽略大小写）移到最前不产生副本，
  最多 12 条，词长截断 50 字，连续空白压成一个空格。
- 自查：SearchHistoryTest 覆盖置顶去重/大小写/空白忽略/
  上限/截断/删单条/清空；全界面复检新增
  audit-10b-home-search-history.png。未打包，等 lin 说「打包」。

## Bug 反馈接服务器（2026-12-26，未打包）
- 设置页反馈真提交：`POST http://47.96.86.180/api/v1/tingyu/feedback`
  （与在线更新同一台 ECS，明文只对该 IP 放行），正文 1–2000 字，
  附版本号/versionCode/机型/Android SDK/匿名安装 ID（本机随机生成，
  只用于限流），不发送喜马拉雅账号、Cookie 或收听历史。
- 服务器端在 ying-admin（0.4.1）新增 `tingyu_feedback` 表与接口，
  install_id 与 IP 各限 20 条/天防刷；lin 在管理后台中控台
  「听屿 Bug 反馈」区查看最近 100 条并可删除。已部署上线并实测：
  空内容/超长回 400，正常提交回 200+编号，测试行已删；
  听屿/Y cam 更新清单回读不受影响。
- App 端：`feedback/FeedbackClient.kt` 提交，设置页按钮改「发送反馈」，
  发送中防重复点击，成功清草稿并显示编号，失败保留草稿显示原因；
  输入即存草稿不变。FeedbackClientTest 覆盖 JSON 转义/截断/编号解析。
- 诊断自动附带（lin 追加要求）：版本/versionCode、机型厂商、Android
  版本/SDK、ABI、屏幕/密度/字号、语言时区、所在页面（最后一个非设置页）、
  网络类型（Wi-Fi/移动/VPN/计费/校验/带宽，需 ACCESS_NETWORK_STATE）、
  电池、剩余存储；复现步骤单独选填框；截图用户主动从相册选图附带
  （压缩至长边 1280 JPEG，预览可移除，服务器限 2MB 且验图片魔数，
  中控台登录后看图）。「诊断日志」开关默认开、可关。
- 最近错误日志：`feedback/Diagnostics.kt` 环形记录（filesDir 持久化，
  最近 200 行）页面轨迹、播放失败、接口/网络错误与崩溃栈；
  提交自动带最近 80 行。只记页面名/错误类型，Cookie/token/URL 查询串/
  长串密钥脱敏，不记账号、搜索词、播放地址。
- 未打包，等 lin 说「打包」。真机待验：设置页真提交与中控台可见。

## 关于页仿 bdFun（2026-12-26，未打包）
- 设置页「关于听屿」改为独立关于页入口（Route.About，返回回设置页）：
  大图标（矢量重绘播放音柱+轨道环星光，不糊）+ 听屿 + v版本居中，
  下接开发者 / 版本信息 / 关于三组卡片，版式仿 bdFun 关于页。
- 开发者「良好市民」用 lin 给的头像（裁去底部水印，192px WebP
  进 drawable-nodpi），整行点击跳酷安主页
  https://www.coolapk.com/u/37463212；协作者奶蛙。
- 版本信息真数据：版本名/构建号（longVersionCode）/更新时间
  （lastUpdateTime）/包名 + 检查更新（走既有手动检查）。
- 关于组：软件介绍与引用（Miuix/Media3/bdFun/XMPro·XMPlus 致谢）
  可展开，帮与反馈跳设置页反馈区；项目地址如实写「暂未公开 ·
  学习测试项目」，不编造仓库/QQ 群。页脚保留非官方学习测试声明。
- 自查：compileReleaseKotlin + compileDebugUnitTestKotlin 通过；
  Robolectric 全界面渲染新增 audit-23-about-dark /
  audit-24-about-light-bottom 并人工看图，无溢出重叠截断。
  未打包，版本号仍 0.5.0 / versionCode 10，等 lin 说「打包」。
  真机待验：酷安跳转、关于页滚动与底栏留白。

## 播放列表（2026-12-26，未打包）
- 本机自建多播放列表（官方无公开列表同步接口，只存这台手机，
  未登录也能用）：我的页「播放列表」区块新建/进入，详情页
  播放全部/随机播放/点集播放、重命名、删除列表（二次确认）、
  每集上移/下移排序/移除，正在播放行橙底+均衡器。
- 加入入口：专辑页每集右侧 ＋、播放页「加入列表」药丸；
  自绘遮罩弹层选已有列表或新建并加入，已在列表的标明不重复加
  （去重），点遮罩/返回关闭。
- 整个列表就是播放队列跨专辑连播：上一/下一集、播完自动下一集、
  通知/超级岛切集走既有队列；PlayerController 改为专辑名/封面
  跟曲目切（旧版固定队列入口专辑，跨专辑会串名串封面）。
  只存曲目元信息，播放地址点播现解析；上限 50 个列表/每表 1000 集。
- 自查：PlaylistTest 4 个（CRUD/去重/排序/持久化往返/跨专辑
  标题封面跟随）+ PlayerQueueTest 通过，compileReleaseKotlin
  通过；Robolectric 渲染 audit-21-playlist-detail /
  audit-22-add-to-playlist 人工看图（标题改两行、禁用箭头补底）。
  未打包，版本号仍 0.5.0 / versionCode 10，等 lin 说「打包」。
  真机待验：跨专辑连播切集、加入弹层手感、列表排序与删除。
  边界：Activity 重建后从播放服务恢复当前集时队列会补成同专辑
  队列（既有恢复逻辑），播放列表顺序不恢复。

## 反馈处理状态（2026-12-26，未打包；服务器 0.4.2 待部署）
- lin 要求用户能看自己反馈的处理进度。服务器 `tingyu_feedback`
  加 `status`（pending 待处理 / processing 处理中 / fixed 已修复 /
  rejected 已拒绝，默认 pending，老库自动迁移、非法值归一 pending）
  与 `status_updated_at`；提交响应带 `status:"pending"`。
- App 查询：`GET /api/v1/tingyu/feedback/mine?install_id=<本机ID>`
  只返回本人最近 50 条的 id/正文摘要（≤120 字）/status/提交与
  状态更新时间，不返回诊断、日志、截图或他人数据；install_id
  不合法回 400。
- 改状态：`POST /console/tingyu-feedback/<id>/status`，必须中控台
  登录态 cookie（无登录回 401），表单与 JSON 都收；中控台反馈区
  显示状态与更新时间并可下拉改状态。
- 空间 ting-yu-fan-kui 同步约定：空间状态用 in_progress 表示
  处理中，与服务器 processing 互转——refreshFeedback 读服务器
  status 时 processing→in_progress 传 saveFeedback；空间改状态
  回写服务器时 in_progress→processing（状态接口也直接接受
  in_progress 并存为 processing）。其余三态同名。
- App 设置页反馈区下加「我的反馈」：按本机 install_id 拉取，
  显示摘要、编号、提交时间、状态药丸与三段进度（已拒绝只显
  药丸），提交成功自动刷新；加载中/暂无/失败重试均有明确状态。
- 自查：服务器本地 TestClient 全流程通过（老库迁移、本人查询
  隔离、未登录改状态 401、in_progress→processing、表单改
  fixed、删测试行）；App compileDebugKotlin + 全量单测 48 个
  通过，Robolectric 渲染 audit-19b（四态）/audit-19c（空状态）
  人工看图无重叠。版本号仍 0.5.0 / versionCode 10，未打包。
- 待办：ying-admin 0.4.2 部署上线后实测一遍（提交测试反馈→
  查 pending→改 processing→App 查询接口看到变化→删测试行），
  并回读听屿/Y cam 更新清单确认不受影响；真机待验「我的反馈」
  列表与提交后刷新。

## 文稿模式取消（2026-12-26，未打包）
- lin 决定取消文稿/台词模式：已移除播放页点封面切换、文稿面板、
  官方文稿接口与解析、相关模型和测试；封面恢复纯展示，不可点击。
- 随 0.6.0 / versionCode 11 打包发版（lin 2026-12-26 指示移除完
  打包推服务器），含播放列表、搜索历史、关于页、图标 B、
  Bug 反馈与处理状态。

## v0.6.1（2026-12-26 反馈状态服务器部署 + 打包发版）
- ying-admin 0.4.2 已部署上线（/health 回读 0.4.2，旧版备份
  服务器 /srv/ying-admin/app/main.py.bak-0.4.1-20261226）。
  实测：提交测试反馈回 pending+编号、mine 查询看到该条、
  未登录改状态 401、测试行已删（表内 0 条）；听屿/Y cam
  更新清单回读不受影响。
- 0.6.1 / versionCode 12 assembleRelease 成功（3,703,608 字节，
  sha256 79bb3645…71a9），已推服务器在线更新清单
  （force=false，清单回读 + 下载验证），本地包
  ~/workspace/tingyu-0.6.1-release.apk，下载
  http://47.96.86.180/api/v1/tingyu/download/tingyu-12.apk。
- 真机待验：更新弹窗下载安装、我的反馈列表与提交后刷新、
  空间改状态后 App 进度变化。

## 播放页底部功能区重排（2026-12-26，未打包）
- lin 反馈两排药丸挤堆、第二排横滑被裁：改为一块玻璃面板两行
  等分格。上行播放设置（−15s 快退 / +15s 快进 / 倍速值 / 定时
  未设或剩余），下行内容动作（节目列表 / 加入列表 / 评论 /
  离线缓存，Miuix 图标+小名），发丝线分隔；倍速非 1×、定时
  生效、已缓存/缓存中时橙色标示。格子等宽对齐，不横滑不裁切；
  面板 24 圆角、内边距 6、格子 18 同心，总高与旧两排相当。
- 自查：compileReleaseKotlin 通过，UiAuditScreenshotTest 全过，
  audit-06-player / audit-20-player-compact 已补齐全部四个动作
  回调渲染，人工看图无溢出/重叠/截断。备份
  ~/workspace/ximalaya-player-actions-backup-20261226/。
  真机待验：深色封面背景下玻璃面板观感与点按手感。未打包。

## 赞赏功能（2026-12-26，未打包）
- lin 要求设置里加赞赏：设置页「关于听屿」卡新增「赞赏支持」行，
  进独立 Route.Donate 赞赏页（返回回设置页，底栏高亮跟随「我的」）。
- 赞赏码为 lin 提供的微信赞赏码原图（571×589，
  drawable-nodpi/donate_code.jpg），整幅不裁切展示于白卡，
  深色模式也保持白底保扫码对比度；文案明说完全自愿、不影响功能。
- 「保存赞赏码到相册」走 MediaStore（Pictures/听屿，PNG 无损，
  minSdk 33 无需存储权限），成功/失败均有提示，保存中防重复点击。
- 自查：compileReleaseKotlin 通过，全量单测 42 个全过（含
  Robolectric 渲染 audit-25 浅色 / audit-26 深色赞赏页，人工看图
  无重叠溢出、码图完整）。版本号仍 0.6.1 / versionCode 12，未打包。
- 真机待验：赞赏码实际扫码、保存到相册与微信扫图、设置入口跳转。
- 备份 ~/workspace/ximalaya-donate-backup-20261226/。

## v0.6.2（2026-12-26 打包发版）
- 含播放页底部功能区重排（玻璃面板两行等分格）、设置赞赏页、
  关于页奶蛙头像与顶部图标去轨道圈。
- 0.6.2 / versionCode 13 assembleRelease 成功（3,768,525 字节，
  sha256 906b3079…52033），已推服务器在线更新清单
  （force=false，清单回读 + 下载 200 验证），本地包
  ~/workspace/tingyu-0.6.2-release.apk，下载
  http://47.96.86.180/api/v1/tingyu/download/tingyu-13.apk。
- 真机待验：更新弹窗下载安装、播放页玻璃面板观感、赞赏码扫码
  与保存相册、关于页头像/图标观感。

## v0.6.3（2026-12-26 打包发版）
- lin 要求 Bug 反馈与「我的反馈」合并一个入口、不要在设置页直接
  展开：设置页只留「帮助与反馈 → Bug 反馈」一行入口（整行可点），
  点进独立 Route.Feedback 反馈页，上半提交表单（问题/复现步骤/
  截图/诊断日志开关/发送），下半「我的反馈」处理进度，提交成功
  自动刷新下方列表。关于页「帮助与反馈」直达同一页且返回回关于页；
  从设置进返回回设置页，底栏高亮跟随「我的」，系统返回键同路。
  反馈页不覆盖诊断里「出问题时所在页面」。
- 自查：compileReleaseKotlin 通过，全量单测 42 个全过（含
  Robolectric 渲染 audit-19 设置页底部入口 / audit-19b 反馈页 /
  audit-19c 我的反馈四态 / audit-19d 空状态，人工看图无溢出重叠）。
  备份 ~/workspace/ximalaya-feedback-merge-backup-20261226/。
- 0.6.3 / versionCode 14 assembleRelease 成功（3,768,525 字节，
  sha256 a2fa96eef952…），已推服务器在线更新清单（force=false，
  清单回读验证），本地包 ~/workspace/tingyu-0.6.3-release.apk，
  下载 http://47.96.86.180/api/v1/tingyu/download/tingyu-14.apk。
- 真机待验：更新弹窗下载安装、设置入口跳转、反馈页提交与进度刷新。

## 进度同步修复（2026-12-26，lin 反馈更新后进度没同步，未打包）
- 根源三处：①进度只靠 Activity 的 PlayerController ticker 存，界面被回收后
  后台播放没人存断点，覆盖更新杀进程后回退；②云端历史只存内存、只在
  冷启动串行同步且排在订阅/喜欢/关注最后，更新重开后迟迟拉不到/拉失败
  就空白；③云端断点只在点继续收听卡片时种入本机，专辑页直接点集不续播。
- 修复：PlaybackService 自己每 5 秒存进度（只真播放时）、暂停/销毁同步
  落盘（commit）；云端历史本机缓存垫底 + 与订阅等并行拉 + 切回前台
  60 秒节流重同步；同步成功合并云端断点进本机（同集取较远、显式拖回
  0 且更新时尊重本机）；startedAt 秒/毫秒归一化；HistoryStore 跨实例锁。
- 自查：compileReleaseKotlin 通过，全量单测 44 个全过（含新增云端合并/
  缓存重开/时间戳归一化）。真机待验：后台播放中更新后断点、官方 App
  听完切回听屿进度刷新。

## 继续收听断点续播修复（2026-12-26，lin 反馈剩19分钟点播放重新开始，未打包）
- 根源：卡片显示的断点与播放器起播位置脱节。旧版点卡片后先把
  位置归零、异步解析播放地址，解析完才回读历史断点再 prepare 后
  补 seek；解析窗口里服务暂停落盘/ticker 可能把 0 写回历史覆盖
  断点，补 seek 在缓冲窗口也可能被吞，播起来就是从头，随后进度
  保存把断点彻底覆盖。迷你播放器/播放页点播放更是不查断点，
  更新后播放器停在 0 就直接从 0 播。
- 修复：继续收听/我的历史卡片断点显式传入播放器，playAt 在解析
  地址前同步捕获断点（显式断点 > 排队 seek > 历史断点），用
  setMediaItem(item, resume) 原子起始位置起播；解析期间 ticker
  不落盘；PlaybackService 暂停落盘时位置为 0 且历史有断点则跳过
  （显式拖回 0 已由 seekTo 先 flush，不受影响）；迷你/播放页点
  播放、服务恢复时播放器停在开头而历史有断点，先对齐断点再播。
- 自查：compileReleaseKotlin 通过，全量单测 47 个全过（新增卡片
  断点/历史断点解析前捕获、断点归一化与点播放跳转目标 3 个）。
  备份 ~/workspace/ximalaya-resume-breakpoint-backup-20261226/。
  版本仍 0.6.3 / versionCode 14，未打包。真机待验：继续收听卡片
  与迷你播放器点播放是否都从断点续播、显式拖回开头后不被顶回。

## v0.6.4（2026-12-26 打包发版）
- 含进度同步修复 + 继续收听断点续播修复（见上两节）。
- 0.6.4 / versionCode 15 assembleRelease 成功（3,768,525 字节，
  sha256 a4fcd070d2e5…），已推服务器在线更新清单（force=false，
  清单回读 + 下载 200/Content-Length 验证），本地包
  ~/workspace/tingyu-0.6.4-release.apk，下载
  http://47.96.86.180/api/v1/tingyu/download/tingyu-15.apk。
- 真机待验：继续收听/迷你播放器点播放从断点续播、后台播放中
  覆盖更新后断点、官方 App 听完切回进度刷新、更新弹窗下载安装。

## 启动上报（2026-12-26，lin 要求反馈空间显示使用人数，未打包）
- 服务器 ying-admin 0.4.3 已部署上线（/health 回读 0.4.3，旧版已
  备份在服务器）：新增 tingyu_installs 表（与影 installs 同结构、
  分开统计）+ POST /api/v1/tingyu/report（install_id/版本/机型，
  与影上报共用校验逻辑）+ 中控台「听屿使用情况」区（累计人数/
  今日/7 日活跃/累计启动/版本分布/最近安装；顶部卡与版本/用户区
  已标「影」防混）。部署脚本 ~/workspace/projects/ying-admin/
  deploy-0.4.3.sh，实测同 ID 上报两次 launches=2、坏 ID 400、
  测试行已删（表内 0 条），听屿/Y cam 更新清单回读不受影响。
- App：data/LaunchReporter.kt，MainActivity 冷启动（旋转重建不
  重复）报一次匿名 install_id（与 Bug 反馈共用
  SettingsStore.feedbackInstallId）+ 版本名/code + 机型，失败静默
  不弹错；不报账号/Cookie/收听历史。反馈空间同步从 tingyu_installs
  统计口径不变，下一版打包发出去、用户启动后数字自动出现。
- 备份 ~/workspace/ximalaya-launch-report-backup-20261226/。
  版本仍 0.6.4 / versionCode 15，未打包。真机待验：新版冷启动后
  中控台/反馈空间人数出现、旋转不重复计数。

## 性能/耗电审计（2026-12-26，lin 要求检查异常耗电，未打包）
- 查到并修复：①PlayerController ticker 旧版不分前后台/暂停每秒醒
  写 Compose 状态，后台听书与服务存断点重复干活——改为界面
  onStart/onStop 驱动 uiActive，后台/暂停无定时降到 5 秒待命，
  回前台立即对齐位置；服务连接失败重试改指数退避（1→30 秒）。
  ②PlaybackService 存断点 Handler 旧版暂停也每 5 秒空转——改
  只在真播放时轮询，暂停/播完停；划掉任务且未播放 stopSelf
  释放空服务；本地缓存播放 wake mode 降为 WAKE_MODE_LOCAL，
  不再为离线音频保 Wi-Fi 锁，在线仍 WAKE_MODE_NETWORK。
  ③未登录旧版一开 App 就生成二维码并每 2 秒轮询扫码状态，
  首页/后台也发请求——改只在「我的」登录页生成+轮询。
  ④账号全量同步（最多 30+ 分页请求）切 tab 就跑——非手动
  同步 60 秒节流，手动刷新不受限。⑤AppRoot 旧版在组合里读
  positionMs 当 LaunchedEffect key，播放时整个界面每秒重组；
  迷你进度线/播放页波形+时间/睡眠倒计时已隔离成小组合，
  只重组进度区，不拖全屏模糊背景与首页重画；历史刷新改
  播放中 15 秒定时，不再订阅每秒进度。⑥均衡器无限动画
  暂停时停；下载进度回调节流 250ms/1%，不再每 64KB 切
  主线程刷界面；界面兜底存断点 5→15 秒（服务 5 秒为准）。
- 查过正常：唤醒锁只有 ExoPlayer wake mode（播放时才持有，
  无自持 WakeLock/闹钟/WorkManager 常驻）；更新检查只启动查
  一次；封面 LRU 48MB + 降采样 + 失败负缓存；接口/下载均有
  超时与大小封顶；玻璃 backdrop 与播放页 80dp 模糊是前台
  视觉成本，静态层已靠重组隔离避免每秒重画。
- 自查：compileReleaseKotlin 通过，全量单测 50 个全过
  （含 Robolectric 全界面渲染）。备份
  ~/workspace/ximalaya-perf-backup-20261226/。版本仍
  0.6.4 / versionCode 15，未打包。真机待验：后台听书
  1 小时耗电、暂停划掉任务服务是否退出、未登录进我的
  二维码生成轮询、离线缓存息屏播放不断。

## v0.6.5（2026-12-26 打包发版）
- 含启动上报 + 性能/耗电审计修复（见上两节）。
- 0.6.5 / versionCode 16 assembleRelease 成功（3,784,909 字节，
  sha256 bef102bbe9a7…），已推服务器在线更新清单（force=false，
  清单回读验证），本地包 ~/workspace/tingyu-0.6.5-release.apk，
  下载 http://47.96.86.180/api/v1/tingyu/download/tingyu-16.apk。
- 真机待验：冷启动后中控台/反馈空间使用人数、后台听书耗电、
  未登录二维码轮询、更新弹窗下载安装。

## 诊断日志开关 + v0.6.6（2026-12-26 lin 要求，打包发版）
- lin：平时没遇到 Bug 不要自动生成日志，遇到 Bug 再打开日志开关，
  方便上传对应日志。旧版日志一直自动记录、反馈页开关只控制提交
  时带不带；改为持久化记录开关、默认关（SettingsStore.
  diagnosticsLogEnabled，DiagnosticsLog.enabled 中央门控页面轨迹/
  网络/播放错误/崩溃全部记录入口）。
- 关：record 直接返回不写文件，recent 返回空不上传，提交反馈不附
  日志与系统诊断（只带正文/步骤/截图/版本/机型/页面）；关状态冷
  启动清掉旧版本自动生成的残留日志。开：清旧只留本次复现并记开启
  标记，复现后提交反馈自动附带；开状态崩溃/杀进程后冷启动保留上
  次日志可提交；关掉立即停记并删文件。
- 界面：设置页「帮助与反馈」卡加诊断日志开关行（整行可点），反馈
  页表单内同开关状态卡（记录中显示已记录行数），两处共用同一状态；
  旧反馈页「诊断日志开/关」提交药丸已去掉。
- 自查：compileReleaseKotlin 通过，全量单测 55 个全过（新增
  DiagnosticsLogTest 5 个：默认关不生成、开后记录关后清除、旧日志
  清理、开状态冷启动保留、开关持久化）；Robolectric 渲染 audit-19
  设置页开关关态 / audit-19b 反馈页记录中 / audit-19d 反馈页关态，
  人工看图无溢出重叠。备份
  ~/workspace/ximalaya-diagnostics-switch-backup-20261226/。
- 0.6.6 / versionCode 17 assembleRelease 成功（3,784,905 字节，
  sha256 6dbeb3514be0…），aapt 核对包名/版本，已推服务器在线更新
  清单（force=false，清单回读 + 下载 200/Content-Length 验证），
  本地包 ~/workspace/tingyu-0.6.6-release.apk，下载
  http://47.96.86.180/api/v1/tingyu/download/tingyu-17.apk。
- 真机待验：更新弹窗下载安装、开关开后复现提交反馈日志是否附带、
  关状态提交不带日志、开关手感。
