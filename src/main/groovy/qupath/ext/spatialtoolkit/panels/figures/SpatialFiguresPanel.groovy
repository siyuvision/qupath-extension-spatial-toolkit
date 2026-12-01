package qupath.ext.spatialtoolkit.panels.figures

/**
 * Spatial Figures for QuPath
 *
 * Publication-style summary figures from classified, measured cells:
 *   - Export a cell-level table (expression + XY + classification)
 *   - Distance distribution between two phenotypes (histogram)
 *   - Phenotype proportions as 100% stacked bars (one column per annotation)
 *   - Optional scimap suite: prior-knowledge phenotype rules, Leiden, heatmap/UMAP/…
 *
 * Stands alone as a single .groovy file for the JavaFX charts. The Cluster tab
 * needs a local Python with scimap (and friends); discovery mirrors the Cellpose
 * Bridge. Without Python the first three tabs still work.
 *
 * Tested against QuPath 0.7.0.
 */

import javafx.application.Platform
import javafx.embed.swing.SwingFXUtils
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Scene
import javafx.scene.SnapshotParameters
import javafx.scene.chart.AreaChart
import javafx.scene.chart.CategoryAxis
import javafx.scene.chart.NumberAxis
import javafx.scene.chart.StackedBarChart
import javafx.scene.chart.XYChart
import javafx.scene.control.Button
import javafx.scene.control.CheckBox
import javafx.scene.control.ComboBox
import javafx.scene.control.Label
import javafx.scene.control.ProgressIndicator
import javafx.scene.control.ScrollPane
import javafx.scene.control.Separator
import javafx.scene.control.Spinner
import javafx.scene.control.SpinnerValueFactory
import javafx.scene.control.Tab
import javafx.scene.control.TabPane
import javafx.scene.control.TextArea
import javafx.scene.control.TextField
import javafx.scene.control.Tooltip
import javafx.scene.image.ImageView
import javafx.scene.image.WritableImage
import javafx.scene.layout.GridPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.DirectoryChooser
import javafx.stage.FileChooser
import javafx.stage.Stage
import javafx.stage.Window
import javax.imageio.ImageIO
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.prep.PreparedGeometryFactory
import qupath.fx.dialogs.Dialogs
import qupath.lib.objects.PathObject
import qupath.lib.objects.classes.PathClassTools
import qupath.lib.objects.hierarchy.events.PathObjectSelectionListener
import static qupath.lib.gui.scripting.QPEx.getCurrentViewer
import static qupath.lib.gui.scripting.QPEx.getProject
import static qupath.lib.gui.scripting.QPEx.getProjectEntry
import static qupath.lib.gui.scripting.QPEx.getQuPath
import qupath.lib.gui.QuPathGUI


// ---------------------------------------------------------------------------
// Language: English or Chinese. One preference shared by every tool in this
// toolkit and by the extension, so switching it in one place switches all.
//
// Duplicated verbatim in each script (canonical copy: tools/i18n/I18n.groovy);
// tools/check_i18n.py fails if a copy drifts.
// ---------------------------------------------------------------------------

class I18n {

    static final String NODE = 'qupath/spatial-toolkit'
    static final String KEY = 'language'

    /**
     * 'zh' or 'en'. Not set yet: Chinese when the operating system's language
     * is Chinese. Read from user.language, which the JVM takes from the system
     * at start-up; QuPath may change the default Locale for number formatting.
     */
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
        java.util.prefs.Preferences.userRoot().node(NODE).put(KEY, v == 'zh' ? 'zh' : 'en')
    }

    static boolean zh() {
        return lang() == 'zh'
    }

    /**
     * The text to show for an English source string: its Chinese entry when the
     * language is Chinese, otherwise the English itself. A missing entry falls
     * back to English, so an untranslated string is never an error. Arguments
     * fill %s placeholders after translation; with arguments, a literal percent
     * sign must be written %%.
     */
    static String t(Map<String, String> table, String en, Object... args) {
        String s = en
        if (table != null && zh() && table.get(en) != null)
            s = table.get(en)
        if (args == null || args.length == 0)
            return s
        return String.format(Locale.ROOT, s, args)
    }
}


class Zh {
    static final Map<String, String> M = [
        'Spatial figures': '空间作图',
        // PhenotypeSelector (shared class)
        'Click a marker to cycle:  ✓ positive  →  – negative  →  blank (any)': '点击 marker 循环切换：✓ 阳性 → – 阴性 → 空白（不限）',
        'Phenotype %s': '表型 %s',
        '+  Add phenotype': '+  添加表型',
        '(nothing selected)': '（未选择）',
        'Phenotype %s duplicates an earlier row and was skipped.': '表型 %s 与前面的行重复，已跳过。',
        'Phenotype %s has nothing selected.': '表型 %s 没有选择任何 marker。',
        // Python environment (ScimapEnv / ScimapFinder)
        'present': '已安装',
        'not runnable': '无法运行',
        'could not query packages': '无法查询已安装的包',
        'scimap not installed': '未安装 scimap',
        'probe timed out': '检测超时',
        'No Python with scimap was found by the automatic scan.\n\n': '自动扫描没有找到装有 scimap 的 Python。\n\n',
        'If scimap lives in a uv / project venv, click … and pick that environment\'s\n': '如果 scimap 装在 uv / 项目 venv 中，请点 … 并选择该环境的\n',
        'python.exe (usually …\\\\.venv\\\\Scripts\\\\python.exe), or the .venv folder itself.\n\n': 'python.exe（通常是 …\\\\.venv\\\\Scripts\\\\python.exe），或直接选择 .venv 文件夹。\n\n',
        'Install with uv (preferred for uv venvs) or pip:\n': '用 uv（uv venv 推荐）或 pip 安装：\n',
        '  # or:  python -m pip install …\n\n': '  # 或：python -m pip install …\n\n',
        'Most promising interpreter so far:\n  %s\n\n': '目前最合适的解释器：\n  %s\n\n',
        'Distance and Proportion tabs do not need Python.': '“距离”和“比例”标签页不需要 Python。',
        // Entry checks
        'Open an image before running this script.': '请先打开一张图像再运行此脚本。',
        'This image has no pixel size in microns.\nSet it in the Image tab first.': '这张图像没有以微米为单位的像素尺寸。\n请先在 Image 标签页中设置。',
        'No detections found. Run cell detection first.': '没有找到检测对象。请先运行细胞检测。',
        // Scope bar
        'Scope: whole image': '范围：整张图',
        'Scope: whole image (%s cells)': '范围：整张图（%s 个细胞）',
        'Scope: %s': '范围：%s',
        'Follow selection': '跟随选择',
        'Refresh from selection': '按当前选择刷新',
        'Follow selection (above) links Data export / Distance / Proportion to annotations clicked in QuPath. Data / Distance / Proportion need no Python; Cluster needs scimap.': '勾选上方的“跟随选择”后，数据导出、距离和比例会跟随 QuPath 中点选的标注。数据、距离和比例不需要 Python；聚类需要 scimap。',
        // Tabs
        'Data': '数据',
        'Distance': '距离',
        'Proportion': '比例',
        'Cluster (scimap)': '聚类（scimap）',
        // Data tab
        'Use': '使用',
        'Marker': 'Marker',
        'Compartment': '区室',
        'Nucleus': '细胞核',
        'Cytoplasm': '细胞质',
        'Membrane': '细胞膜',
        'Cell': '细胞',
        'Whole object': '整个对象',
        '%s cells · %s markers': '%s 个细胞 · %s 个 marker',
        ' · no intensity measurements (XY + classification only)': ' · 没有强度测量值（只有 XY 和分类）',
        ' · no intensity for: %s': ' · 没有强度：%s',
        '%s detections · pixel size %s µm': '%s 个检测对象 · 像素尺寸 %s µm',
        '%s scoped detections · %s whole-image detections · pixel size %s µm': '范围内 %s 个检测对象 · 整张图 %s 个检测对象 · 像素尺寸 %s µm',
        'Select at least one marker.': '请至少选择一个 marker。',
        'Export cell table CSV': '导出细胞表 CSV',
        'Export only cells in the current Scope shown above; whole image when Scope is empty.': '只导出上方当前范围内的细胞；范围为空时导出整张图。',
        'The current Scope contains no cells.': '当前范围内没有细胞。',
        'Save cell table': '保存细胞表',
        'whole image': '整张图',
        'current annotation scope': '当前标注范围',
        'Saved %s rows from %s to %s': '已从%s导出 %s 行到 %s',
        'Load thresholds CSV…': '加载阈值 CSV…',
        'Find from project': '从项目中查找',
        'No thresholds loaded.': '未加载阈值。',
        'Thresholds: %s (%s)': '阈值：%s（%s）',
        'manual': '手动',
        'project': '项目',
        'auto': '自动',
        'Load Phenotype Caller thresholds': '加载表型判定的阈值',
        'No phenotype_thresholds.csv found.\n\nIn Phenotype Caller, set thresholds and click Apply classifications —\nit auto-saves next to the project image entry. Or use Load thresholds CSV…': '没有找到 phenotype_thresholds.csv。\n\n请在表型判定中设置阈值并点击“应用分类”，\n阈值会自动保存在项目图像条目旁边。也可以点“加载阈值 CSV…”。',
        'Loaded %s': '已加载 %s',
        'No thresholds yet — run Phenotype Caller → Apply (auto-saves), or Load CSV…': '还没有阈值：请在表型判定中点击“应用分类”（会自动保存），或加载 CSV…',
        'No intensity measurements found — export will still include XY and classification.': '没有找到强度测量值，导出仍会包含 XY 坐标和分类。',
        'Intensity measurements detected. Default compartment: %s.': '已检测到强度测量值。默认区室：%s。',
        // Distance tab
        'Source (A):': '起点（A）：',
        'Target (B):': '终点（B）：',
        'Show cumulative (ECDF)': '显示累积分布（ECDF）',
        'Distance (µm)': '距离（µm）',
        'Count': '计数',
        'Nearest-neighbour distance distribution': '最近邻距离分布',
        'Select two different phenotypes.': '请选择两个不同的表型。',
        'Source and target must differ.': '起点和终点必须不同。',
        '%s annotation(s)': '%s 个标注',
        'Computing…': '计算中…',
        'Stopped.': '已停止。',
        'Compute failed: %s': '计算失败：%s',
        'Matched A=%s, B=%s in %s. Nothing to plot.': '匹配到 A=%s，B=%s（%s），没有可绘制的数据。',
        'A=%s, B=%s, no pairs within limit.': 'A=%s，B=%s，限定距离内没有配对。',
        'Histogram': '直方图',
        'Cumulative fraction': '累积比例',
        '%s → %s · A=%s B=%s links=%s · median %.1f µm · max %.1f µm · %s': '%s → %s · A=%s B=%s 连线=%s · 中位数 %.1f µm · 最大 %.1f µm · %s',
        'Export PNG': '导出 PNG',
        'Save distance figure': '保存距离图',
        'Saved %s': '已保存 %s',
        'Export distances CSV': '导出距离 CSV',
        'Compute a distance distribution first.': '请先计算距离分布。',
        'Save distances': '保存距离',
        'Saved %s rows': '已保存 %s 行',
        'Max distance µm (0=none):': '最大距离 µm（0=不限）：',
        'Bins:': '分箱数：',
        // Proportion tab
        'Each column is one annotation from the scope bar above. Phenotypes stack to 100%; a cell matching several rows is counted in the first match only. Select multiple annotations in QuPath (Ctrl/Cmd-click) to compare them side by side.': '每一列对应上方范围栏中的一个标注。各表型堆叠为 100%；同时匹配多行的细胞只计入第一个匹配的表型。在 QuPath 中选择多个标注（Ctrl/Cmd 点击）即可并排比较。',
        'Annotation': '标注',
        '%s of cells': '细胞占比（%s）',
        'Proportion analysis': '比例分析',
        'Add at least one phenotype.': '请至少添加一个表型。',
        'Whole image': '整张图',
        'Other': '其他',
        '%s column(s) · %s cells total · phenotypes stacked to 100%%': '%s 列 · 共 %s 个细胞 · 表型堆叠为 100%%',
        ' · %s empty annotation(s)': ' · %s 个空标注',
        ' · select annotations above to compare regions': ' · 在上方选择标注以比较不同区域',
        'Save proportion figure': '保存比例图',
        'Export CSV': '导出 CSV',
        'Nothing to export yet.': '还没有可导出的内容。',
        'Save proportions': '保存比例数据',
        // Cluster tab: Python
        'Find Python / scimap': '查找 Python / scimap',
        'Pick a python.exe, or a .venv / project folder that contains one.\nUse this when scimap is in a uv venv the automatic scan misses.': '选择 python.exe，或包含它的 .venv / 项目文件夹。\nscimap 装在自动扫描找不到的 uv venv 中时用这个。',
        'Portable runtime: unzip spatial-toolkit-python into %s and it is picked up automatically. Otherwise Find Python scans conda/uv/PATH; for a project uv venv, click … and select its python.exe.': '便携运行环境：把 spatial-toolkit-python 解压到 %s，即可自动识别。否则点“查找 Python”扫描 conda/uv/PATH；如果是项目中的 uv venv，请点 … 并选择其中的 python.exe。',
        'Selected: %s': '已选择：%s',
        'Ready: %s': '就绪：%s',
        'Selected, but unusable: %s\nInstall scimap into this uv/venv with:\n  uv pip install --python "%s" scimap scanpy anndata matplotlib pandas numpy': '已选择，但无法使用：%s\n用以下命令把 scimap 装到这个 uv/venv：\n  uv pip install --python "%s" scimap scanpy anndata matplotlib pandas numpy',
        'Checking %s …': '正在检查 %s …',
        'Found %s, but it cannot run scimap: %s': '找到 %s，但无法运行 scimap：%s',
        'Scanning interpreters…': '正在扫描 Python 解释器…',
        'Select python.exe from your scimap / uv venv': '选择 scimap / uv venv 中的 python.exe',
        'Python executable': 'Python 可执行文件',
        'All files': '所有文件',
        'Or select a .venv / project folder': '或者选择 .venv / 项目文件夹',
        'That file is not a Python interpreter.\n\nPick …\\\\.venv\\\\Scripts\\\\python.exe': '这个文件不是 Python 解释器。\n\n请选择 …\\\\.venv\\\\Scripts\\\\python.exe',
        'Probing %s…': '正在检测 %s…',
        // Cluster tab: options
        'phenotype': '表型',
        'classification': '分类',
        'Only for classification mode: merge QuPath combo classes smaller than this into Other.\n0 = keep every combination.': '仅用于“分类”模式：细胞数少于此值的 QuPath 组合分类合并为 Other。\n0 = 保留所有组合。',
        'Rescale intensities with thresholds': '用阈值缩放强度',
        'Interaction matrix': '相互作用矩阵',
        'Write cluster and UMAP to measurements': '将聚类和 UMAP 写入测量值',
        '\'%s\' on every cell, plus \'%s\' / \'%s\' when UMAP is ticked. The Phenotype viewer plots these.': '在每个细胞上写入“%s”，勾选 UMAP 时另写入“%s” / “%s”。表型查看器会绘制这些测量值。',
        'Label source:': '标签来源：',
        'Min cells/class:': '每类最少细胞数：',
        'Leiden res:': 'Leiden 分辨率：',
        'Interaction radius µm:': '相互作用半径 µm：',
        'phenotype = your marker rules (recommended). classification = QuPath combo classes. leiden = unsupervised.': '表型 = 你定义的 marker 规则（推荐）。分类 = QuPath 组合分类。leiden = 无监督聚类。',
        'Cells:': '细胞：',
        'Previews': '预览',
        // Cluster tab: phenotype rules
        'Each row is one cell type. Click a marker to cycle  ✓ positive  →  – negative  →  blank (ignore). Re-gated from intensity using Phenotype Caller thresholds (Data tab). Cells matching no row become Other.': '每行是一种细胞类型。点击 marker 循环切换：✓ 阳性 → – 阴性 → 空白（忽略）。按表型判定的阈值（数据标签页）从强度重新划门。不匹配任何行的细胞归为 Other。',
        '(any cell)': '（任意细胞）',
        'Type name': '输入名称',
        'Name': '名称',
        'Select markers on the Data tab first.': '请先在“数据”标签页中选择 marker。',
        'Filled %s starter type(s). Cells matching none become Other after Run.': '已填入 %s 个初始类型。运行后不匹配任何类型的细胞归为 Other。',
        'Imported %s phenotype(s) from the image\'s classifications. Rename or tweak markers as needed.': '已从图像的分类导入 %s 个表型。可按需重命名或调整 marker。',
        'Fill starter template': '填入初始模板',
        'Import phenotypes': '导入表型',
        'Pre-fill one row per phenotype already in the image classifications.': '按图像现有分类中的每个表型预填一行。',
        '+ Add type': '+ 添加类型',
        'Export rules CSV': '导出规则 CSV',
        'Add at least one named type.': '请至少添加一个已命名的类型。',
        'Save phenotype_workflow.csv': '保存 phenotype_workflow.csv',
        'Saved %s rules': '已保存 %s 条规则',
        'Import rules CSV': '导入规则 CSV',
        'Load phenotype_workflow.csv': '加载 phenotype_workflow.csv',
        'Loaded %s rules': '已加载 %s 条规则',
        // Cluster tab: run
        'All cells': '全部细胞',
        'Selected annotation': '选中的标注',
        'Which cells scimap runs on. "Selected annotation" uses the annotation(s) selected in the viewer.': 'scimap 处理哪些细胞。“选中的标注”使用视图中选中的标注。',
        'Run scimap figures': '运行 scimap 出图',
        'Stop': '停止',
        'Open output folder': '打开输出文件夹',
        'Idle.': '空闲。',
        'Running…': '运行中…',
        'starting': '启动中',
        'Select a usable Python with scimap first.': '请先选择一个装有 scimap 且可用的 Python。',
        'Label source is phenotype, but no types are defined.\n\nClick Fill starter template or Import phenotypes, then name each row and set its markers (✓ positive / – negative).': '标签来源是“表型”，但还没有定义任何类型。\n\n请点击“填入初始模板”或“导入表型”，然后为每行命名并设置 marker（✓ 阳性 / – 阴性）。',
        'Phenotype mode needs thresholds from Phenotype Caller.\n\n1) Phenotype Caller → set gates → Apply classifications\n   (auto-saves phenotype_thresholds.csv next to the image entry)\n2) Data tab → Find from project (or reopen this panel to auto-load)\n3) Keep “Rescale intensities with thresholds” checked\n\nOr Load thresholds CSV… if you already have one.': '“表型”模式需要表型判定中的阈值。\n\n1) 表型判定 → 设置门 → 应用分类\n   （会自动把 phenotype_thresholds.csv 保存到图像条目旁边）\n2) 数据标签页 → 从项目中查找（或重新打开本面板自动加载）\n3) 保持勾选“用阈值缩放强度”\n\n如果已有阈值文件，也可以点“加载阈值 CSV…”。',
        'Phenotype mode needs “Rescale intensities with thresholds” checked,\notherwise almost every cell looks marker-positive at gate 0.5.': '“表型”模式需要勾选“用阈值缩放强度”，\n否则在门值 0.5 下几乎所有细胞都会显示为 marker 阳性。',
        'Locate scimap_run.py (ships next to this script)': '找到 scimap_run.py（与本脚本放在一起）',
        'Choose output folder for figures': '选择图表的输出文件夹',
        'No annotation selected (or it has no cells). Select one, or choose "All cells".': '没有选中标注（或标注内没有细胞）。请选择一个标注，或改选“全部细胞”。',
        'Work dir: %s': '工作目录：%s',
        'Output: %s': '输出：%s',
        'Python: %s': 'Python：%s',
        'Method: %s': '方法：%s',
        ' (%s rules)': '（%s 条规则）',
        'Exit code: %s': '退出码：%s',
        'Stopped after %s.': '运行 %s 后已停止。',
        '✓ Done in %s — figures in %s (Open output folder).': '✓ 完成，用时 %s，图表保存在 %s（打开输出文件夹）。',
        '✗ Failed (exit %s) after %s — see log below.': '✗ 失败（退出码 %s），用时 %s，请查看下方日志。',
        'Wrote \'%s\' on %s cells (ordinal 1..%s).': '已写入“%s”，共 %s 个细胞（序号 1..%s）。',
        'Wrote UMAP (\'%s\', \'%s\') on %s cells — open Phenotyping → Phenotype viewer → Plot: UMAP.': '已写入 UMAP（“%s”、“%s”），共 %s 个细胞。打开表型查看器并选择 UMAP 图即可查看。',
        'Legend: %s': '图例：%s',
        'Name phenotypes from heatmap.png / cluster_summary.csv — QuPath combo classes are often too fine-grained; rare ones are merged to Other when Min cells/class > 0.': '请根据 heatmap.png / cluster_summary.csv 为表型命名：QuPath 组合分类往往分得过细；“每类最少细胞数”大于 0 时，稀有分类会合并为 Other。',
        'WARN|write-back failed: %s': 'WARN|写回失败：%s',
        'Figures written to %s': '图表已写入 %s',
        'scimap run failed (exit %s). See the log.': 'scimap 运行失败（退出码 %s）。请查看日志。',
        'ERROR: %s': '错误：%s',
        'Stopped or errored — see log.': '已停止或出错，请查看日志。',
    ]
}


