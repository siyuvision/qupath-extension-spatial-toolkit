package qupath.ext.spatialtoolkit

/**
 * Language of the extension's own windows: the workflow window, InstanSeg,
 * saved result layers and the extension menu. Same preference and rules as the
 * I18n class every ported panel carries (tools/i18n/I18n.groovy in the script
 * repo), so one switch changes everything.
 */
class Lang {

    static final String NODE = 'qupath/spatial-toolkit'
    static final String KEY = 'language'

    /** 'zh' or 'en'. Not set yet: Chinese when the operating system's language is Chinese. */
    static String lang() {
        String v = null
        try {
            v = java.util.prefs.Preferences.userRoot().node(NODE).get(KEY, null)
        } catch (Throwable ignored) {
        }
        if (v == 'zh' || v == 'en')
            return v
        String sys = System.getProperty('user.language') ?: Locale.getDefault().getLanguage()
        return sys == 'zh' ? 'zh' : 'en'
    }

    static void setLang(String v) {
        def node = java.util.prefs.Preferences.userRoot().node(NODE)
        node.put(KEY, v == 'zh' ? 'zh' : 'en')
        try {
            node.flush()
        } catch (Throwable ignored) {
        }
    }

    static boolean zh() {
        return lang() == 'zh'
    }

    /** English in, current language out; missing entries fall back to English. */
    static String t(String en, Object... args) {
        String s = (zh() && ZH.get(en) != null) ? ZH.get(en) : en
        if (args == null || args.length == 0)
            return s
        return String.format(Locale.ROOT, s, args)
    }

