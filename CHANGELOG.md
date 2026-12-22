# 更新记录

## 0.5.9

- 修复：表型查看器「群体统计」表把没有测量值的细胞算成阳性，阳性数和占比偏高。最明显的是细胞核 marker：没有分割出细胞核的细胞全部被算成阳性。散点图、象限计数、门、分类和表型判定的数字不受影响。**用过这张表里阳性数的，请用新版重新核对。**
- 阈值规则改为「大于或等于阈值算阳性」，和 QuPath 自带的 Create single measurement classifier 一致；原来是「大于」。同一个阈值（如 18.5）现在得到相同的阳性数。表型判定（计数、描边、Apply、套用到其他图像）和表型查看器都按这个规则。
  - 只影响测量值正好等于阈值的细胞，旧图像重新判定时阳性数可能略有增加。已经写在细胞上的分类和门不会自己变。
  - 阈值填 0 时，所有有测量值的细胞都算阳性，和 QuPath 相同。
- Otsu：大部分细胞的值都等于最小值（常见是 0）时，建议阈值改为略高于最小值，背景细胞仍算阴性。
- 空间作图的 Cluster 页（phenotype 模式）：正好等于阈值的细胞原来因浮点舍入可能有个别被漏掉，现在一律算阳性。

## 0.5.8

- 细胞分割新增第三个入口「使用已有分割」（菜单 `Extensions` → `Spatial Toolkit` → `1c. Use existing segmentation`），把别处分割好的细胞接入后续流程。来源三选一：GeoJSON 文件、图上已有的标注、图上已有的 detection。
  - 标注（如导入的 CellViT++ 结果：每种细胞类型一个 MultiPolygon 标注）经确认后，每个轮廓拆成一个细胞 detection，保留原分类（如 Neoplastic），可选同时移除原标注和图上原有的 detection。
  - 轮廓默认当作整个细胞；如果是细胞核，可勾选向外扩成细胞，得到细胞核、细胞质、细胞膜区室。
  - 默认测量各通道强度，之后可直接进表型判定；CellViT 的类型可直接用于最近邻和浸润分析。
  - 读得了 CellViT++ 不带 FeatureCollection 的 GeoJSON；点文件（`*_cell_detection.geojson`）和不落在图上的轮廓会给出提示。
- 修复：图像不在项目中打开时，最近邻分析会让流程窗口一直显示「任务运行中」，所有步骤按钮变灰。原因是项目为空时「全部保存」按钮被禁用，被误当成正在运行。
- InstanSeg 未测强度时的提示改为指向「使用已有分割」。

## 0.5.7

