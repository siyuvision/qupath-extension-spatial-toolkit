# QuPath Spatial Toolkit

English | [简体中文](README.zh-CN.md)

A QuPath 0.7 extension for spatial analysis of multiplex immunofluorescence (mIF) images. One workflow window takes you from raw channels to classified cells, flow-style gating, spatial statistics and publication figures.

**No Python needed by default.** Cell segmentation runs InstanSeg inside QuPath. Only the optional Cellpose route and the scimap clustering page use Python, and both find the environment for you.

![The workflow window with the Phenotype caller open](docs/workflow-window.png)

## What it does

| Step | Tool | What you get |
|---|---|---|
| 1. Segmentation | **InstanSeg** | Nuclei and cell outlines with intensity measurements, on a selected region or the whole image. Cells without a nucleus are left out unless you choose to keep them. Runs on CPU, NVIDIA CUDA, or Apple MPS |
| | **Cellpose** (optional) | Run your own Cellpose model. Your Python environments are found and checked for you |
| | **Existing segmentation** | Use outlines made elsewhere (CellViT, StarDist, a script): a GeoJSON file, annotations or detections on the image. Annotations are split into one cell per outline after you confirm, classes are kept, and intensities are measured |
| 2. Phenotyping | **Phenotype caller** | One threshold per marker, set on a live histogram (drag the line, positive cells are outlined on the image). Compound classes such as `CD8: PD1`. Save and load threshold sets, apply them to other images in the project. Keeps classes from a QuPath object classifier (`Tumor: CD8`) |
| | **Phenotype viewer** | Flow-cytometry style scatter of two markers (or UMAP) with the thresholds and quadrant counts. Look at all cells, a marker population (`CD8+`), a class (`Tumor+`) or a saved gate. Draw nested gates; gated cells are written as measurements QuPath counts and exports |
| 3. Spatial analysis | **Nearest neighbour explorer** | Nearest-neighbour links between two phenotypes, distance CSV, distances written back as measurements |
| | **Infiltration analyzer** | Concentric bands inside and outside a tumour outline, cell counts and density by distance to the boundary |
| 4. Figures | **Spatial figures** | Cell table export, distance distributions, phenotype proportions; optional scimap suite (heatmap, spatial map, UMAP, interaction matrix) |

Results stay on the image: classes, measurements and saved result layers (nearest-neighbour plots, infiltration bands) are kept with the QuPath image data.

## Install

1. Download `qupath-extension-spatial-toolkit-<version>.jar` from [Releases](https://github.com/siyuvision/qupath-extension-spatial-toolkit/releases).
2. Quit QuPath. If you have an older version, move its jar out of the extensions folder first.
3. Copy the jar into the QuPath extensions folder:
   - Windows: `C:\Users\<you>\QuPath\v0.7\extensions\`
   - macOS / Linux: `~/QuPath/v0.7/extensions/`
4. Start QuPath and open `Extensions` → `Spatial Toolkit` → `Open workflow`. `About Spatial Toolkit` shows the installed version.

Requires **QuPath 0.7.0**.

The first segmentation downloads the InstanSeg model (about 15 MB). If the PyTorch runtime is not on the computer yet, it asks before downloading it (about 200 MB on CPU, more with CUDA). Each download happens once.

On an Apple Silicon Mac, run the native Apple Silicon build of QuPath and choose **Apple MPS** under **Inference device** in the InstanSeg panel. The option appears when QuPath's PyTorch runtime can allocate and read a tensor on MPS. Try a small region first. You can select **CPU** to retry if a model or tile fails on MPS.

## Quick start

1. Open a multiplex fluorescence image and open the workflow window.
2. **InstanSeg**: pick DAPI plus one cytoplasm marker, draw a small annotation, `Segment selected region` to try it, then run the whole image.
3. **Phenotype caller**: `Otsu for all markers`, adjust each threshold on the histogram, `Apply classifications`.
4. **Phenotype viewer**: check the thresholds on scatter plots and gate populations if needed.
5. **Nearest neighbour** or **Infiltration**, then **Spatial figures**. Save result layers and press Ctrl+S to keep them with the image.

## Language

English and Chinese. The interface follows the system language until you pick one under `Language / 语言` in the workflow window. Measurement names, class names and CSV columns are always English, so the data is the same in either language.

## Build from source

JDK 17 or newer:

```bash
./gradlew shadowJar
```

The jar is written to `build/libs/`.

## Contact

Questions, problems or custom analysis:

- WeChat: `image_analysis_4u`
- Email: service@siyuvisionbbs.com

The same details are under `Contact…` in the workflow window.

## License

[GNU General Public License v3.0](LICENSE) or any later version, the same as QuPath. The bundled InstanSeg inference core (`libs/`) is from the QuPath InstanSeg extension, Apache License 2.0.
