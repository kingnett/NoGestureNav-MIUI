# GestureGuard（手势守卫）

一个 [LSPosed](https://github.com/LSPosed/LSPosed) / Xposed 模块：**按 App 精细禁用全面屏手势**，并在指定 App 内通过「音量上 + 音量下」组合键强制退出该 App。

只在用户勾选的 App 内拦截手势，其它任何地方系统手势保持原样。

---

## 功能

- ✅ 禁用**底部上滑回桌面**（核心功能，系统级 Hook）
- ✅ 禁用**上滑进入最近任务**
- ✅ 可选禁用**侧滑返回**
- ✅ 选中 App 内 **音量上 + 音量下同时按 → 强制退出该 App**
- ✅ 在模块 App 内选择目标软件（支持第三方 App）
- ✅ 未勾选的 App 完全不受影响

## 原理

经真机反编译确认，MIUI / HyperOS 的全面屏手势运行在**桌面进程 `com.miui.home`**，而非 SystemUI。因此本模块按进程分发 Hook：

| 手势 / 功能 | 进程 | Hook 点 |
| --- | --- | --- |
| 底部上滑回桌面 / 最近任务 | `com.miui.home` | `NavStubView.appTouchResolution(MotionEvent, int)` |
| 侧滑返回（MIUI） | `com.miui.home` | `GesturesBackTouchProcessor.processPointerEvent(...)` |
| 侧滑返回（AOSP 兜底） | SystemUI | `EdgeBackGestureHandler.onInputEvent` |
| 音量上 + 下退出 | system_server | `PhoneWindowManager.interceptKeyBeforeQueueing` |

前台 App 通过 `NavStubView.getRunningTaskForGesture()` 精确识别，只在勾选的 App 内拦截。配置通过 `ContentProvider` 跨进程传递，绕开 SELinux 对普通文件的访问限制。

> Hook 点基于 MIUI / Android 16 当前版本；系统大版本更新后类名/方法可能变化，已提供 AOSP Quickstep 兜底路径。

---

## 安装与使用

1. 环境要求：已 Root 并装有 LSPosed（Zygisk 版，API 82+）。
2. 安装 [releases/GestureGuard-v2-signed.apk](releases/GestureGuard-v2-signed.apk)。
3. 打开「手势守卫」App → 勾选要禁用手势的 App → 选择需要的手势开关 → **点保存**。
4. 打开 LSPosed → 模块 → 启用本模块 → **作用域勾选**：
   - `桌面 / com.miui.home`（**最关键**，MIUI 手势处理进程）
   - `系统框架 / android`（即 system_server，音量组合键退出依赖它）
   - `System UI / com.android.systemui`（AOSP 侧滑返回兜底）
5. **重启手机**（改作用域后必须重启）。
6. 重启后 LSPosed 日志过滤 `NoGestureNav`，应看到 `[Launcher] installed for com.miui.home` 与 `[Framework] installed for android`。

### 验证

- 进入已勾选的 App → 底部上滑：不回桌面。
- 侧滑返回（若开启）：不返回。
- 音量上 + 下同时按：当前 App 被强制停止并退回桌面。
- 未勾选的 App：手势和音量键全部保持系统原样。

### 可调项

| 选项 | 默认 | 说明 |
| --- | --- | --- |
| 总开关 | 开 | 关闭后模块等于没装 |
| 禁用底部上滑回桌面 | 开 | 核心功能 |
| 禁用上滑进入最近任务 | 开 | |
| 禁用侧滑返回 | 关 | MIUI 侧滑返回，按需开启 |
| 音量上+下退出 | 开 | 系统层组合键强制停止 |

---

## 编译

仓库自带 Gradle Wrapper，克隆后可直接编译（需 JDK 17 + Android SDK Platform 34 / Build Tools 34.0.0）：

```bash
# 让 gradlew 指向你的 SDK：新建 local.properties（不会提交）
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

# Linux / macOS
./gradlew assembleRelease

# Windows
gradlew.bat assembleRelease
```

产物为未签名包 `app/build/outputs/apk/release/app-release-unsigned.apk`。如需签名：

```bash
apksigner sign --ks your-key.jks --out GestureGuard-signed.apk \
  app/build/outputs/apk/release/app-release-unsigned.apk
```

或用 Android Studio 打开工程，`Build > Generate Signed Bundle / APK` 直接签名出包。Xposed API（`app/libs/api-82.jar`）已随仓库提供，离线即可编译。

---

## 已知限制与风险

- 勾 `android`（system_server）属于高风险作用域；模块对关键路径做了 try-catch 保护，Hook 失败只跳过、不崩溃系统，但仍建议了解风险后再启用。
- 配置跨进程读取依赖模块 App 里点过「保存」；首次安装未保存时目标列表为空 → 不拦截任何 App。
- 仅供个人设备合法定制与学习研究使用，请勿用于侵害他人设备。

## 许可

[MIT](LICENSE)
