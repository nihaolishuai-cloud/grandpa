# 爷爷股市语音助手（原生安卓 App 版）

专为大陆视障长辈设计的原生安卓 App，**完全不依赖海外服务器**（界面打包在 App 本地，行情直连国内腾讯财经，朗读调用安卓本地中文语音引擎）。

## 核心人体工学特性
- **🔊 长按侧边「音量下键」说话，松手立刻播报**：像对讲机一样盲操！长按约半秒震动两下开始听您说话，松手自动查询并播报；短按依然正常调低音量。
- **🌅 打开即自动播报今日早报**：原生安卓 `TextToSpeech` 中文引擎，不受浏览器自动播放限制，点开图标立刻播报大盘 + 163803 + 自选稳健股。
- **✋ 全屏盲操手势 + 震动反馈**：右滑听早报、左滑听 163803、长按屏幕任意处也能说话，每次操作均有清晰震动反馈。
- **🗣️ 国内语音识别无缝兜底**：优先调用手机系统自带国内语音服务（华为/小米/OPPO/vivo/讯飞引擎）；若手机未启用系统语音服务，自动弹出输入框支持讯飞/搜狗/微信语音输入法，说完停顿 1.6 秒自动播报。

---

## 如何免费拿到 `.apk` 安装包（2 分钟，不用在电脑装 Android Studio）

### 方法 A：用 GitHub Actions 免费云端自动打包（最推荐）
1. 登录 [GitHub](https://github.com)，新建一个仓库（公开或私有都可以），比如叫 `grandpa-stock-voice`。
2. 把本文件夹 `grandpa-stock-voice-android` 里的**所有文件和子文件夹**（包括 `.github`、`app`、`settings.gradle.kts`、`build.gradle.kts`、`gradle.properties`）上传到该仓库根目录。
3. 在仓库页面顶部点 **Actions** → 点 **Build Grandpa Stock Voice APK** → 如果没有自动运行，点右侧 **Run workflow**。
4. 等大约 **2 分钟**变成绿色对勾后，点进去在最底部 **Artifacts** 里下载 **`GrandpaStockVoice-APK`**，解压得到 **`app-debug.apk`**。
5. 把 `app-debug.apk` 发到爷爷的微信上，在爷爷的安卓手机上点开安装（若系统提示“允许安装未知来源应用”，点允许即可）。

### 方法 B：如果您电脑装了 Android Studio
直接用 Android Studio 打开 `grandpa-stock-voice-android` 文件夹，点顶部菜单 **Build → Build Bundle(s) / APK(s) → Build APK(s)**，即可在 `app/build/outputs/apk/debug/app-debug.apk` 生成安装包。

---

## 给爷爷手机装好后的 2 个小设置（建议家人帮忙）
1. 首次打开 App 时，弹窗申请**麦克风权限**，点**“仅在使用中允许”**。
2. 在手机 **设置 → 辅助功能 / 语言与输入法 → 文字转语音（TTS）** 里确认已选中文语音引擎（华为/小米/OPPO/vivo 均已内置，也可免费装“讯飞语记”作为中文语音引擎，声音更清晰自然）。
