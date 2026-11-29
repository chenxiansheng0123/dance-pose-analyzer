# AI 分析报告功能 - 真机测试说明

## 功能概述

在原有的"师生对比评分"基础上，新增 AI 教练详细报告：
- 评分完成后出现「✨ 查看 AI 教练详细报告」按钮
- 点击后调用 DeepSeek API 生成私教口吻的评价报告
- 断网或 API 失败时自动降级用本地模板

## 测试步骤

### 1. 安装最新 APK

```powershell
$adb = 'D:\Tools\AndroidDev\android-sdk\platform-tools\adb.exe'
$apk = 'D:\deepseek-harness\default-workspace\dance-app\app\build\outputs\apk\debug\app-debug.apk'
& $adb install -r $apk
```

或从 Web 下载地址：`http://192.168.0.46:8765/app.apk`

### 2. 完整流程测试

```powershell
# 启动 APP
& $adb shell am start -n com.dancetime.app/.MainActivity

# 点击「师生对比」（坐标 907, 2541）
& $adb shell input tap 907 2541

# 点击「选择视频」
& $adb shell input tap 617 511

# 在图库选一个师生同框视频（DCIM/duo_synthetic.mp4）
& $adb shell input tap 151 979

# 等待框选界面出现（约 4 秒），手动调整红框（老师）和蓝框（学生）位置
# 或直接点确认（坐标 1452, 1079）
& $adb shell input tap 1452 1079
```

### 3. 监控分析进度

```powershell
# 查看姿态识别进度
& $adb logcat -s PoseExtractor:D DanceScorer:D

# 预期输出：
# PoseExtractor: Duo extract: 41 frames, teacher=100%, student=100%
# DanceScorer: analyzeDuo complete: score=68.6, timeline=8, amplitude=8
```

### 4. 验证评分结果页

评分完成后应显示：
- 总分卡片（68 分左右）
- 关节详情（做得好 / 需改进）
- **新增：「✨ 查看 AI 教练详细报告」按钮（蓝色，56dp 高）**
- 「🔄 换一个视频」按钮（白底蓝边框）

截图验证按钮存在：
```powershell
& $adb shell screencap -p /sdcard/s.png
& $adb pull /sdcard/s.png screen-with-report-button.png
& $adb shell rm /sdcard/s.png
```

### 5. 点击报告按钮

```powershell
# 点击「查看 AI 教练详细报告」（约在中间偏上）
& $adb shell input tap 617 900
```

或手动点击该按钮。

### 6. 验证报告页内容

报告页应包含：
- **加载动画**："AI 教练正在分析..."（约 2-5 秒）
- **总分卡片**：大号分数 + 等级
- **综合评价**：2-3 句话，先夸优点
- **核心改进点**：3 个带编号的要点
- **这次先关注**：3-5 个问题卡片，每个包含：
  - 标题（如"左膝动作幅度不足"）
  - 时间范围（如"约第 0.4-0.5 秒"）
  - 问题描述
  - 💡 练习建议
- **五维度点评**：框架/核心/节奏/力量/协调，每项带分数和点评
- **Kiri 老师说**：结尾寄语

截图并检查内容：
```powershell
& $adb shell screencap -p /sdcard/s.png
& $adb pull /sdcard/s.png screen-report.png
& $adb shell rm /sdcard/s.png
```

### 7. 验证降级逻辑

关闭 Wi-Fi，重复步骤 2-6，报告页底部应显示：
> （本地生成，联网后可获得更详细的分析）

## 验证要点

### 客观数据准确性

报告里的数字应和评分页一致：
- 总分（68 左右）
- 关节偏差值
- 时间戳（对应时间轴问题定位）

### LLM 生成质量

- 文案流畅，有生动比喻（如"像拧紧的毛巾"）
- 练习建议具体可操作（不是"多加练习"这种空话）
- 时间范围引用了真实数据（"约第 X 秒"）

### 降级方案

- 断网时能正常显示报告
- 文案变成模板化但数据准确
- 底部有降级标记

## 日志关键点

```powershell
& $adb logcat -s DeepSeekClient:* ReportActivity:* PoseExtractor:*
```

成功路径的日志（这几行对应代码里实际的 Log 调用）：
```
PoseExtractor:  Duo extract: 41 frames, teacher=100%, student=100%
DeepSeekClient: 开始调用 DeepSeek API，分数=68.57, 有效帧=29
DeepSeekClient: Token 消耗: 输入=826, 输出=556
DeepSeekClient: 报告生成成功，问题项=3, 是否降级=false
```

Token 数可以和 PC 端实测值（输入 826 / 输出 556）对照，
数量级一致说明手机上调的是同一个模型、prompt 也没被截断。

降级时：
```
DeepSeekClient: API 失败，降级本地模板。原因: <具体错误>
```

原因字段能区分三种情况：
- `未配置 API Key` —— gradle.properties 里的 Key 没注入进去
- `java.net.UnknownHostException` 之类 —— 网络不通
- `HTTP 401/429/500: {...}` —— Key 无效、限流或服务端错误

## 已知问题

1. **API Key 安全**：当前 Key 已暴露在对话记录，建议重新生成后修改 `gradle.properties`
2. **图片输入未启用**：虽然 `deepseek-flash` 支持图片，但本次实现只用了文本（服装、表情类描述需要另外实现）
3. **视频片段播放**：时间戳数据已有，但没做播放器跳转功能

## 成本估算

每次生成报告约消耗：
- 输入 tokens：~800
- 输出 tokens：~500-600
- 费用：~0.002 元/次

## 文件位置

- APK：`dance-app/app/build/outputs/apk/debug/app-debug.apk`
- 下载地址：已同步到 `dance-web/app.apk`
- API Key 配置：`dance-app/gradle.properties`（需重新生成）
- 源码：
  - 详细分析：`app/src/main/java/com/dancetime/app/score/DuoAnalysis.java`
  - API 客户端：`app/src/main/java/com/dancetime/app/report/DeepSeekClient.java`
  - 报告 UI：`app/src/main/java/com/dancetime/app/ui/ReportActivity.java`
  - 降级模板：`app/src/main/java/com/dancetime/app/report/FallbackReportGenerator.java`
