<p align="center">
  <img src="docs/icon.png" width="128" alt="底噪 Noise Floor 图标">
</p>

<h1 align="center">底噪 · Noise Floor</h1>

<p align="center"><em>一台装在手机里的旧收音机。</em></p>

---

底噪，是收音机没有信号时那一层沙沙的电流声。它什么也没有说，却装着我们听过的许多个夜晚。

**Noise Floor** 把一台旧收音机放进了手机：玻璃表盘、车削铝旋钮、瓷白按键，还有一颗微亮的指示灯。白天用它听播客；夜里拧动旋钮，从 88 慢慢走到 108，拾起散落在频段里的电台，也拾起一些被时间盖住的声音。

## 界面

| 浅色 · 播客 | 浅色 · 调频 | 深色 · 播客 | 深色 · 调频 |
| :---: | :---: | :---: | :---: |
| ![浅色播客](docs/screenshots/light-podcast.jpg) | ![浅色调频](docs/screenshots/light-radio.jpg) | ![深色播客](docs/screenshots/dark-podcast.jpg) | ![深色调频](docs/screenshots/dark-radio.jpg) |
| 节目在播，表盘透出一点暖光 | 转动旋钮，停在一个陌生的频点 | 夜里关灯后的样子 | 88.6 MHz，夜航电台 |

| 播客库 | 节目详情 |
| :---: | :---: |
| ![播客库](docs/screenshots/light-library.jpg) | ![节目详情](docs/screenshots/light-detail.jpg) |
| 订阅、更新、发现与下载 | 单集、简介与往期 |

## 功能

- **播客**：通过 RSS 链接或 Apple 播客目录订阅节目，支持倍速、快进快退、断点续播与离线下载。
- **调频 FM**：内置电台列表，拖动表盘或旋钮选台，支持自动漫游。
- **资料库**：订阅、在听、下载与收听记录集中管理，支持本地备份与恢复。
- **播放**：后台播放与通知栏控制（Media3），带按键音效与触感反馈。
- **主题**：浅色如象牙瓷面，深色如夜色里的机壳，两套主题各自绘制光影。

## 构建

需要 JDK 17 与 Android SDK 34（build-tools 34.0.0）。

```bash
gradle :app:assembleDebug --no-daemon
```

产物位于 `app/build/outputs/apk/debug/app-debug.apk`。推送到 `main` 分支后，GitHub Actions 会自动构建并上传 `NoiseFloor-debug-apk` 构件。

## 技术栈

- Kotlin + Jetpack Compose（Material 3）
- Media3 / ExoPlayer（播放与媒体会话）
- Room（数据库）、DataStore（偏好设置）
- 自绘材质与光影：`OpticalMaterialEngine` 在启动时离屏烘焙贴图，界面不依赖外部图片资源

## 目录

- `app/src/main/java/com/bbbbqaq/noisefloor/ui/`：界面、材质与主题
- `app/src/main/java/com/bbbbqaq/noisefloor/playback/`：播放服务与控制器
- `app/src/main/java/com/bbbbqaq/noisefloor/data/`：数据库、RSS 解析、电台、下载与备份
- `docs/`：图标与界面截图
- `tools/visual_regression.py`：视觉回归脚本（需 1080×2160 模拟器）

## 许可证

[MIT](LICENSE)
