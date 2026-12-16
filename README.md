# 三国杀移动版 vivo 渠道服 iQOO 15 伪装 LSPosed 模块

## 功能
- **机型伪装（iQOO 15）**：将目标进程内的 `Build` 字段及 `SystemProperties` 伪装为 `VIVO / V2505A`（支持高帧率识别），同时隐藏小米 `ro.miui.*` / `ro.xiaomi.*` 属性。
- **精准作用域**：仅作用于 `com.vivo.game`（vivo 游戏中心）与 `com.bf.sgs.hdexp.vivo`（三国杀移动版 vivo 渠道服）。
- **模块内日志查看与导出**：目标应用中的 Hook 记录、属性查询、包检测与登录 Intent 均会自动回传到模块界面，支持一键刷新、复制与导出 `.txt` 文件。

## GitHub Actions 一键编译
1. 在 GitHub 新建仓库，将本压缩包解压后的全部文件上传到仓库根目录（确保包含 `.github/workflows/build.yml`）。
2. 进入仓库 **Actions** 页面，等待自动构建完成（或点击 **Build LSPosed APK → Run workflow** 手动触发）。
3. 构建完成后在底部 **Artifacts** 下载 `VivoSgsIQOO15Fix-debug-apk`，解压即可直接安装 `app-debug.apk`。

## 小米 / 澎湃 OS 使用步骤
1. 安装 `app-debug.apk`，在 LSPosed 管理器中启用模块，勾选 **vivo 游戏中心**（`com.vivo.game`）与 **三国杀移动版**（`com.bf.sgs.hdexp.vivo`）。
2. 在小米「应用管理」中为三国杀移动版、vivo 游戏中心、vivo 服务安全插件开启 **自启动**、**允许后台弹出界面** 和 **允许关联启动**。
3. 强行停止上述应用后重新打开游戏；打开本模块即可查看并导出日志。
