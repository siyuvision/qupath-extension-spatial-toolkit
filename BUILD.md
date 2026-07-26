# 构建与安装

## 构建

```bash
./gradlew shadowJar
```

产物：`build/libs/qupath-extension-spatial-toolkit-<版本>-all.jar`

## 安装

把 jar 复制到 QuPath 的扩展目录：

```
C:\Users\<用户名>\QuPath\v0.7\extensions\
```

重启 QuPath，菜单 `Extensions` → `Spatial Toolkit` 下出现各个面板。

## 面板从脚本移植

`tools/port_panel.py` 把独立脚本转成扩展里的面板类，改的只有三处：脚本级裸赋值变成静态字段、脚本主体变成 `show(QuPathGUI)`、`getQuPath()` 换成传入的 gui。类定义原样搬运。

```bash
python tools/port_panel.py <源脚本.groovy> <面板类名> <输出.groovy>
```

脚本版修了 bug 之后重跑一次即可，不需要手动同步。

## 面板为什么各占一个包

脚本原本各自独立，所以有几个辅助类在多个脚本里各有一份：`Pheno`、`PhenotypeSelector`、`SpatialGrid`。这些拷贝**已经各自演化过**（比如 Spatial Figures 的 `Pheno` 是 63 行，另外两处是 75 行），合并会悄悄改变某个面板的行为。

所以每个面板放在自己的子包里，重复照旧。合并是另一件事，要逐个类比对之后再做。

## 改代码改哪边

`空间距离可视化QuPath/` 里的脚本是**源头**，改那边，然后重跑移植脚本。不要直接改 `src/main/groovy/` 下生成的面板，下次移植会被覆盖。

脚本那边的 `tools/lint_closures.py` 继续照跑。
