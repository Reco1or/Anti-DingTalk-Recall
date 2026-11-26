# 钉钉反撤回（保留「已撤回」提示）

二改 [钉钉反撤回神器](https://github.com/kazutoiris/anti-dingtalk-recall) ：

- **反撤回**：别人撤回的消息，气泡、图片、语音、文件、转发、复制全部保持原样；
- **保留提示**：被撤回的消息下方仍然显示一行灰色「已撤回」，不会和正常消息混在一起；
- **撤回增强**：部分本不可撤回的内容也能撤回（服务端应该有校验，不一定能成功）

*开发版本：钉钉 9.0.10(versionCode 1282)*

## 免责声明

本项目仅用于学习 LSPosed 框架及 Android Hook 技术，
**不得用于侵犯他人隐私、窃取或监控他人消息、绕过平台安全机制、商业牟利或其他违法用途**。 
本项目需要 Root/LSPosed 环境， 可能导致钉钉崩溃或异常、账号被限制或封禁、设备不稳定或数据丢失；
本项目不会修改钉钉服务端数据，也不会主动上传、收集或外传消息内容；
本项目与钉钉及其关联公司无关；
**请自行评估并承担后果，作者不对因使用本项目造成的任何直接或间接损失承担责任。**
请仅在您拥有合法授权的设备和账号上使用，并在测试结束后自行卸载。如果所在
**国家或地区的法律禁止此类行为，请勿使用本项目。**

## 一、安装

- LSPosed 管理器（libxposed API >= 101）；
- 启用「钅丁钅丁」模块；
- 勾选作用域「钉钉」；
- 强制停止钉钉重新打开；

 ### 注意事项：
 「钉钉」无后台留存时系统可能仍然推送通知，但「钉钉」本身并没有接收到信息。\
  再次打开「钉钉」时，从服务端接收的就是一条“Msg has been recalled.”的文字信息。 \
  **所以如果想不丢被撤回信息的话，别杀「钉钉」的后台。**

## 二、构建

环境：

- JDK 25（build.gradle 的 source/target 是 25）
- Android SDK（`local.properties` 里配 `sdk.dir`）
- Gradle 由 wrapper 提供（9.6.0）

**注：要写kotlin请删除gradle.properties内的android.builtInKotlin=false**

## 三、调试

### 目录结构

```
anti-dingtalk-recall/
├── app/
│   ├── build.gradle
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/anti/dingtalk/recall/
│       │   ├── MainModule.java  # 入口 + hook + 灰字绘制 + 日志
│       │   ├── Metadata.java    # 宿主元数据 + item→Message 解包/文案（构造时加载）
│       │   └── Constants.java   # 常量：tag / 宿主类名 / 灰字文案与样式
│       ├── res/
│       │   ├── mipmap/icon.png      # 应用图标
│       │   └── values/strings.xml
│       └── resources/META-INF/xposed/
│           ├── java_init.list       # 入口类清单（必须与包名完全一致！）
│           ├── scope.list           # 作用域：com.alibaba.android.rimet
│           └── module.prop          # minApiVersion=101
├── README.md
├── gradlew / gradlew.bat
└── settings.gradle
```

模块所有日志的 tag 都是 `AntiDingtalkRecall`：

```bash
adb logcat -s AntiDingtalkRecall
```

LSPosed 自己的日志页里也能看到同样内容（`MainModule.doubleLog(...)` 里做了双写）。

---
