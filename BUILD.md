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
