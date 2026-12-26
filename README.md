# 听屿 — 第三方喜马拉雅客户端

轻快地听，别的都别管。

HyperOS 风格、轻快简洁、Miuix 玻璃模糊。参考 bdFun 的形态
（大标题 + 气泡频道栏 + 浮动玻璃底栏）与 XMPro / XMPlus 的接口
分层思路，代码全部自写。

**当前版本：0.6.7（首个公开版本）**

> 仅供个人学习测试，不商用、不上架。只播账号本身有权听的内容，
> 不做付费绕过、领听时或批量下载。非喜马拉雅官方产品。

## 功能

- **发现**：猜你喜欢推荐流、18 个真实分类、搜索专辑
- **继续收听**：云端历史 + 本机断点，正在听 / 连续在听卡片，
  点播放从断点续播
- **播放**：后台播放、上下集与自动下一集、倍速、睡眠定时、
  ±15 秒快退快进、波形进度、节目列表
- **账号**：扫码 / Cookie 登录，同步昵称、VIP、订阅、喜欢、
  关注与云端收听历史
- **离线缓存**：单集下载、断网播放（仅缓存账号有权听的集）
- **播放列表**：本机多列表，跨专辑连播
- **评论**：专辑与单集评论只读查看
- **外观**：跟随系统 / 浅色 / 深色，真玻璃模糊底栏与迷你播放器
- **小米适配**：MediaSession + MediaStyle 媒体通知，HyperOS
  超级岛自动上岛
- **设置**：播放音质、缓存管理、诊断日志开关（默认关，遇 Bug
  打开复现后提交反馈自动附带）、Bug 反馈与处理进度、赞赏支持
- **在线更新**：启动检查新版本，弹窗下载、校验后安装
- **轻量**：Release 包约 3.8MB

## 技术栈

Kotlin + Jetpack Compose + Miuix 0.9.4（含 miuix-blur 真 backdrop）
+ Media3（ExoPlayer + MediaSession）。minSdk 33，构建需 JDK 21。

## 结构

```
app/src/main/java/com/lin/xmly/
├── api/       网页端接口、签名、数据模型
├── data/      登录态、历史、设置、缓存、播放列表等本机存储
├── player/    PlaybackService（Media3）、PlayerController
├── feedback/  Bug 反馈与诊断日志
└── ui/        主题、组件与各页面
tools/         接口验证、依赖种子、发版与宣传图脚本
```

## 构建

```bash
python3 tools/seed_deps.py   # 依赖种子到本地仓（已种子可跳过）
GRADLE_USER_HOME=~/workspace/.gradle \
JAVA_HOME=~/workspace/android-tools/jdk21 \
~/workspace/android-tools/gradle-9.9.2/bin/gradle assembleRelease
```

## 说明

- 播放地址为服务端按账号权限下发的地址，客户端仅做解码播放；
  无权限内容明确报错，不假装播放。
- 云端收听历史为只读同步（网页端无回写接口）：官方 App 的进度
  能同步进来，听屿的断点保存在本机。
- 登录 Cookie 只存本机，不上传。
- 致谢：Miuix、Media3、bdFun、XMPro、XMPlus 的形态与思路参考。

## 开发者

做良好市民 · 协作者 奶蛙
项目地址：https://github.com/xxhh445/Tingyu
