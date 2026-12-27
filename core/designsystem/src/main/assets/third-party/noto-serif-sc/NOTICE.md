# Noto Serif SC（裁剪可变字体）

- 上游仓库：`https://github.com/google/fonts`
- 上游文件：`ofl/notoserifsc/NotoSerifSC[wght].ttf`（下载地址：`https://raw.githubusercontent.com/google/fonts/main/ofl/notoserifsc/NotoSerifSC%5Bwght%5D.ttf`）
- 上游原文件 SHA-256：`050080D9255A86808F2945BFFAC582B31EF32BC36411CE29563B4961670C66F9`（25,125,512 字节；注：构建时 GitHub API 触发匿名限流，未取得对应提交哈希）
- 许可证：SIL Open Font License, Version 1.1（详见同目录 [OFL.txt](OFL.txt)）
- 版权声明：`Copyright 2012 Google Inc. All Rights Reserved.`（无 Reserved Font Name）

## 裁剪与修改说明

使用 `fontTools`（`subset` + `varLib.instancer`）基于上游原版生成 `core/designsystem/src/main/res/font/upc_serif_sc.ttf`：

- 字集范围：常用拉丁/标点/货币/箭头/数学/括号序号/制表符/几何图形/全半角符号、完整 GB2312（含一二级简体汉字与符号），以及构建时仓库源码/资源/文档中出现的字符（合计映射 8,327 个 Unicode 码位、9,036 个字形）。未收录生僻字在运行时由 Android 系统字体回退。
- 字重轴：将 `wght` 可变轴由 `200–900` 收窄至 `400–700`（默认 `400`），供应用按 `Normal (400)` / `Medium (500)` / `SemiBold (600)` / `Bold (700)` 四个字重渲染。
- 保留表与元数据：保留全部 OpenType 布局特性（`--layout-features=*`）、hinting 与全部 `name` 表版权/许可元数据（`--name-IDs=*`），输出文件 6,122,408 字节，SHA-256：`879E2BCAD2C39A27DA7A7336B243A7804C83AEC2E2F884B4040354A2F5F2EA7A`。
- 本衍生字体继续完整按 SIL Open Font License 1.1 分发。