    static final Map<String, String> ZH = [
            // workflow window
            'Spatial Toolkit — Workflow': 'Spatial Toolkit — 分析流程',
            'InstanSeg': 'InstanSeg',
            'Self-hosted / Cellpose': '自备环境 / Cellpose',
            'Phenotype caller': '表型判定',
            'Phenotype viewer': '表型查看器',
            'Nearest neighbour explorer': '最近邻分析',
            'Infiltration analyzer': '浸润分析',
            'Spatial figures': '空间作图',
            '1. Segmentation': '1. 细胞分割',
            '2. Phenotyping': '2. 表型',
            '3. Spatial analysis': '3. 空间分析',
            '4. Figures': '4. 作图',
            'Saved result layers…': '已保存的结果图层…',
            'Language': '语言',
            'Task running…': '任务运行中…',
            'Segment cells → apply classifications → choose either spatial analysis.\nSave result layers before switching tools. Panels reload current image data on entry.':
                    '分割细胞 → 应用分类 → 选择一种空间分析。\n切换工具前先保存结果图层。每次进入面板都会重新读取当前图像数据。',
            'Image changed. Select a workflow step for this image.': '图像已切换。请为这张图选择一个流程步骤。',
            'Next: Phenotype caller →': '下一步：表型判定 →',
            'Next: Phenotype viewer →': '下一步：表型查看器 →',
            'Next: Nearest neighbour →': '下一步：最近邻 →',
            'Next: Infiltration →': '下一步：浸润 →',
            'Next: Spatial figures →': '下一步：空间作图 →',
            '← Segmentation': '← 细胞分割',
            '← Phenotype caller': '← 表型判定',
            '← Nearest neighbour': '← 最近邻',
            '← Infiltration': '← 浸润',
            'Infiltration ↔': '浸润 ↔',
            'Nearest neighbour ↔': '最近邻 ↔',
            'Opening %s…': '正在打开%s…',
            'Could not open %s: %s': '无法打开%s：%s',
            'This tool could not open. Check its message and select another workflow step.':
                    '这个工具没能打开。请查看它的提示，或选择其他步骤。',
            'Wait for the current task to finish or stop it before closing.': '请等待当前任务完成或先停止它，再关闭窗口。',
            'Wait for the current task to finish or stop it before switching language.': '请等待当前任务完成或先停止它，再切换语言。',

            // extension menu
            'Version: %s\nRequires QuPath 0.7.0. See the release package for build details.':
                    '版本：%s\n需要 QuPath 0.7.0。构建信息见发布包。',
            'development': '开发版',
            'Language set to English.': '已切换为英文（English）。',
            'Language set to Chinese.': '已切换为中文。',

            // contact window (workflow window button and extension menu)
            'Contact…': '联系方式…',
            'Contact': '联系方式',
            'Questions, problems or custom analysis: get in touch.': '使用问题、报错或定制分析，欢迎联系。',
            'WeChat': '微信',
            'Email': '邮箱',
            'Copy': '复制',
            'Copied': '已复制',
            'Close': '关闭',

            // saved result layers and the buttons injected into the spatial panels
            'Could not restore result layers: %s': '无法恢复结果图层：%s',
            'Saved result layer. Use File → Save (Ctrl+S) to persist image data. Manage visibility in Saved result layers.':
                    '已保存结果图层。用 File → Save（Ctrl+S）保存图像数据后才会保留。可在"已保存的结果图层"里管理显示。',
            'Compute a non-empty nearest-neighbour result first.': '请先计算出非空的最近邻结果。',
            'Compute infiltration bands first.': '请先计算浸润环带。',
            'Open an image first.': '请先打开图像。',
            'Saved layers for this image. Ctrl+S saves visibility and opacity with image data.':
                    '这张图已保存的结果图层。按 Ctrl+S 会把显示状态和透明度随图像数据一起保存。',
            'No saved result layers. Save a result from either spatial analysis tool.':
                    '还没有保存的结果图层。可在任一空间分析工具里保存。',
            'Delete': '删除',
            'Opacity': '透明度',
            'Saved result layers': '已保存的结果图层',
            'Save result layer': '保存结果图层',
            'Show live preview': '显示实时预览',
            'Compute a result for this image first.': '请先为这张图计算结果。',

            // InstanSeg
            'Segment cells (InstanSeg)': '细胞分割（InstanSeg）',
            'Fluorescence — nuclei and cells (best for multiplex)': '荧光 — 细胞核和细胞（多重荧光首选）',
            'Brightfield — nuclei (H&E / IHC)': '明场 — 细胞核（H&E / IHC）',
            'Single channel — nuclei only': '单通道 — 仅细胞核',
            'Inference device': '推理设备',
            'Measure intensities after segmenting': '分割后测量强度',
            'Nuclei only (no cell boundaries)': '仅细胞核（不生成细胞边界）',
            'Keep only cells with a nucleus': '只保留有细胞核的细胞',
            'InstanSeg outlines nuclei and cells separately, so some cells end up without a nucleus: cut above or below it, weak DAPI, or debris. Untick to keep them, and treat every sample the same way.':
                    'InstanSeg 分别勾画细胞核和细胞，所以有些细胞没有配到细胞核：切片没切到核、DAPI 太弱，或是碎片。取消勾选可保留它们；所有样本请用同一种设置。',
            '  No object has a separate nucleus outline, as with a nuclei-only model, so nothing was removed':
                    '  所有对象都没有单独的细胞核轮廓（只有细胞核的模型就是这样），没有去除任何对象',
            '  Removed %s of %s cells that have no nucleus (%s)': '  已去掉没有细胞核的细胞 %s 个，共 %s 个（%s）',
            '  %s of %s cells have no nucleus (%s) and were kept': '  有 %s 个细胞没有细胞核，共 %s 个（%s），已保留',
            'Random colour per cell (only to tell neighbours apart, not a classification)':
                    '每个细胞随机颜色（只为看清相邻细胞，不代表分类）',
            'Inference device: checking…': '推理设备：检测中…',
            'PyTorch could not verify a tensor on Apple MPS.': 'PyTorch 无法验证 Apple MPS 上的张量。',
            'Segment selected region': '分割选中区域',
            'Engine unavailable: %s': '引擎不可用：%s',
            'If CPU does not work either, open the QuPath menu Extensions > Deep Java Library and click Check / Download.':
                    'CPU 也无法使用时，去 QuPath 菜单 Extensions > Deep Java Library 点 Check / Download。',
            'Select at least one channel.': '至少选择一个通道。',
            'Step 1/4 — Checking the inference engine': 'Step 1/4 — 检查推理引擎',
            'Checking the PyTorch engine…': '检查 PyTorch 引擎…',
            'Step 2/4 — Preparing model %s': 'Step 2/4 — 准备模型 %s',
            'Checking the model…': '检查模型…',
            '  Model ready (%s s)': '  模型就绪（%s s）',
            'The model is still invalid after downloading. Check the network or disk space.':
                    '模型下载后仍然无效，请检查网络或磁盘空间。',
            'Step 3/4 — Segmenting (%s, %s region(s))': 'Step 3/4 — 分割（%s，%s 个区域）',
            'Segmenting; progress is shown in QuPath\'s progress window…': '分割中，进度见 QuPath 的进度窗口…',
            'Nothing detected': '没有检出任何对象',
            'Detected %s, but some tiles failed': '检出 %s 个，但有分块失败',
            'Step 4/4 — Finished, with problems': 'Step 4/4 — 结束，但不正常',
            '  %s tiles, %s failed, %s objects detected': '  分块 %s 个，其中 %s 个失败，检出 %s 个对象',
            '  See the QuPath log for the tile errors. Try reducing the tile size from %s.':
                    '  请在 QuPath 日志中查看分块错误，可尝试把分块大小从 %s 调小。',
            '  To retry on the CPU, select CPU in the inference device menu.':
                    '  如需用 CPU 重试，请在推理设备菜单中选择 CPU。',
            '  The model ran but found nothing; usually the channels or the model are wrong:':
                    '  模型跑完了但什么都没找到，通常是通道选错或模型不对：',
            '    · multiplex fluorescence needs the Fluorescence model, with the nuclear channel selected':
                    '    · 多重荧光要选荧光模型，并且必须选上细胞核那个通道',
            '    · brightfield H&E / IHC needs the Brightfield model': '    · 明场 H&E / IHC 要选明场模型',
            'Detected %s objects in %s s': '检出 %s 个对象，用时 %s s',
            'Step 4/4 — Done': 'Step 4/4 — 完成',
            '  %s tiles, all succeeded': '  分块 %s 个，全部成功',
            '  Detected %s objects in %s s': '  检出 %s 个对象，用时 %s s',
            '  Whole image: replaced the %s existing cells (their classifications and measurements are gone)':
                    '  整图分割：已替换原有的 %s 个细胞（它们的分类和测量值随之删除）',
            'Intensities measured; the Phenotype caller can be opened next.': '已带强度测量，可以直接打开表型判定。',
            'Failed': '失败',
            'Apple MPS run failed': 'Apple MPS 运行失败',
            'InstanSeg did not complete any tiles on Apple MPS. See the QuPath log for details.':
                    'InstanSeg 未能在 Apple MPS 上完成任何分块，请查看 QuPath 日志。',
            'Error: %s': '错误：%s',
            'The PyTorch native library failed to load. Open the QuPath menu Extensions > Deep Java Library and click Check / Download.':
                    'PyTorch 原生库加载失败。去 QuPath 菜单 Extensions > Deep Java Library 点 Check / Download。',
            'If GPU memory runs out, reduce the tile size or choose CPU as the inference device.':
                    '显存不足时可以调小分块大小，或将推理设备切换为 CPU。',
            'Model': '模型',
            'Channels': '通道',
            'Tile size': '分块大小',
            'Threads': '线程数',
            'Log': '日志',
            'Brightfield image: the Brightfield model was selected. Segments the selected annotations, or the whole image when none is selected.':
                    '明场图像，已自动选择明场模型。选中标注后分割；未选中则处理整张图。',
            'Segments the selected annotations, or the whole image when none is selected.':
                    '选中标注后分割；未选中则处理整张图。',

            // Use existing segmentation
            'Existing segmentation':
                    '使用已有分割',
            'Use existing segmentation':
                    '使用已有分割',
            'Use cells segmented elsewhere as the cells for the rest of the workflow. The next steps read detections, so outlines that are annotations are converted.':
                    '把在别处分割好的细胞用作后续流程的细胞。后续步骤读取的是 detection，所以标注（annotation）形式的轮廓会先转换。',
            'GeoJSON file':
                    'GeoJSON 文件',
            'Path to a .geojson file':
                    '.geojson 文件路径',
            'Choose…':
                    '选择…',
            'Choose a GeoJSON file':
                    '选择 GeoJSON 文件',
            'Outlines exported by CellViT, StarDist, QuPath or a script. Annotations in the file are split into one cell per outline after you confirm. For CellViT, use the *_cells.geojson file written with --geojson.':
                    'CellViT、StarDist、QuPath 或脚本导出的轮廓。文件里的标注经你确认后，每个轮廓拆成一个细胞。CellViT 请用加 --geojson 参数输出的 *_cells.geojson。',
            'Annotations on the image':
                    '图上已有的标注',
            'No annotations with an outline on this image.':
                    '这张图上没有带轮廓的标注。',
            'Unclassified':
                    '未分类',
            '%s — %s outlines':
                    '%s — %s 个轮廓',
            'Refresh list':
                    '刷新列表',
            'Ticked by default: annotations made of many outlines, such as an imported CellViT result. A single region, such as a tumour outline, is left unticked.':
                    '默认勾选由许多轮廓组成的标注，例如导入的 CellViT 结果；单个区域（如肿瘤轮廓）不勾选。',
            'Detections already on the image':
                    '图上已有的 detection',
            'No detections on this image.':
                    '这张图上没有 detection。',
            '%s detections on this image: %s with a nucleus, %s already carry measurements.':
                    '这张图上有 %s 个 detection：%s 个带细胞核，%s 个已有测量值。',
            'For cells that are already detections, for example from a script. They are kept as they are and only measured (or grown into cells).':
                    '用于已经是 detection 的细胞，例如脚本生成的。保持原样，只测量强度（或扩成细胞）。',
            'Remove the detections already on the image':
                    '移除图上原有的 detection',
            'Remove the annotations once converted':
                    '转换后移除这些标注',
            'The outlines are nuclei: grow them into cells by':
                    '轮廓是细胞核：向外扩成细胞，距离',
            'px (1 px = %s µm)':
                    'px（1 px = %s µm）',
            'px':
                    'px',
            'Measure intensities':
                    '测量强度',
            'Use as cells':
                    '用作细胞',
            'Choose a GeoJSON file first.':
                    '请先选择 GeoJSON 文件。',
            'Tick at least one annotation.':
                    '请至少勾选一个标注。',
            'There are no detections on this image.':
                    '这张图上没有 detection。',
            '%s annotation(s) hold %s outlines (%s).\n\nThe next steps only read detections, so each outline will become one cell detection and keep its class. Convert them?':
                    '%s 个标注共有 %s 个轮廓（%s）。\n\n后续步骤只读取 detection，所以每个轮廓会转成一个细胞 detection，并保留原来的分类。要转换吗？',
            'Reading %s…':
                    '正在读取 %s…',
            'Reading the file…':
                    '正在读取文件…',
            '  %s objects: %s annotation(s) with %s outlines, %s detection(s) with %s outlines':
                    '  %s 个对象：%s 个标注共 %s 个轮廓，%s 个 detection 共 %s 个轮廓',
            '  %s point object(s) skipped: a point has no outline. CellViT writes outlines to *_cells.geojson and points to *_cell_detection.geojson.':
                    '  跳过 %s 个点对象：点没有轮廓。CellViT 的轮廓在 *_cells.geojson，点在 *_cell_detection.geojson。',
            'The file holds no outlines that can become cells.':
                    '文件里没有可以转成细胞的轮廓。',
            'Cancelled; nothing was changed.':
                    '已取消，没有做任何改动。',
            '  %s cell outlines':
                    '  %s 个细胞轮廓',
            'None of the outlines falls on this image (%s x %s px). Was the file made for another image, or at another resolution?':
                    '没有一个轮廓落在这张图上（%s x %s px）。文件是不是另一张图的，或者是在别的分辨率下导出的？',
            '  ! %s outlines lie outside the image; check that the file belongs to this image.':
                    '  ! 有 %s 个轮廓在图像范围外，请确认文件属于这张图。',
            'Growing nuclei into cells…':
                    '正在把细胞核扩成细胞…',
            '  Grew %s nuclei into cells by %s px':
                    '  已把 %s 个细胞核向外扩 %s px 成细胞',
            'Measuring intensities…':
                    '正在测量强度…',
            '  tile %s/%s, %s cells':
                    '  分块 %s/%s，%s 个细胞',
            '  Measured whole-cell intensities in %s s; %s of %s cells carry measurements':
                    '  已测整个细胞的强度，用时 %s s；%s / %s 个细胞有测量值',
            '  Measured nucleus, cytoplasm, membrane and cell intensities in %s s; %s of %s cells carry measurements':
                    '  已测细胞核、细胞质、细胞膜和整个细胞的强度，用时 %s s；%s / %s 个细胞有测量值',
            'Adding the cells to the image…':
                    '正在把细胞加到图上…',
            '%s cells ready':
                    '%s 个细胞已就绪',
            'Done: %s cells on the image.':
                    '完成：图上共有 %s 个细胞。',
            '  Classes: %s':
                    '  分类：%s',
            'Next: the Phenotype caller for marker thresholds, or straight to Nearest neighbour and Infiltration, which can use the classes above. Keep other classes in the Phenotype caller keeps them.':
                    '下一步：用表型判定设 marker 阈值，或直接进最近邻、浸润分析，它们可以直接用上面的分类。表型判定里勾选「保留其他分类」可保留这些分类。',
            'Intensities not measured. The Phenotype caller needs them; run this again on the detections with Measure intensities ticked.':
                    '未测强度。表型判定需要强度：选「图上已有的 detection」并勾选「测量强度」再运行一次。',
            'Intensities not measured. The Phenotype caller needs them; Use existing segmentation can add them.':
                    '未测强度。表型判定需要强度，可用「使用已有分割」补上。',

            // PyTorch engine (DjlSupport)
            'PyTorch has not been downloaded yet. The first segmentation offers to download it, or use the QuPath menu Extensions > Deep Java Library > Check / Download.':
                    '还没有下载 PyTorch。第一次分割时会询问是否下载，也可以去 QuPath 菜单 Extensions > Deep Java Library 点 Check / Download。',
            'InstanSeg needs the PyTorch engine, which has not been downloaded yet.\n\nDownload it now? About 200 MB on CPU, more with NVIDIA CUDA. This happens once.':
                    'InstanSeg 需要 PyTorch 引擎，目前还没有下载。\n\n现在下载吗？CPU 版约 200 MB，NVIDIA CUDA 版更大，只需下载一次。',
            'PyTorch was not downloaded. Click the button again to download it, or use the QuPath menu Extensions > Deep Java Library > Check / Download.':
                    '没有下载 PyTorch。再点一次分割按钮可以下载，也可以去 QuPath 菜单 Extensions > Deep Java Library 点 Check / Download。',
            '  Downloading PyTorch; this can take several minutes…': '  正在下载 PyTorch，可能需要几分钟…',
            'Downloading PyTorch…': '正在下载 PyTorch…',
            'Could not download PyTorch: %s': 'PyTorch 下载失败：%s',
            '  PyTorch ready (%s s)': '  PyTorch 就绪（%s s）',
            'Could not change the DLL search path: %s': '无法调整 DLL 搜索路径：%s',
            'Engine unavailable — %s': '引擎不可用 — %s',
            'PyTorch %s — available: %s': 'PyTorch %s — 可用设备：%s',
    ]
}
