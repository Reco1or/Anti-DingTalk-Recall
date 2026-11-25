# 钉钉反撤回（保留「已撤回」提示）

二改 [钉钉反撤回神器](https://github.com/kazutoiris/anti-dingtalk-recall) ：

- **反撤回**：别人撤回的消息，气泡、图片、语音、文件、转发、复制全部保持原样；
- **保留提示**：被撤回的消息下方仍然显示一行灰色「已撤回」，不会「悄悄消失」；

> 调试版本：钉钉 8.3.7（versionCode 1234）
> 
> 分析版本：钉钉 9.0.5（versionCode 1280）
>
>仅供学习 Android Hook 技术使用，请勿用于侵犯他人隐私。

---

## 一、目录结构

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
│           └── module.prop          # minApiVersion=102
├── README.md
├── doc/
│   └── libxposed-api.md       # libxposed API 速查（入口、hook、invoker、module.prop）
├── gradlew / gradlew.bat
└── settings.gradle
```

---

## 二、构建

环境：

- JDK 25（build.gradle 的 source/target 是 25）
- Android SDK（`local.properties` 里配 `sdk.dir`）
- Gradle 由 wrapper 提供（9.6.0）

> !!要写kotlin请删除gradle.properties内的android.builtInKotlin=false

```bash
./gradlew assembleRelease
```

产物：`app/build/outputs/apk/release/app-release.apk`

---

## 三、安装与启用

1. **LSPosed 管理器（libxposed API >= 101）**；
2. **启用「钅丁钅丁」模块**；
3. **勾选作用域「钉钉」**；
4. **强制停止钉钉重新打开**。

---

## 四、调试

模块所有日志的 tag 都是 `AntiDingtalkRecall`：

```bash
adb logcat -s AntiDingtalkRecall
```

LSPosed 自己的日志页里也能看到同样内容（`MainModule.doubleLog(...)` 里做了双写）。

---

## 五、待办

- **灰字覆盖层**：`RelativeLayout` / `FrameLayout` 分支是贴底覆盖，不改变条目高度。
  实测时间/已读不被遮挡，但那是因为宿主底部本来留了空白；换消息类型、换主题或大字号后
  可能压住内容。暂未实施，候选方案：
  1. 加灰字时给条目补底部 padding，摘除时还原（改动可控，但要处理宿主自己改 padding 的情况）；
  2. 把原条目内容包进垂直 `LinearLayout`，灰字作为第二行（最彻底，但会改视图树）；
  3. 在条目内部找真正的内容容器，把灰字插到容器之后（需要按布局适配，宿主改布局就失效）。
- **View 操作假设 UI 线程**：`findTip` / `updateTip` / `attachTip` 都会读写
  `View` 树，隐含前提是 `ChatItemAdapter.getView` 在 UI 线程调用。正常 ListView 成立，
  但 hook 本身不保证线程；如果宿主在后台线程预加载/绑定，可能抛
  `CalledFromWrongThreadException`，或者在抛异常前就把 View 树改坏。`Metadata` 的
  `itemMessageFields` 缓存只保护字段缓存，保护不了 View 树。候选方案：检测
  `Looper.myLooper() != Looper.getMainLooper()` 时直接跳过；或用 `itemView.post(...)`
  回主线程，但要处理 ListView 复用，runnable 执行时必须校验 position/绑定 token，
  避免给复用后的另一条消息加灰字。
