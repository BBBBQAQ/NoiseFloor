#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
底噪FM（PocketFM v3）自动化视觉回归脚本
=============================================

把每轮手工验收的流程固化成一条命令：
  安装交付包 -> 清库 -> 注入确定性测试数据 -> 按固定坐标驱动到 12 个画面状态
  -> 截图 -> 在关键区域取样亮度/饱和度/边缘突变 -> 与基线比较 -> 输出报告。

用法（需已连接 1080x2160 的模拟器/设备，或用 --avd 自动起停 rss30）：
    # 采集 + 比对现有基线
    python3 tools/visual_regression.py --avd rss30

    # 只分析 tools/visual_out 下已有截图（不连设备）
    python3 tools/visual_regression.py --no-capture

    # 重新记录基线（仅在确认本次改动就是期望外观时使用）
    python3 tools/visual_regression.py --avd rss30 --update-baseline

约定：
  - 设备屏幕 1080x2160，密度 420dpi（与交付设备同比例）；所有区域坐标均为该分辨率下的绝对像素。
  - 基准图与指标只对同一渲染环境（rss30 + swiftshader_indirect）有效，换镜像/真机需重录基线。
  - 动画类区域（灯池随音量脉动）给较宽容差；静态区域（键帽、盘面、顶栏墨色）给较严容差。
  - 退出码：0 = 全部指标在容差内；1 = 有指标超差或截图缺失。
"""
from __future__ import annotations

import argparse
import json
import os
import shlex
import shutil
import subprocess
import sys
import time
import warnings
from pathlib import Path

# Pillow 12 起 Image.getdata() 发出弃用警告；脚本只做只读取样，屏蔽以保持报告干净
warnings.filterwarnings("ignore", category=DeprecationWarning)

try:
    from PIL import Image
except ImportError:  # pragma: no cover
    print("缺少 Pillow：请先安装 python3 -m pip install pillow", file=sys.stderr)
    sys.exit(2)

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_APK = ROOT / "app" / "build" / "outputs" / "apk" / "debug" / "app-debug.apk"
DEFAULT_OUT = ROOT / "tools" / "visual_out"
DEFAULT_BASELINE = ROOT / "tools" / "visual_baseline.json"

PKG = "com.bbbbqaq.noisefloor"
ACTIVITY = f"{PKG}/com.bbbbqaq.noisefloor.MainActivity"
SCREEN_W, SCREEN_H = 1080, 2160
DENSITY = 420

# —— 确定性测试数据（v8 数据库结构：单集带 artworkUrl 与发布时间/首次收录时间；bindings 是表盘自动落位） ——
# show-a 绑定 97.6 MHz（频道 05.8），带一条 123s 的续播进度；ep-a1 用内置合成音源保证离线可播。
FIXTURE_SQL = """
DELETE FROM shows; DELETE FROM episodes; DELETE FROM bindings; DELETE FROM progress; DELETE FROM bookmarks;
DELETE FROM radio_stations;
INSERT INTO shows (id, showName, host, category, categoryTag, isQueued, queueAddedAt, hasNewUpdate, feedUrl, artworkUrl, summary, sortOrder, addedAt) VALUES
  ('show-a','晨间电台','主播A','对话','talk',0,0,0,'http://example.invalid/a.xml',NULL,'节目A简介',1,1767000000000),
  ('show-b','长尾夜话','主播B','故事','story',0,0,1,'http://example.invalid/b.xml',NULL,'节目B简介',2,1767000000000),
  ('show-c','设计漫谈','主播C','对话','design',0,0,0,'http://example.invalid/c.xml',NULL,'节目C简介',3,1767000000000);