// ---------------------------------------------------------------------------
// Phenotype parsing.
//
// Duplicated verbatim in the other tools of this toolkit, so each one stays a
// single self-contained script. Keep the copies byte-identical: a fix made to
// one belongs in all of them.
// ---------------------------------------------------------------------------

class Pheno {

    /** Channel suffix QuPath inherits from the image, e.g. "CD68 (Opal 620)" -> "CD68". */
    static final java.util.regex.Pattern MARKER_SUFFIX = ~/\s*\(\s*Opal\s*\d+\s*\)\s*$/

    /** Short marker name, or null if the class is not a marker. */
    static String shortName(String name) {
        if (name == null)
            return null
        name = name.trim()
        // QuPath marks "ignored" classes with a trailing *, e.g. Ignore*, Region*
        if (name.isEmpty() || name.endsWith('*'))
            return null
        def s = name.replaceAll(MARKER_SUFFIX, '').trim()
        return s.isEmpty() ? null : s
    }

    /** Lower-case marker names for one cell, e.g. ["cd68"] from "Ignore*: Region*: CD68 (Opal 620)". */
    static Set<String> markersOf(PathObject det) {
        def pc = det.getPathClass()
        if (pc == null)
            return Collections.<String> emptySet()
        def out = new HashSet<String>()
        for (String name : PathClassTools.splitNames(pc)) {
            def s = shortName(name)
            if (s != null)
                out.add(s.toLowerCase())
        }
        return out
    }

    /** All marker short names present in the detections, sorted for display. */
    static List<String> collectMarkers(Collection<PathObject> detections) {
        def seen = new TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER)
        for (PathObject det : detections) {
            def pc = det.getPathClass()
            if (pc == null) continue
            for (String name : PathClassTools.splitNames(pc)) {
                def s = shortName(name)
                if (s != null)
                    seen.put(s, s)
            }
        }
        return new ArrayList<String>(seen.values())
    }

    /** Parse "CD8+ & PD1-" into [[marker, wantPositive], ...]; null if unusable. */
    static List parseExpression(String expr) {
        if (expr == null || expr.trim().isEmpty())
            return null
        def terms = []
        for (String raw : expr.split('&')) {
            def t = raw.trim()
            if (t.isEmpty()) continue
            boolean want = true
            if (t.endsWith('-')) {
                want = false
                t = t.substring(0, t.length() - 1).trim()
            } else if (t.endsWith('+')) {
                t = t.substring(0, t.length() - 1).trim()
            }
            if (t.isEmpty()) continue
            terms.add([t.toLowerCase(), want])
        }
        return terms.isEmpty() ? null : terms
    }

    static boolean matches(Set<String> cellMarkers, List terms) {
        for (def term : terms) {
            if (cellMarkers.contains(term[0]) != term[1])
                return false
        }
        return true
    }
}


// ---------------------------------------------------------------------------
// Phenotype selector: one row per phenotype, one tri-state checkbox per marker.
//
// Clicking a box cycles positive -> negative -> any. Rather than invent a new
// matching engine, each row renders itself back into the same expression string
// Pheno.parseExpression already understands, and the row shows that string live
// so there is never any doubt about what a given box state means.
//
// Duplicated verbatim in the other tools of this toolkit, so each one stays a
// single self-contained script. Keep the copies byte-identical: a fix made to
// one belongs in all of them.
// ---------------------------------------------------------------------------

class PhenotypeSelector {

    final javafx.scene.layout.VBox node = new javafx.scene.layout.VBox(6)

    private final List<String> markers
    private final boolean allowAdd
    private final List<String> fixedLabels
    private final javafx.scene.layout.VBox rowsBox = new javafx.scene.layout.VBox(4)
    private final List<Map> rows = []
    private final javafx.scene.control.Label warning = new javafx.scene.control.Label()

    Closure onChange = {}

    /**
     * @param markers     marker short names to offer
     * @param allowAdd    true for a growable list, false for a fixed set of rows
     * @param fixedLabels row labels; also sets the row count when allowAdd is false
     */
    PhenotypeSelector(List<String> markers, boolean allowAdd, List<String> fixedLabels) {
        this.markers = markers
        this.allowAdd = allowAdd
        this.fixedLabels = fixedLabels

        def legend = new javafx.scene.control.Label(
                I18n.t(Zh.M, 'Click a marker to cycle:  ✓ positive  →  – negative  →  blank (any)'))
        legend.setStyle('-fx-font-size: 10px; -fx-text-fill: #666;')
        warning.setStyle('-fx-font-size: 11px; -fx-text-fill: #c0392b;')
        warning.setWrapText(true)

        node.getChildren().add(legend)
        node.getChildren().add(rowsBox)

        if (allowAdd) {
            def btnAdd = new javafx.scene.control.Button(I18n.t(Zh.M, '+  Add phenotype'))
            btnAdd.setOnAction({ e -> addRow(null); fireChange() })
            def box = new javafx.scene.layout.HBox(6, btnAdd)
            box.setAlignment(javafx.geometry.Pos.CENTER_LEFT)
            node.getChildren().add(box)
        }
        node.getChildren().add(warning)
    }

    /** Add a row, optionally pre-selecting a single marker. */
    void addRow(String presetMarker) {
        if (!allowAdd && rows.size() >= fixedLabels.size())
            return
        def boxes = [:]
        def rowBox = new javafx.scene.layout.HBox(8)
        rowBox.setAlignment(javafx.geometry.Pos.CENTER_LEFT)

        def name = new javafx.scene.control.Label()
        name.setMinWidth(allowAdd ? 90 : 120)
        name.setStyle('-fx-font-weight: bold;')
        rowBox.getChildren().add(name)

        for (String m : markers) {
            def cb = new javafx.scene.control.CheckBox(m)
            cb.setAllowIndeterminate(true)
            if (m == presetMarker)
                cb.setSelected(true)
            // Either property can change on a click, so listen to both
            cb.selectedProperty().addListener({ o, ov, nv -> fireChange() })
            cb.indeterminateProperty().addListener({ o, ov, nv -> fireChange() })
            boxes[m] = cb
            rowBox.getChildren().add(cb)
        }

        def expr = new javafx.scene.control.Label()
        expr.setMinWidth(150)
        expr.setStyle('-fx-text-fill: #2c6fbb;')
        rowBox.getChildren().add(expr)

        def row = [name: name, boxes: boxes, expr: expr, container: rowBox]

        if (allowAdd) {
            def btnDel = new javafx.scene.control.Button('×')
            btnDel.setStyle('-fx-font-size: 10px;')
            btnDel.setOnAction({ e ->
                if (rows.size() <= 1)
                    return
                rows.remove(row)
                rowsBox.getChildren().remove(rowBox)
                relabel()
                fireChange()
            })
            rowBox.getChildren().add(btnDel)
        }

        rows.add(row)
        rowsBox.getChildren().add(rowBox)
        relabel()
    }

    private void fireChange() {
        if (onChange != null)
            onChange.call()
    }

    private void relabel() {
        rows.eachWithIndex { r, i ->
            r.name.setText(allowAdd ? I18n.t(Zh.M, 'Phenotype %s', i + 1) :
                    (i < fixedLabels.size() ? fixedLabels[i] : I18n.t(Zh.M, 'Phenotype %s', i + 1)))
        }
    }

    /** Expression for one row, e.g. "CD8+ & PDL1-", or "" when nothing is set. */
    private String exprOf(Map row) {
        def parts = []
        for (String m : markers) {
            def cb = row.boxes[m]
            if (cb.isIndeterminate()) parts.add(m + '-')
            else if (cb.isSelected()) parts.add(m + '+')
        }
        return parts.join(' & ')
    }

    /**
     * Non-empty, de-duplicated expressions in row order. Duplicated rows are
     * flagged in the panel and dropped, so two phenotypes can never be identical.
     */
    List<String> expressions() {
        def out = []
        def seen = new LinkedHashSet<String>()
        def dupes = []
        def empties = []
        rows.eachWithIndex { r, i ->
            def e = exprOf(r)
            r.expr.setText(e.isEmpty() ? I18n.t(Zh.M, '(nothing selected)') : e)
            if (e.isEmpty()) {
                empties.add(i + 1)
                r.container.setStyle('')
                return
            }
            if (!seen.add(e)) {
                dupes.add(i + 1)
                r.container.setStyle('-fx-background-color: #ffe6e6;')
                return
            }
            r.container.setStyle('')
            out.add(e)
        }
        def msgs = []
        if (!dupes.isEmpty())
            msgs.add(I18n.t(Zh.M, 'Phenotype %s duplicates an earlier row and was skipped.', dupes.join(', ')))
        if (!empties.isEmpty() && empties.size() < rows.size())
            msgs.add(I18n.t(Zh.M, 'Phenotype %s has nothing selected.', empties.join(', ')))
        warning.setText(msgs.join('  '))
        return out
    }
}


// ---------------------------------------------------------------------------
// Uniform grid for nearest-neighbour queries. Coordinates are in microns.
// Brute force would be fine for a few thousand cells, but this keeps the tool
// usable on whole-slide hierarchies with hundreds of thousands of detections.
//
// Duplicated verbatim in the other tools of this toolkit, so each one stays a
// single self-contained script. Keep the copies byte-identical: a fix made to
// one belongs in all of them.
// ---------------------------------------------------------------------------

class SpatialGrid {

    private double[] xs, ys
    private PathObject[] objs
    private double cellSize, minX, minY
    private int nx, ny
    private int[][] bins

    SpatialGrid(double[] xs, double[] ys, PathObject[] objs) {
        this.xs = xs
        this.ys = ys
        this.objs = objs
        int n = xs.length
        if (n == 0) {
            nx = 0; ny = 0; cellSize = 1; bins = new int[0][]
            return
        }
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE
        minX = Double.MAX_VALUE; minY = Double.MAX_VALUE
        for (int i = 0; i < n; i++) {
            if (xs[i] < minX) minX = xs[i]
            if (xs[i] > maxX) maxX = xs[i]
            if (ys[i] < minY) minY = ys[i]
            if (ys[i] > maxY) maxY = ys[i]
        }
        double w = Math.max(maxX - minX, 1e-6)
        double h = Math.max(maxY - minY, 1e-6)
        // Target roughly 2 points per cell
        cellSize = Math.max(Math.sqrt(w * h * 2.0 / n), 1e-6)
        nx = (int) (w / cellSize) + 1
        ny = (int) (h / cellSize) + 1

        int[] counts = new int[nx * ny]
        int[] cellOf = new int[n]
        for (int i = 0; i < n; i++) {
            int gx = clamp((int) ((xs[i] - minX) / cellSize), 0, nx - 1)
            int gy = clamp((int) ((ys[i] - minY) / cellSize), 0, ny - 1)
            int c = gy * nx + gx
            cellOf[i] = c
            counts[c]++
        }
        bins = new int[nx * ny][]
        for (int c = 0; c < bins.length; c++)
            bins[c] = new int[counts[c]]
        int[] fill = new int[nx * ny]
        for (int i = 0; i < n; i++) {
            int c = cellOf[i]
            bins[c][fill[c]++] = i
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v)
    }

    /**
     * Index of the nearest point to (px, py), or -1 if none within maxDist.
     * maxDist <= 0 means unlimited. Points identical to exclude are skipped,
     * which matters when the two phenotypes overlap.
     */
    int nearest(double px, double py, double maxDist, PathObject exclude) {
        if (xs.length == 0)
            return -1
        int best = -1
        double bestD2 = maxDist > 0 ? maxDist * maxDist : Double.MAX_VALUE
        int cx = clamp((int) ((px - minX) / cellSize), 0, Math.max(nx - 1, 0))
        int cy = clamp((int) ((py - minY) / cellSize), 0, Math.max(ny - 1, 0))
        int maxRing = nx + ny

        for (int ring = 0; ring <= maxRing; ring++) {
            for (int gy = cy - ring; gy <= cy + ring; gy++) {
                if (gy < 0 || gy >= ny) continue
                for (int gx = cx - ring; gx <= cx + ring; gx++) {
                    if (gx < 0 || gx >= nx) continue
                    // Ring perimeter only; inner cells were handled already
                    if (ring > 0 && Math.abs(gx - cx) != ring && Math.abs(gy - cy) != ring) continue
                    for (int idx : bins[gy * nx + gx]) {
                        if (exclude != null && objs[idx].is(exclude)) continue
                        double dx = xs[idx] - px
                        double dy = ys[idx] - py
                        double d2 = dx * dx + dy * dy
                        if (d2 < bestD2) {
                            bestD2 = d2
                            best = idx
                        }
                    }
                }
            }
            // Anything in ring+1 or beyond is at least ring*cellSize away, so a
            // hit closer than that is already optimal. bestD2 starts at maxDist²
            // when a limit is set, so this also stops the search from sweeping the
            // whole grid for a point that has no neighbour within the limit.
            double reach = ring * cellSize
            if (reach * reach >= bestD2) break
            // Grid fully covered
            if (cx - ring < 0 && cx + ring >= nx && cy - ring < 0 && cy + ring >= ny) break
        }
        return best
    }

