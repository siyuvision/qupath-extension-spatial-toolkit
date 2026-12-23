# 0.5.10 验证记录

InstanSeg 新增「只保留有细胞核的细胞」（默认勾选）；表型判定和群体统计写明有测量值的细胞数与两种百分比。

环境为 Windows、QuPath 0.7.0、JDK 25、PyTorch 2.7.1、NVIDIA CUDA。界面测试在独立的 QuPath 实例里进行（独立偏好设置），操作真实面板。图像为 LuCa 1x1（1868 × 1400 px），模型 `fluorescence_nuclei_and_cells` 0.1.1，默认通道。

| 检查 | 结果 |
|---|---|
| 构建 | Gradle 的 `build shadowJar` 成功；`sync_panels.py --check` 六个面板 ok；脚本仓库的 i18n 和 lint 通过。 |
| 新增回归 | `tools/nucleus_filter_smoke.groovy` 10 项通过：只处理本次新分割的细胞，保留原有细胞、标注和普通 detection；70 万个细胞去掉 77,778 个用时约 0.5 s。 |
| 已有回归 | `tools/threshold_rule_smoke.groovy`、`tools/existing_segmentation_smoke.groovy` 通过。 |
| 整张图，不勾选 | 6897 个细胞，日志写明其中 289 个没有细胞核（4.2%），已保留。 |
| 整张图，勾选 | 去掉 289 个，剩 6608 个，全部有细胞核；上一次的 6897 个被替换，没有重复。 |
| 选中标注（500 × 500 px），勾选 | 863 个去掉 43 个，剩 820 个，标注保留。 |
| 单通道细胞核模型，只选 DAPI，勾选 | 837 个对象全部保留，日志写明没有去除。 |
| 勾选「仅细胞核」 | 新选项变灰。 |
| 表型判定 | 在保留无核细胞的结果上，FoxP3（细胞核）显示「有测量值 6608 / 共 6897 个细胞……阳性 350（占全部细胞 5.1%，占有测量值的 5.3%）」。 |
| 群体统计 | FoxP3+ 显示 `350（5.1%；占有测量值的 5.3%）`；整细胞 marker 两种占比相同，只列一个。 |

限制：没有在全片图像上用真实模型跑过滤（只用 70 万个合成细胞测了耗时）；明场模型和 CPU、Apple MPS 下没有重测；英文界面没有逐项看。

---

# 0.5.9 验证记录

修复表型查看器「群体统计」把没有测量值的细胞算成阳性；阈值规则由「大于」改为「大于或等于」，与 QuPath 一致。

环境为 Windows、QuPath 0.7.0、JDK 25。界面测试在独立的 QuPath 实例里进行（独立偏好设置），用真实的表型判定和表型查看器面板，数据为合成图像上的 3000 个细胞：334 个没有细胞核，5 个没有 CD8 测量值，测量值取 0.5 的整数倍，因此有几十个细胞正好等于阈值。三个 marker 的阈值都填 18.5。

| 检查 | 结果 |
|---|---|
| 构建 | Gradle 的 `build shadowJar` 成功；`sync_panels.py --check` 六个面板 ok；脚本仓库的 i18n 和 lint 通过。 |
| 新增回归 | `tools/threshold_rule_smoke.groovy` 14 项通过：7 个阈值下表型判定、表型查看器与 QuPath 的单测量值分类器阳性数相同；没有测量值或没有阈值时不算阳性；90% 的细胞为 0 时 Otsu 之后只有 10% 阳性；两个面板没有绕过统一规则的比较。 |
| 已有回归 | `tools/existing_segmentation_smoke.groovy` 通过。 |
| 空间作图 Cluster | 便携 Python、scimap 2.3.6，5 个阈值、每个有 5 个细胞正好等于阈值：pos 和 neg 规则的细胞数都与「大于或等于」一致。修改前 5 个里有时漏 1 个。只测了缩放和判定这一步，没有从面板跑完整的聚类。 |

同一数据、同一阈值下的阳性数：

| Marker | QuPath 分类器 | 0.5.8 表型判定 | 0.5.8 群体统计 | 0.5.9 表型判定 | 0.5.9 群体统计 |
|---|---|---|---|---|---|
| GATA3（细胞核） | 907 | 858 | 1192 | 907 | 907 |
| T-bet（细胞核） | 906 | 848 | 1182 | 906 | 906 |
| CD8（整个细胞） | 997 | 930 | 935 | 997 | 997 |

0.5.8 群体统计比表型判定多出的 334 正好是没有细胞核的细胞数。0.5.9 点 Apply 后写到细胞上的分类数也是 907 / 906 / 997，散点图象限之和与表中一致。

限制：没有用报告问题的原始图像（约 69 万个细胞）复测；没有在界面里走「套用到其他图像」，它用的是同一个判定函数。

---

# 0.5.8 验证记录

新增「使用已有分割」（GeoJSON 文件、图上标注、图上 detection）；修复图像不在项目中时最近邻让流程窗口一直「任务运行中」。

环境为 Windows、QuPath 0.7.0、JDK 25。测试数据：LuCa 1x1（1868 × 1400 px，0.498 µm/px），单独打开、不进项目、测完不保存。用 QuPath 自带细胞检测（DAPI、扩 4 µm）得到 4769 个整细胞轮廓，按 CK 胞质强度分成 Neoplastic 1907 个、Inflammatory 2862 个，按 CellViT++ 的结构写出 `LuCa_cells.geojson`（顶层数组、每类一个 MultiPolygon、`objectType: annotation`、带 classification 颜色），以及只含 MultiPoint 的 `LuCa_cell_detection.geojson`。没有用真实 CellViT++ 推理结果。

| 检查 | 结果 |
|---|---|
| 构建 | Gradle 的 `build shadowJar` 成功；`sync_panels.py --check` 六个面板 ok，重新生成后只有最近邻的忙碌判断一行变化。 |
| 新增回归 | `tools/existing_segmentation_smoke.groovy` 14 项通过：顶层数组与 BOM、两个标注 5 个轮廓、点要素跳过、分类计数、带洞多边形面积 375、QuPath 导出的 cell 保留细胞核与测量值、多段 detection 拆分并保留分类、空文件。 |
| QuPath 读数组格式 | `PathIO.readObjects` 直接读 `LuCa_cells.geojson`：2 个标注，分别 1907 和 2862 段，与用户描述的「分割在标注里」一致。 |
| 来源：点文件 | 日志「跳过 2 个点对象：点没有轮廓。CellViT 的轮廓在 *_cells.geojson……」并报「文件里没有可以转成细胞的轮廓」，图上无改动。 |
| 来源：GeoJSON 文件 | 确认框「2 个标注共有 4769 个轮廓（Inflammatory 2862, Neoplastic 1907）」→ OK：4769 个 detection，分类计数不变，不留标注；测整个对象强度 4 个分块 0.7 s，4769 / 4769 有测量值。图上按 GeoJSON 颜色显示（Neoplastic 在 CK 阳性的巢里）。 |
| 来源：图上标注 | 导入同一文件为标注，另加单一椭圆「Tumour region」。列表默认勾两个 CellViT 标注、不勾肿瘤区域。转换后 4769 个 detection、两大标注移除、肿瘤区域保留，其中 491 个细胞自动归到肿瘤区域下。 |
| 来源：图上 detection + 扩成细胞 | 清掉测量值后选此来源，勾「轮廓是细胞核」5 px：4769 个都变成带细胞核的 cell，测细胞核 / 细胞质 / 细胞膜 / 整个细胞四区室（1.4 s），分类保留。 |
| 后续：表型判定 | 识别 6 个 marker（DAPI、Autofluorescence 不列），区室「整个对象」；全部 Otsu 后 Apply，4769 个分成 76 类，`Keep other classes` 默认勾选，带 Neoplastic 的仍为 1907、带 Inflammatory 的仍为 2862（如 `Neoplastic: CK`）。 |
| 后续：最近邻 | Neoplastic+ → CD8+：1907 / 194，1907 条连线，中位数 42.3 µm。不经表型判定、直接用 CellViT 分类：Inflammatory+ → Neoplastic+，2862 条连线，中位数 17.2 µm。 |
| 最近邻锁窗口 | 修复前：不在项目中时算完最近邻，流程窗口一直「任务运行中」、所有步骤按钮变灰（「全部保存」因项目为空而禁用，被当成忙）。修复后同样操作，步骤按钮保持可用。 |