INSERT INTO bindings VALUES ('show-a',97.6,1767000000000), ('show-c',99.4,1767000000000);
INSERT INTO episodes (id, showId, episodeLabel, title, durationSec, initialPositionSec, publishedLabel, summary, showNotes, chaptersJson, isUnplayed, audioUrl, sortOrder, artworkUrl) VALUES
  ('ep-a1','show-a','第2期','晨间电台测试单集一',600,0,'2 小时前','','','[]',1,'pocketfm-demo://episode/ep-a1?dur=600&tone=330',0,NULL),
  ('ep-a2','show-a','第1期','晨间电台测试单集二',400,0,'1 天前','','','[]',0,'pocketfm-demo://episode/ep-a2?dur=400&tone=440',1,NULL),
  ('ep-b1','show-b','第1期','长尾夜话测试单集',500,0,'3 小时前','','','[]',1,'pocketfm-demo://episode/ep-b1?dur=220',0,NULL),
  ('ep-c1','show-c','第3期','设计漫谈测试单集',300,0,'2 天前','','','[]',1,'pocketfm-demo://episode/ep-c1?dur=180',0,NULL);
INSERT INTO progress VALUES ('ep-a1',123,1767000000000);
"""
# v8：表盘自动入选依赖单集「发布时间 + 首次收录时间」。fixture 用当前时间写入固定偏移：
# 发布时间 = 2 小时前、首次收录 = 1 天前，三个订阅都算「最近 7 天有更新」而上表盘。
_FIXTURE_NOW_MS = int(time.time() * 1000)
FIXTURE_SQL += (
    "UPDATE episodes SET publishedAt = {pub}, firstSeenAt = {seen};\n".format(
        pub=_FIXTURE_NOW_MS - 2 * 3600 * 1000,
        seen=_FIXTURE_NOW_MS - 24 * 3600 * 1000,
    )
)

# —— 驱动步骤：坐标基于 1080x2160@420dpi 的固定布局 ——
# 每项: (动作, 参数, 截图状态名或 None)
CAPTURE_STEPS = [
    # 启动后自动落在 show-a 的 97.6 MHz 并播放合成音源：先拍播放态（灯池有光）
    ("screencap", None, "light_playing"),
    ("tap", (540, 1692), None),          # 中央主键：暂停
    ("sleep", 1.2, None),
    ("screencap", None, "light_paused"),
    ("tap", (76, 116), None),            # 顶栏左键：打开左侧滑出全屏菜单（默认落在「在听」）
    ("sleep", 1.6, None),
    ("screencap", None, "light_sheet"),
    # 切到「订阅」标签：3 列封面宫格（封面无退订胶囊，在听节目强调边框）
    ("tap", (461, 314), None),
    ("sleep", 1.0, None),
    ("screencap", None, "light_subscribe"),
    # 长按订阅宫格第一格：弹出菜单，首项（左上角）为「退订」
    ("longpress", (180, 780), None),
    ("sleep", 1.0, None),
    ("screencap", None, "light_subscribe_menu"),
    ("key", "4", None),                  # 返回键只收起宫格菜单，资料库面板仍在
    ("sleep", 0.8, None),
    ("tap", (146, 314), None),           # 切到「在听」标签（无框列表行）
    ("sleep", 0.9, None),
    # 长按在听第一行：弹出「查看单集 / 查看播客 / 移除列表」上下文菜单
    ("longpress", (540, 545), None),
    ("sleep", 1.0, None),
    ("screencap", None, "light_action_menu"),
    ("key", "4", None),                  # 返回键只收起长按菜单，资料库面板仍在
    ("sleep", 0.8, None),
    ("tap", (963, 137), None),           # 面板头部「完成」关闭
    ("sleep", 1.1, None),
    # 浅色态：点单集信息区打开「节目详情」大弹窗（PocketDialog），再按返回键收起
    ("tap", (540, 1316), None),
    ("sleep", 1.2, None),
    ("screencap", None, "light_notes"),
    ("key", "4", None),
    ("sleep", 1.0, None),
    ("tap", (978, 116), None),           # 顶栏右键：打开右侧滑出全屏菜单（设置）
    ("sleep", 1.5, None),
    ("tap", (916, 442), None),           # 主题开关：切到深色
    ("sleep", 1.5, None),
    ("key", "4", None),                  # 返回关闭设置面板
    ("sleep", 1.1, None),
    ("screencap", None, "dark_paused"),
    ("tap", (76, 116), None),
    ("sleep", 1.6, None),
    ("screencap", None, "dark_sheet"),
    # 深色下切「订阅」标签看宫格，再切回「在听」
    ("tap", (461, 314), None),
    ("sleep", 1.0, None),
    ("screencap", None, "dark_subscribe"),
    ("tap", (146, 314), None),
    ("sleep", 0.9, None),
    # 深色设置面板关闭后回主界面，再点单集信息区打开「节目详情」大弹窗（PocketDialog）
    ("key", "4", None),
    ("sleep", 1.1, None),
    ("tap", (540, 1316), None),
    ("sleep", 1.2, None),
    ("screencap", None, "dark_notes"),
    # 关闭弹窗后点顶部模式胶囊切到「调频 FM」：测试数据未订阅电台，呈现电台空态（深色）
    ("key", "4", None),
    ("sleep", 1.0, None),
    ("tap", (540, 316), None),
    ("sleep", 1.8, None),
    ("screencap", None, "radio_empty"),
]

# —— 指标定义 ——
# (指标名, 取样方式, 参数, 容差, 中文说明)
#   box_lum_mean/min/max : 矩形区域 (x0,y0,x1,y1) 的亮度均值/最小/最大（Rec.709 亮度，0–255）
#   box_sat_mean         : 矩形区域平均 HSV 饱和度（0–1），用于灯池暖光
#   col_edge_step        : 列剖面最大相邻亮度跳变，用于探测盘窗边框是否出现硬边高光
#   full_lum_mean        : 整屏平均亮度
METRICS = {
    "light_playing": [
        ("header_ink_min", "box_lum_min", (37, 84, 1043, 210), 4.0, "顶栏图标/标题最深墨色"),
        ("dial_mean_lum", "box_lum_mean", (80, 455, 1000, 675), 7.0, "视窗整体盘面亮度（含灯池）"),
        ("dial_upper_lum", "box_lum_mean", (150, 466, 420, 490), 5.0, "视窗上沿内壁"),
        ("key_face_lum", "box_lum_mean", (700, 1648, 730, 1668), 3.0, "白瓷副键键帽面亮度"),
        ("coral_face_lum", "box_lum_mean", (484, 1658, 504, 1678), 4.0, "橙色主键面亮度"),
        ("contact_shadow_lum", "box_lum_mean", (700, 1764, 760, 1780), 4.0, "白瓷副键底部接触影"),
        ("lamp_pool_sat", "box_sat_mean", (440, 595, 500, 645), 0.06, "播放态灯池暖光饱和度"),
        ("lamp_pool_lum", "box_lum_mean", (440, 595, 500, 645), 8.0, "播放态灯池亮度"),
        ("dial_top_edge_step", "col_edge_step", (300, 415, 495), 12.0, "视窗顶缘剖面最大亮度跳变（硬边检测）"),
    ],
    "light_paused": [
        ("header_ink_min", "box_lum_min", (37, 84, 1043, 210), 4.0, "顶栏图标/标题最深墨色"),
        ("dial_mean_lum", "box_lum_mean", (80, 455, 1000, 675), 5.0, "暂停盘面亮度"),
        ("dial_upper_lum", "box_lum_mean", (150, 466, 420, 490), 5.0, "视窗上沿内壁"),
        ("key_face_lum", "box_lum_mean", (700, 1648, 730, 1668), 3.0, "白瓷副键键帽面亮度"),
        ("coral_face_lum", "box_lum_mean", (484, 1658, 504, 1678), 4.0, "橙色主键面亮度"),
        ("contact_shadow_lum", "box_lum_mean", (700, 1764, 760, 1780), 4.0, "白瓷副键底部接触影"),
        ("lamp_pool_sat", "box_sat_mean", (440, 595, 500, 645), 0.05, "暂停态灯池残余暖色饱和度"),
        ("lamp_pool_lum", "box_lum_mean", (440, 595, 500, 645), 6.0, "暂停态灯池亮度"),
        ("screen_lower_lum", "box_lum_mean", (200, 2000, 880, 2060), 4.0, "底部机身底板亮度"),
        ("dial_top_edge_step", "col_edge_step", (300, 415, 495), 12.0, "视窗顶缘剖面最大亮度跳变（硬边检测）"),
    ],
    "dark_paused": [
        ("header_title_max_lum", "box_lum_max", (440, 100, 650, 200), 5.0, "顶栏标题最亮像素"),
        ("dial_mean_lum", "box_lum_mean", (80, 455, 1000, 675), 4.0, "深色盘面亮度"),
        ("dial_upper_lum", "box_lum_mean", (150, 466, 420, 490), 4.0, "深色视窗上沿内壁"),
        ("key_face_lum", "box_lum_mean", (700, 1648, 730, 1668), 4.0, "深色副键面亮度"),
        ("coral_face_lum", "box_lum_mean", (484, 1658, 504, 1678), 5.0, "深色橙色主键面亮度"),
        ("contact_shadow_lum", "box_lum_mean", (700, 1764, 760, 1780), 4.0, "深色副键底部接触影"),
        ("lamp_pool_lum", "box_lum_mean", (440, 595, 500, 645), 4.0, "深色暂停态灯池余量"),
        ("screen_lower_lum", "box_lum_mean", (200, 2000, 880, 2060), 3.0, "深色机身底板亮度"),
        ("dial_top_edge_step", "col_edge_step", (300, 415, 495), 8.0, "深色视窗顶缘剖面最大亮度跳变"),
    ],
    "light_sheet": [
        ("full_lum_mean", "full_lum_mean", None, 4.0, "整屏平均亮度（全屏菜单）"),
        ("sheet_bg_lum", "box_lum_mean", (300, 1400, 700, 1550), 4.0, "全屏菜单底色（磨砂底纹）"),
        ("panel_covers_header_bg", "box_lum_mean", (40, 84, 160, 210), 4.0, "顶栏左键原位已被菜单铺满"),
        ("list_row_bg_lum", "box_lum_mean", (700, 600, 860, 628), 5.0, "在听行区域底色（无框列表，仅分割线）"),
        ("sheet_title_max_lum", "box_lum_max", (430, 100, 650, 175), 6.0, "菜单标题最亮像素"),
        ("sheet_title_min_lum", "box_lum_min", (430, 100, 650, 175), 6.0, "菜单标题最深像素"),
    ],
    "dark_sheet": [
        ("full_lum_mean", "full_lum_mean", None, 4.0, "整屏平均亮度（深色全屏菜单）"),
        ("sheet_bg_lum", "box_lum_mean", (300, 1400, 700, 1550), 4.0, "深色全屏菜单底色"),
        ("panel_covers_header_bg", "box_lum_mean", (40, 84, 160, 210), 4.0, "顶栏左键原位已被菜单铺满"),
        ("list_row_bg_lum", "box_lum_mean", (700, 600, 860, 628), 5.0, "在听行区域底色（深色无框列表，仅分割线）"),
        ("sheet_title_max_lum", "box_lum_max", (430, 100, 650, 175), 6.0, "菜单标题最亮像素"),
        ("sheet_title_min_lum", "box_lum_min", (430, 100, 650, 175), 6.0, "菜单标题最深像素"),
    ],
    "light_subscribe": [
        ("full_lum_mean", "full_lum_mean", None, 4.0, "整屏平均亮度（浅色订阅宫格）"),
        ("cover1_bg_lum", "box_lum_mean", (90, 800, 200, 880), 4.0, "第 1 格封面底色（无封面回退图案）"),
        ("cover3_bg_lum", "box_lum_mean", (760, 800, 820, 870), 4.0, "第 3 格封面底色（3 列宫格第 3 列存在）"),
        ("cover1_topleft_lum", "box_lum_mean", (80, 640, 160, 700), 5.0, "第 1 格封面左上角区域亮度（无退订胶囊）"),
        ("active_border_min", "box_lum_min", (120, 606, 320, 622), 10.0, "在听节目封面上沿强调边框最深像素"),
        ("grid_title_min", "box_lum_min", (64, 936, 200, 976), 8.0, "封面下节目名最深像素（墨色文字）"),
    ],
    "light_subscribe_menu": [
        ("full_lum_mean", "full_lum_mean", None, 4.0, "整屏平均亮度（订阅宫格长按菜单弹出）"),
        ("menu_card_bg_lum", "box_lum_mean", (400, 1010, 560, 1100), 4.0, "宫格长按菜单卡片底色（右侧留白区）"),
        ("menu_danger_min_lum", "box_lum_min", (140, 1010, 290, 1085), 10.0, "菜单首项「退订」珊瑚色文字最深像素"),
        ("cover1_topleft_lum", "box_lum_mean", (80, 640, 160, 700), 5.0, "长按菜单弹出时第 1 格封面左上角保持干净"),
    ],
    "light_action_menu": [
        ("full_lum_mean", "full_lum_mean", None, 4.0, "整屏平均亮度（长按菜单弹出）"),
        ("row_bg_lum", "box_lum_mean", (700, 500, 900, 560), 5.0, "在听首行区域底色（无框列表，仅分割线）"),
        ("menu_card_bg_lum", "box_lum_mean", (380, 700, 560, 1000), 4.0, "长按菜单卡片底色（右侧留白区）"),
        ("menu_item_min_lum", "box_lum_min", (140, 700, 310, 780), 8.0, "菜单项「查看单集」文字最深像素"),
        ("menu_danger_min_lum", "box_lum_min", (140, 950, 310, 1030), 10.0, "菜单项「移除列表」珊瑚色文字最深像素"),
    ],
    "dark_subscribe": [
        ("full_lum_mean", "full_lum_mean", None, 4.0, "整屏平均亮度（深色订阅宫格）"),
        ("cover1_bg_lum", "box_lum_mean", (90, 800, 200, 880), 4.0, "深色第 1 格封面底色"),
        ("cover3_bg_lum", "box_lum_mean", (760, 800, 820, 870), 4.0, "深色第 3 格封面底色"),
        ("grid_title_max", "box_lum_max", (64, 936, 200, 976), 8.0, "深色封面下节目名最亮像素"),
    ],
    "light_notes": [
        ("full_lum_mean", "full_lum_mean", None, 4.0, "整屏平均亮度（浅色节目详情弹窗）"),
        ("notes_card_bg_lum", "box_lum_mean", (300, 1300, 700, 1500), 4.0, "弹窗卡片底色（浅色磨砂面）"),
        ("notes_outside_lum", "box_lum_mean", (40, 90, 160, 140), 4.0, "弹窗外主界面被遮罩压暗"),
        ("notes_title_max_lum", "box_lum_max", (430, 255, 650, 320), 6.0, "弹窗标题最亮像素"),
        ("notes_title_min_lum", "box_lum_min", (430, 255, 650, 320), 6.0, "弹窗标题最深像素"),
        ("notes_seg_thumb_lum", "box_lum_mean", (130, 660, 340, 706), 5.0, "分段控件选中底块亮度（深色拇指块）"),
        ("notes_done_min_lum", "box_lum_min", (880, 266, 964, 296), 8.0, "右上「完成」强调色文字最深像素"),
    ],
    "radio_empty": [
        ("full_lum_mean", "full_lum_mean", None, 4.0, "整屏平均亮度（深色调频空态）"),
        ("radio_bg_lum", "box_lum_mean", (200, 1700, 800, 1800), 4.0, "空态下部机身底色"),
        ("radio_dial_lum", "box_lum_mean", (80, 455, 1000, 675), 5.0, "调频盘窗整体亮度（98.0 MHz 空盘）"),
        ("radio_empty_title_max_lum", "box_lum_max", (400, 1150, 680, 1200), 6.0, "「还没有订阅电台」最亮像素"),
        ("radio_empty_cta_lum", "box_lum_mean", (450, 1355, 630, 1405), 5.0, "「去发现添加」强调胶囊底色亮度"),
    ],
    "dark_notes": [
        ("full_lum_mean", "full_lum_mean", None, 4.0, "整屏平均亮度（深色节目详情弹窗）"),
        ("notes_card_bg_lum", "box_lum_mean", (300, 1300, 700, 1500), 4.0, "弹窗卡片底色（磨砂深色面）"),
        ("notes_outside_lum", "box_lum_mean", (40, 90, 160, 140), 4.0, "弹窗外主界面被遮罩压暗"),
        ("notes_title_max_lum", "box_lum_max", (430, 255, 650, 320), 6.0, "弹窗标题最亮像素"),
        ("notes_title_min_lum", "box_lum_min", (430, 255, 650, 320), 6.0, "弹窗标题最深像素"),
        ("notes_seg_thumb_lum", "box_lum_mean", (130, 660, 340, 706), 5.0, "分段控件选中底块亮度"),
    ],
}


# ———————————————————————— 基础工具 ————————————————————————

def run(cmd, *, check=True, binary=False, timeout=60):
    """执行命令，返回 stdout（bytes 或 str）。"""
    res = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=timeout)
    if check and res.returncode != 0:
        raise RuntimeError(
            f"命令失败（{res.returncode}）: {' '.join(map(str, cmd))}\n"
            f"{res.stderr.decode('utf-8', 'replace')[:800]}"
        )
    return res.stdout if binary else res.stdout.decode("utf-8", "replace")


def adb(args, *, check=True, binary=False, timeout=60):
    return run(["adb", *args], check=check, binary=binary, timeout=timeout)


def find_adb():
    if shutil.which("adb"):
        return
    for cand in (Path.home() / "android-sdk/platform-tools/adb", Path("/usr/local/bin/adb")):
        if cand.exists():
            os.environ["PATH"] = f"{cand.parent}:{os.environ.get('PATH', '')}"
            return
    sys.exit("找不到 adb：请把 platform-tools 加入 PATH")


def device_ready() -> bool:
    return "device" in adb(["devices"], check=False)


def start_emulator(avd: str):
    """无窗口启动模拟器并等待开机完成。"""
    sdk = Path(os.environ.get("ANDROID_HOME", str(Path.home() / "android-sdk")))
    emulator = sdk / "emulator" / "emulator"
    if not emulator.exists():
        sys.exit(f"找不到模拟器程序：{emulator}")
    env = dict(os.environ)
    env.setdefault("ANDROID_SDK_ROOT", str(sdk))
    env.setdefault("ANDROID_AVD_HOME", str(Path.home() / ".android/avd"))
    print(f"[模拟器] 启动 {avd} …")
    proc = subprocess.Popen(
        [
            str(emulator), "-avd", avd, "-no-window", "-no-audio", "-no-boot-anim",
            "-gpu", "swiftshader_indirect", "-no-snapshot-save",
        ],
        env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
    )
    adb(["wait-for-device"], timeout=180)
    for _ in range(90):
        if adb(["shell", "getprop", "sys.boot_completed"], check=False).strip() == "1":
            print("[模拟器] 开机完成")
            return proc
        time.sleep(2)
    proc.terminate()
    sys.exit("模拟器 180s 内未完成启动")


def stop_emulator(proc):
    if proc is None:
        return
    adb(["emu", "kill"], check=False)
    try:
        proc.wait(timeout=20)
    except Exception:
        proc.terminate()
    print("[模拟器] 已关闭")


def sh(device_cmd: str) -> str:
    """执行设备 shell 命令（参数会被整体加引号，避免本地 shell 再解释）。"""
    return adb(["shell", device_cmd])


def sqlite_exec(sql: str):
    """通过 run-as 在应用私有目录执行 SQL（需 debug 包）。"""
    quotted = shlex.quote(sql)
    out = adb(["shell", f"run-as {PKG} sqlite3 databases/noise_floor.db {quotted}"])
    return out


def screencap(workdir: Path, state: str):
    png = adb(["exec-out", "screencap", "-p"], binary=True, timeout=30)
    if not png.startswith(b"\x89PNG"):
        raise RuntimeError(f"{state}: screencap 返回的不是 PNG（{len(png)} bytes）")
    path = workdir / f"{state}.png"
    path.write_bytes(png)
    return path


def capture_all(apk: Path, workdir: Path):
    """驱动设备走完 12 个固定画面状态，返回 {状态名: 截图路径}。"""
    if not apk.exists():
        sys.exit(f"找不到 APK：{apk}")
    print(f"[安装] {apk}")
    adb(["install", "-r", str(apk)], timeout=180)
    adb(["shell", "wm", "density", str(DENSITY)])
    # 清库后先启动一次让 Room 建表（v7），再停掉注入测试数据
    adb(["shell", "pm", "clear", PKG], check=False)
    adb(["shell", "am", "start", "-n", ACTIVITY])
    time.sleep(6)
    adb(["shell", "am", "force-stop", PKG])
    sqlite_exec(FIXTURE_SQL)
    rows = sqlite_exec("SELECT (SELECT COUNT(*) FROM shows), (SELECT COUNT(*) FROM bindings), (SELECT COUNT(*) FROM progress);").strip()
    print(f"[测试数据] shows|bindings|progress = {rows}")
    adb(["shell", "am", "start", "-n", ACTIVITY])
    time.sleep(7)

    shots = {}
    for action, arg, state in CAPTURE_STEPS:
        if action == "screencap":
            path = screencap(workdir, state)
            shots[state] = path
            print(f"[截图] {state}.png")
        elif action == "tap":
            adb(["shell", "input", "tap", str(arg[0]), str(arg[1])])
        elif action == "longpress":
            adb(["shell", "input", "swipe", str(arg[0]), str(arg[1]), str(arg[0]), str(arg[1]), "800"])
        elif action == "key":
            adb(["shell", "input", "keyevent", str(arg)])
        elif action == "sleep":
            time.sleep(float(arg))
    failures = adb(["logcat", "-d", "-t", "600"], check=False)
    bad = [ln for ln in failures.splitlines() if "FATAL EXCEPTION" in ln or "ClassNotFoundException" in ln]
    if bad:
        print("[警告] logcat 出现崩溃/类缺失：", *bad[:3], sep="\n  ")

    # 收尾：还原设备状态
    adb(["shell", "pm", "clear", PKG], check=False)
    adb(["shell", "wm", "density", "reset"], check=False)
    return shots


# ———————————————————————— 指标计算 ————————————————————————

def luminance(rgb):
    r, g, b = rgb
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def saturation(rgb):
    r, g, b = rgb
    mx, mn = max(rgb), min(rgb)
    return 0.0 if mx == 0 else (mx - mn) / mx


def measure(img: Image.Image, kind: str, arg):
    if kind == "full_lum_mean":
        px = list(img.resize((90, 180)).getdata())
        return sum(luminance(p) for p in px) / len(px)
    if kind == "box_lum_mean" or kind == "box_sat_mean":
        px = list(img.crop(arg).getdata())
        fn = luminance if kind == "box_lum_mean" else saturation
        return sum(fn(p) for p in px) / len(px)
    if kind == "box_lum_min":
        return min(luminance(p) for p in img.crop(arg).getdata())
    if kind == "box_lum_max":
        return max(luminance(p) for p in img.crop(arg).getdata())
    if kind == "col_edge_step":
        x, y0, y1 = arg
        vals = [luminance(img.getpixel((x, y))) for y in range(y0, y1)]
        return max(abs(vals[i + 1] - vals[i]) for i in range(len(vals) - 1))
    raise ValueError(f"未知取样方式：{kind}")


def analyze(shots_paths: dict, workdir: Path):
    report = {}
    for state, specs in METRICS.items():
        path = shots_paths.get(state) or (workdir / f"{state}.png")
        if not Path(path).exists():
            print(f"[错误] 缺少状态截图：{state}（{path}）")
            sys.exit(1)
        img = Image.open(path).convert("RGB")
        if img.size != (SCREEN_W, SCREEN_H):
            print(f"[错误] {state} 尺寸 {img.size} ≠ 期望 {(SCREEN_W, SCREEN_H)}（需要 1080x2160@420dpi 设备）")
            sys.exit(1)
        report[state] = {
            name: round(measure(img, kind, arg), 2)
            for name, kind, arg, _tol, _label in specs
        }
    return report


def main():
    ap = argparse.ArgumentParser(description="底噪FM 自动化视觉回归")
    ap.add_argument("--apk", type=Path, default=DEFAULT_APK, help="待测 APK 路径")
    ap.add_argument("--out", type=Path, default=DEFAULT_OUT, help="截图与报告输出目录")
    ap.add_argument("--baseline", type=Path, default=DEFAULT_BASELINE, help="基线 JSON 路径")
    ap.add_argument("--avd", default=None, help="自动启动的 AVD 名称（如 rss30）；已在运行时自动复用")
    ap.add_argument("--keep-emulator", action="store_true", help="结束后保留模拟器")
    ap.add_argument("--no-capture", action="store_true", help="只用已有截图分析，不连接设备")
    ap.add_argument("--update-baseline", action="store_true", help="把本次实测值写为基线")
    args = ap.parse_args()

    find_adb()
    out_dir: Path = args.out
    out_dir.mkdir(parents=True, exist_ok=True)

    emu_proc = None
    if args.no_capture:
        shots = {s: out_dir / f"{s}.png" for s in METRICS}
    else:
        if not device_ready():
            if not args.avd:
                sys.exit("没有已连接的设备：请先启动模拟器，或加 --avd rss30 让脚本起停")
            emu_proc = start_emulator(args.avd)
        try:
            shots = capture_all(args.apk, out_dir)
        finally:
            if emu_proc is not None and not args.keep_emulator:
                stop_emulator(emu_proc)

    actual = analyze(shots, out_dir)
    report_path = out_dir / "report.json"

    if args.update_baseline:
        args.baseline.write_text(
            json.dumps(actual, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
        )
        print(f"[基线] 已更新 {args.baseline}")
        report_path.write_text(
            json.dumps({"actual": actual, "passed": True, "updated": True}, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8",
        )
        sys.exit(0)

    if not args.baseline.exists():
        sys.exit(f"基线不存在：{args.baseline}（首次使用请加 --update-baseline）")
    baseline = json.loads(args.baseline.read_text(encoding="utf-8"))

    rows, failed = [], []
    for state, specs in METRICS.items():
        base_state = baseline.get(state, {})
        for name, _kind, _arg, tol, label in specs:
            cur = actual[state][name]
            if name not in base_state:
                rows.append((state, name, label, cur, None, None, None, "缺少基线"))
                failed.append(f"{state}.{name}: 基线缺项")
                continue
            ref = float(base_state[name])
            delta = cur - ref
            ok = abs(delta) <= tol
            rows.append((state, name, label, cur, ref, delta, tol, "OK" if ok else "超差"))
            if not ok:
                failed.append(f"{state}.{name}: 实测 {cur} / 基线 {ref}，Δ={delta:+.2f} 超出容差 ±{tol}（{label}）")

    # —— 报告输出 ——
    print("\n" + "=" * 72)
    print("视觉回归报告（实测 vs 基线）")
    print("=" * 72)
    last_state = None
    for state, name, label, cur, ref, delta, tol, status in rows:
        if state != last_state:
            print(f"\n[{state}]")
            last_state = state
        if ref is None:
            print(f"  {status:4s} {label:<24s} 实测 {cur:>7.2f}  基线  —")
        else:
            print(f"  {status:4s} {label:<24s} 实测 {cur:>7.2f}  基线 {ref:>7.2f}  Δ {delta:>+6.2f}  容差 ±{tol:g}")

    passed = not failed
    print("\n" + ("通过：全部指标在容差内" if passed else f"未通过：{len(failed)} 项超差"))
    for f in failed:
        print("  - " + f)

    report_path.write_text(
        json.dumps(
            {
                "passed": passed,
                "actual": actual,
                "baseline": baseline,
                "failures": failed,
            },
            ensure_ascii=False,
            indent=2,
        ) + "\n",
        encoding="utf-8",
    )
    print(f"\n截图与报告：{out_dir}")
    sys.exit(0 if passed else 1)


if __name__ == "__main__":
    main()
