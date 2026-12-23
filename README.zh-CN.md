# QuPath 空间分析工具集

[English](README.md) | 简体中文

QuPath 0.7 扩展，用于多重免疫荧光（mIF）图像的空间分析。一个流程窗口走完从原始通道到细胞分类、类流式圈门、空间统计和出图的全过程。

**默认不需要 Python。** 细胞分割用 QuPath 内运行的 InstanSeg。只有可选的 Cellpose 分割和 scimap 聚类页要用 Python，两者都会自动帮你找环境。

![流程窗口，打开的是表型判定](docs/workflow-window.png)

## 功能

| 步骤 | 工具 | 得到什么 |
|---|---|---|
| 1. 细胞分割 | **InstanSeg** | 细胞核和细胞轮廓，附带强度测量；默认只保留有细胞核的细胞；可只跑选中区域或整张图，支持 CPU、NVIDIA CUDA 或 Apple MPS |
| | **Cellpose**（可选） | 跑自己训练的 Cellpose 模型，自动扫描并检查本机的 Python 环境 |
| | **使用已有分割** | 用别处分割好的轮廓（CellViT、StarDist、脚本）：GeoJSON 文件、图上的标注或 detection。标注经确认后每个轮廓拆成一个细胞，保留原分类并测量强度 |
| 2. 表型 | **表型判定** | 每个 marker 一个阈值，在实时直方图上拖动设定，阳性细胞在原图上描边；生成 `CD8: PD1` 这样的复合分类；阈值可保存、载入，并套用到项目里的其他图像；保留 QuPath 对象分类器的类别（`Tumor: CD8`） |
| | **表型查看器** | 类似流式的双 marker 散点图（或 UMAP），画出阈值线和象限计数；可看全部细胞、某个 marker 阳性群（`CD8+`）、某个分类（`Tumor+`）或已保存的门；支持嵌套圈门，门内细胞写成测量值，QuPath 能直接计数和导出 |
| 3. 空间分析 | **最近邻分析** | 两种表型之间的最近邻连线、距离 CSV，距离可写回为测量值 |
| | **浸润分析** | 在肿瘤轮廓内外生成同心环带，按到边界的距离统计细胞数和密度 |
| 4. 作图 | **空间作图** | 导出细胞表、距离分布、表型比例；可选 scimap 套图（热图、空间分布图、UMAP、相互作用矩阵） |

结果都留在图像上：分类、测量值和保存的结果图层（最近邻连线图、浸润环带）随 QuPath 图像数据一起保存。

## 安装

1. 从 [Releases](https://github.com/siyuvision/qupath-extension-spatial-toolkit/releases) 下载 `qupath-extension-spatial-toolkit-<版本>.jar`。
2. 完全退出 QuPath。升级时先把旧版 jar 移出 extensions 目录，不能同时保留两个版本。
3. 把 jar 复制到 QuPath 的扩展目录：
   - Windows：`C:\Users\<你的用户名>\QuPath\v0.7\extensions\`
   - macOS / Linux：`~/QuPath/v0.7/extensions/`
4. 重启 QuPath，菜单 `Extensions` → `Spatial Toolkit` → `Open workflow`。`About Spatial Toolkit` 可核对版本号。

需要 **QuPath 0.7.0**。

第一次分割会联网下载 InstanSeg 模型（约 15 MB）。电脑上还没有 PyTorch 运行库时，会先询问再下载（CPU 版约 200 MB，CUDA 版更大）。都只下载一次。

Apple 芯片 Mac 请运行 Apple Silicon 版 QuPath。进入 InstanSeg 面板，等 PyTorch 检测通过后，在 **推理设备** 中选 **Apple MPS**。建议先圈一小块区域试跑。若模型或分块运行失败，可手动选 **CPU** 重试。

## 快速上手

1. 打开一张多重荧光图像，打开流程窗口。
2. **InstanSeg**：选 DAPI 和一个胞质 marker，先画一个小标注点 `Segment selected region` 试跑，再跑整张图。
3. **表型判定**：`Otsu for all markers`，在直方图上逐个微调阈值，点 `Apply classifications`。
4. **表型查看器**：用散点图核对阈值，需要时圈门。
5. **最近邻**或**浸润分析**，然后**空间作图**。保存结果图层后按 Ctrl+S，结果随图像保存。

## 界面语言

中文和英文。默认跟随系统语言，可在流程窗口左下角 `Language / 语言` 切换。测量值名、分类名和 CSV 列名始终是英文，两种语言得到的数据完全相同。

## 从源码构建

需要 JDK 17 或更高版本：

```bash
./gradlew shadowJar
```

产物在 `build/libs/`。

## 联系方式

使用问题、报错或定制分析：

- 微信：`image_analysis_4u`
- 邮箱：service@siyuvisionbbs.com

流程窗口里的 `Contact…`（联系方式…）也能看到。

## 许可证

[GNU 通用公共许可证 v3.0](LICENSE) 或更高版本，与 QuPath 相同。内置的 InstanSeg 推理内核（`libs/`）来自 QuPath InstanSeg 扩展，Apache License 2.0。