- 修复：在还没下载 PyTorch 的电脑上，打开 InstanSeg 面板后再去 `Extensions` → `Deep Java Library` 下载 PyTorch，面板仍显示引擎不可用，要重启 QuPath 才能用（[#2](https://github.com/siyuvision/qupath-extension-spatial-toolkit/issues/2)）。现在引擎检测失败不再被记住，下次检测会重新尝试。
- 第一次分割时如果还没有 PyTorch，会弹窗询问是否下载（CPU 版约 200 MB，CUDA 版更大），确认后自动下载，下载完成后重新检测可用的推理设备（CUDA / Apple MPS）。QuPath 默认让 DJL 离线运行，原来第一次分割并不会下载 PyTorch。

## 0.5.6

- InstanSeg 增加 Apple Silicon 的 MPS 加速（[#1](https://github.com/siyuvision/qupath-extension-spatial-toolkit/issues/1)）。QuPath 的 PyTorch 能在 MPS 上创建并读回张量时，推理设备下拉框才会提供 Apple MPS。
- 推理设备下拉框同时支持 CPU 和可用的 NVIDIA CUDA。分割日志记录所选设备。选用 MPS 后，模型加载失败或没有任何分块完成时会显示错误，可手动切换 CPU 重试。

## 0.5.5

表型判定：

- 新增 `Save thresholds…`（保存阈值）和 `Load thresholds…`（载入阈值）：把每个 marker 的区室、阈值和是否勾选存成 CSV，之后载回表格。格式与 `phenotype_thresholds.csv` 相同（多了一列 `use`），Apply 自动写出的文件也能载入。这张图上没有的 marker、没测过的区室会跳过并写明。
- 新增 `Apply to other images…`（套用到其他图像）：在项目图像列表里打勾（可全选），用当前阈值逐张分类、随图保存阈值并保存图像；没有细胞或缺测量值的图像跳过，结束时列出每张图的结果。
- 阈值文件改为完整精度，载入后阳性数和原来一致。
- 重新打开面板时立即统计各 marker 的阳性数（原来显示 0，直到动过那一行）。
- 新增 `Keep other classes`（保留其他分类，默认勾选）：Apply 时保留不是 marker 名的分类，如 QuPath 对象分类器分出的 Tumor，CD8 阳性的 Tumor 细胞变成 `Tumor: CD8`。原来 Apply 会把分类器的结果全部覆盖。

表型查看器：

- `Cells`（细胞）下拉框分为标记物、分类、已保存的门三组。新增"分类"组：细胞上不是 marker 也不是门名的分类（如分类器分出的 Tumor），可以只画 `Tumor+` 或 `Tumor-` 的细胞，并在其中画嵌套门。
- `+` `−` 的鼠标悬停说明随所选类型变化（标记物：高于 / 不高于阈值；分类：带 / 不带这个分类）。
- 门所在的分类在细胞上消失后，更新门测量值时会提示并拒绝写入。

其他：

- 流程窗口左栏加 `Contact…`（联系方式…）按钮，菜单 `Extensions` → `Spatial Toolkit` 加 `Contact`：显示微信和邮箱，可一键复制。

## 0.5.4

- 表型查看器分类表的默认轮廓颜色改为颜色选择器最上面一排里的黄色（原来的金黄色不在色板里，换掉后选不回来）。右键分类表的某一行，可用 `Default colour`（恢复默认颜色）改回默认。
- 分类表的右键菜单加了常用颜色：黄、绿、红、品红、青、白（与作图配色规则一致，都在颜色选择器的色板里），点一下即换。
- 分类表可以由 QuPath MCP 直接操作："图上"一列改成标准勾选列，`qupath_select` 加 `check` 可逐个勾选或取消分类；"颜色"一列的值是当前颜色的名字和色值（如 `Yellow #ffff00`），`qupath_describe` 能读出。表格标题 `Composition`（分类组成）移到表格正上方，`All classes` 和 `Show on image` 移到表格下方，这样 MCP 可以用 `control="Composition"` 指定这张表。

## 0.5.3

- 表型查看器的群体统计改成"项目 / 数值"两列的小表：细胞数、占范围、占上级的百分比，再加每个设过阈值的 marker 一行（如 `CD8+ cells`：这群细胞里的阳性数和占比）。不再逐个列出所有测量值的均值、中位数、标准差，筛选框也去掉了。

## 0.5.2

表型查看器的门测量值：

- 过期提示：打开面板时把每个已保存的门按当前数据重算并和细胞上的 `Gate:` 值比较，只读不改。对不上的门在窗口下方点名，选中时在门的说明下写明"存的是多少、现在是多少"或"还没有写入"。
- `Update gate measurements` 写入前先检查。结果会出错的情况直接拒绝并说明怎么修：上级 marker 群没有阈值或上级门不存在、门所用的测量值缺失或 marker 换了区室、门名与现有分类或 marker 重名。结果有效但有变化的情况列出来请用户确认：细胞数变化、少量细胞缺数值、一起更新的下级门、分类如何同步。
- `Gate: <门名>` 现在写给全图所有细胞，与当前范围无关；标注上的计数只更新范围内的标注，不再清掉其他标注和范围外细胞上的值。
- 上级群体找不到的门不再悄悄套到全部细胞上；在表型判定里取消勾选的 marker 不再作为可选的细胞群。
- 门会记住是否点过 `Add to classes`，更新时分类一起同步；`Add to classes` 也按全图计算。

表型判定：

- `Apply classifications` 会清掉分类里的门名。有细胞带着门名时先弹出提醒；确认后，可在表型查看器里点 `Update gate measurements` 把门名加回去。

## 0.5.1

表型查看器：

- 新增群体统计（`Group statistics`）：散点图下方的表格列出当前这群细胞每个测量值的 `n`、均值、中位数、标准差，最上面是细胞数和占范围 / 占上级的百分比。带筛选框，Ctrl+C 或右键 `Copy all` 可贴进 Excel；和散点图之间的分隔条可拖动。
- 删除 `Select in QuPath` 按钮：它会改掉 QuPath 的选中对象（清掉已选的标注，并留下关不掉的黄色轮廓），而左下角只显示第一个细胞的测量值，看不到群体统计。计数用 `Save gate…`，当表型用 `Add to classes`，导出用 `Export gated cells CSV…`。
- 分类表的"图上"一列改为可手动打勾，可同时勾出多个分类；按住 Shift 或 Ctrl 双击是加选或去掉一类，取消 `All classes`（全选）是清空所有勾。
- 图上的轮廓默认全部同一种金黄色，点颜色块可给某一类单独换颜色；不再改动 QuPath 的分类颜色。
- `Cells` 为全部细胞又没画门时，默认不勾任何分类。

## 0.5.0

表型查看器：

- `Cells`（细胞）下拉框里，每个在表型判定设过阈值的 marker 自动有一项，如 `CD8+`：选中后散点图只画这群细胞，旁边的 `+` `−` 可换成阴性群。在其中画的门自动成为它的下级门。
- 没画门时，右侧表格列出整群细胞的全部分类；画了门才变成门内的。
- 表格加颜色列：点颜色块改这个分类的颜色（即 QuPath 的分类颜色）。双击一行，图上只勾出这一类；勾选 `All classes`（全选）恢复，新画的门默认全选。
- 图上的轮廓按分类颜色画，并加白色衬底，深色分类也看得清。`Select in QuPath` 选中的是图上勾出的细胞。
- 去掉 `Colour by`（着色依据）和图例，散点统一一种颜色。
- 旧版保存的门照常读取。

## 0.4.1

- 表型判定：表格里的 `Compartment`（区室）列每行都直接显示下拉框，选中即生效，马上换测量值并按 Otsu 重算阈值，直方图下方写一行确认。以前只有在弹出列表里用鼠标点或按回车才算数，用键盘选完点别处会悄悄退回，看起来像"怎么选阈值都不变"。
- 每行只列出这个 marker 真正测过的区室。
- 去掉表格下方的 `Set all markers to`（全部 marker 设为）一行，区室只在表格里逐个设置。

## 0.4.0

- 表型查看器支持嵌套门：`Cells`（细胞）可选"范围内全部细胞"或某个已保存的门。选了门之后，散点图、象限百分比、图例只算这个门里的细胞；在这时画的新门自动成为下级门，门内细胞须同时在上级门里。
- 下级门的说明给出占上级门和占范围全部细胞两个百分比；`Save gate` / `Update gate measurements` 在标注上另写 `Gate <门名>: % of parent`。细胞上的 `Gate: <门名>` 只有同时在各级门内才为 1。
- 门列表里选一个下级门，会自动切回它的坐标轴和上级门。有下级门的门不能直接删除。
- 组成表去掉"占该分类 %"一列，只保留数量和占门内 %。
- 旧版保存的门照常读取（视为最上一级），已有门的测量值含义不变。

## 0.3.0

- 全部面板支持中文 / 英文：界面文字、提示、错误信息和日志（包括 Cellpose 环境扫描、InstanSeg 分割步骤、scimap 聚类日志）。第一次使用跟随系统语言；Workflow 窗口左下角或菜单 `Spatial Toolkit` → `Language — 语言` 可随时切换，当前面板立即重新加载。
- 测量值名称、分类名、环带标注名、CSV 列名和文件名两种语言下都保持英文，数据和下游分析不受语言影响。
- 修复 Spatial figures 聚类页：选择"选中的标注"却没有选中标注时报错后，"运行"按钮之后一直无反应。

## 0.2.2

- Cluster 页支持便携 Python 运行环境 `spatial-toolkit-python-win64-*.zip`：解压到 QuPath 用户文件夹（与 `extensions` 并列）后，打开 Cluster 页自动选中，不用装 Python、不用联网。没有便携环境时，自动选用上次用过的环境。
- 便携环境由 `tools/build_python_runtime.py` 构建：免安装 CPython 3.10.20，依赖按 `tools/python-runtime/requirements.txt` 锁定（scimap 2.3.6、scanpy 1.11.5、numba 0.58.1）。

## 0.2.1

- 修复 InstanSeg 在未选中标注（整张图）时不删除旧细胞的问题：重跑一次后每个细胞出现两份。现在新细胞分割成功后替换旧细胞（旧细胞的分类和测量值随之删除）；分割失败或一个都没检出时旧细胞保留。日志会写明替换了多少个。
- Phenotype viewer 按 Cluster 上色时，图例名称与 scimap 的热图和 `cluster_summary.csv` 一致（leiden 为 `cluster 0` 起），不再显示从 1 开始的写回序号。需要在 Spatial figures → Cluster 重跑一次写回，旧结果显示为 `cluster #序号`。
- Phenotype viewer 对数坐标轴在 0 附近的刻度标签不再挤在一起。

## 0.2.0

- 新增 Phenotype viewer（Workflow `2. Phenotyping` 第二项，菜单 `2b. Phenotype viewer`）：两个 marker 或 UMAP 的散点图，带 Phenotype caller 的阈值线和四象限百分比；套索 / 矩形圈门，门内细胞在原图上勾出；缩放、平移。
- `Save gate…` 把门写成 QuPath 自己能计数和导出的测量值：细胞上 `Gate: <门名>`（1 / 0），范围内标注上 `Gate <门名>: cells` 和 `% of cells`。门可保存多个，随图像数据保存；可加入或移出分类，供其他工具当表型使用；可导出门内细胞 CSV、设为 QuPath 选中对象。
- Spatial figures → Cluster：`cluster_labels.csv` 增加 `umap_x, umap_y`，勾选写回时同时写 `SpatialFigures: UMAP 1/2`，供 Phenotype viewer 画 UMAP。勾选框改名为 `Write cluster and UMAP to measurements`。
- 修复 Spatial figures 在中文 Windows 上调用 scimap 时，Python 按 GBK 输出、遇到 `µ` 报错，导致空间表型图总是退回 scimap 的备用画法。

## 0.1.4

- 修复 Phenotype caller 与 Spatial figures 按通道找测量列时用"包含"匹配的问题。通道名互为前缀时（如 `Channel 1` … `Channel 11`），`Channel 1` 会读到 `Cell: Channel 10: Mean`，阈值、阳性计数、分类和导出都按 Channel 10 计算。现在通道名必须是测量名中以 `: ` 分隔的完整一段；Spatial figures 仍允许 `CD8` 这类简称匹配 `CD8 (Opal 540)`。
- Opal 命名的通道（如 `CD8 (Opal 540)`、`CD68 (Opal 620)`）此前不受影响。用 Channel N 这类通道名做过表型的图像，建议升级后重新检查各 marker 的测量列并重新 Apply。

## 0.1.3

- 修复最近邻 Save result layer 在真实 QuPathViewerPlus 上报 `No such property: zPosition` 的问题。保存 Z/T 层面改为显式调用 `getZPosition()` / `getTPosition()`，避免 Groovy 对首字母缩写属性的解析差异。
- 快照入口要求真实 QuPathViewer；新增真实 QuPathViewerPlus 回归测试，覆盖非零 Z/T、完整最近邻保存和恢复、浸润保存，以及当前用户图像未受测试影响。
- 修正 0.1.2 测试盲点：原测试为 viewer 人工定义了小写 zPosition/tPosition 属性，未覆盖实际 QuPath API。PathIO/绘制回归现在读取真实查看器生成的快照。

0.1.2 存在上述保存缺陷，建议升级到本修复版。已有图层数据格式兼容，未修改最近邻距离计算算法。

## 0.1.2

- 新增统一 Workflow 窗口：分割、表型、空间分析、作图四块；分割下并列 InstanSeg 与 Self-hosted / Cellpose，空间分析下并列最近邻与浸润分析。原菜单入口转入同一窗口。
- 底部加入前后导航与最近邻/浸润互跳；按当前细胞、分类及任务状态启用按钮。切换时重建面板，清理临时 overlay、监听器和待完成的最近邻任务，读取最新数据。
- 最近邻火柴图和浸润环带支持保存为整组结果图层，可同时显示、独立隐藏、调透明度、删除；不逐点逐线生成 annotation。浸润环带 annotation 入口保留。
- 结果与显示设置写入 ImageData 的 JSON 字符串属性，随正常 QuPath 图像数据保存后恢复；保存热图的组织裁剪范围不随后续区域选择变化。
- 移植工具加入扩展专有 hook，重新同步脚本不会丢失上述入口。发布清单包含这些 hook 的源码校验值。

需要安装 0.1.2 才能显示保存图层。点击 Save result layer 后仍需 Ctrl+S；结果是快照，不随重新分割/表型自动重算。切换步骤不保留临时参数及未保存预览。本次未有意更改分割、表型、最近邻或浸润计算算法；验证数据与限制见 RELEASE_VALIDATION.md。

## 0.1.1

对照基准：2026-08-22 19:45 构建、当前安装的 0.1.0，SHA256：
`EB2909DC7F6E5B26CD073CF3EBE9B77A1A964A710648C454C845E21DA0CEDEDD`。

- 整理已有的 Scope 导出修正：Data 导出遵循当前 Scope，状态栏显示范围内细胞数，导出时检查空区域。逐文件比较确认，2026-08-22 安装版已包含这项修正；它相对于 Git 基准存在源码差异，但不是相对于该安装版的新功能。
- 新增 About Spatial Toolkit 菜单，读取 JAR 内实际版本号。
- 发布目录按版本保存，附构建信息、源码文件校验清单和 JAR SHA256；学生包不含项目源码或个人数据。
- 安装工具读取构建配置中的版号，拒绝同时安装另一个 Toolkit 版本；保留已有运行检查与同名旧 JAR 备份功能。
- 中文说明补充升级、回退和导出范围，修正明场核模型及 GPU 描述。

本次没有有意调整分割、表型阈值、最近邻或浸润分析算法。构建成功不等于完成图像上的端到端验证；验证范围见发布包内验证记录。

对当前安装版的二进制比较：6 个面板包内所有文件逐字节相同；新增 1 个 About 菜单闭包类，改动 8 个文件（7 个入口相关类及 manifest），没有删除文件。因此不宣称本次提高分割精度或分析速度。

## 0.1.0（历史开发版）

此前多次更新未递增版号，单凭文件名无法识别具体构建。旧 dist、旧 ZIP 与 2026-08-22 安装版不是同一份产物。
