# 更新记录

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