    /** Distance from the indexed point to (px, py), in the grid's own units. */
    double distUm(int idx, double px, double py) {
        double dx = xs[idx] - px
        double dy = ys[idx] - py
        return Math.sqrt(dx * dx + dy * dy)
    }
}


// ---------------------------------------------------------------------------
// Measurement helpers
// ---------------------------------------------------------------------------

class Meas {

    static final List COMPARTMENTS = ['Nucleus', 'Cytoplasm', 'Membrane', 'Cell']
    static final String WHOLE = 'Whole object'

    static String compartmentOf(String measurement) {
        if (measurement == null) return WHOLE
        String lower = measurement.toLowerCase()
        def hit = COMPARTMENTS.find { lower.startsWith(it.toLowerCase() + ':') }
        if (hit != null) return hit
        hit = COMPARTMENTS.find { lower.contains(': ' + it.toLowerCase() + ':') }
        return hit ?: WHOLE
    }

    static String shortMarker(String channel) {
        channel?.replaceAll(/\s*\(\s*Opal\s*\d+\s*\)\s*$/, '')?.trim()
    }

    /**
     * Whether a measurement belongs to a channel: the channel must be one whole
     * ": "-separated part of the name, so "Channel 1" never matches
     * "Cell: Channel 10: Mean". A short marker name ("CD8") also matches its
     * Opal-suffixed channel part ("CD8 (Opal 540)").
     */
    static boolean namesChannel(String measurement, String channel) {
        if (!measurement || !channel) return false
        return measurement.split(': ').any { it == channel || it.startsWith(channel + ' (') }
    }

    /**
     * Pick the mean measurement for one channel in one compartment, or null.
     * Same naming conventions as the Phenotype Caller.
     */
    static String measurementFor(List<String> intensityMeasurements, String channel, String compartment) {
        def hits = intensityMeasurements.findAll {
            namesChannel(it, channel) && compartmentOf(it) == compartment
        }
        if (hits.isEmpty()) return null
        def meanOnly = hits.findAll { it ==~ /(?i).*[:\s]mean\s*$/ }
        if (meanOnly.isEmpty()) meanOnly = hits.findAll { it.toLowerCase().contains('mean') }
        return meanOnly ? meanOnly[0] : hits[0]
    }
}


// ---------------------------------------------------------------------------
// Python / scimap discovery (Cellpose Bridge pattern, prefs key separated)
// ---------------------------------------------------------------------------

class ScimapEnv {
    String path
    String pythonVersion
    String scimapVersion
    String problem

    boolean isUsable() { problem == null }

    String label() {
        def f = new File(path)
        def parent = f.getParentFile()
        if (parent?.getName()?.equalsIgnoreCase('Scripts')) {
            def venv = parent.getParentFile()
            def proj = venv?.getParentFile()
            return proj ? "${proj.getName()}/${venv.getName()}" : (venv?.getName() ?: path)
        }
        return parent?.getName() ?: path
    }

    String describe() {
        if (usable)
            return "${label()}   —   Python ${pythonVersion}, scimap ${scimapVersion == 'present' ? I18n.t(Zh.M, 'present') : scimapVersion}"
        return "${label()}   —   Python ${pythonVersion ?: '?'}, ${I18n.t(Zh.M, problem)}"
    }

    String toString() { describe() }
}


class ScimapFinder {

    static List run(List<String> cmd, long timeoutSeconds, Closure onProc, Closure onLine) {
        try {
            def pb = new ProcessBuilder(cmd)
            pb.redirectErrorStream(true)
            // scimap pulls numba; on some Windows + Intel SVML builds that crashes
            // with "LLVM ERROR: Symbol not found: __svml_sqrtf8" unless this is set.
            pb.environment().put('NUMBA_DISABLE_INTEL_SVML', '1')
            // Python otherwise prints in the console code page (GBK on Chinese
            // Windows) and fails on "µ" in its own log lines.
            pb.environment().put('PYTHONIOENCODING', 'utf-8')
            def proc = pb.start()
            // Hand the process out so the panel can Stop it or kill it on close.
            if (onProc != null) { try { onProc.call(proc) } catch (Exception ignored) {} }
            def out = new StringBuilder()
            def reader = new Thread({
                proc.inputStream.eachLine { line ->
                    out.append(line).append('\n')
                    if (onLine != null) {
                        try { onLine.call(line) } catch (Exception ignored) {}
                    }
                }
            })
            reader.setDaemon(true)
            reader.start()
            boolean finished = proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return [-1, out.toString() + '\n(timed out)']
            }
            reader.join(2000)
            return [proc.exitValue(), out.toString()]
        } catch (Exception e) {
            return [-1, e.getMessage() ?: e.toString()]
        }
    }

    private static File interpreterIn(File dir) {
        if (dir == null || !dir.isDirectory()) return null
        def win = new File(dir, 'Scripts/python.exe')
        if (win.isFile()) return win
        def conda = new File(dir, 'python.exe')
        if (conda.isFile()) return conda
        def unix = new File(dir, 'bin/python')
        if (unix.isFile()) return unix
        return null
    }

    private static void scanForVenvs(File root, int depth, long deadline, Set<String> out) {
        if (root == null || !root.isDirectory() || depth < 0 || System.currentTimeMillis() > deadline) return
        def name = root.getName()
        if (name in ['node_modules', '.git', '__pycache__', 'site-packages', '.cache']) return
        def here = interpreterIn(root)
        if (here != null) { out.add(here.absolutePath); return }
        def children = root.listFiles({ f -> f.isDirectory() } as FileFilter)
        if (children == null) return
        for (File c : children) {
            if (System.currentTimeMillis() > deadline) return
            scanForVenvs(c, depth - 1, deadline, out)
        }
    }

    /** Where the portable runtime is unzipped: <QuPath user folder>/spatial-toolkit-python. */
    static File bundledDir() {
        String user = null
        try {
            user = qupath.lib.gui.prefs.PathPrefs.userPathProperty().get()
        } catch (Throwable ignored) {
        }
        if (!user)
            user = new File(System.getProperty('user.home'), 'QuPath/v0.7').absolutePath
        return new File(user, 'spatial-toolkit-python')
    }

    static String bundledPython() {
        def exe = new File(bundledDir(), 'python.exe')
        return exe.isFile() ? exe.absolutePath : null
    }

    // probe() imports scimap, which takes seconds; the panel is rebuilt every time
    // the workflow step is opened, so remember interpreters already found usable.
    private static final Map<String, ScimapEnv> PROBED = new java.util.concurrent.ConcurrentHashMap<String, ScimapEnv>()

    static ScimapEnv probeCached(String python) {
        def key = python + '|' + new File(python).lastModified()
        def hit = PROBED.get(key)
        if (hit != null) return hit
        def env = probe(python)
        if (env.usable) PROBED.put(key, env)
        return env
    }

    static List<String> candidates(List<String> extraRoots = []) {
        def out = new LinkedHashSet<String>()
        def bundled = bundledPython()
        if (bundled) out.add(bundled)
        def home = System.getProperty('user.home')
        def localAppData = System.getenv('LOCALAPPDATA') ?: "${home}/AppData/Local"
        def appData = System.getenv('APPDATA') ?: "${home}/AppData/Roaming"
        def remembered = java.util.prefs.Preferences.userRoot()
                .node('qupath/spatial-figures').get('python', null)
        if (remembered && new File(remembered).isFile()) out.add(remembered)

        def condaRoots = []
        ["${home}/anaconda3", "${home}/miniconda3", "${home}/miniforge3", "${home}/mambaforge",
         "${home}/micromamba", 'C:/ProgramData/anaconda3', 'C:/ProgramData/miniconda3',
         'C:/ProgramData/miniforge3'].each { condaRoots.add(it as String) }
        extraRoots.each { r ->
            ['miniforge', 'miniforge3', 'miniconda3', 'anaconda3', 'envs'].each { sub ->
                condaRoots.add("${r}/${sub}" as String)
            }
            condaRoots.add(r as String)
        }
        condaRoots.each { root ->
            def base = new File(root as String)
            if (!base.isDirectory()) return
            def exe = interpreterIn(base)
            if (exe != null) out.add(exe.absolutePath)
            def envs = new File(base, 'envs')
            def envParent = envs.isDirectory() ? envs : base
            envParent.listFiles({ f -> f.isDirectory() } as FileFilter)?.each { env ->
                def p = interpreterIn(env)
                if (p != null) out.add(p.absolutePath)
            }
        }
        ["${appData}/uv/python", "${localAppData}/uv/python"].each { root ->
            new File(root as String).listFiles({ f -> f.isDirectory() } as FileFilter)?.each {
                def p = interpreterIn(it)
                if (p != null) out.add(p.absolutePath)
            }
        }
        new File("${localAppData}/Programs/Python").listFiles({ f -> f.isDirectory() } as FileFilter)?.each {
            def p = new File(it, 'python.exe')
            if (p.isFile()) out.add(p.absolutePath)
        }
        long deadline = System.currentTimeMillis() + 15_000
        extraRoots.each { r -> scanForVenvs(new File(r as String), 3, deadline, out) }
        ['python', 'python3'].each { out.add(it) }
        return out.toList()
    }

    static List<String> defaultSearchRoots() {
        def out = [System.getProperty('user.home')]
        File.listRoots().each { r ->
            def p = r.getAbsolutePath()
            if (!p.toUpperCase().startsWith('C')) out.add(p)
        }
        // Folders the user previously browsed to (uv project trees, etc.)
        out.addAll(rememberedRoots())
        return out
    }

    static ScimapEnv probe(String python) {
        def env = new ScimapEnv(path: python)
        def (int rc, String ver) = run([python, '--version'], 15, null, null)
        if (rc != 0) { env.problem = 'not runnable'; return env }
        env.pythonVersion = ver.trim().replaceAll(/^Python\s+/, '')
        def probeFile = File.createTempFile('qupath-scimap-probe', '.py')
        probeFile.deleteOnExit()
        // Do NOT import scimap here. On some Windows uv envs, importing scimap
        // crashes the process (numba / Intel SVML), which used to surface as
        // "could not query packages" even when scimap was installed. Metadata
        // and find_spec are enough to know it is present.
        probeFile.setText('''import sys
sm = ""
try:
    from importlib.metadata import version, PackageNotFoundError
except ImportError:
    from importlib_metadata import version, PackageNotFoundError
try:
    sm = version("scimap")
except Exception:
    sm = ""
if not sm:
    try:
        import importlib.util
        if importlib.util.find_spec("scimap") is not None:
            sm = "?"
    except Exception:
        pass
print("SFINFO|%d.%d|%s" % (sys.version_info[0], sys.version_info[1], sm))
''', 'UTF-8')
        def (int rc2, String out) = run([python, probeFile.absolutePath], 60, null, null)
        probeFile.delete()
        def line = out.readLines().find { it.startsWith('SFINFO|') }
        if (line == null) {
            env.problem = 'could not query packages'
            return env
        }
        def fields = line.split('\\|', -1)
        String smVersion = fields.length > 2 ? fields[2] : ''
        if (smVersion.isEmpty()) {
            env.problem = 'scimap not installed'
            return env
        }
        env.scimapVersion = smVersion == '?' ? 'present' : smVersion
        return env
    }

    static List<ScimapEnv> findAll(List<String> extraRoots = defaultSearchRoots()) {
        def cands = candidates(extraRoots)
        def pool = java.util.concurrent.Executors.newFixedThreadPool(
                Math.min(6, Math.max(2, Runtime.getRuntime().availableProcessors())))
        try {
            def futures = cands.collect { c -> pool.submit({ probe(c) } as java.util.concurrent.Callable) }
            def envs = []
            futures.eachWithIndex { f, i ->
                try {
                    envs.add(f.get(120, TimeUnit.SECONDS))
                } catch (Exception ignored) {
                    envs.add(new ScimapEnv(path: cands[i], problem: 'probe timed out'))
                }
            }
            def seen = new HashSet<String>()
            return envs.findAll {
                String key
                try { key = new File(it.path).getCanonicalPath().toLowerCase() }
                catch (Exception ignored) { key = it.path.toLowerCase() }
                return seen.add(key)
            }.sort { a, b ->
                int byUsable = (a.usable ? 0 : 1) <=> (b.usable ? 0 : 1)
                if (byUsable != 0) return byUsable
                return (b.scimapVersion ?: '') <=> (a.scimapVersion ?: '')
            }
        } finally {
            pool.shutdownNow()
        }
    }

    /** Turn a user pick into an interpreter path: python.exe, or a venv / project folder. */
    static File resolvePython(File chosen) {
        if (chosen == null) return null
        if (chosen.isFile()) {
            String n = chosen.getName().toLowerCase()
            if (n == 'python.exe' || n == 'python' || n == 'python3')
                return chosen
            return null
        }
        if (!chosen.isDirectory())
            return null
        def here = interpreterIn(chosen)
        if (here != null) return here
        // Project folder that contains a uv/venv layout
        for (String sub : ['.venv', 'venv', '.uv', 'env']) {
            def nested = interpreterIn(new File(chosen, sub))
            if (nested != null) return nested
        }
        return null
    }

    static List<String> rememberedRoots() {
        try {
            def raw = java.util.prefs.Preferences.userRoot()
                    .node('qupath/spatial-figures').get('extra_roots', '')
            return raw.tokenize('|').findAll { it && new File(it).isDirectory() }
        } catch (Exception ignored) {
            return []
        }
    }

    static void rememberExtraRoot(String dir) {
        if (dir == null || dir.isEmpty()) return
        try {
            def prefs = java.util.prefs.Preferences.userRoot().node('qupath/spatial-figures')
            def roots = new LinkedHashSet<String>(rememberedRoots())
            roots.add(new File(dir).getAbsolutePath())
            // Keep the list short
            def list = roots.toList()
            if (list.size() > 12) list = list[-12..-1]
            prefs.put('extra_roots', list.join('|'))
        } catch (Exception ignored) {}
    }

    static void remember(String python) {
        try {
            java.util.prefs.Preferences.userRoot().node('qupath/spatial-figures').put('python', python)
        } catch (Exception ignored) {}
    }

    static void rememberScript(String path) {
        try {
            java.util.prefs.Preferences.userRoot().node('qupath/spatial-figures').put('scimap_script', path)
        } catch (Exception ignored) {}
    }

    static String advice(List<ScimapEnv> envs) {
        if (envs.any { it.usable }) return ''
        def best = envs.find { it.pythonVersion }
        def sb = new StringBuilder()
        sb.append(I18n.t(Zh.M, 'No Python with scimap was found by the automatic scan.\n\n'))
        sb.append(I18n.t(Zh.M, 'If scimap lives in a uv / project venv, click … and pick that environment\'s\n'))
        sb.append(I18n.t(Zh.M, 'python.exe (usually …\\\\.venv\\\\Scripts\\\\python.exe), or the .venv folder itself.\n\n'))
        sb.append(I18n.t(Zh.M, 'Install with uv (preferred for uv venvs) or pip:\n'))
        sb.append('  uv pip install scimap scanpy anndata matplotlib pandas numpy\n')
        sb.append(I18n.t(Zh.M, '  # or:  python -m pip install …\n\n'))
        if (best)
            sb.append(I18n.t(Zh.M, 'Most promising interpreter so far:\n  %s\n\n', best.path))
        sb.append(I18n.t(Zh.M, 'Distance and Proportion tabs do not need Python.'))
        return sb.toString()
    }
}

class SpatialFiguresPanel {

    private static final PANEL_TITLE = 'Spatial figures'
    private static final PREF_NODE = 'qupath/spatial-figures'
    private static final CELL_COMPARTMENTS = ['Nucleus', 'Cytoplasm', 'Membrane', 'Cell']
    private static final WHOLE_OBJECT = 'Whole object'
    private static final CLUSTER_MEAS = 'SpatialFigures: cluster'
    private static final UMAP_MEAS_X = 'SpatialFigures: UMAP 1'
    private static final UMAP_MEAS_Y = 'SpatialFigures: UMAP 2'
    private static final CLUSTER_LEGEND_KEY = 'spatialtoolkit.cluster.legend.v1'

    static void show(QuPathGUI gui, Closure present = null) {
        // ---------------------------------------------------------------------------
        // Entry checks
        // ---------------------------------------------------------------------------

        def tr = { String en, Object... args -> I18n.t(Zh.M, en, args) }

        def qupath = gui
        def viewer = getCurrentViewer()
        if (viewer == null || viewer.getImageData() == null) {
            Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Open an image before running this script.'))
            return
        }
        def imageData = viewer.getImageData()
        def server = imageData.getServer()
        def cal = server.getPixelCalibration()
        if (cal == null || !cal.hasPixelSizeMicrons()) {
            Dialogs.showErrorMessage(tr(PANEL_TITLE),
                    tr('This image has no pixel size in microns.\nSet it in the Image tab first.'))
            return
        }
        double pxUm = cal.getAveragedPixelSizeMicrons()
        def detections = viewer.getHierarchy().getDetectionObjects().findAll { it.getROI() != null }
        if (detections.isEmpty()) {
            Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('No detections found. Run cell detection first.'))
            return
        }

        def channels = (0..<server.nChannels()).collect { server.getChannel(it).getName() }
        def allMeasurements = new TreeSet<String>()
        int scanned = 0
        for (PathObject det : detections) {
            allMeasurements.addAll(det.getMeasurementList().getNames())
            if (++scanned >= 400) break
        }
        def intensityMeasurements = allMeasurements.findAll { m ->
            channels.any { ch -> ch && m.contains(ch) }
        }.toList().sort()

