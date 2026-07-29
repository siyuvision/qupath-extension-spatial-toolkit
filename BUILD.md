# 构建与安装

## 构建

```bash
./gradlew shadowJar
```

产物：`build/libs/qupath-extension-spatial-toolkit-<版本>-all.jar`

## 安装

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

装好后重启 QuPath，菜单 `Extensions` → `Spatial Toolkit` 下出现各个面板。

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

脚本那边的 `tools/lint_closures.py` 继续照跑。


## 分割为什么有两条路

**InstanSeg（默认）** —— 不需要 Python。QuPath 0.7 内核自带 DJL PyTorch 引擎，InstanSeg 的模型是 TorchScript 且后处理在图里，所以全程跑在 Java。`fluorescence_nuclei_and_cells` 一次输出细胞核和细胞两层，Phenotype Caller 的四个区室因此直接可用。

**Cellpose（保留）** —— 需要 Python，但模型生态更大，自己训练的模型只能走这条。

两者边界判定不同，**同一批数据不要混用两个引擎**。

### 「不需要 Python」不等于「零下载」

首次运行会下载两样东西，之后都走缓存：

- InstanSeg 模型，约 15 MB
- DJL 的 PyTorch 原生库（CPU 版约 200 MB；GPU 版大得多）

模型放在 `QuPath/v0.7/instanseg/downloaded/`，和官方 InstanSeg 扩展同一位置，装过的直接复用。

### InstanSeg 是内置进 jar 的

见 `libs/README.md`。构建时只取推理内核，重定位到 `qupath.ext.spatialtoolkit.shaded.instanseg`，所以学员另外装了官方 InstanSeg 扩展也不会冲突。

注意 `relocate` 是打包时做的，**源码里必须 import 原包名** `qupath.ext.instanseg.core.*`，写成 shaded 包名反而编译不过。

### Windows 上 PyTorch 引擎加载不了

症状：Use GPU 是灰的，点 Segment 报 `Failed to load PyTorch native library` 或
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
