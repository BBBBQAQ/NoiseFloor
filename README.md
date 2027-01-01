# 底噪FM · Pocket FM

一个 Android 播客与调频 FM 播放器，界面做成一台实体收音机的样子：调频表盘、调谐与音量旋钮、实体按键和指示灯，支持深色、浅色两套主题。

## 功能

- **播客**：通过 RSS 链接或 Apple 播客目录订阅节目，支持倍速、快进快退、断点续播、离线下载。
- **调频 FM**：内置电台列表，拖动表盘或旋钮选台，支持自动漫游。
- **资料库**：订阅、下载、收听记录集中管理，支持本地备份与恢复。
- **播放**：后台播放与通知栏控制（Media3），带按键音效与触感反馈。

## 构建

需要 JDK 17 与 Android SDK 34（build-tools 34.0.0）。

```bash
gradle :app:assembleDebug --no-daemon
```

产物位于 `app/build/outputs/apk/debug/app-debug.apk`。推送到 `main` 分支后，GitHub Actions 会自动构建并上传 `PocketFM-v3-debug-apk` 构件。

## 技术栈

- Kotlin + Jetpack Compose（Material 3）
- Media3 / ExoPlayer（播放与媒体会话）
- Room（数据库）、DataStore（偏好设置）
- 自绘材质与光影：`OpticalMaterialEngine` 在启动时离屏烘焙贴图，界面不依赖外部图片资源

## 目录

- `app/src/main/java/com/bbbbqaq/noisefloor/ui/`：界面、材质与主题
- `app/src/main/java/com/bbbbqaq/noisefloor/playback/`：播放服务与控制器
- `app/src/main/java/com/bbbbqaq/noisefloor/data/`：数据库、RSS 解析、电台、下载与备份
- `tools/visual_regression.py`：视觉回归脚本（需 1080×2160 模拟器）

## 许可证

[MIT](LICENSE)