        def compartmentsPresent = CELL_COMPARTMENTS.findAll { c ->
            intensityMeasurements.any { Meas.compartmentOf(it) == c }
        }
        if (intensityMeasurements.any { Meas.compartmentOf(it) == WHOLE_OBJECT })
            compartmentsPresent.add(WHOLE_OBJECT)
        // Prefer a real whole-cell compartment (Cell) as the fallback default, matching
        // Phenotype Caller; Whole object only when nothing else is present.
        def defaultCompartment = ['Cell', 'Nucleus', 'Cytoplasm', 'Membrane', WHOLE_OBJECT]
                .find { compartmentsPresent.contains(it) } ?: WHOLE_OBJECT

        // Inherit the per-marker compartment the user chose in Phenotype Caller, which
        // stores it on the image (key spatialtoolkit.phenotype.v1). This is an
        // independent script, so read that property rather than sharing live state.
        // Keys are lower-cased for a forgiving match; the no-compartment label differs
        // between the tools, so normalise it to this tool's WHOLE_OBJECT.
        def phenotypeCompartments = { imgData ->
            def out = [:]
            try {
                def raw = imgData?.getProperty('spatialtoolkit.phenotype.v1')
                if (!(raw instanceof String) || ((String) raw).isEmpty())
                    return out
                ((String) raw).split('\u001E').each { rec ->
                    if (!rec) return
                    int i = rec.indexOf('\u001F')
                    if (i <= 0) return
                    String k = rec.substring(0, i), val = rec.substring(i + 1)
                    def mm = (k =~ /^row\.(.+)\.compartment$/)
                    if (mm.find() && val)
                        out[mm.group(1).toLowerCase()] = val.startsWith('Whole object') ? WHOLE_OBJECT : val
                }
            } catch (Exception ignored) {
            }
            return out
        }
        def inheritedComp = phenotypeCompartments(imageData)

        // Marker short names from channels (skip DAPI / AF), falling back to classifications
        def channelMarkers = channels.collect { Meas.shortMarker(it) }.findAll { name ->
            name && !(name ==~ /(?i)(dapi|autofluorescence|af)/)
        }.unique(false)
        def classMarkers = Pheno.collectMarkers(detections)
        def dataMarkers = channelMarkers ?: classMarkers
        if (dataMarkers.isEmpty()) dataMarkers = classMarkers

        def imageName = server.getMetadata()?.getName() ?: 'image'

        def state = [
                pairs          : [],       // NN distance rows for export
                propRows       : [],       // proportion rows
                scopeAnns      : [],       // selected annotations driving Data export / Distance / Proportion
                lastOutDir     : null,
                running        : new AtomicBoolean(false),
                thresholdsFile : null,
                // Distance tab: cached scope snapshot (coords + per-cell markers) so a
                // phenotype change re-filters arrays instead of re-parsing every cell, plus
                // the background worker and a generation counter to drop stale results.
                distSnap       : null,
                markersByClass : null,
                distWorker     : null,
                distCancelled  : null,
                distJobGen     : 0,
                // Proportion tab: cache of cells per annotation ROI, plus its own background
                // worker and generation counter.
                annCells       : null,
                propWorker     : null,
                propCancelled  : null,
                propJobGen     : 0,
                // Only recompute the tab the user is actually looking at; the other waits,
                // marked stale, until its tab is shown.
                activeTab      : null,
                distStale      : false,
                propStale      : false,
                // The running scimap process, so Stop / closing the panel can kill it.
                scimapProc     : null,
        ]

        // ---------------------------------------------------------------------------
        // Shared helpers used by the UI
        // ---------------------------------------------------------------------------

        def escCsv = { String s -> '"' + (s ?: '').replace('"', '""') + '"' }

        /** One CSV line into fields; handles quoted fields and doubled quotes. */
        def splitCsvLine = { String line ->
            def out = []
            def sb = new StringBuilder()
            boolean quoted = false
            for (int i = 0; i < line.length(); i++) {
                char ch = line.charAt(i)
                if (quoted) {
                    if (ch == '"' as char) {
                        if (i + 1 < line.length() && line.charAt(i + 1) == '"' as char) {
                            sb.append('"')
                            i++
                        } else {
                            quoted = false
                        }
                    } else {
                        sb.append(ch)
                    }
                } else if (ch == '"' as char) {
                    quoted = true
                } else if (ch == ',' as char) {
                    out.add(sb.toString())
                    sb.setLength(0)
                } else {
                    sb.append(ch)
                }
            }
            out.add(sb.toString())
            return out
        }

        def classificationText = { PathObject det ->
            def pc = det.getPathClass()
            return pc == null ? '' : pc.toString()
        }

        /**
         * Build the cell table for the currently selected markers/compartments.
         * Returns [header: List<String>, rows: List<List>, status: String]
         */
        /** Resolve which measurement column feeds each marker, and which markers have
         *  none. Cheap (markers × compartments), no per-cell work. */
        def resolveMeas = { List<String> markers, Map<String, String> compartmentByMarker ->
            def measByMarker = [:]
            def missing = []
            for (String m : markers) {
                def ch = channels.find { Meas.shortMarker(it)?.equalsIgnoreCase(m) } ?: m
                def comp = compartmentByMarker[m] ?: defaultCompartment
                def meas = Meas.measurementFor(intensityMeasurements, ch, comp)
                if (meas == null && ch != m)
                    meas = Meas.measurementFor(intensityMeasurements, m, comp)
                // Fall back across compartments so a marker still exports something
                if (meas == null) {
                    for (String c : [comp] + compartmentsPresent) {
                        meas = Meas.measurementFor(intensityMeasurements, ch, c)
                                ?: Meas.measurementFor(intensityMeasurements, m, c)
                        if (meas != null) break
                    }
                }
                if (meas == null) missing.add(m)
                measByMarker[m] = meas
            }
            return [measByMarker: measByMarker, missing: missing]
        }

        /** Status line without building any rows — used to keep opening the tab cheap. */
        def dataStatusText = { List<String> markers, Map<String, String> compartmentByMarker, int cellCount ->
            def missing = resolveMeas(markers, compartmentByMarker).missing
            def s = tr('%s cells · %s markers', cellCount, markers.size())
            if (!intensityMeasurements)
                s += tr(' · no intensity measurements (XY + classification only)')
            if (!missing.isEmpty())
                s += tr(' · no intensity for: %s', missing.join(', '))
            return s
        }

        def buildCellTable = { List<String> markers, Map<String, String> compartmentByMarker, List cells ->
            def header = ['image', 'cell_id', 'centroid_x_um', 'centroid_y_um', 'classification'] + markers
            def resolved = resolveMeas(markers, compartmentByMarker)
            def measByMarker = resolved.measByMarker
            def missing = resolved.missing
            def rows = []
            for (PathObject det : cells) {
                def roi = det.getROI()
                def row = [
                        imageName,
                        det.getID().toString(),
                        String.format('%.4f', roi.getCentroidX() * pxUm),
                        String.format('%.4f', roi.getCentroidY() * pxUm),
                        classificationText(det)
                ]
                for (String m : markers) {
                    def meas = measByMarker[m]
                    if (meas == null) {
                        row.add('')
                    } else {
                        double v = det.getMeasurementList().get(meas)
                        row.add(Double.isFinite(v) ? String.format('%.6f', v) : '')
                    }
                }
                rows.add(row)
            }
            String status = tr('%s cells · %s markers', rows.size(), markers.size())
            if (!intensityMeasurements)
                status += tr(' · no intensity measurements (XY + classification only)')
            if (!missing.isEmpty())
                status += tr(' · no intensity for: %s', missing.join(', '))
            return [header: header, rows: rows, status: status, missing: missing]
        }

        def writeCsvTable = { File file, List header, List rows ->
            def sb = new StringBuilder()
            sb.append(header.collect { escCsv(it as String) }.join(',')).append('\n')
            for (def row : rows) {
                sb.append(row.collect { escCsv(it as String) }.join(',')).append('\n')
            }
            file.setText(sb.toString(), 'UTF-8')
        }

        def snapshotNode = { javafx.scene.Node node, File file ->
            WritableImage wi = node.snapshot(new SnapshotParameters(), null)
            def bi = SwingFXUtils.fromFXImage(wi, null)
            ImageIO.write(bi, 'PNG', file)
        }

        /** Display name for an annotation column. */
        def annotationLabel = { PathObject ann, int index ->
            def n = ann.getName()?.trim()
            if (n) return n
            def c = ann.getPathClass()?.toString()?.trim()
            if (c) return c
            return "Annotation ${index + 1}"
        }

        /** Unique labels when several annotations share a name. */
        def uniqueAnnotationLabels = { List<PathObject> anns ->
            def used = [:]
            def out = []
            anns.eachWithIndex { PathObject ann, int i ->
                def base = annotationLabel(ann, i)
                int n = (used[base] ?: 0) + 1
                used[base] = n
                out.add(n == 1 ? base : "${base} (${n})")
            }
            return out
        }

        /** Cells whose centroid falls inside the annotation ROI. */
        def cellsInAnnotation = { PathObject ann ->
            if (ann == null || ann.getROI() == null) return []
            def roi = ann.getROI()

            // Cache per ROI identity. ROIs are immutable, so editing the annotation swaps
            // in a new one and the cache misses (recomputing only the changed annotation);
            // adding an annotation reuses the cached lists of the others.
            def cache = state.annCells
            if (cache == null) { cache = [:]; state.annCells = cache }
            def key = System.identityHashCode(roi)
            def hit = cache[key]
            if (hit != null) return hit

            def g = roi.getGeometry()
            def prepared = PreparedGeometryFactory.prepare(g)
            def factory = g.getFactory()
            // Bounding box, so most cells are rejected by a cheap rectangle test before the
            // point-in-polygon check; PreparedGeometry indexes the rest.
            double bx0 = roi.getBoundsX(), by0 = roi.getBoundsY()
            double bx1 = bx0 + roi.getBoundsWidth(), by1 = by0 + roi.getBoundsHeight()
            def out = []
            for (PathObject det : detections) {
                def r = det.getROI()
                double cx = r.getCentroidX(), cy = r.getCentroidY()
                if (cx < bx0 || cx > bx1 || cy < by0 || cy > by1) continue
                try {
                    if (prepared.contains(factory.createPoint(new Coordinate(cx, cy))))
                        out.add(det)
                } catch (Exception ignored) {
                }
            }
            cache[key] = out
            return out
        }

        /**
         * Cells in scope for Distance: union of selected annotations, or the whole
         * image when nothing is selected.
         */
        def cellsInScope = {
            def anns = state.scopeAnns as List
            if (anns == null || anns.isEmpty())
                return detections
            def seen = new HashSet<PathObject>()
            def out = []
            for (PathObject ann : anns) {
                for (PathObject det : cellsInAnnotation(ann)) {
                    if (seen.add(det)) out.add(det)
                }
            }
            return out
        }

        /** Each cell's markers, parsed once per PathClass rather than once per cell. */
        def markersByClassOf = { List<PathObject> cells ->
            def m = new HashMap<Object, Set<String>>()
            for (PathObject det : cells) {
                def pc = det.getPathClass()
                if (!m.containsKey(pc))
                    m.put(pc, Pheno.markersOf(det))
            }
            return m
        }

        /** Pack a cell list into arrays: micron centroids, the PathObject (an opaque
         *  exclude key later), and each cell's markers (looked up per PathClass). */
        def packCells = { List cells, Map markersByClass ->
            int n = cells.size()
            double[] xu = new double[n], yu = new double[n]
            PathObject[] objs = new PathObject[n]
            Set[] markers = new Set[n]
            cells.eachWithIndex { c, i ->
                def det = (PathObject) c
                def r = det.getROI()
                xu[i] = r.getCentroidX() * pxUm
                yu[i] = r.getCentroidY() * pxUm
                objs[i] = det
                def mk = markersByClass.get(det.getPathClass())
                markers[i] = mk != null ? mk : Pheno.markersOf(det)
            }
            return [n: n, xu: xu, yu: yu, objs: objs, markers: markers]
        }

        /** Per-annotation packed arrays, cached by ROI identity. Adding an annotation only
         *  packs the new one; the large already-selected ones are reused untouched. */
        def annData = { PathObject ann, Map markersByClass ->
            def roi = ann?.getROI()
            if (roi == null) return [n: 0, xu: new double[0], yu: new double[0], objs: new PathObject[0], markers: new Set[0]]
            def cache = state.annData
            if (cache == null) { cache = [:]; state.annData = cache }
            def key = System.identityHashCode(roi)
            def hit = cache[key]
            if (hit != null) return hit
            def d = packCells(cellsInAnnotation(ann), markersByClass)
            cache[key] = d
            return d
        }

        /** Whole-image packed arrays, cached once. */
        def annDataWhole = { Map markersByClass ->
            if (state.annDataWhole != null) return state.annDataWhole
            def d = packCells(detections, markersByClass)
            state.annDataWhole = d
            return d
        }

        /** Distance snapshot for the current scope: the whole-image pack when nothing is
         *  selected, otherwise the union of the per-annotation packs, de-duplicated. Only
         *  the (cheap) union assembly is redone when the scope changes; the per-annotation
         *  packs are cached. */
        def distSnapshotForScope = { List anns, Map markersByClass ->
            if (anns == null || anns.isEmpty())
                return annDataWhole(markersByClass)
            // Cache the assembled union: changing the phenotype (not the scope) must reuse
            // it, not re-walk every cell. Keyed on the annotation ROIs, so a scope change or
            // an annotation edit rebuilds.
            def key = anns.collect { System.identityHashCode(it.getROI()) }
            if (state.distSnap != null && state.distSnap.key == key)
                return state.distSnap
            def seen = new HashSet()
            def xs = new ArrayList(), ys = new ArrayList(), os = new ArrayList(), ms = new ArrayList()
            for (PathObject ann : anns) {
                def d = annData(ann, markersByClass)
                int m = (int) d.n
                double[] dxu = (double[]) d.xu, dyu = (double[]) d.yu
                PathObject[] dobjs = (PathObject[]) d.objs
                Set[] dmk = (Set[]) d.markers
                for (int i = 0; i < m; i++) {
                    if (seen.add(System.identityHashCode(dobjs[i]))) {
                        xs.add(dxu[i]); ys.add(dyu[i]); os.add(dobjs[i]); ms.add(dmk[i])
                    }
                }
            }
            int n = xs.size()
            double[] xu = new double[n], yu = new double[n]
            PathObject[] objs = new PathObject[n]
            Set[] markers = new Set[n]
            for (int i = 0; i < n; i++) { xu[i] = xs[i]; yu[i] = ys[i]; objs[i] = os[i]; markers[i] = ms[i] }
            def result = [n: n, xu: xu, yu: yu, objs: objs, markers: markers, key: key]
            state.distSnap = result
            return result
        }

        /**
         * Nearest-neighbour distance from each A to the closest B, computed purely from a
         * snapshot's arrays — safe off the FX thread. Returns sorted distances plus the
         * export pairs, or null if cancelled.
         */
        def computeDistResult = { Map snap, List termsA, List termsB, double maxD, cancelled ->
            int n = (int) snap.n
            double[] xu = (double[]) snap.xu, yu = (double[]) snap.yu
            PathObject[] objs = (PathObject[]) snap.objs
            Set[] markers = (Set[]) snap.markers

            int cA = 0, cB = 0
            for (int i = 0; i < n; i++) {
                if (Pheno.matches(markers[i], termsA)) cA++
                if (Pheno.matches(markers[i], termsB)) cB++
            }
            if (cancelled.get()) return null
            if (cA == 0 || cB == 0)
                return [countA: cA, countB: cB, dists: [], pairs: []]

            int[] aIdx = new int[cA]
            double[] bxs = new double[cB], bys = new double[cB]
            PathObject[] bObjs = new PathObject[cB]
            int ta = 0, tb = 0
            for (int i = 0; i < n; i++) {
                if (Pheno.matches(markers[i], termsA)) aIdx[ta++] = i
                if (Pheno.matches(markers[i], termsB)) { bxs[tb] = xu[i]; bys[tb] = yu[i]; bObjs[tb] = objs[i]; tb++ }
            }

            def grid = new SpatialGrid(bxs, bys, bObjs)
            def dists = []
            def pairs = []
            for (int t = 0; t < cA; t++) {
                if ((t & 8191) == 0 && cancelled.get()) return null
                int i = aIdx[t]
                int idx = grid.nearest(xu[i], yu[i], maxD, objs[i])
                if (idx < 0) continue
                double d = grid.distUm(idx, xu[i], yu[i])
                dists.add(d)
                pairs.add([objs[i], bObjs[idx], d, xu[i], yu[i], bxs[idx], bys[idx]])
            }
            if (cancelled.get()) return null
            dists.sort()
            return [countA: cA, countB: cB, dists: dists, pairs: pairs]
        }

        // ---------------------------------------------------------------------------
        // UI
        // ---------------------------------------------------------------------------

