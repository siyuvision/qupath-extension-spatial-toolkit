# 构建与安装

## 构建

```bash
./gradlew shadowJar
```

产物：`build/libs/qupath-extension-spatial-toolkit-<版本>-all.jar`

## 学员版发布与版号

唯一版号配置为 `build.gradle.kts` 的 `qupathExtension.version`。每次正式分发递增版号，并更新 `CHANGELOG.md`、中文说明及 `RELEASE_VALIDATION.md`。

构建并完成验证后运行 `python tools/package_release.py`。产物保存在 `releases/<版本>/`，已有目录不允许覆盖。只打包明确列出的 JAR、使用说明、更新记录、验证记录、构建信息与校验值，不递归打包工作目录。build-info.json 记录 Git 基准、工作区状态、源码 SHA256 与 JAR SHA256。学生在 About Spatial Toolkit 查看版号。

从 0.1.3 起每个发布版本都有对应的 Git tag（`v0.1.3`、`v0.1.4` …）：先提交相关改动，再打包和打 tag；不要把旧版同名产物当作可追溯发布。

构建需要 JDK 17 以上。默认 Java 是 8 时，先设 `JAVA_HOME`（本机为 `C:\Program Files\Java\jdk-25`）。

## 学员用的便携 Python（Cluster 页）

```bash
python tools/build_python_runtime.py --base "%APPDATA%\uv\python\cpython-3.10.20-windows-x86_64-none"
```

`--base` 是一个可搬移的 CPython 3.10（python-build-standalone，uv 管理的那份即可）。依赖按 `tools/python-runtime/requirements.txt` 精确安装（`--no-deps`，不重新解析），清单从验证过的环境 `uv pip freeze` 得到；升级 scimap 等依赖时改这个清单并重测。产物在 `releases/python-runtime/`：`spatial-toolkit-python/` 和 `spatial-toolkit-python-win64-<日期>.zip`（附 `.sha256`）。Spatial figures 在 `<QuPath 用户文件夹>/spatial-toolkit-python/python.exe` 找它。

## 中英文

界面文字的规则见脚本仓库 `tools/i18n/`：

- 面板脚本里的每条用户可见文字写成 `tr('English')`（类里用 `I18n.t(Zh.M, 'English')`），中文放在脚本自己的 `class Zh` 表里，键就是英文原文。带变量用 `%s` 占位，不能把 GString 传给 `tr`。
- `class I18n` 在每个脚本里逐字相同，标准版是 `tools/i18n/I18n.groovy`；术语统一见 `tools/i18n/GLOSSARY.md`。
- 代码要比较、保存或写出的值（下拉框选项、标签页、测量值名、CSV 列名）保持英文，只翻显示：下拉框用 `StringConverter`（Map 强制转换，不要用匿名内部类），标签页用 `userData`。
- 改完跑 `python tools/check_i18n.py`（脚本仓库），必须全部 PASS。
- 扩展自己的窗口（Workflow、InstanSeg、结果图层、菜单、`tools/panel_hooks/` 注入的按钮）用 `qupath.ext.spatialtoolkit.Lang.t(...)`，中文在 `Lang.ZH`。
- 语言保存在 Java Preferences `qupath/spatial-toolkit` → `language`（`en` / `zh`），未设置时跟随系统语言。

## 安装