限制：没有真实 CellViT++ 输出（格式按其源码复现），没有测全片规模（几十万个细胞）的转换与插入耗时，没有测 `.geojson.snappy` 压缩文件（不支持，需先解压），没有测 H&E 图像上的强度测量。浸润分析与空间作图未在导入的细胞上单独跑。

---

# 0.5.7 验证记录

PyTorch 引擎检测失败不再被记住；InstanSeg 第一次分割时询问并下载 PyTorch（[#2](https://github.com/siyuvision/qupath-extension-spatial-toolkit/issues/2)）。

环境为 Windows、QuPath 0.7.0、JDK 25、DJL 0.36.0、PyTorch 2.7.1。"没下载过 PyTorch 的电脑"用空的 DJL 引擎缓存目录模拟（环境变量 `ENGINE_CACHE_DIR`），并用 `PYTORCH_FLAVOR=cpu` 只下载 CPU 版；`ai.djl.offline` 和 QuPath 一样为 `true`。

| 检查 | 结果 |
|---|---|
| 构建 | Gradle 的 `build shadowJar` 成功。 |
| 设备回归 | `tools/instanseg_device_smoke.groovy` 通过。 |
| issue #2 的复现步骤 | 独立 JVM、空缓存：`ensureEngine()` 返回 false，`DjlTools.getEngine('PyTorch', true)` 下载 2.7.1 后再调 `ensureEngine()` 返回 true（0.5.6 仍为 false）。 |
| 扩展自己下载 | 独立 JVM、空缓存：`ensureEngine(true)` 下载并加载 2.7.1，之后 `ai.djl.offline` 恢复为 `true`。 |
| 下载失败 | 代理指向不可达端口：报 `Failed to save pytorch index file (Connection refused: connect)`；再次检测回到"还没有下载 PyTorch"，可重试。 |
| 面板：未下载时打开 | 安装 0.5.7、空缓存启动 QuPath，单独打开 LuCa 1x1（不进项目），从 `Extensions → Spatial Toolkit → 1. Segment cells (InstanSeg, no Python)` 进入。设备只有 CPU，状态和日志显示"还没有下载 PyTorch。第一次分割时会询问是否下载……"。 |
| 面板：拒绝下载 | 选一个 300×300 标注，点「分割选中区域」，弹窗「InstanSeg 需要 PyTorch 引擎……现在下载吗？」。点 Cancel：日志「错误：没有下载 PyTorch。再点一次分割按钮可以下载……」，缓存目录仍为空，按钮恢复可用。 |
| 面板：同意下载 | 再点分割、OK：日志「正在下载 PyTorch」「PyTorch 就绪（3.498 s）」，随后 CPU 分割 1 个分块全部成功，检出 295 个对象，每个 173 项测量值。缓存得到 `2.7.1-cpu-win-x86_64`；`ai.djl.offline` 仍为 `true`；设备标签自动刷新为「PyTorch 2.7.1 — 可用设备：CPU」，无需重启 QuPath。 |

限制：界面里没有走"先在 Deep Java Library 菜单下载、再回面板"的路径（同一会话引擎已加载，无法复原），该路径由上面独立 JVM 的复现步骤覆盖。下载 CUDA 版及下载后出现 NVIDIA CUDA / Apple MPS 选项未实测；Apple Silicon 真机仍待验证。

---

# 0.5.6 验证记录

环境为 Windows、QuPath 0.7.0、JDK 25、DJL 0.36.0、PyTorch 2.7.1 和 NVIDIA GeForce RTX 4090。界面验证使用独立 QuPath 实例、候选 JAR、合成荧光图及独立偏好设置。

| 检查 | 结果 |
|---|---|
| 构建 | Gradle 的 `build shadowJar` 成功。Gradle 无内置测试源码。 |
| 新增回归 | `tools/instanseg_device_smoke.groovy` 通过。覆盖 MPS 张量分配成功、后端返回 CPU、分配失败，及 CUDA / CPU 的独立探测。 |
| 菜单与界面 | QuPath 自动加载候选 JAR 0.5.6。由 `Extensions → Spatial Toolkit → 1. Segment cells (InstanSeg, no Python)` 进入面板，Windows 默认选择 NVIDIA CUDA，只提供 CPU 和 NVIDIA CUDA。中文显示「推理设备」。 |
| 实际推理 | 荧光模型 `fluorescence_nuclei_and_cells` 0.1.1。CPU 和 CUDA 各完成一个分块，分别检出并测量 144 个对象。 |
| MPS 失败提示 | 在隔离实例里模拟面板已选 MPS，再调用 Windows 上实际不可用的 MPS 后端。面板显示 Apple MPS 运行失败和手动选 CPU 的提示。 |
| 现有检查 | 六个面板同步一致，脚本的 i18n 和 lint 通过。旧 `release_smoke.groovy` 在 v0.5.5 和 v0.5.6 上均因测试脚本缺少 `tr()` 失败。在临时测试副本补足翻译函数后，范围、导出和六个面板类的检查通过。 |

## Apple Silicon 真机待验证

1. 在 Apple Silicon Mac 上安装 QuPath 0.7.0 的 Apple Silicon 版及此 JAR。打开一张已校准像素尺寸的荧光图，圈一个小区域。
2. 从 Spatial Toolkit 打开 InstanSeg，等设备检测完成。在「推理设备」选 Apple MPS，运行默认荧光模型。核对日志标明 Apple MPS、至少一个分块成功，以及预期的细胞和测量结果。
3. 在同一标注上用 CPU 再跑一次。若 MPS 失败，记录 QuPath 日志中的 PyTorch 错误、macOS 版本和芯片型号，并确认面板提示手动切换 CPU。

MPS 上的模型推理、实际耗时和整张图处理仍待 Apple Silicon 真机验证。默认荧光模型采用上游修复过 MPS 问题的 0.1.1 版。[InstanSeg 预训练模型 0.1.1 发布说明](https://github.com/instanseg/instanseg/releases/tag/instanseg_models_v0.1.1)

---

# 0.5.5 验证记录

表型判定：阈值保存 / 载入、套用到其他图像、`Keep other classes`；表型查看器：`Cells` 下拉框的分类组；联系方式窗口。

环境：Windows、QuPath 0.7.0、JDK 25。独立 QuPath 实例，课程项目副本，LuCa 1x1 的副本图 `LuCa dup A`（7,091 个细胞）。分类器式的类别按位置写入：左三分之一 Tumor（2,373）、中间 Stroma（2,422）、右侧不分类（2,296）。候选 JAR 用独立 classloader 加载，测试后恢复共享偏好（阈值路径、语言）。

| 检查 | 实测 |
|---|---|
| 保存 / 载入阈值 | PDL1 设为 4.0、勾上 CD8 和 PD1 后保存，文件与表格一致；打乱表格后载回，PDL1 回到 4.0、PD1 重新勾上 |
| 载入的特殊情况 | 手写文件：CK 改成细胞膜 3.5 → 照改；Ki67（图上没有）→ 跳过；CD8 用这张图没有的区室 → 不动；FoxP3 不在文件里 → 不动；按钮下方逐项写明 |
| 套用到其他图像 | 全选勾上 12 张，取消一张后"全选"变成未勾；套用到 4 张：成功 1 张，两张没有细胞、一张删掉了 CD8 测量值，原因正确。成功那张 7,091 个细胞的分类与独立计算一致，阈值设置和阈值文件都写入；被跳过的图像和当前图像没有改动 |
| Keep other classes 勾选 | Apply 后 7,091 / 7,091 个细胞的分类与独立计算一致（如 `Tumor: CD8`）；再 Apply 一次结果不变 |
| 换阴性分类名 | Other → Neg 后旧的 `Other` 被去掉，7,091 个一致 |
| 不勾 | 只剩 marker 分类，7,091 个一致 |
| 查看器分类组 | 下拉框三组带灰色标题（标题不能选）；阴性分类名、marker、门名不出现在分类组；`Tumor+` 2,373 个、`Tumor−` 4,718 个 |
| `+` `−` 悬停 | 分类与标记物的说明随所选类型切换 |
| 分类内的门 | `Tumor+` 内的门写 `Gate:` 值 2,373 个细胞全部是 Tumor；`Tumor−` 内的门 4,718 个 |
| 分类消失 | 去掉 Tumor 后分类组消失，更新该门被拒绝并提示重新跑分类器 |
| 联系方式 | 流程窗口左栏 `Contact…` 打开窗口，显示微信 `image_analysis_4u`、邮箱 `service@siyuvisionbbs.com`；`Copy` 后剪贴板为对应文字、按钮变 `Copied`；中文界面"联系方式 / 微信 / 邮箱 / 复制 / 已复制 / 关闭"，文字不被截断 |
| 检查 / 构建 | check_i18n 全部 PASS，lint 通过，sync_panels --check 六个面板 ok，shadowJar 成功 |

限制：分类用位置写入，没有用真实训练的对象分类器；`Keep other classes` 勾选时的"套用到其他图像"、以及套用时去掉其他图像上门名的那一步未单独实测（与 Apply 共用同一个分类函数）；大批量全片图像的耗时未测。

---

# 0.5.4 验证记录

表型查看器分类表：默认轮廓色改为色板里的黄色、右键常用颜色与恢复默认、可由 QuPath MCP 直接勾选和读取颜色。

环境：Windows、QuPath 0.7.0、JDK 25。独立 QuPath 实例，课程项目副本上的 LuCa 1x1，InstanSeg 分割（7,091 个细胞）、全部 Otsu 判定并应用（49 个分类）；候选 JAR 用独立 classloader 加载，测试后不保存。第 1–6 项只用 QuPath MCP（qupath-gui-driver）的 describe / select / click / screenshot，不用遍历场景图的脚本。

| 检查 | 实测 |
|---|---|
| 默认色 | 各行与图上轮廓均为 `#ffff00`，即颜色选择器最上面一排的黄色；原 `#ffd700` 不在色板中 |
| 1. `qupath_describe` | `#26 TableView "Composition" columns=[Shown, Colour, Class, Cells, % of listed cells]`，行如 `false | Yellow #ffff00 | Other | 2074 | 29.2` |
| 2. 取消一类 | 全选后 `qupath_select(text="CK", check=false, control="Composition")` → `unchecked 1 rows of TableView`；状态行 `all 49 classes (7091 cells)` → `48 of 49 classes (5750 cells)` |
| 3. 只看三类 | 取消 `All classes` 后 `0 of 49`；三次 `check=true` 各 `checked 1 rows of TableView`；`3 of 49 classes (538 cells)` = 368 + 90 + 80 |
| 4. 看不见的行 | 表格只画前 20 行，对第 23 行 `CD8: PD1: CK` 勾选生效：`4 of 49 classes (553 cells)` |
| 5. 右键颜色 | `qupath_click(text="FoxP3: PD1", button="right")` 列出 Yellow / Green / Red / Magenta / Cyan / White / Default colour；点 `Green` 后该行 `Green #00ff00`，截图上 90 个细胞为绿色轮廓 |
| 6. 重开 | 切到 Phenotype caller 再切回，`Green #00ff00` 仍在；勾选按设计清空 |
| 7. 鼠标操作（桌面输入工具发真实事件） | 点勾选框、前台双击只看一类与再双击恢复、Shift + 双击加选和去掉、点 `All classes`、右键打开菜单均正常；菜单项和 `Default colour` 用 MCP 点击生效 |
| 中文界面 | 表名"分类组成"、列名、菜单"黄色 … 恢复默认颜色"、颜色列"黄色 #ffff00"；`control="分类组成"` 可勾选 |
| QuPath 的选择 | 全程为 0 个 |
| 检查 / 构建 | check_i18n 6 / 6 PASS，lint 通过，sync_panels --check 六个面板 ok，shadowJar 成功；发布 JAR 与实测候选 JAR 仅版本号不同 |

限制：点色块后在色板里选色这一步没有用真实鼠标验证（桌面输入工具点不进 JavaFX 弹出窗口；色块能打开色板）。MCP 的 `qupath_select` 不带 `control` 时会先匹配其他下拉框（`text="CK"` 命中 `Cells:` 的 `CK+`），对这张表要带 `control="Composition"`；右键和双击只对当前画出来的行有效，类名与 X / Y 下拉框的值相同时 `qupath_click` 会命中下拉框。

---

# 0.5.3 验证记录

表型查看器：群体统计改为"项目 / 数值"两列小表。

环境：Windows、QuPath 0.7.0、JDK 25。独立 QuPath 实例，课程项目副本上的 LuCa 1x1，InstanSeg 分割（7,091 个细胞）、全部 Otsu 判定并应用；候选 JAR 用独立 classloader 加载，测试后不保存。

| 检查 | 实测 |
|---|---|
| 表头与内容 | 两列 `Key` / `Value`；无筛选框；不再列各测量值的均值、中位数、标准差 |
| 全部细胞 | `Cells` 7,091、`% of scope` 100.0%；PDL1+ 2,468、CD8+ 243、FoxP3+ 338、CD68+ 985、PD1+ 1,716、CK+ 1,853，与表型判定的阳性数和独立计数一致 |
| 选 `CD8+` | 243 个、3.4%；PDL1+ 84 (34.6%)、FoxP3+ 15 (6.2%)、CD68+ 10 (4.1%)、PD1+ 111 (45.7%)、CK+ 26 (10.7%)，与独立计算一致 |
| `CD8+` 内双击 `CD8: PD1` | 标题 `CD8: PD1 · CD8+`，46 个，多出 `% of parent` 18.9% |
| 选门 `MacPDL1` | 246 个、3.5%；PDL1+ 和 CD68+ 均为 246 (100.0%) |
| `Copy all` | 表头 + 8 行，两列，制表符分隔 |
| QuPath 的选择 | 测试前后均为 0 个 |
| 检查 / 构建 | check_i18n 6 / 6 PASS，lint 通过，sync_panels --check 六个面板 ok，shadowJar 成功；发布 JAR 与实测候选 JAR 仅版本号不同 |

限制：中文界面下这张表未单独点验（新增文字均有中文，检查器通过）；Ctrl+C 选中行复制本轮未重测（代码未改）。

---

# 0.5.2 验证记录

表型查看器：门测量值的过期提示、Update 前检查、写入不再看范围；表型判定：Apply 前的门名提醒。

环境：Windows、QuPath 0.7.0、JDK 25。独立 QuPath 实例，课程项目副本上的 LuCa 1x1，InstanSeg 重新分割（7,091 个细胞，GPU）、全部 Otsu 判定并应用（49 个分类）；图像属性里原有 4 字段的旧门 CD8PD1、TumourPDL1、MacPDL1。候选 JAR 用独立 classloader 加载，测试后不保存。原计划在用户正在运行的会话（6,315 个细胞，仅在内存中）上备份后测试；该会话在测试前已关闭，未能使用。

| 检查 | 实测 |
|---|---|
| 打开查看器 | 三个门均未写入，全部点名；CD8PD1 更新后重开，只点名 TumourPDL1、MacPDL1 |
| 选 MacPDL1 | "Not written for the current cells." |
| Update | 复核框"MacPDL1: 0 → 246 cells (+246). Check on the scatter plot…"；取消则不写；确认后值为 1 的细胞 246 个 = 面板门内细胞数，7,091 个细胞都有值，提示消失 |
| 无变化时再 Update | 不弹框，直接写入 |
| 范围 | 左半图作范围后 Update：7,091 个细胞仍都有值；右半 3,598 个细胞中值为 1 的仍为 110 个；范围内标注 `cells` 136、`% of cells` 3.89（独立计算一致）；范围外标注原有的值保留 |
| 下级门 | 清掉父子两门的值后更新父门，复核框列"Nested gates will be updated too: TmpKid (0 → 106)"，确认后 246 / 106；下级门无变化时不列出、不弹框 |
| 上级 marker 群体 | CD68+ 内的门，CD68 取消勾选后：被点名，`Cells` 列表不再有 CD68+，Update 被阻断并提示"…is inside CD68+, but CD68 has no threshold now…"，原有 247 个值未动；勾回后正常 |
| 换区室 | CD68 改 Nucleus：Update MacPDL1 被阻断，"…was drawn on 'Cell: CD68 (Opal 620): Mean', but CD68 is now measured as 'Nucleus: CD68 (Opal 620): Mean'…"；改回 Cell（阈值 0.5402 不变）后正常 |
| 测量值不存在 | 阻断，"Measurement 'Cell: Nope: Mean' is missing on 7,091 cells…"，未写入任何值 |
| 少量缺值 | 12 个细胞缺 PDL1 值：复核框"246 → 245 cells (−1)"和"12 cells have no value…"；确认后 7,079 个细胞有值，这 12 个没有；补回后恢复 246 |
| Add to classes | 109 个细胞带门名，记录第 6 字段 true |
| 表型判定 Apply | 弹出"109 cells carry gate names in their classes (CD8PD1)…"；取消不变；确认后门名为 0 |
| 加回门名 | 查看器点名 CD8PD1，"the classes of 109 cells do not match the gate"；复核框默认勾选"Add 'CD8PD1' back…"；确认后 109 个门内细胞恢复门名 |
| 分类跟随 | 人为改 8 个细胞后，"5 cells gain 'CD8PD1', 3 lose it"，确认后一致 |
| 拒绝加回 | 取消勾选后确认：门名仍为 0，记录第 6 字段 false，不再点名 |
| 旧存档 | 5 字段记录照常读取；分类里有门名时推断为加入过分类（去掉 2 个细胞的门名即被判过期）；表型判定确认 Apply 后记录补为 6 字段 true |
| 中文界面 | 点名行、过期提示、复核框、阻断框、表型判定提醒均为中文 |
| QuPath 的选择 | 各组测试前后均为 0 个 |
| 检查 / 构建 | check_i18n 6 / 6 PASS，lint 通过，sync_panels --check 六个面板 ok，shadowJar 成功；发布 JAR 与实测候选 JAR 仅版本号不同 |

限制：`Save gate…` 覆盖同名门的路径、门名重名的阻断、UMAP 轴的门未实测；未在真实全片数据上测速度。

---

# 0.5.1 验证记录

表型查看器：群体统计、删除 Select in QuPath、分类多选打勾、轮廓默认同一种颜色。

环境：Windows、QuPath 0.7.0、JDK 25。

**群体统计与删除按钮**：候选 JAR 用独立 classloader 加载进正在运行的 QuPath（LuCa 1x1，6,315 个细胞，分类已应用），未替换已安装版本；测试后关闭候选窗口，查看器设置、剪贴板、语言偏好均还原。

| 检查 | 实测 |
|---|---|
| 按钮 | 中英文界面均无 `Select in QuPath`；脚本中不再有 `setSelectedObjects` |
| 全部细胞 | `Cells` 6315、`% of scope` 100.0；174 个测量值，先 6 个 marker 的判定测量值，再面积，其余按名字 |
| 双击 `PDL1: CD68` | `Cells` 311、`% of scope` 4.9；`Cell: CD68 (Opal 620): Mean`、`Nucleus: Area µm^2`（n = 278）、`Cell: Area µm^2` 的 n、均值、中位数、标准差与独立计算一致 |
| 选门 `MacPDL1` | `Cells` 143、`% of scope` 2.3，门标签"143 of 6315 cells (2.3%)" |
| 门内双击一类 | 标题 `PDL1: CD68 · MacPDL1`，93 个，`% of parent` 65.0，与分类表一致；换另一类 29 个；再双击回到 143 |
| 分隔条 | 默认 0.70；鼠标下拖 60 px，0.600 → 0.690；不小于散点图最小高度 |
| 筛选框 | `cd8` 剩 21 行且均含 CD8；无匹配时表格为空 |
| 复制 | Ctrl+C 选 3 行得表头 + 3 行，制表符分隔；`Copy all` 21 行，每行 5 个字段 |
| 中文界面 | 标题"群体统计 — MacPDL1"，列名 测量值 / n / 均值 / 中位数 / 标准差；测量值名称不翻译 |
| QuPath 的选择 | 各步骤前后均为 0 个 |
| 性能（合成数据，无界面） | 50 万细胞 × 175 个测量值约 0.7–1.1 s；被取代的请求约 0.3 s 内放弃 |

**分类多选与颜色**（项目副本上的独立 QuPath 实例，7,091 个细胞，CD8+ 群 243 个、20 个分类）：

| 检查 | 实测 |
|---|---|
| 默认 | 全部打勾，243 个，全部 `#ffd700` |
| 取消一行的勾 | 197 个（19 / 20 个分类） |
| 取消"全选"后勾两行 | 118 个（80 + 38） |
| 双击一行 / Shift 双击另一行 | 33 个 / 113 个；再 Shift 双击回到 33 个 |
| 给 `CD8: PD1` 换青色 | 46 个青色、197 个金黄色；QuPath 分类颜色不变；重开面板仍在 |
| 新画一个门 | 回到全选 |
| 全部细胞、未画门 | 默认不勾，图上不勾任何细胞；勾两类后 2,214 个 |

检查 / 构建：check_i18n 6 / 6 PASS，lint 通过，sync_panels --check 六个面板 ok，shadowJar 成功；发布 JAR 与实测候选 JAR 仅版本号不同。

限制：未读取 QuPath 日志窗口；UMAP 模式未重测；群体统计未在真实全片数据上测。

---

# 0.5.0 验证记录

表型查看器：marker 阳性群、分类表（颜色、双击只看一类）、去掉着色依据。

环境：Windows、QuPath 0.7.0、JDK 25。另起一个独立 QuPath 实例打开课程项目的 LuCa 1x1，InstanSeg 分割（7,091 个细胞，GPU）+ 全部 Otsu 判定并应用（49 个分类），用候选 JAR 操作；测试后不保存。

| 检查 | 实测 |
|---|---|
| `Cells` 列表 | 范围内全部细胞、PDL1+、CD8+、FoxP3+、CD68+、PD1+、CK+，再加已保存的门；无"着色依据"和图例 |
| 没画门、全部细胞 | 表格 49 个分类，合计 7,091；图上不勾任何细胞 |
| 选 `CD8+` | 绘制 243 个（表型判定 CD8 阳性 243，独立按阈值计数 243）；表格 20 个分类合计 243；图上勾出 243 个 |
| 点 `−` | `CD8-` 6,848 个（243 + 6,848 = 7,091）；再点 `+` 回到 243 |
| 在 `CD8+` 内用 FoxP3 × CD68 框选 | "在 CD8+（243 个细胞）中有 24 个在门内（9.9%）；占范围内全部细胞的 0.3%" |
| 双击 `CD8: PD1` 一行 | 图上只剩该类 3 个；"全选"自动取消；再双击恢复 24 个 |
| 手动取消"全选"（选中第一行） | 只勾第一行的分类（5 个）；重新勾选恢复 |
| 改 `CD8: PD1` 颜色 | 分类颜色 7f9f63 → ff00ff，图上轮廓同步 |
| 标注范围内保存下级门 MacInCD8 | 细胞测量值 1 共 42、0 共 3,451；标注 `cells` 42、`% of cells` 1.20、`% of parent` 32.56（42 / 129，独立计算一致）；存档 parent = `M:+:CD8` |
| 关闭重开 | `Cells` 仍为 CD8+；列表显示 `CD8+ › MacInCD8`；选该门自动切回 CD8+ 和 FoxP3 / CD68；旧格式顶级门 CD8PD1 照常（109 / 7,091） |
| 英文界面 | 列名、提示、状态行均为英文 |
| 检查 / 构建 | check_i18n 6 / 6 PASS，lint 通过，脚本编译通过；shadowJar 成功，面板同步一致；发布 JAR 与测试 JAR 仅版本号不同 |

限制：UMAP 模式未重测（代码未改动该路径）；大切片（几十万细胞）下的重绘速度未测。

---

# 0.4.1 验证记录

表型判定的区室下拉框。

环境：Windows、QuPath 0.7.0、JDK 25。另起一个独立 QuPath 实例打开课程项目的 LuCa 1x1，InstanSeg 分割（7,091 个细胞），用候选 JAR 在英文和中文界面下操作；测试后不保存，数据文件未被改写。

| 检查 | 实测 |
|---|---|
| 界面 | 每行区室列直接显示带箭头的下拉框；表格下方已无 `Set all markers to` |
| 下拉列表 | CD8 列出 Nucleus、Cytoplasm、Membrane、Cell（中文：细胞核、细胞质、细胞膜、整个细胞） |
| 鼠标在弹出列表点选 CD8 → Nucleus | 测量值 `Nucleus: CD8 (Opal 540): Mean`，阈值 1.2707 → 1.2421；该行自动选中；状态行"CD8: compartment set to Nucleus, threshold re-set by Otsu to 1.2421." |
| 不点弹出列表、不按回车直接改值 PD1 → Membrane（旧版会被丢掉的情况） | 立即生效，阈值 6.0098 → 5.5244，阳性 1,957（27.6%） |
| 中文界面 FoxP3 → 细胞核 | 阈值 1.1391 → 1.3232；状态行"FoxP3：区室改为细胞核，阈值已按 Otsu 重新计算为 1.3232。" |
| 关闭面板再打开 | CD8 = Nucleus、PD1 = Membrane 及其阈值按存档恢复，恢复时不写确认行 |
| 检查 / 构建 | check_i18n 6 / 6 PASS，lint 通过，脚本编译通过；shadowJar 成功，6 / 6 面板同步 |

限制：未重启 QuPath 安装后复测。

---

# 0.4.0 验证记录

表型查看器嵌套门。

环境：Windows、QuPath 0.7.0、JDK 25。另起一个独立 QuPath 实例打开课程项目的 LuCa 1x1，InstanSeg 分割（7,091 个细胞）+ 全部 Otsu 判定（阈值与以往一致），用候选 JAR 在中文界面下操作；测试后不保存，数据文件未被改写。

| 检查 | 实测 |
|---|---|
| 旧格式门（0.3.0 及以前保存的 3 个） | 照常读取，显示在最上一级 |
| 父门 CD8pos（CD8 × PD1，全部细胞上框选） | 231 个；按保存的多边形独立重算 231；写入 `Gate: CD8pos` = 1 共 231 |
| `Cells` 选 CD8pos | 只画 231 个细胞；象限 17 + 8 + 89 + 117 = 231 |
| 下级门 PD1inCD8（PD1 × CK，在 CD8pos 内框选） | 说明"在 CD8pos（231 个细胞）中有 99 个在门内（42.9%）；占范围内全部细胞的 1.4%"；同一多边形套在全部细胞上为 1,553 个，嵌套后独立重算 99；写入 1 共 99；存档记录 parent=CD8pos |
| 删除有下级门的 CD8pos | 被拒绝并提示先删 PD1inCD8 |
| 在全部细胞视图下选 PD1inCD8 | 自动切回 `Cells` = CD8pos、坐标轴 PD1 / CK |
| 标注范围内更新测量值 | `Gate PD1inCD8: cells` 53、`% of cells` 1.52、`% of parent` 45.30（53 / 117），与独立计算一致 |
| 检查 / 构建 | check_i18n 6 / 6 PASS，lint 通过，脚本编译通过；shadowJar 成功，6 / 6 面板同步一致 |

限制：英文界面未重新点验（新增文字均有英文原文，检查器通过）；未重启 QuPath 安装后复测。

---

# 0.3.0 验证记录

全部面板中英文切换。

| 检查 | 实测 |
|---|---|
| `check_i18n.py`（6 个脚本） | 全部 PASS：表型判定 46 条、表型查看器 79、最近邻 60、浸润 49、Cellpose 115、空间作图 187 条；共用类 `I18n`、`PhenotypeSelector` 各脚本逐字相同 |
| 漏翻扫描（界面控件 / 对话框 / 日志直接用英文字面量） | 4 处，均为有意保留：`Otsu`、`UMAP`、图例中的分类名、Cellpose 自身进度输出 |
| 编译 | 6 个脚本单独编译通过；扩展 shadowJar 成功，Implementation-Version 0.3.0；6 / 6 面板同步一致；lint 全部通过 |
| scimap 后端 | `scimap_run.py` 在中文 / 英文下各跑通合成数据，日志分别为中文 / 英文，输出文件齐全 |
| QuPath 中文界面（候选 JAR，明场图 OS-2.ndpi） | Workflow 导航、InstanSeg、最近邻（含注入的保存图层按钮）、浸润（图表坐标轴）、空间作图（标签页、聚类页、便携 Python 自动选中）、Cellpose（13 个解释器的扫描日志）均为中文；表型判定、表型查看器在无强度数据时的提示为中文 |
| 切换到 English | 下拉框选 English 后当前步骤立即重载为英文，标题、导航、按钮、日志与 0.2.2 一致；偏好写为 `en` |

限制：表型判定、表型查看器的完整界面未在有荧光强度的图像上点验（测试时 QuPath 正在运行其他项目，未切换图像），这两个脚本已通过检查器、漏翻扫描和编译；未重启 QuPath 安装后复测。

---

# 0.2.2 验证记录

Cluster 页支持便携 Python 运行环境。

环境：Windows、QuPath 0.7.0、JDK 25。便携包 `spatial-toolkit-python-win64-2026-11-28.zip`（268 MB）由 `tools/build_python_runtime.py` 从 CPython 3.10.20（python-build-standalone）和锁定清单构建；包内自检：Python 3.10.20、scimap 2.3.6、scanpy 1.11.5、numba 0.58.1。

| 检查 | 实测 |
|---|---|
| 解压到带中文和空格的路径（`…\学员 测试\`）后直接运行 `scimap_run.py`，600 个合成细胞 | 无警告；热图、空间表型图、UMAP 均生成；UMAP 坐标与验证过的 venv 逐位相同 |
| 解压到 `C:\Users\<用户>\QuPath\v0.7\spatial-toolkit-python\`，打开 Cluster 页 | 不点按钮，数秒后自动选中 `spatial-toolkit-python — Python 3.10.20, scimap 2.3.6` |
| 用便携环境在 LuCa 1x1（7,091 个细胞）上跑 leiden + UMAP + 交互矩阵 | 完成并写回 7,091 个细胞；`cluster_labels.csv`、`cluster_summary.csv` 与 venv 运行结果逐字节相同；首次运行约 2.5 分钟（venv 约 1 分钟，差在 numba 首次编译） |
| 构建 / 同步 | shadowJar 成功，Implementation-Version 0.2.2；6 / 6 面板同步一致；lint 5 / 5 通过 |

构建中发现：`combat` 只有源码包，其 setup.py 按系统编码（GBK）读 README 失败；构建脚本以 `PYTHONUTF8=1` 安装。

限制：只在本机（已装其他 Python）上验证，未在全新 Windows 上测试；未重启 QuPath 安装后复测。

---

# 0.2.1 验证记录

修复 InstanSeg 整图重跑时细胞重复、Phenotype viewer 的 cluster 编号差 1、对数轴刻度重叠。

环境：Windows、QuPath 0.7.0、JDK 25、GPU。测试图像为课程项目第一张图 LuCa-7color_[13860,52919]_1x1（1868 × 1400 px，0.498 µm/px，7,091 个细胞，已有 8 个标注、3 个门）。候选 JAR 以独立 classloader 加载，在 Workflow 窗口中操作。

| 检查 | 0.2.0 | 0.2.1 实测 |
|---|---|---|
| 未选中标注时 InstanSeg 重跑 | 7,091 → 14,182（旧细胞保留，重复） | 7,091 → 7,091，质心唯一 7,091；8 个标注保留；日志"已替换原有的 7091 个细胞" |
| Cluster 图例 | `cluster 1`…`cluster 8`（写回序号，与 `cluster_summary.csv` 差 1） | `cluster 0 (1651)`…`cluster 7 (332)`，与 `cluster_summary.csv` 逐项一致；图像属性记录序号 1–8 → 0–7 |
| 对数轴刻度 | 0、0.01、0.02 等标签重叠 | X 轴显示 0、1.00、10.0，无重叠 |
| 构建 / 同步 | — | shadowJar 成功，Implementation-Version 0.2.1；6 / 6 面板同步一致；lint 5 / 5 通过 |

InstanSeg 测试后未保存，切换图像后重新打开，恢复为测试前保存的 7,091 个已分类细胞（CD8PD1 门 109 个）。

限制：选中标注时 InstanSeg 的替换行为未改动、未重测；未重启 QuPath 安装后复测。

---

# 0.2.0 验证记录

新增 Phenotype viewer；Spatial figures 写回 UMAP；scimap 改用 UTF-8 输出。

环境：Windows、QuPath 0.7.0、JDK 25。测试图像为课程项目中的 1.tif（15,787 个细胞，11 个通道 Channel 1 … Channel 11，未分类，带 Phenotype caller 设置）。脚本版直接在 QuPath 中运行；扩展版以独立 classloader 加载候选 JAR，在 Workflow 窗口中操作。测试写入的测量值、分类、标注和属性测后全部删除，未保存图像。

| 检查 | 实测 |
|---|---|
| 打开、坐标轴 | X 继承 Nucleus 区室与阈值 63.995，Y 为 Cell；6,230 个细胞画出，9,557 个因 Nucleus 测量值缺失未画并在状态栏注明 |
| 象限百分比 | 面板 Channel 1+ 926（14.9 %）；独立按 `v > 阈值` 计数 926 |
| 矩形门 | 面板 4,865 / 6,230；按保存的多边形独立重算 4,865；写入 `Gate: TestGateA` = 1 共 4,865，= 0 共 1,365，未写入 9,557 |
| 跟随标注 | 选中标注后范围 3,790 个细胞、画出 1,581、门内 1,156，与独立统计一致；标注上 `Gate TestGateA: cells` = 1156、`% of cells` = 73.1；范围外细胞的旧值被清除 |
| Select in QuPath | 选中 1,156 个细胞，范围保持为该标注，散点图不重置 |
| 套索门、命名检查 | 套索门 229 个，组成表按分类拆分；名字 `channel 1` 被拒绝（与通道同名） |
| Add / Remove to classes | 1,156 个门内细胞得到 `TestGateA`；移除后全部恢复未分类 |
| 保存与恢复 | 关闭面板后叠加层移除；重开后两个门恢复，选中门时坐标轴从 Channel 3 自动切回 Channel 1 / 2 |
| Delete gate | 两个门删除后细胞、标注上无 `Gate` 测量值，门属性清空 |
| 缩放 | 滚轮缩放正常 |
| UMAP 端到端（扩展 Workflow 内） | Cluster 页 leiden + UMAP 跑完 15,787 个细胞；`cluster_labels.csv` 新列与细胞上 `SpatialFigures: UMAP 1/2` 在 float 精度下 15,787 / 15,787 一致（最大差 4.8e-7）；Phenotype viewer 的 UMAP 模式按 7 个 cluster 上色，框选 cluster 7 得 311 / 319 |
| scimap 编码 | 设置 `PYTHONIOENCODING=utf-8` 后不再出现 GBK 报错，空间表型图走正常路径 |
| 构建 / 同步 | shadowJar 成功，Implementation-Version 0.2.0；6 / 6 面板同步一致；lint 5 / 5 通过 |

限制：`Export gated cells CSV…` 使用系统保存对话框，未在测试中点击导出（代码与 Spatial figures 的细胞表一致）；10 万级细胞的绘制和选中速度未实测；未重启 QuPath 安装后复测。

---

# 0.1.4 验证记录

修复 Phenotype caller 与 Spatial figures 用子串匹配通道测量列的问题：`Channel 1` 读到 `Cell: Channel 10: Mean`。

环境：Windows、QuPath 0.7.0、JDK 25。测试图像为课程项目中的 1.tif（7,073 个细胞，11 个通道名为 Channel 1 … Channel 11，每个通道有 Nucleus / Cytoplasm / Membrane / Cell 四个区室）。候选 JAR 以独立 classloader 加载，未替换已安装的 0.1.3，未保存图像。

| 检查 | 0.1.3 | 0.1.4 实测 |
|---|---|---|
| Phenotype caller 表格，Channel 1 的测量列 | `Cell: Channel 10: Mean` | `Cell: Channel 1: Mean`；11 行全部与通道一一对应 |
| 11 个通道 × 4 个区室的测量列 | Channel 1 读到 Channel 10 | 44 / 44 为 `<区室>: <通道>: Mean` |
| Spatial figures `Meas.measurementFor`（JAR 内的类） | 同样子串匹配 | Channel 1 / Channel 10 各自正确；`CD8` 简称匹配 `CD8 (Opal 540)`；`CD6` 不再匹配 `CD68` |
| Opal 命名、旧式 `CD8 (Opal 540): Nucleus: Mean`、无区室 `PD1 (Opal 650): Mean` | 正常 | 正常 |
| 测试前后图像 | — | detection 7,073 → 7,073；annotation 0 → 0；未产生分类 |
| 构建 / 脚本同步 | — | shadowJar 成功，Implementation-Version 0.1.4；5 / 5 面板同步一致 |

限制：只在运行中的 QuPath 内以独立 classloader 加载候选 JAR，未重启 QuPath 安装后复测；未重跑 0.1.3 的图层与 Scope 回归脚本（本次未改动相关代码）。

---

# 0.1.3 验证记录

修复 0.1.2 最近邻保存图层时读取 viewer.zPosition / viewer.tPosition 的错误。实际 QuPath API 为 getZPosition() / getTPosition()；此前 Expando 测试对象人为定义小写属性，掩盖了这个不兼容。

环境：Windows、QuPath 0.7.0、JDK 25。候选 JAR 以独立 classloader 加载；真实 QuPathViewerPlus 使用独立的 128 × 128 px 合成图像。当前用户图像和正在使用的最近邻面板未关闭或改写，安装文件未替换。

| 检查 | 0.1.2 / 原行为 | 0.1.3 实测 |
|---|---|---|
| 真实 QuPathViewerPlus 读取层面 | 小写 zPosition 报 MissingPropertyException，现场复现 | 显式 getter 保存 Z=2、T=3，均正确 |
| 最近邻完整 saveNearest → restore | 保存路径在读取 Z 时失败 | 1 层恢复，1 根连线、2 个点，Z=2 / T=3 |
| 最近邻 + 浸润完整保存路径 | 不据旧简化 viewer 测试宣称通过 | 共 2 层恢复；合成图像原有 annotation 1 个，新增 0 个 |
| 真实查看器生成快照 → PathIO 写入读取 | 原测试快照来自 Expando | 2 / 2 层恢复，1 根线、2 个点、2 个环带；序列化 2,658 bytes |
| 恢复后的最近邻绘制 | 历史值见下方 | 2 / 2 点中心、1 / 1 连线中点可见 |
| 透明度 / Z 层面 / 热图裁剪 | 历史值见下方 | 透明度 0 的 alpha=0/255；0.5 的非重叠点 alpha=128/255；错误 Z 不显示；删除原区域后仍保留保存时裁剪 |
| 图层恢复、隐藏、删除、清空 | 历史值见下方 | overlay 数量 2 → 1 → 1 → 0 |
| 当前用户数据检查前 → 后 | 非测试对象 | detection 6,905 → 6,905；annotation 4 → 4；custom overlay 2 → 2；当前 ImageData 对象未变 |
| 既有 Scope 回归 | 历史值见下方 | 全图/A/A∪B/空区域分别 3/2/3 个唯一细胞/0 个；修改 A 后 1 个；导出 1 行，x=0.5000 µm、CD8=1.000000 |
| 构建 / 面板加载 / 脚本同步 | — | shadowJar 成功；版本 0.1.3、6 个面板类加载；5/5 脚本同步一致 |

回归脚本：先在真实 QuPath 中执行 tools/viewer_layer_smoke.groovy，再将输出文件夹传给 tools/workflow_smoke.groovy；tools/release_smoke.groovy 检查既有 Scope 行为。这里调用了保存按钮所用的完整 saveNearest 方法，未在用户的当前面板上点击保存或写入用户项目。

限制：未替换正在运行的扩展；未完整重启 QuPath 后重新打开真实项目；未重跑分割、GPU 或 scimap；未做速度、内存或精度 benchmark。PathIO 回读显式复用合成内存服务器，因为该服务器没有可重建的 builder。

---

# 0.1.2 历史验证记录

**补充更正：本节的简化 viewer 测试未覆盖真实 QuPathViewerPlus 的 Z/T getter，不能据此认为 Save result layer 完整调用可用。该缺陷已在 0.1.3 修复，并补入真实 viewer 测试。**

验证环境：Windows、QuPath 0.7.0、JDK 25。当前扩展安装仍保持原样；GUI 检查以独立文件名候选 JAR 加载，未替换运行中的扩展，未保存用户项目。

## 构建与同步

| 检查 | 实测 |
|---|---|
| Gradle shadowJar | BUILD SUCCESSFUL |
| Implementation-Version / 六个面板类加载 | 0.1.2 / 6 个通过 |
| 脚本来源与生成面板同步 | 5 / 5 一致，包括扩展专有 hooks |
| git diff --check | 通过；仅有 Git 换行提示 |

## 结果图层回归（合成数据）

执行 `tools/workflow_smoke.groovy`，使用 QuPath 的真实 ImageData、ROI、overlay 与 PathIO，未用替代实现模拟保存。合成 RGB 图像为 128 × 128 px，含 1 个原有矩形 annotation；最近邻输入为 1 根连线、A/B 各 1 个点、1 个热图采样点；浸润输入为 1 个内环、1 个外环。测试未衡量最近邻搜索或浸润计数算法精度。

| 场景 | 预期 | 实测 |
|---|---|---|
| 两种结果整组保存 | 2 层，不新增对象 | 2 层；annotation 仍 1 个、detection 仍 0 个 |
| 修改保存后的 live preview | 保存快照不变 | 预览 x 改为 77 px，保存值仍 20 px |
| QuPath PathIO 写入后读取 | 几何、名称和样式保留 | 2 / 2 层；1 根线、2 个点、2 个环带恢复；序列化 2,647 bytes |
| 最近邻恢复绘制 | 点和连线均可见 | 2 / 2 点中心、1 / 1 连线中点有非零 alpha |
| 透明度 0 | 完全透明 | 测试像素 alpha = 0 / 255 |
| 透明度 0.5 | 非重叠点约半透明 | 点内非重叠像素 alpha = 128 / 255；重叠部分会叠加 alpha |
| 错误 Z 层面 | 不显示 | 测试像素 alpha = 0 / 255 |
| 浸润环带绘制 | 2 个环带可见，肿瘤中心无填充 | 2 / 2 环带内部有 alpha，中心 alpha = 0 / 255 |
| 删除原组织 annotation | 热图仍使用保存时裁剪范围 | 原范围内有 alpha，范围外无 alpha |
| 恢复 / 隐藏 / 删除 / 清空 | 不重复或遗留图层 | overlay 数量依次为 2 → 1 → 1 → 0；空存储属性移除 |

PathIO 对内存 BufferedImage 测试服务器提示无法恢复服务器 builder；测试读取时显式传回同一个内存服务器。图层属性确实经过 QuPath 的序列化和读取，但这不等于已测试真实切片服务器重新打开。

## GUI 检查

| 检查 | 实测 |
|---|---|
| 六个工具的窗口集成 | InstanSeg、Cellpose、Phenotype caller、Nearest neighbour、Infiltration、Spatial figures 均能进入统一窗口 |
| 步骤导航 | 表型同时显示两个空间分析入口；最近邻与浸润可互跳；有返回和作图入口 |
| 窗口数量 | 导航后显示 1 个 Workflow 窗口 |
| 表型 → 最近邻的显示清理 | 通道显示 JSON 与进入表型前完全一致 |
| 图层管理开关（绑定合成图像） | visible 从 true 改为 false 并存储 |
| 图层管理透明度（绑定合成图像） | 设为 0.35，读取存储为 0.35 |
| 图层管理删除（绑定合成图像） | 1 层删除后剩 0 层 |
| 当前真实切片对象数量（检查前 → 后） | detection 6,905 → 6,905；annotation 4 → 4；原有 custom overlay 1 → 1 |

没有点击分割、Apply classifications、Write measurements 或保存用户项目。Cellpose 面板环境扫描检出 1 个可用 Python 环境；不据此宣称完成了 Cellpose 推理测试。

## 既有 Scope 回归

执行 `tools/release_smoke.groovy`，直接提取实际面板 closure，继续使用 3 个合成细胞和 0.5 µm/px：

| 场景 | 实测 |
|---|---|
| 整图 / 区域 A / A 与 B 并集 / 空区域 | 3 / 2 / 3 个唯一细胞 / 0 个 |
| 修改 A 的 ROI 后 | 1 个细胞，缓存未误用 |
| 区域表导出 | 1 行，x = 0.5000 µm、CD8 = 1.000000 |
| 导出回调连接与空区域保护 | 源码断言通过，未操作导出文件对话框 |

## 本版限制

- 未重跑真实切片分割、Cellpose 推理、GPU 推理或 scimap；没有速度、内存和精度 benchmark，也没有大规模图层压力测试。
- 图层重开恢复通过 PathIO 回读和 restore 测试；尚未关闭整个 QuPath、安装新版再打开真实项目作全流程验证。当前运行的安装版未更改。
- 切换步骤会重建面板，不保证保留临时参数或未保存的预览。保存结果图层后仍需 Ctrl+S，结果快照不会随细胞重新分割/分型自动更新。
- 旧扩展不显示本版结果图层。结果图层不是可逐线编辑的 annotation；如需可选中的浸润环带，使用原 Create band annotations 功能。
- 发布仍对应带未提交修改的工作区快照；源码 SHA256 与候选 JAR SHA256 由打包工具记录。

---

# 0.1.1 历史验证记录

## 对照基准与差异

基准为本机正在使用的 2026-08-22 0.1.0；它与旧版 build/libs JAR 的 SHA256 相同。不是 7 月的 dist 或 ZIP。

| 检查 | 结果 |
|---|---|
| Gradle shadowJar，JDK 25 | BUILD SUCCESSFUL |
| 旧 / 新 JAR 条目数（含目录） | 607 / 608 |
| 新增 / 删除 / 内容改变 / 内容相同的非目录文件 | 1 / 0 / 8 / 584 |
| 改变的内容 | manifest 和入口类；新增 About 菜单闭包类 |
| 6 个面板包内文件 | 与基准逐字节相同 |
| 新 JAR CRC | 全部通过 |
| JAR Implementation-Version | 0.1.1 |
| 六个面板类加载 | 全部通过，未打开 GUI |
| 五个脚本来源与生成面板同步检查 | 5 / 5 一致 |

安装版已经含有 Scope 导出修正，之前仅根据 Git 未提交状态判断为待构建更新并不准确。本版重点是发布管理，而非分析算法升级。

## Scope 回归测试

使用 QuPath 0.7.0 的真实 ROI 和 PathObject，由 `tools/release_smoke.groovy` 提取当前面板实际 closure 执行。3 个合成细胞质心 x=1、5、9 px，y=1 px；区域 A 为 x=0..6、B 为 x=4..10。

| 场景 | 预期 | 实测 |
|---|---|---|
| 无选中区域 | 全图 3 个 | 3 个 |
| 仅 A | 2 个 | 2 个 |
| A 与 B 并集 | 重叠细胞不重复，3 个 | 3 个唯一对象 |
| 空标注 | 0 个 | 0 个 |
| A 改为 x=0..2 | 缓存失效，1 个 | 1 个 |
| 区域内生成表格，0.5 µm/px | 1 行，x=0.5000 µm、CD8=1.000000 | 一致 |
| 导出按钮连接 | 使用 exportCells，存在空区域保护 | 源码断言通过，未操作文件对话框 |

## 已知限制

- 本次未重跑真实切片分割、GUI 交互、GPU 推理、Cellpose 或 scimap；未做速度或精度 benchmark。
- 独立脚本启发式 lint：浸润、分型、Cellpose 通过；最近邻脚本对 idxA / idxB 报告 2 个未声明名称。人工核实在前两行分别有 `int[] idxA`、`int[] idxB` 声明，属于数组声明识别误报。本次未修改旧 lint，不计为全部通过。
- 本机 QuPath 正在运行，安装工具按预期拒绝覆盖；当前安装版保持不变。
- 发布对应带未提交修改的源码快照，不能只靠 Git HEAD 复现；build-info.json 保存源码 SHA256 清单，并如实记录 dirty 状态。
- 建议先在项目副本上检查 About 版号、区域导出行数和常用分析面板，再批量发给学员。
