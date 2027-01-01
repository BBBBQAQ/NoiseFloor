<p align="center">
  <img src="docs/banner.jpg" alt="底噪 · Noise Floor — 一台装在手机里的旧收音机" width="100%">
</p>

---

一百多年前，电磁波第一次穿过空气，让人在寂静中听见了远方。木匣子随后亮起微光，把人声与乐曲带进客厅；而在频点与频点之间，总铺着一层细密的电流声——那是信号还没抵达的留白，叫作底噪。

记忆里的电台，声音总要自己去寻。手指拧动旋钮，指针滑过 88 到 108，穿过嘈杂与沉默，等一段前奏或人声从杂音里缓缓浮现。

傍晚的报时、深夜床头的微光，就这样安静地接住了一个个偶然撞见的夜晚。

如今声音来得太快，Noise Floor（底噪）想留住这点旧日仪式。它在手机里造了一台旧收音机：玻璃表盘、车削铝旋钮，播放时亮起一池暖光。

无论是听播客，还是在调频间漫游，都把「选台」的慢重新还给你。

那些电波从未走远，只是退到所有声音背后。

**沙沙作响，隐入人心**

## 下载

安装包见 [Releases](https://github.com/BBBBQAQ/NoiseFloor/releases/latest)，或直接下载 [NoiseFloor-v1.0.1.apk](https://github.com/BBBBQAQ/NoiseFloor/releases/download/v1.0.1/NoiseFloor-v1.0.1.apk)。

Android 8.0 及以上，使用正式密钥签名。若此前装过 debug 签名版本，需要先卸载再安装。

## 界面

| 播客 | 调频 |
| :---: | :---: |
| ![播客](docs/screenshots/light-podcast.jpg) | ![调频](docs/screenshots/light-radio.jpg) |
| 节目在播，表盘透出一点暖光 | 转动旋钮，停在一个陌生的频点 |

| 播客库 | 节目详情 |
| :---: | :---: |
| ![播客库](docs/screenshots/light-library.jpg) | ![节目详情](docs/screenshots/light-detail.jpg) |
| 订阅、更新、发现与下载 | 单集、章节与往期 |

深色主题——同一套界面，只是换了一种光线：

| 播客 | 调频 |
| :---: | :---: |
| ![深色主题 · 播客](docs/screenshots/dark-podcast.jpg) | ![深色主题 · 调频](docs/screenshots/dark-radio.jpg) |
| 关灯之后的播客界面 | 关灯之后的调频界面 |

## 设计亮点

- **一台真的收音机**：界面不是一叠卡片，而是一块嵌着玻璃表盘、旋钮、按键与喇叭点阵的机身。所有零件的位置、比例与明暗都按同一套左上主光推导，转动旋钮时金属反光的方向不会跟着乱跑。
- **离屏烘焙的材质**：`OpticalMaterialEngine` 在启动时于 CPU 上逐像素烘焙十几张贴图——车削铝的同心刀纹、按键的法线光照与双层投影、玻璃表盘的内壁弧影、喇叭凹孔与微光指示灯，之后每帧只是贴图合成，120Hz 下没有实时模糊开销，也不依赖任何外部图片素材。
- **会呼吸的玻璃表盘**：刻度与数字像丝印在厚玻璃背后，陶土色指针悬在刻度上方投下一层柔边半影；播放时表盘透出一池暖光，暂停则慢慢熄灭。
- **一体式模式拨钮**：滑槽是一条完整的彩色缎带，调频绿与播客珊瑚的分界压在圆钮下面，钮滑到哪里颜色就换到哪里；丝印文字印在滑条上随钮平移，投影随速度拖尾，按下时收紧。拨钮与界面换面共用同一条 560ms 时间线。
- **慢下来的切换**：播客与调频之间没有硬切，旧内容先退场，表盘、读数、节目信息与控制键自上而下依次换面，全程不位移、不缩放，只有光与墨的交替。
- **两套性格**：浅色是象牙瓷面与暖灰阴影，深色是夜色机壳与深石墨圆钮；两套主题各自绘制，而不是简单反色。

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

正式签名包：

```bash
gradle :app:assembleRelease --no-daemon
```

签名信息从项目根目录的 `keystore.properties`（或 `~/.pocketfm-build/keystore/keystore.properties`）读取，也可以用环境变量 `RELEASE_KEYSTORE_FILE`、`RELEASE_KEYSTORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD` 提供；未配置密钥时 release 包会退回 debug 签名。产物位于 `app/build/outputs/apk/release/app-release.apk`。

## 技术栈

- Kotlin + Jetpack Compose（Material 3）
- Media3 / ExoPlayer（播放与媒体会话）
- Room（数据库）、DataStore（偏好设置）
- 自绘材质与光影：`OpticalMaterialEngine` 在启动时离屏烘焙贴图，界面不依赖外部图片资源

## 目录

- `app/src/main/java/com/bbbbqaq/noisefloor/ui/`：界面、材质与主题
- `app/src/main/java/com/bbbbqaq/noisefloor/playback/`：播放服务与控制器
- `app/src/main/java/com/bbbbqaq/noisefloor/data/`：数据库、RSS 解析、电台、下载与备份
- `docs/`：图标、横幅与界面截图
- `tools/visual_regression.py`：视觉回归脚本（需 1080×2160 模拟器）

## 许可证

[MIT](LICENSE)
