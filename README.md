<p align="center">
  <img src="docs/icon.png" width="76" alt="HavenX icon" />
</p>

<h1 align="center">HavenX</h1>

<p align="center">
  免费开源的 Android 终端与远程桌面客户端 — 支持 SSH、Mosh、ET、SFTP/SMB、VNC 与 RDP
</p>

<p align="center">
  <a href="https://github.com/hension-code/HavenX/releases/latest"><img src="https://img.shields.io/github/v/release/hension-code/HavenX?style=flat-square&label=Android" alt="Release" /></a>
  <a href="https://github.com/hension-code/HavenX/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/hension-code/HavenX/ci.yml?branch=main&style=flat-square&label=CI" alt="CI" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/hension-code/HavenX?style=flat-square" alt="License" /></a>
  <a href="https://github.com/hension-code/HavenXForWindows"><img src="https://img.shields.io/badge/Windows%20桌面版-HavenXForWindows-2563eb?style=flat-square" alt="HavenX for Windows" /></a>
</p>

> [!TIP]
> **配套桌面端**：欢迎体验同系列 Windows 客户端 👉 **[HavenX for Windows](https://github.com/hension-code/HavenXForWindows)**，支持通过 `HAVEN_BACKUP_V1` 加密备份格式在手机与电脑之间无缝互导连接配置、SSH 密钥与端口转发规则。

## 界面预览

<table>
  <tr>
    <td align="center" valign="top"><img src="docs/screenshots/1_connections.jpg" width="210" alt="连接管理" /><br /><sub>连接管理</sub></td>
    <td align="center" valign="top"><img src="docs/screenshots/2_terminal.jpg" width="210" alt="多标签终端" /><br /><sub>多标签终端</sub></td>
    <td align="center" valign="top"><img src="docs/screenshots/3_desktop.jpg" width="210" alt="远程桌面" /><br /><sub>远程桌面</sub></td>
  </tr>
  <tr>
    <td align="center" valign="top"><img src="docs/screenshots/4_files.jpg" width="210" alt="文件管理" /><br /><sub>文件管理</sub></td>
    <td align="center" valign="top"><img src="docs/screenshots/5_keys.jpg" width="210" alt="SSH 密钥" /><br /><sub>SSH 密钥</sub></td>
    <td align="center" valign="top"><img src="docs/screenshots/6_settings.jpg" width="210" alt="应用设置" /><br /><sub>应用设置</sub></td>
  </tr>
</table>

## 核心特性

- **连接管理**：支持 SSH、Mosh、Eternal Terminal (ET)、SMB、VNC、RDP 与 Reticulum 连接配置，内置主机密钥 TOFU 指纹校验与变更警告、自动重连、本地/远程端口转发（`-L`/`-R`）与 ProxyJump 多跳跳板机（`-J`）。
- **多标签终端**：基于 VT100/xterm 仿真器，纯 Kotlin 实现 **Mosh** 弱网漫游与 **ET** 持久连接；支持 `tmux` / `zellij` / `screen` 会话持久化、可自由拖拽布局的快捷键盘工具栏、组合键与预设指令、6 套配色方案、文本选择复制及 OSC 52 / 8 / 9 / 777 扩展。
- **远程桌面（VNC & RDP）**：内置 VNC（RFB 3.8）与基于 IronRDP 的 RDP 客户端，支持双指缩放平移、手势操作、全屏快捷控制与 SSH 隧道转发。
- **文件管理（SFTP & SMB）**：多服务器文件浏览、收藏夹、隐藏文件切换与排序、内置传输管理中心（支持历史记录与跨重启续传）、远程文本编辑与文件预览。
- **SSH 密钥管理**：本地生成 Ed25519 / RSA / ECDSA 密钥对或导入 PEM / OpenSSH 私钥，支持一键复制公钥与部署到远端 `authorized_keys`。
- **安全与跨端备份**：支持生物识别解锁、启动自动检查更新、零遥测纯本地存储（详见 [隐私政策](PRIVACY_POLICY.md)），并支持与 **[HavenX for Windows](https://github.com/hension-code/HavenXForWindows)** 互通的加密备份导出与恢复。

## 下载与构建

- **直接安装**：前往 [GitHub Releases](https://github.com/hension-code/HavenX/releases/latest) 下载签名 APK。
- **Windows 桌面版**：前往 [HavenXForWindows](https://github.com/hension-code/HavenXForWindows/releases/latest) 获取 `.exe` 安装包。

```bash
git clone https://github.com/hension-code/HavenX.git
cd HavenX

# Windows (PowerShell)
.\gradlew.bat assembleDebug

# macOS / Linux
./gradlew assembleDebug
```

输出路径：`app/build/outputs/apk/debug/`

## 开源协议与致谢

本项目派生自 [GlassOnTin/Haven](https://github.com/GlassOnTin/Haven)，保留原始版权与许可声明，由 `hension-code` 持续维护与演进，遵循 [GPL-3.0](LICENSE) 协议开源。