        Platform.runLater {

            for (Window w : new ArrayList<Window>(Window.getWindows()))
                if (w instanceof Stage && (PANEL_TITLE == ((Stage) w).getTitle() || tr(PANEL_TITLE) == ((Stage) w).getTitle()))
                    ((Stage) w).close()

            def labelStatus = new Label()
            labelStatus.setWrapText(true)
            labelStatus.setStyle('-fx-text-fill: #444;')

            // Region scope shared by Data export + Distance + Proportion. Live updates use the same
            // PathObjectSelectionListener pattern as the Infiltration Analyzer.
            def labelScope = new Label(tr('Scope: whole image'))
            labelScope.setWrapText(true)
            labelScope.setStyle('-fx-text-fill: #2c6fbb;')
            def cbFollow = new CheckBox(tr('Follow selection'))
            cbFollow.setSelected(true)
            def btnRefreshScope = new Button(tr('Refresh from selection'))

            // Placeholders filled after the chart closures exist
            def refreshDataStatusRef = [run: {}]
            def recomputeDistanceRef = [run: {}]
            def recomputeProportionRef = [run: {}]

            def describeScope = {
                def anns = state.scopeAnns as List
                if (anns == null || anns.isEmpty()) {
                    labelScope.setText(tr('Scope: whole image (%s cells)', detections.size()))
                    return
                }
                def labels = uniqueAnnotationLabels(anns)
                def counts = anns.collect { cellsInAnnotation(it).size() }
                def parts = []
                labels.eachWithIndex { lab, i -> parts.add("${lab} (${counts[i]})") }
                labelScope.setText(tr('Scope: %s', parts.join(' · ')))
            }

            def applyScope = { List<PathObject> anns ->
                state.scopeAnns = anns ?: []
                describeScope()
                // Recompute only the tab in view; the other is marked stale and catches up
                // when shown. Avoids, e.g., re-assembling a huge Distance snapshot while the
                // user is only looking at Proportion.
                state.distStale = true
                state.propStale = true
                // Data export uses the same scope. Keep its displayed row count in sync
                // immediately so the number shown before export is the number written.
                refreshDataStatusRef.run.call()
                if (state.activeTab == 'Distance') recomputeDistanceRef.run.call()
                else if (state.activeTab == 'Proportion') recomputeProportionRef.run.call()
            }

            def refreshScopeFromSelection = {
                def sel = viewer.getHierarchy().getSelectionModel().getSelectedObjects()
                        .findAll { it.isAnnotation() && it.getROI() != null && !it.getROI().isEmpty() }
                applyScope(sel as List)
            }

            btnRefreshScope.setOnAction({ e -> refreshScopeFromSelection() })

            def selectionListener = { PathObject nowSelected, PathObject previous, Collection all ->
                Platform.runLater {
                    if (!cbFollow.isSelected())
                        return
                    refreshScopeFromSelection()
                }
            } as PathObjectSelectionListener
            viewer.getHierarchy().getSelectionModel().addPathObjectSelectionListener(selectionListener)

            def scopeBar = new HBox(10, cbFollow, btnRefreshScope, labelScope)
            scopeBar.setAlignment(Pos.CENTER_LEFT)
            scopeBar.setPadding(new Insets(4, 8, 4, 8))

            // ---- Data tab --------------------------------------------------------

            def markerChecks = [:]
            def compartmentCombos = [:]
            def markerGrid = new GridPane()
            markerGrid.setHgap(8)
            markerGrid.setVgap(4)
            markerGrid.add(new Label(tr('Use')), 0, 0)
            markerGrid.add(new Label(tr('Marker')), 1, 0)
            markerGrid.add(new Label(tr('Compartment')), 2, 0)
            dataMarkers.eachWithIndex { m, i ->
                def cb = new CheckBox()
                cb.setSelected(true)
                def combo = new ComboBox<String>()
                // Items stay English (compared and passed on); only the display is translated
                combo.setConverter([toString: { String s -> s == null ? '' : tr(s) }, fromString: { String s -> s }] as javafx.util.StringConverter<String>)
                combo.getItems().addAll(compartmentsPresent ?: [WHOLE_OBJECT])
                def available = compartmentsPresent.findAll { c ->
                    def ch = channels.find { Meas.shortMarker(it)?.equalsIgnoreCase(m) } ?: m
                    Meas.measurementFor(intensityMeasurements, ch, c) != null ||
                            Meas.measurementFor(intensityMeasurements, m, c) != null
                }
                // Prefer the compartment this marker was gated on in Phenotype Caller,
                // when that compartment is actually available here.
                def want = inheritedComp[m?.toLowerCase()]
                if (!available.isEmpty()) {
                    combo.getItems().setAll(available)
                    def pick = (want != null && available.contains(want)) ? want
                            : (available.contains(defaultCompartment) ? defaultCompartment : available[0])
                    combo.getSelectionModel().select(pick)
                } else {
                    combo.getSelectionModel().select(want ?: defaultCompartment)
                }
                markerChecks[m] = cb
                compartmentCombos[m] = combo
                markerGrid.add(cb, 0, i + 1)
                markerGrid.add(new Label(m), 1, i + 1)
                markerGrid.add(combo, 2, i + 1)
            }

            def labelDataStatus = new Label()
            labelDataStatus.setWrapText(true)
            def labelDetectionScope = new Label()
            labelDetectionScope.setWrapText(true)

            def selectedMarkers = {
                dataMarkers.findAll { markerChecks[it].isSelected() }
            }
            def compartmentMap = {
                def map = [:]
                selectedMarkers().each { m -> map[m] = compartmentCombos[m].getValue() ?: defaultCompartment }
                return map
            }

            def refreshDataStatus = {
                def scopedCells = cellsInScope()
                def anns = state.scopeAnns as List
                labelDetectionScope.setText((anns == null || anns.isEmpty())
                        ? tr('%s detections · pixel size %s µm', detections.size(), String.format('%.4f', pxUm))
                        : tr('%s scoped detections · %s whole-image detections · pixel size %s µm',
                                scopedCells.size(), detections.size(), String.format('%.4f', pxUm)))
                def markers = selectedMarkers()
                if (markers.isEmpty()) {
                    labelDataStatus.setText(tr('Select at least one marker.'))
                    return
                }
                // Just the counts — no per-cell table, so opening the tab and ticking
                // markers stays instant even on whole-slide images.
                labelDataStatus.setText(dataStatusText(markers, compartmentMap(), scopedCells.size()))
            }
            refreshDataStatusRef.run = refreshDataStatus
            markerChecks.values().each { it.selectedProperty().addListener({ o, ov, nv -> refreshDataStatus() }) }
            compartmentCombos.values().each { it.valueProperty().addListener({ o, ov, nv -> refreshDataStatus() }) }
            refreshDataStatus()

            def btnExportTable = new Button(tr('Export cell table CSV'))
            btnExportTable.setTooltip(new Tooltip(tr('Export only cells in the current Scope shown above; whole image when Scope is empty.')))
            btnExportTable.setOnAction({ e ->
                def markers = selectedMarkers()
                if (markers.isEmpty()) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Select at least one marker.'))
                    return
                }
                // Snapshot the current scope at the moment Export is clicked. Follow
                // selection updates state.scopeAnns; with Follow off, Refresh from
                // selection sets the same state explicitly. An empty scope means whole image.
                def exportCells = cellsInScope()
                if (exportCells.isEmpty()) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('The current Scope contains no cells.'))
                    return
                }
                def table = buildCellTable(markers, compartmentMap(), exportCells)
                def chooser = new FileChooser()
                chooser.setTitle(tr('Save cell table'))
                chooser.setInitialFileName("${imageName}_cell_table.csv")
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter('CSV', '*.csv'))
                def file = chooser.showSaveDialog(qupath.getStage())
                if (file == null) return
                writeCsvTable(file, table.header as List, table.rows as List)
                def scopeName = (state.scopeAnns as List)?.isEmpty() ? tr('whole image') : tr('current annotation scope')
                Dialogs.showInfoNotification(tr(PANEL_TITLE),
                        tr('Saved %s rows from %s to %s', table.rows.size(), scopeName, file.getName()))
            })

            def btnLoadThr = new Button(tr('Load thresholds CSV…'))
            def btnFindThr = new Button(tr('Find from project'))
            def labelThr = new Label(tr('No thresholds loaded.'))
            labelThr.setStyle('-fx-text-fill: #666; -fx-font-size: 11px;')
            def thrPrefs = java.util.prefs.Preferences.userRoot().node('qupath.ia4u.spatial')
            def adoptThresholds = { File file, String how ->
                if (file == null || !file.isFile()) return false
                state.thresholdsFile = file
                thrPrefs.put('phenotype_thresholds', file.getAbsolutePath())
                labelThr.setText(tr('Thresholds: %s (%s)', file.getName(), how))
                labelThr.setStyle('-fx-text-fill: #2e7d32; -fx-font-size: 11px;')
                return true
            }
            def findProjectThresholds = {
                def candidates = []
                try {
                    def entry = getProjectEntry()
                    def entryPath = entry?.getEntryPath()
                    if (entryPath != null)
                        candidates.add(entryPath.resolve('phenotype_thresholds.csv').toFile())
                } catch (Throwable ignored) { }
                try {
                    def project = getProject()
                    def projFile = project?.getPath()?.toFile()
                    if (projFile != null) {
                        def parent = projFile.isFile() ? projFile.getParentFile() : projFile
                        if (parent != null)
                            candidates.add(new File(parent, 'phenotype_thresholds.csv'))
                    }
                } catch (Throwable ignored) { }
                def remembered = thrPrefs.get('phenotype_thresholds', null)
                if (remembered)
                    candidates.add(new File(remembered))
                return candidates.find { it != null && it.isFile() }
            }
            btnLoadThr.setOnAction({ e ->
                def chooser = new FileChooser()
                chooser.setTitle(tr('Load Phenotype Caller thresholds'))
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter('CSV', '*.csv'))
                def file = chooser.showOpenDialog(qupath.getStage())
                if (file == null) return
                adoptThresholds(file, tr('manual'))
            })
            btnFindThr.setOnAction({ e ->
                def hit = findProjectThresholds()
                if (hit == null) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE),
                            tr('No phenotype_thresholds.csv found.\n\nIn Phenotype Caller, set thresholds and click Apply classifications —\nit auto-saves next to the project image entry. Or use Load thresholds CSV…'))
                    return
                }
                adoptThresholds(hit, tr('project'))
                Dialogs.showInfoNotification(tr(PANEL_TITLE), tr('Loaded %s', hit.getAbsolutePath()))
            })
            // Auto-load if Phenotype Caller already saved thresholds for this project/image
            def autoThr = findProjectThresholds()
            if (autoThr != null)
                adoptThresholds(autoThr, tr('auto'))
            else
                labelThr.setText(tr('No thresholds yet — run Phenotype Caller → Apply (auto-saves), or Load CSV…'))

            def dataBox = new VBox(10,
                    labelDetectionScope,
                    new Label(intensityMeasurements.isEmpty()
                            ? tr('No intensity measurements found — export will still include XY and classification.')
                            : tr('Intensity measurements detected. Default compartment: %s.', tr(defaultCompartment))),
                    new ScrollPane(markerGrid),
                    labelDataStatus,
                    new HBox(8, btnExportTable, btnLoadThr, btnFindThr),
                    labelThr)
            dataBox.setPadding(new Insets(10))
            def scrollData = new ScrollPane(dataBox)
            scrollData.setFitToWidth(true)

            // ---- Distance tab ----------------------------------------------------

            def distMarkers = classMarkers.isEmpty() ? dataMarkers : classMarkers
            def distSelector = new PhenotypeSelector(distMarkers, false, [tr('Source (A):'), tr('Target (B):')])
            if (!distMarkers.isEmpty()) {
                distSelector.addRow(distMarkers.find { it.equalsIgnoreCase('CD8') } ?: distMarkers[0])
                distSelector.addRow(distMarkers.size() > 1
                        ? (distMarkers.find { it.equalsIgnoreCase('CK') } ?: distMarkers[1])
                        : distMarkers[0])
            }

            def spinMaxDist = new Spinner<Double>(new SpinnerValueFactory.DoubleSpinnerValueFactory(0, 10000, 0, 5))
            spinMaxDist.setEditable(true)
            spinMaxDist.setPrefWidth(90)
            def spinBins = new Spinner<Integer>(new SpinnerValueFactory.IntegerSpinnerValueFactory(5, 200, 40, 5))
            spinBins.setEditable(true)
            spinBins.setPrefWidth(80)
            def cbEcdf = new CheckBox(tr('Show cumulative (ECDF)'))
            def distX = new NumberAxis()
            distX.setLabel(tr('Distance (µm)'))
            def distY = new NumberAxis()
            distY.setLabel(tr('Count'))
            def distChart = new AreaChart<Number, Number>(distX, distY)
            distChart.setTitle(tr('Nearest-neighbour distance distribution'))
            distChart.setCreateSymbols(false)
            distChart.setAnimated(false)
            distChart.setPrefHeight(320)
            def labelDistStatus = new Label()
            labelDistStatus.setWrapText(true)

            // Snapshot the scope on the FX thread (touches the hierarchy), then run the
            // nearest-neighbour work on a background thread so a phenotype/target change
            // never freezes QuPath. The snapshot is cached per scope and the markers are
            // parsed once per PathClass, so re-filtering for a new phenotype is cheap.
            def recomputeDistance = {
                state.distStale = false
                def exprs = distSelector.expressions()
                if (exprs.size() < 2) {
                    state.pairs = []; distChart.getData().clear()
                    labelDistStatus.setText(tr('Select two different phenotypes.'))
                    return
                }
                def exprA = exprs[0], exprB = exprs[1]
                if (exprA == exprB) {
                    state.pairs = []; distChart.getData().clear()
                    labelDistStatus.setText(tr('Source and target must differ.'))
                    return
                }
                def termsA = Pheno.parseExpression(exprA)
                def termsB = Pheno.parseExpression(exprB)

                // Abandon any run still in flight.
                state.distCancelled?.set(true)
                state.distJobGen = (state.distJobGen as int) + 1
                int gen = state.distJobGen as int

                // Markers cache (once per image) and scope snapshot (rebuilt when the set of
                // scope annotations changes), both on FX before the background work.
                if (state.markersByClass == null)
                    state.markersByClass = markersByClassOf(detections)
                // Per-annotation packs are cached, so only the (cheap) union assembly is
                // redone when the scope changes; the big already-selected ones are reused.
                def snap = distSnapshotForScope(state.scopeAnns as List, state.markersByClass)
                double maxD = (spinMaxDist.getValue() ?: 0d) as double
                int nBins = (spinBins.getValue() ?: 40) as int
                boolean ecdf = cbEcdf.isSelected()
                def scopeAnns = state.scopeAnns as List
                def scopeNote = (scopeAnns == null || scopeAnns.isEmpty()) ? tr('whole image') : tr('%s annotation(s)', scopeAnns.size())
                labelDistStatus.setText(tr('Computing…'))

                def cancelled = new AtomicBoolean(false)
                state.distCancelled = cancelled
                def worker = new Thread({
                    def result = null
                    Throwable err = null
                    try { result = computeDistResult(snap, termsA, termsB, maxD, cancelled) }
                    catch (Throwable t) { err = t }
                    def r = result, e = err
                    Platform.runLater {
                        if (gen != (state.distJobGen as int)) return
                        if (cancelled.get() || r == null) { labelDistStatus.setText(tr('Stopped.')); return }
                        if (e != null) { labelDistStatus.setText(tr('Compute failed: %s', e.getClass().getSimpleName())); return }
                        state.pairs = r.pairs
                        distChart.getData().clear()
                        int cA = (int) r.countA, cB = (int) r.countB
                        def dists = r.dists
                        if (cA == 0 || cB == 0) {
                            labelDistStatus.setText(tr('Matched A=%s, B=%s in %s. Nothing to plot.', cA, cB, scopeNote))
                            return
                        }
                        if (dists.isEmpty()) {
                            labelDistStatus.setText(tr('A=%s, B=%s, no pairs within limit.', cA, cB))
                            return
                        }
                        double lo = 0, hi = dists[-1]
                        if (hi <= lo) hi = lo + 1
                        double width = (hi - lo) / nBins
                        def series = new XYChart.Series<Number, Number>()
                        series.setName(ecdf ? 'ECDF' : tr('Histogram'))
                        if (ecdf) {
                            distY.setLabel(tr('Cumulative fraction'))
                            int nn = dists.size()
                            for (int i = 0; i < nn; i++)
                                series.getData().add(new XYChart.Data<Number, Number>((Number) dists[i], (Number) ((i + 1) / (double) nn)))
                        } else {
                            distY.setLabel(tr('Count'))
                            def counts = new int[nBins]
                            for (double d : dists) {
                                int b = (int) ((d - lo) / width)
                                if (b >= nBins) b = nBins - 1
                                if (b < 0) b = 0
                                counts[b]++
                            }
                            for (int i = 0; i < nBins; i++) {
                                double centre = lo + (i + 0.5) * width
                                series.getData().add(new XYChart.Data<Number, Number>((Number) centre, (Number) counts[i]))
                            }
                        }
                        distChart.getData().add(series)
                        double median = dists.size() % 2 == 1 ? dists[(int) (dists.size() / 2)]
                                : (dists[(int) (dists.size() / 2) - 1] + dists[(int) (dists.size() / 2)]) / 2.0
                        labelDistStatus.setText(tr(
                                '%s → %s · A=%s B=%s links=%s · median %.1f µm · max %.1f µm · %s',
                                exprA, exprB, cA, cB, dists.size(), median, dists[-1], scopeNote))
                    }
                }, 'spatial-figures-distance')
                worker.setDaemon(true)
                state.distWorker = worker
                worker.start()
            }

            // Coalesce bursts (toggling markers, dragging a spinner, selection changes)
            // into a single background compute a beat later.
            def distPause = new javafx.animation.PauseTransition(javafx.util.Duration.millis(250))
            distPause.setOnFinished({ e -> recomputeDistance() })
            def scheduleDist = { distPause.playFromStart() }

            recomputeDistanceRef.run = scheduleDist
            distSelector.onChange = { scheduleDist() }
            spinMaxDist.valueProperty().addListener({ o, ov, nv -> scheduleDist() })
            spinBins.valueProperty().addListener({ o, ov, nv -> scheduleDist() })
            cbEcdf.selectedProperty().addListener({ o, ov, nv -> scheduleDist() })

            def btnDistPng = new Button(tr('Export PNG'))
            btnDistPng.setOnAction({ e ->
                def chooser = new FileChooser()
                chooser.setTitle(tr('Save distance figure'))
                chooser.setInitialFileName("${imageName}_distance_distribution.png")
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter('PNG', '*.png'))
                def file = chooser.showSaveDialog(qupath.getStage())
                if (file == null) return
                snapshotNode(distChart, file)
                Dialogs.showInfoNotification(tr(PANEL_TITLE), tr('Saved %s', file.getName()))
            })
            def btnDistCsv = new Button(tr('Export distances CSV'))
            btnDistCsv.setOnAction({ e ->
                def exprs = distSelector.expressions()
                if (state.pairs.isEmpty() || exprs.size() < 2) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Compute a distance distribution first.'))
                    return
                }
                def chooser = new FileChooser()
                chooser.setTitle(tr('Save distances'))
                chooser.setInitialFileName("${imageName}_distances.csv")
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter('CSV', '*.csv'))
                def file = chooser.showSaveDialog(qupath.getStage())
                if (file == null) return
                def sb = new StringBuilder('image,phenotype_source,phenotype_target,' +
                        'source_cell_id,source_x_um,source_y_um,' +
                        'target_cell_id,target_x_um,target_y_um,distance_um\n')
                for (def p : state.pairs) {
                    sb.append(escCsv(imageName)).append(',')
                            .append(escCsv(exprs[0])).append(',')
                            .append(escCsv(exprs[1])).append(',')
                            .append(((PathObject) p[0]).getID()).append(',')
                            .append(String.format('%.3f', p[3])).append(',')
                            .append(String.format('%.3f', p[4])).append(',')
                            .append(((PathObject) p[1]).getID()).append(',')
                            .append(String.format('%.3f', p[5])).append(',')
                            .append(String.format('%.3f', p[6])).append(',')
                            .append(String.format('%.4f', (double) p[2])).append('\n')
                }
                file.setText(sb.toString(), 'UTF-8')
                Dialogs.showInfoNotification(tr(PANEL_TITLE), tr('Saved %s rows', state.pairs.size()))
            })

            def distControls = new HBox(10,
                    new Label(tr('Max distance µm (0=none):')), spinMaxDist,
                    new Label(tr('Bins:')), spinBins, cbEcdf,
                    btnDistPng, btnDistCsv)
            distControls.setAlignment(Pos.CENTER_LEFT)
            def distBox = new VBox(10, distSelector.node, distControls, distChart, labelDistStatus)
            distBox.setPadding(new Insets(10))
            def scrollDist = new ScrollPane(distBox)
            scrollDist.setFitToWidth(true)

            // ---- Proportion tab --------------------------------------------------
            // One stacked column per annotation (or a single "Whole image" column).
            // Segments are phenotypes; unmatched cells become "Other" so each bar is 100%.

            def propMarkers = distMarkers
            def propSelector = new PhenotypeSelector(propMarkers, true, [])
            if (!propMarkers.isEmpty()) {
                propSelector.addRow(propMarkers.find { it.equalsIgnoreCase('CD8') } ?: propMarkers[0])
                if (propMarkers.size() > 1)
                    propSelector.addRow(propMarkers.find { it.equalsIgnoreCase('CK') } ?: propMarkers[1])
                if (propMarkers.size() > 2)
                    propSelector.addRow(propMarkers.find { it.equalsIgnoreCase('PD1') } ?: propMarkers[2])
            }
            def propHint = new Label(
                    tr('Each column is one annotation from the scope bar above. Phenotypes stack to 100%; a cell matching several rows is counted in the first match only. Select multiple annotations in QuPath (Ctrl/Cmd-click) to compare them side by side.'))
            propHint.setWrapText(true)
            propHint.setStyle('-fx-font-size: 11px; -fx-text-fill: #666;')

            def propX = new CategoryAxis()
            propX.setLabel(tr('Annotation'))
            def propY = new NumberAxis(0, 100, 10)
            // '%' passed as an argument: a bare "% o" would read as a format placeholder
            propY.setLabel(tr('%s of cells', '%'))
            propY.setAutoRanging(false)
            def propChart = new StackedBarChart<String, Number>(propX, propY)
            propChart.setTitle(tr('Proportion analysis'))
            propChart.setAnimated(false)
            propChart.setPrefHeight(360)
            propChart.setCategoryGap(12)
            def labelPropStatus = new Label()
            labelPropStatus.setWrapText(true)

            // Build the columns and each cell's markers on the FX thread (cellsInAnnotation
            // is cached/pre-filtered now), then count phenotype membership on a background
            // thread so the panel and QuPath stay responsive.
            def recomputeProportion = {
                state.propStale = false
                def exprs = propSelector.expressions()
                if (exprs.isEmpty()) {
                    state.propRows = []; propChart.getData().clear()
                    labelPropStatus.setText(tr('Add at least one phenotype.'))
                    return
                }

                state.propCancelled?.set(true)
                state.propJobGen = (state.propJobGen as int) + 1
                int gen = state.propJobGen as int

                if (state.markersByClass == null)
                    state.markersByClass = markersByClassOf(detections)
                def mbc = state.markersByClass

                // Reuse the cached per-annotation packs, so adding an annotation only packs
                // the new one instead of re-walking every already-selected column.
                def anns = state.scopeAnns as List
                def columnsSnap = []   // [label, Set[] markers]
                if (anns == null || anns.isEmpty()) {
                    columnsSnap.add(['Whole image', annDataWhole(mbc).markers])
                } else {
                    def labels = uniqueAnnotationLabels(anns)
                    anns.eachWithIndex { PathObject ann, int i ->
                        columnsSnap.add([labels[i], annData(ann, mbc).markers])
                    }
                }
                def parsed = exprs.collect { [expr: it, terms: Pheno.parseExpression(it)] }
                boolean wholeImage = (anns == null || anns.isEmpty())
                labelPropStatus.setText(tr('Computing…'))

                def cancelled = new AtomicBoolean(false)
                state.propCancelled = cancelled
                def worker = new Thread({
                    def result = null
                    Throwable err = null
                    try {
                        def rows = []
                        def dataByExpr = [:]
                        parsed.each { p -> dataByExpr[p.expr] = [] }
                        def otherData = []
                        int emptyCols = 0
                        long totalCells = 0
                        for (def col : columnsSnap) {
                            if (cancelled.get()) return
                            String cat = col[0] as String
                            Set[] mks = (Set[]) col[1]
                            int total = mks.length
                            totalCells += total
                            if (total == 0) {
                                emptyCols++
                                parsed.each { p -> dataByExpr[p.expr].add([cat, 0d]) }
                                otherData.add([cat, 0d])
                                continue
                            }
                            def counts = [:]
                            parsed.each { p -> counts[p.expr] = 0 }
                            int other = 0
                            for (int i = 0; i < total; i++) {
                                def hit = parsed.find { Pheno.matches(mks[i], it.terms) }
                                if (hit != null) counts[hit.expr] = (counts[hit.expr] as int) + 1
                                else other++
                            }
                            parsed.each { p ->
                                int c = counts[p.expr] as int
                                double pct = 100.0 * c / total
                                dataByExpr[p.expr].add([cat, pct])
                                rows.add([imageName, cat, p.expr as String, c, total, pct])
                            }
                            double otherPct = 100.0 * other / total
                            otherData.add([cat, otherPct])
                            rows.add([imageName, cat, 'Other', other, total, otherPct])
                        }
                        result = [rows: rows, dataByExpr: dataByExpr, otherData: otherData,
                                  emptyCols: emptyCols, nCols: columnsSnap.size(), nCells: totalCells]
                    } catch (Throwable t) {
                        err = t
                    }
                    def r = result, e = err
                    Platform.runLater {
                        if (gen != (state.propJobGen as int)) return
                        if (cancelled.get() || r == null) {
                            labelPropStatus.setText(e != null ? tr('Compute failed: %s', e.getClass().getSimpleName()) : tr('Stopped.'))
                            return
                        }
                        // The CSV keeps 'Whole image' / 'Other'; only the chart shows them translated
                        def shownCat = { String c -> wholeImage ? tr('Whole image') : c }
                        propChart.getData().clear()
                        parsed.each { p ->
                            def s = new XYChart.Series<String, Number>()
                            s.setName(p.expr as String)
                            r.dataByExpr[p.expr].each { pt -> s.getData().add(new XYChart.Data<String, Number>(shownCat((String) pt[0]), (Number) pt[1])) }
                            propChart.getData().add(s)
                        }
                        def os = new XYChart.Series<String, Number>()
                        os.setName(tr('Other'))
                        r.otherData.each { pt -> os.getData().add(new XYChart.Data<String, Number>(shownCat((String) pt[0]), (Number) pt[1])) }
                        propChart.getData().add(os)
                        state.propRows = r.rows
                        labelPropStatus.setText(
                                tr('%s column(s) · %s cells total · phenotypes stacked to 100%%', r.nCols, r.nCells) +
                                        (r.emptyCols ? tr(' · %s empty annotation(s)', r.emptyCols) : '') +
                                        (wholeImage ? tr(' · select annotations above to compare regions') : ''))
                    }
                }, 'spatial-figures-proportion')
                worker.setDaemon(true)
                state.propWorker = worker
                worker.start()
            }

            def propPause = new javafx.animation.PauseTransition(javafx.util.Duration.millis(250))
            propPause.setOnFinished({ e -> recomputeProportion() })
            def scheduleProp = { propPause.playFromStart() }

            recomputeProportionRef.run = scheduleProp
            propSelector.onChange = { scheduleProp() }

            def btnPropPng = new Button(tr('Export PNG'))
            btnPropPng.setOnAction({ e ->
                def chooser = new FileChooser()
                chooser.setTitle(tr('Save proportion figure'))
                chooser.setInitialFileName("${imageName}_proportions.png")
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter('PNG', '*.png'))
                def file = chooser.showSaveDialog(qupath.getStage())
                if (file == null) return
                snapshotNode(propChart, file)
                Dialogs.showInfoNotification(tr(PANEL_TITLE), tr('Saved %s', file.getName()))
            })
            def btnPropCsv = new Button(tr('Export CSV'))
            btnPropCsv.setOnAction({ e ->
                if (state.propRows.isEmpty()) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Nothing to export yet.'))
                    return
                }
                def chooser = new FileChooser()
                chooser.setTitle(tr('Save proportions'))
                chooser.setInitialFileName("${imageName}_proportions.csv")
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter('CSV', '*.csv'))
                def file = chooser.showSaveDialog(qupath.getStage())
                if (file == null) return
                def sb = new StringBuilder('image,annotation,phenotype,count,total,percent\n')
                for (def r : state.propRows) {
                    sb.append(escCsv(r[0] as String)).append(',')
                            .append(escCsv(r[1] as String)).append(',')
                            .append(escCsv(r[2] as String)).append(',')
                            .append(r[3]).append(',').append(r[4]).append(',')
                            .append(String.format('%.4f', r[5] as double)).append('\n')
                }
                file.setText(sb.toString(), 'UTF-8')
                Dialogs.showInfoNotification(tr(PANEL_TITLE), tr('Saved %s', file.getName()))
            })

            def propBox = new VBox(10, propHint, propSelector.node,
                    new HBox(8, btnPropPng, btnPropCsv), propChart, labelPropStatus)
            propBox.setPadding(new Insets(10))
            def scrollProp = new ScrollPane(propBox)
            scrollProp.setFitToWidth(true)

            // ---- Cluster tab (optional scimap) -----------------------------------

            def comboPython = new ComboBox<ScimapEnv>()
            comboPython.setPrefWidth(480)
            def btnScanPy = new Button(tr('Find Python / scimap'))
            def btnBrowsePy = new Button('…')
            btnBrowsePy.setTooltip(new javafx.scene.control.Tooltip(
                    tr('Pick a python.exe, or a .venv / project folder that contains one.\nUse this when scimap is in a uv venv the automatic scan misses.')))
            def progressPy = new ProgressIndicator()
            progressPy.setPrefSize(22, 22)
            progressPy.setVisible(false)
            def labelPyAdvice = new Label(
                    tr('Portable runtime: unzip spatial-toolkit-python into %s and it is picked up automatically. Otherwise Find Python scans conda/uv/PATH; for a project uv venv, click … and select its python.exe.',
                            ScimapFinder.bundledDir().parent))
            labelPyAdvice.setWrapText(true)
            labelPyAdvice.setStyle('-fx-text-fill: #666; -fx-font-size: 11px;')

            def adoptPython = { ScimapEnv env, boolean fromBrowse ->
                if (env == null) return
                def items = new ArrayList<>(comboPython.getItems())
                // Replace any previous entry for the same interpreter
                items.removeAll { ScimapEnv e ->
                    try {
                        return new File(e.path).canonicalPath.equalsIgnoreCase(new File(env.path).canonicalPath)
                    } catch (Exception ignored) {
                        return e.path.equalsIgnoreCase(env.path)
                    }
                }
                items.add(0, env)
                comboPython.getItems().setAll(items)
                comboPython.getSelectionModel().select(env)
                ScimapFinder.remember(env.path)
                if (env.usable) {
                    labelPyAdvice.setText(fromBrowse ? tr('Selected: %s', env.describe()) : tr('Ready: %s', env.describe()))
                } else {
                    labelPyAdvice.setText(tr('Selected, but unusable: %s\nInstall scimap into this uv/venv with:\n  uv pip install --python "%s" scimap scanpy anndata matplotlib pandas numpy',
                            env.describe(), env.path))
                }
            }

            // No click needed when the portable runtime is installed, or when the
            // interpreter chosen last time still works.
            Thread.start {
                String auto = ScimapFinder.bundledPython()
                if (auto == null) {
                    def last = java.util.prefs.Preferences.userRoot().node('qupath/spatial-figures').get('python', null)
                    if (last && new File(last).isFile()) auto = last
                }
                if (auto == null) return
                Platform.runLater { if (comboPython.getItems().isEmpty()) labelPyAdvice.setText(tr('Checking %s …', auto)) }
                def env = ScimapFinder.probeCached(auto)
                Platform.runLater {
                    if (!comboPython.getItems().isEmpty()) return
                    if (env.usable) adoptPython(env, false)
                    else labelPyAdvice.setText(tr('Found %s, but it cannot run scimap: %s', auto, tr(env.problem as String)))
                }
            }

            btnScanPy.setOnAction({ e ->
                progressPy.setVisible(true)
                btnScanPy.setDisable(true)
                btnBrowsePy.setDisable(true)
                labelPyAdvice.setText(tr('Scanning interpreters…'))
                Thread.start {
                    def envs = ScimapFinder.findAll()
                    Platform.runLater {
                        progressPy.setVisible(false)
                        btnScanPy.setDisable(false)
                        btnBrowsePy.setDisable(false)
                        comboPython.getItems().setAll(envs)
                        def usable = envs.find { it.usable }
                        if (usable != null) {
                            adoptPython(usable, false)
                        } else {
                            labelPyAdvice.setText(ScimapFinder.advice(envs))
                        }
                    }
                }
            })

            btnBrowsePy.setOnAction({ e ->
                def chooser = new FileChooser()
                chooser.setTitle(tr('Select python.exe from your scimap / uv venv'))
                chooser.getExtensionFilters().addAll(
                        new FileChooser.ExtensionFilter(tr('Python executable'), 'python.exe', 'python', 'python3'),
                        new FileChooser.ExtensionFilter(tr('All files'), '*.*'))
                // Start near a remembered interpreter if we have one
                def remembered = java.util.prefs.Preferences.userRoot()
                        .node('qupath/spatial-figures').get('python', null)
                if (remembered) {
                    def parent = new File(remembered).getParentFile()
                    if (parent?.isDirectory()) chooser.setInitialDirectory(parent)
                }
                def picked = chooser.showOpenDialog(qupath.getStage())
                // Fallback: let the user pick a folder if they cancel the file dialog
                // and instead want a directory chooser — offered via a second prompt only
                // when nothing was chosen? Better: also offer directory in one flow.
                File resolved = null
                if (picked != null) {
                    resolved = ScimapFinder.resolvePython(picked)
                } else {
                    def dirChooser = new DirectoryChooser()
                    dirChooser.setTitle(tr('Or select a .venv / project folder'))
                    if (remembered) {
                        def parent = new File(remembered).getParentFile()?.getParentFile()
                        if (parent?.isDirectory()) dirChooser.setInitialDirectory(parent)
                    }
                    def dir = dirChooser.showDialog(qupath.getStage())
                    if (dir != null)
                        resolved = ScimapFinder.resolvePython(dir)
                }
                if (resolved == null) {
                    if (picked != null)
                        Dialogs.showErrorMessage(tr(PANEL_TITLE),
                                tr('That file is not a Python interpreter.\n\nPick …\\\\.venv\\\\Scripts\\\\python.exe'))
                    return
                }
                // Remember the project/venv parent so the next automatic scan covers it
                def root = resolved.getParentFile()
                if (root?.getName()?.equalsIgnoreCase('Scripts') || root?.getName()?.equalsIgnoreCase('bin'))
                    root = root.getParentFile()
                if (root != null) {
                    ScimapFinder.rememberExtraRoot(root.absolutePath)
                    if (root.getParentFile() != null)
                        ScimapFinder.rememberExtraRoot(root.getParentFile().absolutePath)
                }
                progressPy.setVisible(true)
                btnBrowsePy.setDisable(true)
                labelPyAdvice.setText(tr('Probing %s…', resolved.absolutePath))
                Thread.start {
                    def env = ScimapFinder.probe(resolved.absolutePath)
                    Platform.runLater {
                        progressPy.setVisible(false)
                        btnBrowsePy.setDisable(false)
                        adoptPython(env, true)
                    }
                }
            })

            def comboMethod = new ComboBox<String>()
            comboMethod.getItems().addAll('phenotype', 'classification', 'leiden')
            // Items stay English (sent to Python); only the display is translated
            comboMethod.setConverter([toString: { String s -> s == null ? '' : tr(s) }, fromString: { String s -> s }] as javafx.util.StringConverter<String>)
            comboMethod.getSelectionModel().select('phenotype')
            def spinMinClass = new Spinner<Integer>(new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 100000, 50, 10))
            spinMinClass.setEditable(true)
            spinMinClass.setPrefWidth(90)
            spinMinClass.setTooltip(new Tooltip(
                    tr('Only for classification mode: merge QuPath combo classes smaller than this into Other.\n0 = keep every combination.')))
            def cbUseThr = new CheckBox(tr('Rescale intensities with thresholds'))
            cbUseThr.setSelected(true)
            def cbUmap = new CheckBox('UMAP')
            cbUmap.setSelected(true)
            def cbInteract = new CheckBox(tr('Interaction matrix'))
            cbInteract.setSelected(true)
            def spinRadius = new Spinner<Double>(new SpinnerValueFactory.DoubleSpinnerValueFactory(5, 500, 30, 5))
            spinRadius.setEditable(true)
            spinRadius.setPrefWidth(80)
            def spinLeiden = new Spinner<Double>(new SpinnerValueFactory.DoubleSpinnerValueFactory(0.05, 2.0, 0.4, 0.05))
            spinLeiden.setEditable(true)
            spinLeiden.setPrefWidth(80)
            def cbWriteBack = new CheckBox(tr('Write cluster and UMAP to measurements'))
            cbWriteBack.setSelected(true)
            cbWriteBack.setTooltip(new Tooltip(tr('\'%s\' on every cell, plus \'%s\' / \'%s\' when UMAP is ticked. The Phenotype viewer plots these.',
                    CLUSTER_MEAS, UMAP_MEAS_X, UMAP_MEAS_Y)))

            // ---- Phenotype rules -------------------------------------------------
            // One row per cell type: a name plus a tri-state checkbox per marker
            // (✓ positive · – negative · blank ignore). These are the types scimap groups
            // its figures by. Each row becomes a flat scimap phenotype_workflow rule
            // (parent "all"); use Import rules CSV for advanced nesting / any-all gates.
            def rulesBox = new VBox(4)
            def rulesRows = []   // maps: nameField, boxes[marker]=CheckBox, container

            def ruleHint = new Label(
                    tr('Each row is one cell type. Click a marker to cycle  ✓ positive  →  – negative  →  blank (ignore). Re-gated from intensity using Phenotype Caller thresholds (Data tab). Cells matching no row become Other.'))
            ruleHint.setWrapText(true)
            ruleHint.setStyle('-fx-font-size: 11px; -fx-text-fill: #666;')

            def gateOf = { cb -> cb.isIndeterminate() ? 'neg' : (cb.isSelected() ? 'pos' : '') }
            def exprOf = { Map boxes, List markers ->
                def parts = []
                markers.each { m ->
                    def g = gateOf(boxes[m])
                    if (g == 'pos') parts.add(m + '+')
                    else if (g == 'neg') parts.add(m + '-')
                }
                return parts.isEmpty() ? tr('(any cell)') : parts.join(' & ')
            }

            def addRuleRow = { String pheno, Map<String, String> gateMap ->
                def markers = selectedMarkers()
                def rowBox = new HBox(8)
                rowBox.setAlignment(Pos.CENTER_LEFT)
                def nameField = new TextField(pheno ?: '')
                nameField.setPrefWidth(150)
                nameField.setPromptText(tr('Type name'))
                def boxes = [:]
                def exprLabel = new Label()
                exprLabel.setStyle('-fx-text-fill: #2c6fbb; -fx-font-size: 11px;')
                exprLabel.setMinWidth(140)
                def updateExpr = { exprLabel.setText(exprOf(boxes, markers)) }
                rowBox.getChildren().addAll(new Label(tr('Name')), nameField)
                for (String m : markers) {
                    def cb = new CheckBox(m)
                    cb.setAllowIndeterminate(true)
                    def g = gateMap != null ? gateMap[m] : null
                    if (g == 'pos') cb.setSelected(true)
                    else if (g == 'neg') cb.setIndeterminate(true)
                    cb.selectedProperty().addListener({ o, ov, nv -> updateExpr() })
                    cb.indeterminateProperty().addListener({ o, ov, nv -> updateExpr() })
                    boxes[m] = cb
                    rowBox.getChildren().add(cb)
                }
                rowBox.getChildren().add(exprLabel)
                def btnDel = new Button('×')
                btnDel.setOnAction({ e ->
                    rulesRows.removeAll { it.container.is(rowBox) }
                    rulesBox.getChildren().remove(rowBox)
                })
                rowBox.getChildren().add(btnDel)
                updateExpr()
                def row = [nameField: nameField, boxes: boxes, container: rowBox]
                rulesRows.add(row)
                rulesBox.getChildren().add(rowBox)
                return row
            }

            def clearRules = {
                rulesRows.clear()
                rulesBox.getChildren().clear()
            }

            /** Starter template from currently selected markers — user edits afterwards. */
            def fillRuleTemplate = {
                def markers = selectedMarkers()
                if (markers.isEmpty()) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Select markers on the Data tab first.'))
                    return
                }
                clearRules()
                def has = { String... names -> markers.any { m -> names.any { n -> m.equalsIgnoreCase(n) } } }
                def pick = { String... names -> markers.find { m -> names.any { n -> m.equalsIgnoreCase(n) } } }
                if (has('CK', 'PanCK', 'EPCAM', 'EpCAM', 'E-cadherin', 'ECAD'))
                    addRuleRow('Tumor', [(pick('CK', 'PanCK', 'EPCAM', 'EpCAM', 'E-cadherin', 'ECAD')): 'pos'])
                if (has('CD45')) addRuleRow('Immune', [(pick('CD45')): 'pos'])
                if (has('CD8')) addRuleRow('T cells', [(pick('CD8')): 'pos'])
                if (has('CD68', 'CD163')) addRuleRow('Macrophages', [(pick('CD68', 'CD163')): 'pos'])
                if (has('FoxP3', 'FOXP3')) addRuleRow('Treg', [(pick('FoxP3', 'FOXP3')): 'pos'])
                if (rulesRows.isEmpty())
                    markers.each { m -> addRuleRow(m + '+', [(m): 'pos']) }
                Dialogs.showInfoNotification(tr(PANEL_TITLE),
                        tr('Filled %s starter type(s). Cells matching none become Other after Run.', rulesRows.size()))
            }

            /** Pre-fill one row per phenotype already present in the image's classifications. */
            def importPhenotypes = {
                def markers = selectedMarkers()
                if (markers.isEmpty()) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Select markers on the Data tab first.'))
                    return
                }
                if (state.markersByClass == null)
                    state.markersByClass = markersByClassOf(detections)
                def classes = new LinkedHashSet()
                detections.each { def pc = it.getPathClass(); if (pc != null) classes.add(pc) }
                clearRules()
                int n = 0
                classes.each { pc ->
                    def mk = (state.markersByClass.get(pc) ?: []) as Set
                    def gate = [:]
                    markers.each { m -> if (mk.contains(m.toLowerCase())) gate[m] = 'pos' }
                    if (!gate.isEmpty()) { addRuleRow(pc.toString(), gate); n++ }
                }
                if (n == 0) addRuleRow('', [:])
                Dialogs.showInfoNotification(tr(PANEL_TITLE),
                        tr('Imported %s phenotype(s) from the image\'s classifications. Rename or tweak markers as needed.', n))
            }

            def collectRulesCsv = {
                def markers = selectedMarkers()
                def sb = new StringBuilder()
                sb.append('parent,phenotype')
                markers.each { sb.append(',').append(it) }
                sb.append('\n')
                int kept = 0
                for (def row : rulesRows) {
                    def pheno = row.nameField.getText()?.trim()
                    if (!pheno) continue
                    // Flat rules: every type is gated from all cells.
                    sb.append('all,').append(escCsv(pheno))
                    for (String m : markers)
                        sb.append(',').append(gateOf(row.boxes[m]))
                    sb.append('\n')
                    kept++
                }
                return [csv: sb.toString(), n: kept]
            }

            def loadRulesCsv = { File file ->
                def lines = file.readLines('UTF-8').findAll { it.trim() }
                if (lines.size() < 2) return
                def header = lines[0].split(',', -1).collect { it.replace('"', '').trim() }
                if (header.size() < 2) return
                def markerCols = header.size() > 2 ? header[2..-1] : []
                clearRules()
                // The flat UI only shows pos/neg, so fold scimap's any/all gates into them.
                def norm = { String v ->
                    def s = (v ?: '').toLowerCase()
                    if (s in ['pos', 'allpos', 'anypos']) return 'pos'
                    if (s in ['neg', 'allneg', 'anyneg']) return 'neg'
                    return ''
                }
                for (int i = 1; i < lines.size(); i++) {
                    def parts = lines[i].split(',', -1).collect { it.replace('"', '').trim() }
                    if (parts.size() < 2) continue
                    def gateMap = [:]
                    markerCols.eachWithIndex { String m, int j ->
                        def val = (j + 2) < parts.size() ? parts[j + 2] : ''
                        if (val) gateMap[m] = val
                    }
                    def aligned = [:]
                    selectedMarkers().each { m ->
                        def hit = gateMap.find { k, v -> k.equalsIgnoreCase(m) }
                        def g = hit != null ? norm(hit.value as String) : ''
                        if (g) aligned[m] = g
                    }
                    addRuleRow(parts[1], aligned)   // flat: the CSV's parent column is ignored
                }
            }

            def btnFillTemplate = new Button(tr('Fill starter template'))
            btnFillTemplate.setOnAction({ e -> fillRuleTemplate() })
            def btnImportPheno = new Button(tr('Import phenotypes'))
            btnImportPheno.setTooltip(new Tooltip(tr('Pre-fill one row per phenotype already in the image classifications.')))
            btnImportPheno.setOnAction({ e -> importPhenotypes() })
            def btnAddRule = new Button(tr('+ Add type'))
            btnAddRule.setOnAction({ e -> addRuleRow('', [:]) })
            def btnExportRules = new Button(tr('Export rules CSV'))
            btnExportRules.setOnAction({ e ->
                def packed = collectRulesCsv()
                if ((packed.n as int) == 0) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Add at least one named type.'))
                    return
                }
                def chooser = new FileChooser()
                chooser.setTitle(tr('Save phenotype_workflow.csv'))
                chooser.setInitialFileName('phenotype_workflow.csv')
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter('CSV', '*.csv'))
                def file = chooser.showSaveDialog(qupath.getStage())
                if (file == null) return
                file.setText(packed.csv as String, 'UTF-8')
                Dialogs.showInfoNotification(tr(PANEL_TITLE), tr('Saved %s rules', packed.n))
            })
            def btnImportRules = new Button(tr('Import rules CSV'))
            btnImportRules.setOnAction({ e ->
                def chooser = new FileChooser()
                chooser.setTitle(tr('Load phenotype_workflow.csv'))
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter('CSV', '*.csv'))
                def file = chooser.showOpenDialog(qupath.getStage())
                if (file == null) return
                try {
                    loadRulesCsv(file)
                    comboMethod.getSelectionModel().select('phenotype')
                    Dialogs.showInfoNotification(tr(PANEL_TITLE), tr('Loaded %s rules', rulesRows.size()))
                } catch (Exception ex) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), ex.message ?: ex.toString())
                }
            })

            def rulesScroll = new ScrollPane(rulesBox)
            rulesScroll.setFitToWidth(true)
            rulesScroll.setPrefHeight(300)
            def rulesPanel = new VBox(6,
                    ruleHint,
                    new HBox(8, btnFillTemplate, btnImportPheno, btnAddRule, btnImportRules, btnExportRules),
                    rulesScroll)
            rulesPanel.setPadding(new Insets(4, 0, 4, 0))

            def syncRulesEnabled = {
                boolean on = comboMethod.getValue() == 'phenotype'
                rulesPanel.setDisable(!on)
                rulesPanel.setOpacity(on ? 1.0 : 0.45)
            }
            comboMethod.valueProperty().addListener({ o, ov, nv -> syncRulesEnabled() })
            syncRulesEnabled()

            def logArea = new TextArea()
            logArea.setEditable(false)
            logArea.setPrefRowCount(12)
            logArea.setWrapText(true)
            def previewBox = new HBox(8)
            previewBox.setPrefHeight(220)
            def comboClusterScope = new ComboBox<String>()
            comboClusterScope.getItems().addAll('All cells', 'Selected annotation')
            // Items stay English (compared below); only the display is translated
            comboClusterScope.setConverter([toString: { String s -> s == null ? '' : tr(s) }, fromString: { String s -> s }] as javafx.util.StringConverter<String>)
            comboClusterScope.getSelectionModel().selectFirst()
            comboClusterScope.setTooltip(new Tooltip(
                    tr('Which cells scimap runs on. "Selected annotation" uses the annotation(s) selected in the viewer.')))
            def btnRunCluster = new Button(tr('Run scimap figures'))
            def btnStopCluster = new Button(tr('Stop'))
            btnStopCluster.setDisable(true)
            def btnOpenOut = new Button(tr('Open output folder'))
            btnOpenOut.setDisable(true)

            // Live status banner + elapsed timer, so a quiet log (leiden/UMAP are silent for
            // minutes) still shows the run is alive, which stage it is in, and when it ends.
            def labelClusterStatus = new Label(tr('Idle.'))
            labelClusterStatus.setWrapText(true)
            labelClusterStatus.setStyle('-fx-font-weight: bold;')
            def clusterState = [startMs: 0L, stage: '', stopped: false]
            def clusterTimer = new javafx.animation.Timeline(
                    new javafx.animation.KeyFrame(javafx.util.Duration.seconds(1), { ev ->
                        long s = (long) ((System.currentTimeMillis() - (clusterState.startMs as long)) / 1000)
                        // 'Running…' on its own, so the end of the run can recognise it in either language
                        labelClusterStatus.setText(tr('Running…') + String.format(' %d:%02d%s',
                                (int) (s / 60), (int) (s % 60),
                                clusterState.stage ? '  ·  ' + clusterState.stage : ''))
                    } as javafx.event.EventHandler))
            clusterTimer.setCycleCount(javafx.animation.Animation.INDEFINITE)

            def appendLog = { String line ->
                Platform.runLater {
                    logArea.appendText(line + '\n')
                    // Surface the current phase from the python log into the banner.
                    def s = line as String
                    if (s.startsWith('STAGE|')) clusterState.stage = s.substring(6).trim()
                    else if (s.startsWith('INFO|')) clusterState.stage = s.substring(5).trim()
                }
            }

            def stopCluster = {
                clusterState.stopped = true
                try { (state.scimapProc as Process)?.destroyForcibly() } catch (Exception ignored) {}
            }
            btnStopCluster.setOnAction({ e -> stopCluster() })

            def findScimapScript = {
                def prefs = java.util.prefs.Preferences.userRoot().node('qupath/spatial-figures')
                def remembered = prefs.get('scimap_script', null)
                if (remembered && new File(remembered).isFile()) return new File(remembered)

                // Packaged as an extension, this helper travels inside the jar, where
                // Python cannot run it -- so write it out once and use that copy. The
                // paths below assume the script sits in a checkout next to this file,
                // which is true when running as a script and never true from a jar.
                // Running as a script there is no such resource, so this falls through.
                try {
                    def res = ScimapFinder.class.getClassLoader()
                            .getResourceAsStream('qupath/ext/spatialtoolkit/scimap_run.py')
                    if (res != null) {
                        def dir = new File(System.getProperty('java.io.tmpdir'), 'qupath-spatial-toolkit')
                        dir.mkdirs()
                        def out = new File(dir, 'scimap_run.py')
                        // Rewritten every time, so an upgraded jar cannot leave a stale copy.
                        res.withStream { s -> out.withOutputStream { o -> o << s } }
                        if (out.isFile() && out.length() > 0)
                            return out
                    }
                } catch (Exception ignored) {
                }

                def guesses = [
                        new File('spatial-figures/scimap_run.py'),
                        new File('scimap_run.py'),
                        new File(System.getProperty('user.dir'), 'spatial-figures/scimap_run.py'),
                        new File(System.getProperty('user.dir'), 'scimap_run.py')
                ]
                def hit = guesses.find { it.isFile() }
                if (hit != null) {
                    ScimapFinder.rememberScript(hit.absolutePath)
                    return hit
                }
                return null
            }

            btnRunCluster.setOnAction({ e ->
                if (!state.running.compareAndSet(false, true)) return
                def env = comboPython.getSelectionModel().getSelectedItem()
                if (env == null || !env.usable) {
                    state.running.set(false)
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Select a usable Python with scimap first.'))
                    return
                }
                def markers = selectedMarkers()
                if (markers.isEmpty()) {
                    state.running.set(false)
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Select markers on the Data tab first.'))
                    return
                }
                def method = comboMethod.getValue()
                def packedRules = collectRulesCsv()
                if (method == 'phenotype' && (packedRules.n as int) == 0) {
                    state.running.set(false)
                    Dialogs.showErrorMessage(tr(PANEL_TITLE),
                            tr('Label source is phenotype, but no types are defined.\n\nClick Fill starter template or Import phenotypes, then name each row and set its markers (✓ positive / – negative).'))
                    return
                }
                if (method == 'phenotype' && (state.thresholdsFile == null || !(state.thresholdsFile as File).isFile())) {
                    state.running.set(false)
                    Dialogs.showErrorMessage(tr(PANEL_TITLE),
                            tr('Phenotype mode needs thresholds from Phenotype Caller.\n\n1) Phenotype Caller → set gates → Apply classifications\n   (auto-saves phenotype_thresholds.csv next to the image entry)\n2) Data tab → Find from project (or reopen this panel to auto-load)\n3) Keep “Rescale intensities with thresholds” checked\n\nOr Load thresholds CSV… if you already have one.'))
                    return
                }
                if (method == 'phenotype' && !cbUseThr.isSelected()) {
                    state.running.set(false)
                    Dialogs.showErrorMessage(tr(PANEL_TITLE),
                            tr('Phenotype mode needs “Rescale intensities with thresholds” checked,\notherwise almost every cell looks marker-positive at gate 0.5.'))
                    return
                }
                def script = findScimapScript()
                if (script == null) {
                    def chooser = new FileChooser()
                    chooser.setTitle(tr('Locate scimap_run.py (ships next to this script)'))
                    chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter('Python', '*.py'))
                    script = chooser.showOpenDialog(qupath.getStage())
                    if (script == null) {
                        state.running.set(false)
                        return
                    }
                    ScimapFinder.rememberScript(script.absolutePath)
                }

                def dirChooser = new DirectoryChooser()
                dirChooser.setTitle(tr('Choose output folder for figures'))
                def outDir = dirChooser.showDialog(qupath.getStage())
                if (outDir == null) {
                    state.running.set(false)
                    return
                }

                logArea.clear()
                previewBox.getChildren().clear()
                btnRunCluster.setDisable(true)
                ScimapFinder.remember(env.path)

                // Resolve the cell set on the FX thread (touches the hierarchy) before the
                // background run: whole image, or the selected annotation(s).
                def clusterScopeCells = detections
                if (comboClusterScope.getValue() == 'Selected annotation') {
                    clusterScopeCells = cellsInScope()
                    if ((state.scopeAnns as List)?.isEmpty() || clusterScopeCells.isEmpty()) {
                        Dialogs.showErrorMessage(tr(PANEL_TITLE),
                                tr('No annotation selected (or it has no cells). Select one, or choose "All cells".'))
                        btnRunCluster.setDisable(false)
                        state.running.set(false)
                        return
                    }
                }

                clusterState.startMs = System.currentTimeMillis()
                clusterState.stage = tr('starting')
                clusterState.stopped = false
                btnStopCluster.setDisable(false)
                clusterTimer.playFromStart()

                Thread.start {
                    try {
                        def work = File.createTempFile('spatial-figures-', '')
                        work.delete()
                        work.mkdirs()
                        def scopeCells = clusterScopeCells
                        def table = buildCellTable(markers, compartmentMap(), scopeCells)
                        writeCsvTable(new File(work, 'cells.csv'), table.header as List, table.rows as List)
                        if (state.thresholdsFile != null && (state.thresholdsFile as File).isFile()) {
                            new File(work, 'thresholds.csv').setText(
                                    (state.thresholdsFile as File).getText('UTF-8'), 'UTF-8')
                        } else {
                            new File(work, 'thresholds.csv').setText(
                                    'marker,compartment,measurement,threshold,log_scale,positive,total\n', 'UTF-8')
                        }
                        // Always write workflow so the user can re-use it; required for phenotype mode
                        new File(work, 'phenotype_workflow.csv').setText(packedRules.csv as String, 'UTF-8')
                        new File(outDir, 'phenotype_workflow.csv').setText(packedRules.csv as String, 'UTF-8')

                        def params = new StringBuilder()
                        params.append('outdir|').append(outDir.absolutePath).append('\n')
                        params.append('markers|').append(markers.join(',')).append('\n')
                        params.append('use_thresholds|').append(cbUseThr.isSelected() ? '1' : '0').append('\n')
                        params.append('do_umap|').append(cbUmap.isSelected() ? '1' : '0').append('\n')
                        params.append('do_interaction|').append(cbInteract.isSelected() ? '1' : '0').append('\n')
                        params.append('method|').append(method).append('\n')
                        params.append('min_class_count|').append(spinMinClass.getValue()).append('\n')
                        params.append('radius_um|').append(spinRadius.getValue()).append('\n')
                        params.append('leiden_resolution|').append(spinLeiden.getValue()).append('\n')
                        params.append('label_key|phenotype\n')
                        // Language of scimap_run.py's own log lines
                        params.append('lang|').append(I18n.lang()).append('\n')
                        new File(work, 'params.txt').setText(params.toString(), 'UTF-8')

                        appendLog(tr('Work dir: %s', work.absolutePath))
                        appendLog(tr('Output: %s', outDir.absolutePath))
                        appendLog(tr('Python: %s', env.path))
                        appendLog(tr('Method: %s', tr(method as String)) + (method == 'phenotype' ? tr(' (%s rules)', packedRules.n) : ''))
                        def (int rc, String out) = ScimapFinder.run(
                                [env.path, script.absolutePath, work.absolutePath], 3600,
                                { p -> state.scimapProc = p },
                                { line -> appendLog(line as String) })
                        appendLog(tr('Exit code: %s', rc))
                        state.scimapProc = null

                        Platform.runLater {
                            clusterTimer.stop()
                            btnStopCluster.setDisable(true)
                            long secs = (long) ((System.currentTimeMillis() - (clusterState.startMs as long)) / 1000)
                            def mmss = String.format('%d:%02d', (int) (secs / 60), (int) (secs % 60))
                            if (clusterState.stopped)
                                labelClusterStatus.setText(tr('Stopped after %s.', mmss))
                            else if (rc == 0)
                                labelClusterStatus.setText(tr('✓ Done in %s — figures in %s (Open output folder).', mmss, outDir.getName()))
                            else
                                labelClusterStatus.setText(tr('✗ Failed (exit %s) after %s — see log below.', rc, mmss))
                            state.lastOutDir = outDir
                            btnOpenOut.setDisable(false)
                            // Preview available PNGs
                            ['heatmap.png', 'spatial_phenotype.png', 'umap.png', 'interaction.png'].each { name ->
                                def f = new File(outDir, name)
                                if (!f.isFile()) return
                                try {
                                    def img = new javafx.scene.image.Image(f.toURI().toString(), 200, 200, true, true)
                                    def iv = new ImageView(img)
                                    iv.setFitWidth(200)
                                    iv.setPreserveRatio(true)
                                    previewBox.getChildren().add(new VBox(2, new Label(name), iv))
                                } catch (Exception ignored) {}
                            }
                            if (rc == 0 && cbWriteBack.isSelected()) {
                                try {
                                    def labels = new File(outDir, 'cluster_labels.csv')
                                    if (labels.isFile()) {
                                        def map = new LinkedHashMap<String, String>()
                                        def umap = new HashMap<String, double[]>()
                                        def lines = labels.readLines('UTF-8')
                                        for (int i = 1; i < lines.size(); i++) {
                                            def f = splitCsvLine(lines[i])
                                            if (f.size() < 2) continue
                                            def id = f[0].trim()
                                            map.put(id, f[1].trim())
                                            if (f.size() >= 4 && f[2] && f[3]) {
                                                try {
                                                    umap.put(id, [Double.parseDouble(f[2]), Double.parseDouble(f[3])] as double[])
                                                } catch (NumberFormatException ignored) {
                                                }
                                            }
                                        }
                                        // Never call Groovy .unique() on map.values() — that view is
                                        // unmodifiable and throws UnsupportedOperationException.
                                        def uniq = new ArrayList<String>(new TreeSet<String>(map.values()))
                                        def ordinal = new LinkedHashMap<String, Double>()
                                        uniq.eachWithIndex { String lab, int i ->
                                            ordinal.put(lab, (i + 1) as double)
                                        }
                                        int n = 0
                                        for (PathObject det : detections) {
                                            def lab = map.get(det.getID().toString())
                                            if (lab == null) continue
                                            det.getMeasurementList().put(CLUSTER_MEAS, ordinal.get(lab) as double)
                                            n++
                                        }
                                        // UMAP from this run replaces any earlier one, so the
                                        // Phenotype viewer never mixes two embeddings
                                        int nUmap = 0
                                        if (!umap.isEmpty()) {
                                            for (PathObject det : detections) {
                                                det.getMeasurementList().removeMeasurements(UMAP_MEAS_X, UMAP_MEAS_Y)
                                                double[] xy = umap.get(det.getID().toString())
                                                if (xy == null) continue
                                                det.getMeasurementList().put(UMAP_MEAS_X, xy[0])
                                                det.getMeasurementList().put(UMAP_MEAS_Y, xy[1])
                                                nUmap++
                                            }
                                        }
                                        viewer.getHierarchy().fireHierarchyChangedEvent(null)
                                        try {
                                            def legend = new File(outDir, 'cluster_legend.csv')
                                            def counts = new LinkedHashMap<String, Integer>()
                                            for (String lab : map.values())
                                                counts.put(lab, (counts.get(lab) ?: 0) + 1)
                                            def sb = new StringBuilder('ordinal,cluster,n_cells_in_writeback\n')
                                            for (String lab : uniq) {
                                                sb.append(ordinal.get(lab) as int).append(',')
                                                        .append(escCsv(lab)).append(',')
                                                        .append(counts.get(lab) ?: 0).append('\n')
                                            }
                                            legend.setText(sb.toString(), 'UTF-8')
                                        } catch (Exception ignored) {}
                                        // Same record format as the Phenotype Caller's image settings
                                        def legendProp = new StringBuilder()
                                        for (String lab : uniq) {
                                            if (legendProp.length() > 0) legendProp.append('\u001E')
                                            legendProp.append(String.valueOf(ordinal.get(lab) as int)).append('\u001F').append(lab)
                                        }
                                        imageData.setProperty(CLUSTER_LEGEND_KEY, legendProp.toString())
                                        appendLog(tr('Wrote \'%s\' on %s cells (ordinal 1..%s).', CLUSTER_MEAS, n, uniq.size()))
                                        if (nUmap > 0)
                                            appendLog(tr('Wrote UMAP (\'%s\', \'%s\') on %s cells — open Phenotyping → Phenotype viewer → Plot: UMAP.', UMAP_MEAS_X, UMAP_MEAS_Y, nUmap))
                                        appendLog(tr('Legend: %s', uniq.collect { "${ordinal.get(it) as int}=${it}" }.join(', ')))
                                        appendLog(tr('Name phenotypes from heatmap.png / cluster_summary.csv — QuPath combo classes are often too fine-grained; rare ones are merged to Other when Min cells/class > 0.'))
                                    }
                                } catch (Exception wbEx) {
                                    appendLog(tr('WARN|write-back failed: %s', wbEx.message))
                                    wbEx.printStackTrace()
                                }
                            }
                            if (rc == 0)
                                Dialogs.showInfoNotification(tr(PANEL_TITLE), tr('Figures written to %s', outDir.getName()))
                            else
                                Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('scimap run failed (exit %s). See the log.', rc))
                        }
                    } catch (Exception ex) {
                        appendLog(tr('ERROR: %s', ex.message))
                        Platform.runLater {
                            Dialogs.showErrorMessage(tr(PANEL_TITLE), ex.message ?: ex.toString())
                        }
                    } finally {
                        state.running.set(false)
                        state.scimapProc = null
                        Platform.runLater {
                            clusterTimer.stop()
                            btnStopCluster.setDisable(true)
                            btnRunCluster.setDisable(false)
                            if (labelClusterStatus.getText()?.startsWith(tr('Running…')))
                                labelClusterStatus.setText(tr('Stopped or errored — see log.'))
                        }
                    }
                }
            })

            btnOpenOut.setOnAction({ e ->
                if (state.lastOutDir == null) return
                try {
                    java.awt.Desktop.getDesktop().open(state.lastOutDir as File)
                } catch (Exception ex) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), ex.message)
                }
            })

            def clusterBox = new VBox(10,
                    new HBox(8, btnScanPy, btnBrowsePy, progressPy),
                    comboPython,
                    labelPyAdvice,
                    new Separator(),
                    new HBox(10, new Label(tr('Label source:')), comboMethod,
                            new Label(tr('Min cells/class:')), spinMinClass,
                            new Label(tr('Leiden res:')), spinLeiden,
                            new Label(tr('Interaction radius µm:')), spinRadius),
                    new HBox(10, cbUseThr, cbUmap, cbInteract, cbWriteBack),
                    new Label(tr('phenotype = your marker rules (recommended). classification = QuPath combo classes. leiden = unsupervised.')),
                    rulesPanel,
                    new HBox(8, new Label(tr('Cells:')), comboClusterScope, btnRunCluster, btnStopCluster, btnOpenOut),
                    labelClusterStatus,
                    logArea,
                    new Label(tr('Previews')),
                    new ScrollPane(previewBox))
            clusterBox.setPadding(new Insets(10))
            VBox.setVgrow(logArea, Priority.ALWAYS)
            def scrollCluster = new ScrollPane(clusterBox)
            scrollCluster.setFitToWidth(true)

            // Starter rules so the table is not empty on first open
            try { fillRuleTemplate() } catch (Exception ignored) {}

            // ---- Tabs + stage ----------------------------------------------------

            def tabs = new TabPane()
            tabs.getTabs().addAll(
                    new Tab(tr('Data'), scrollData),
                    new Tab(tr('Distance'), scrollDist),
                    new Tab(tr('Proportion'), scrollProp),
                    new Tab(tr('Cluster (scimap)'), scrollCluster))
            tabs.getTabs().each { it.setClosable(false) }
            // The English name is the tab's id; its shown text may be translated
            ['Data', 'Distance', 'Proportion', 'Cluster (scimap)'].eachWithIndex { String id, int i -> tabs.getTabs()[i].setUserData(id) }

            // Track the active tab so scope changes only recompute what is on screen, and
            // catch a stale tab up the moment it is shown.
            def onTabShown = { String name ->
                state.activeTab = name
                if (name == 'Distance' && state.distStale) scheduleDist()
                else if (name == 'Proportion' && state.propStale) scheduleProp()
            }
            tabs.getSelectionModel().selectedItemProperty().addListener({ o, ov, nv ->
                if (nv != null) onTabShown(nv.getUserData() as String)
            })
            onTabShown(tabs.getSelectionModel().getSelectedItem()?.getUserData() as String)

            labelStatus.setText(
                    tr('Follow selection (above) links Data export / Distance / Proportion to annotations clicked in QuPath. Data / Distance / Proportion need no Python; Cluster needs scimap.'))

            def root = new VBox(8, scopeBar, new Separator(), tabs, labelStatus)
            root.setPadding(new Insets(8))
            VBox.setVgrow(tabs, Priority.ALWAYS)

            def stage = new Stage()
            stage.setTitle(tr(PANEL_TITLE))
            stage.setScene(new Scene(root, 1080, 760))
            stage.setOnHidden({
                try {
                    viewer.getHierarchy().getSelectionModel()
                            .removePathObjectSelectionListener(selectionListener)
                } catch (Exception ignored) {}
                // Don't leave a scimap run orphaned in the background after the panel closes.
                try { clusterTimer.stop() } catch (Exception ignored) {}
                try { (state.scimapProc as Process)?.destroyForcibly() } catch (Exception ignored) {}
            })
            if (present != null) present(stage, { !btnStopCluster.isDisabled() })
            else stage.show()

            // Seed scope from whatever is already selected, then draw charts
            refreshScopeFromSelection()
        }
    }
}
