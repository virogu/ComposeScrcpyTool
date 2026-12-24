# Bundled Tools Versions

本项目内置的第三方命令行工具版本与架构一览（对应 GitHub Actions 自动打包矩阵）。

| 工具       | 当前版本                     | Windows (`windows-latest`)     | Linux (`ubuntu-latest`)            | macOS (`macos-latest`)                | 来源                                                                                                                                                                                                  |
|------------|------------------------------|--------------------------------|------------------------------------|---------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **ADB**    | `37.0.4-17106620` (`1.0.41`) | PE `x86`（兼容 x64）           | ELF `x86_64`                       | Mach-O Universal (`arm64` + `x86_64`) | [platform-tools](https://developer.android.google.cn/tools/releases/platform-tools?hl=zh-cn)                                                                                                          |
| **HDC**    | `Ver: 3.2.0c`                | PE `x64`（`6.1.0.31-Release`） | ELF `x86_64`（`6.1.0.31-Release`） | Mach-O `arm64`（`6.1.0.30-Beta1`）    | [developtools_hdc](https://gitee.com/openharmony/developtools_hdc#pc%E7%AB%AF%E8%8E%B7%E5%8F%96%E8%AF%B4%E6%98%8E) / [hdc daily builds](http://ci.openharmony.cn/workbench/cicd/dailybuild/dailylist) |
| **scrcpy** | `v5.2`                       | PE `x64`                       | ELF `x86_64`                       | Mach-O `arm64`                        | [Genymobile/scrcpy Releases](https://github.com/Genymobile/scrcpy/releases)                                                                                                                           |

---

## 详细版本输出

### ADB

- 来源：`platform-tools_r37.0.4-{win,linux,darwin}.zip`
- 资源路径：`app/resources/{windows,linux,macos}/app/`（Windows 需同时包含 `AdbWinApi.dll`、`AdbWinUsbApi.dll`）

```text
Android Debug Bridge version 1.0.41
Version 37.0.4-17106620
```

### HDC

- 来源：`toolchains-{windows-x64,linux-x64,darwin-arm64}-*.zip`
- 资源路径：`app/resources/{windows,linux,macos}/app/`（需同时包含配套 `libusb_shared.{dll,so,dylib}`）

```text
Ver: 3.2.0c
```

### scrcpy

- 资源路径：`app/resources/{windows,linux,macos}/app/`（需同时包含 `scrcpy-server` 及 Windows 下的 FFmpeg / SDL3 / libusb
  DLL）

```text
scrcpy 5.2 <https://github.com/Genymobile/scrcpy>

Dependencies (compiled / linked):
 - SDL: 3.4.22 / 3.4.22
 - libavcodec: 63.24.100 / 63.24.100
 - libavformat: 63.16.100 / 63.16.100
 - libavutil: 61.19.100 / 61.19.100
 - libusb: - / 1.0.30
```

---

## 更新注意事项

- Linux / macOS 下的可执行文件（`adb`、`hdc`、`scrcpy`）提交时需保留 `+x` 权限：`git update-index --chmod=+x <file>`。
- 若本地全局 `.gitignore` 忽略了 `*.dll`，新增/替换 Windows DLL 后需使用 `git add -f` 显式纳入版本控制。