一键安装（等你关掉 QuPath → 把其他版本移到 `extension-backups\` → 运行 install.py → 核对 → 重启 QuPath）：

```powershell
powershell -ExecutionPolicy Bypass -File tools\install.ps1
```

只复制 jar：

```bash
python tools/install.py
```

**装之前必须先关掉 QuPath。** 脚本会检查并拒绝。Windows 允许覆盖正在使用的 jar，
但 QuPath 已经读过它的目录结构，覆盖之后会按旧偏移去读新文件，每个面板都报

```
ZipException: ZipFile invalid LOC header (bad signature)
```

看起来像构建坏了，其实磁盘上的 jar 完全正常，只是运行中的 QuPath 状态错乱，
关掉重开即可。

装好后重启 QuPath，菜单 `Extensions` → `Spatial Toolkit` → `Open workflow` 打开统一流程窗口；各工具菜单会选择相应步骤。

## 面板从脚本移植

`tools/port_panel.py` 把独立脚本转成扩展里的面板类，改的只有三处：脚本级裸赋值变成静态字段、脚本主体变成 `show(QuPathGUI)`、`getQuPath()` 换成传入的 gui。类定义原样搬运。

```bash
python tools/port_panel.py <源脚本.groovy> <面板类名> <输出.groovy>
```

脚本版修了 bug 之后重跑一次即可，不需要手动同步。

## 面板为什么各占一个包

脚本原本各自独立，所以有几个辅助类在多个脚本里各有一份：`Pheno`、`PhenotypeSelector`、`SpatialGrid`。这些拷贝曾经看着差别很大（Spatial Figures 的 `Pheno` 只有 63 行，另外两处 75 行），一度以为是各自演化过。

逐个比对之后结论相反：**行为一直是一样的**。差的是注释、换行，外加 Spatial Figures 抄的时候漏掉的两个纯外观调用（删除按钮的字号、新增行的对齐）。已经在脚本那边统一，三份现在逐字节相同，`SpatialGrid` 只有 NN 和 Spatial Figures 需要。

每个面板仍旧各占一个子包，重复照旧——移植脚本是把类原样搬进面板所在的包的。既然三份已经一致，改成共用一个包是可以做的，但那要动 `port_panel.py`，另算一件事。

## 改代码改哪边

`空间距离可视化QuPath/` 里的脚本是**源头**，改那边，然后重跑移植脚本。不要直接改 `src/main/groovy/` 下生成的面板，下次移植会被覆盖。

0.1.2 起，扩展专有的统一窗口 presenter、生命周期与任务状态适配由 `tools/port_panel.py` 注入；保存结果图层的按钮在 `tools/panel_hooks/`。这些功能依赖扩展类，不注入独立脚本。修改后运行 `python tools/sync_panels.py`，再用 `--check` 检查六个面板没有 drift（0.2.0 起含 Phenotype viewer）。InstanSeg 是原生扩展面板，直接维护。

`WorkflowWindow.groovy` 管理四步导航与当前图像，切换时调用面板清理并重建；`SavedSpatialLayers.groovy` 把结果写为 ImageData 字符串属性并恢复 overlay，不向对象树加入结果对象。更改这两者后先在 QuPath FX 线程执行 `tools/viewer_layer_smoke.groovy` 提供的 `runViewerLayerChecks(gui, candidateClassLoader, outputFolder)`，使用真实 QuPathViewerPlus 和合成图像检查完整保存路径，输出 nearest-snapshot.json。候选 classloader 的 parent 使用 QuPathGUI 的 core classloader，避免误加载已安装旧扩展。再以 outputFolder 为参数运行 `tools/workflow_smoke.groovy`，检查实际快照的 QuPath PathIO 保存/读取、绘制、透明度、Z 层面及显示/删除行为。`tools/release_smoke.groovy` 保留已有 Scope 回归检查。使用 QuPath 0.7.0 的 `app/*` 和本次 JAR 作为 classpath。不要用 Expando 人工定义的 zPosition/tPosition 代替真实查看器 API。

GUI 验证使用独立文件名的候选 JAR；不要重建、覆盖已被运行中 classloader 打开的 JAR，即使尚未安装到 extensions。

脚本那边的 `tools/lint_closures.py` 继续照跑。


## 分割为什么有两条路

**InstanSeg（默认）** —— 不需要 Python。QuPath 0.7 内核自带 DJL PyTorch 引擎，InstanSeg 的模型是 TorchScript 且后处理在图里，所以全程跑在 Java。`fluorescence_nuclei_and_cells` 一次输出细胞核和细胞两层，Phenotype Caller 的四个区室因此直接可用。

**Cellpose（保留）** —— 需要 Python，但模型生态更大，自己训练的模型只能走这条。

两者边界判定不同，**同一批数据不要混用两个引擎**。

### 「不需要 Python」不等于「零下载」

首次运行会下载两样东西，之后都走缓存：

- InstanSeg 模型，约 15 MB
- DJL 的 PyTorch 原生库（CPU 版约 200 MB；GPU 版大得多）

QuPath 启动时把 `ai.djl.offline` 设成 `true`，DJL 因此不会自己下载 PyTorch。0.5.7 起 `DjlSupport.ensureEngine(true)` 在这一次调用里临时放开离线模式，做法与 QuPath 的 `DjlTools.getEngine(name, true)` 相同，结束后恢复原值；InstanSeg 面板在电脑上找不到 PyTorch 原生库时先弹窗询问再调用它。`ensureEngine()` 只记住成功的结果，失败下次重试，所以通过 DJL 菜单下载后不用重启 QuPath（[#2](https://github.com/siyuvision/qupath-extension-spatial-toolkit/issues/2)）。

模型放在 `QuPath/v0.7/instanseg/downloaded/`，和官方 InstanSeg 扩展同一位置，装过的直接复用。

### InstanSeg 是内置进 jar 的

见 `libs/README.md`。构建时只取推理内核，重定位到 `qupath.ext.spatialtoolkit.shaded.instanseg`，所以学员另外装了官方 InstanSeg 扩展也不会冲突。

注意 `relocate` 是打包时做的，**源码里必须 import 原包名** `qupath.ext.instanseg.core.*`，写成 shaded 包名反而编译不过。

### 使用已有分割回归

运行 `tools/existing_segmentation_smoke.groovy`，classpath 同上（QuPath 0.7.0 的 `app/*` 和本次 JAR）。检查 CellViT++ 格式（顶层数组、每类一个 MultiPolygon 标注、带洞多边形、点要素）和 QuPath 导出的 detection / cell 的读取与拆分。

CellViT++ 的 GeoJSON 结构见其源码 `cellvit/config/templates.py` 与 `inference_disk.py` 的 `_convert_json_geojson`：`objectType` 固定为 `annotation`，每种细胞类型一个 Feature，没有测量值。

### 阈值规则回归

在仓库根目录运行 `tools/threshold_rule_smoke.groovy`，classpath 同上。规则是「大于或等于阈值算阳性，没有测量值不算」，与 QuPath 的单测量值分类器一致。表型判定用 `Gate.isPositive`，表型查看器用 `AxisMath.isPositive`，两份要保持相同。

不要直接写 `v > t`：Groovy 用 `compareTo` 比较 double，NaN 比任何数都大，没有测量值的细胞会被算成阳性（0.5.8 及以前的群体统计就是这样错的）。

### 无核细胞过滤回归

运行 `tools/nucleus_filter_smoke.groovy`，classpath 同上。荧光模型的后处理 `resolve_cell_and_nucleus_boundaries` 默认 `allow_unnucleated_cells=True`，会留下没有配到细胞核的细胞；面板在分割后用 `NucleusFilter` 去掉它们。所有对象都没有细胞核时（只有细胞核的模型）不过滤，否则会删光。

### InstanSeg 推理设备回归

运行 `tools/instanseg_device_smoke.groovy`，classpath 放入 QuPath 0.7.0 的 `app/*` 和本次构建的 JAR。脚本在无原生 PyTorch 的情况下检查 MPS、CUDA 和 CPU 的探测分支。Apple Silicon 实测步骤见 [验证记录](RELEASE_VALIDATION.md#apple-silicon-真机待验证)。

### Windows 上 PyTorch 引擎加载不了

症状：推理设备里只有 CPU，点 Segment 报 `Failed to load PyTorch native library` 或
`Can't find dependent libraries`。

原因不是缺文件。DJL 用绝对路径加载 `torch_cuda.dll`，但这个 dll 要从同目录再引入
三十来个兄弟 dll，而 Windows 不会去那个目录找，除非它在 DLL 搜索路径上。

`DjlSupport` 用 JNA 调 `SetDllDirectory` 把该目录加进本进程，**且只在引擎自己加载
失败时才动**，本来就正常的机器不受影响。

两点是实测出来的，别改：

- 目录必须**整个会话都留在搜索路径上**。PyTorch 惰性加载 cuDNN，第一次卷积才去找
  `cudnn_graph64_9.dll`；引擎起来后就恢复搜索路径的话，会变成"能启动、推理到一半死"。
- 不要换成 `SetDefaultDllDirectories` + `AddDllDirectory`。看着更现代，实际会让 CUDA
  消失——限制搜索顺序连驱动自己的 `nvcuda.dll` 也找不到了，`getGpuCount()` 变 0。

实在起不来时，QuPath 菜单 `Extensions` > `Deep Java Library` 里点 Check / Download。

### 面板不要用匿名内部类

Groovy 把静态方法里的匿名内部类编译成需要外围实例的形式，而静态方法没有实例，运行时
抛 `ClassCastException: class java.lang.Class cannot be cast to ...`。编译期完全看不出来。

新面板一律用 `new Thread(closure as Runnable)`，不要 `new Task<T>() { ... }`。
