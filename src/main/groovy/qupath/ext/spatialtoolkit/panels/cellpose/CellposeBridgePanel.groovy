package qupath.ext.spatialtoolkit.panels.cellpose

/**
 * Cellpose Bridge for QuPath
 *
 * Runs Cellpose on the current image without asking you to configure anything
 * first.
 *
 * The hard part of using Cellpose from QuPath is not the segmentation, it is
 * getting a working Python environment and pointing the tool at it. So this
 * starts by finding every Python it can, testing each one for a usable Cellpose,
 * and reporting exactly what is wrong with the ones that fail — including the
 * command that would fix them. Nothing is configured by hand.
 *
 * It then segments a small preview region first. Diameter is the parameter that
 * decides whether the result is any good, and checking it on a 512 px crop takes
 * seconds instead of committing to the whole slide and finding out later.
 *
 * Masks come back through ContourTracing, which uses the RegionRequest to place
 * cells at their true slide coordinates.
 *
 * Verified end to end against Cellpose-SAM 4.1.1 on GPU. Tested against
 * QuPath 0.7.0. See README for what is and is not covered by tests.
 */

import java.awt.image.BufferedImage
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import javafx.application.Platform
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Scene
import javafx.scene.control.Button
import javafx.scene.control.CheckBox
import javafx.scene.control.ComboBox
import javafx.scene.control.Label
import javafx.scene.control.ProgressIndicator
import javafx.scene.control.ScrollPane
import javafx.scene.control.Separator
import javafx.scene.control.Spinner
import javafx.scene.control.SpinnerValueFactory
import javafx.scene.control.TextArea
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.Stage
import javafx.stage.Window
import qupath.fx.dialogs.Dialogs
import qupath.lib.analysis.features.ObjectMeasurements
import qupath.lib.analysis.images.ContourTracing
import qupath.lib.analysis.images.SimpleImages
import qupath.lib.images.servers.ImageServer
import qupath.lib.images.servers.WrappedBufferedImageServer
import qupath.lib.objects.CellTools
import qupath.lib.objects.PathCellObject
import qupath.lib.objects.PathObjects
import qupath.lib.objects.PathObject
import qupath.lib.regions.RegionRequest
import static qupath.lib.gui.scripting.QPEx.getCurrentViewer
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


// ---------------------------------------------------------------------------
// Chinese text, keyed by the English it replaces
// ---------------------------------------------------------------------------

class Zh {
    static final Map<String, String> M = [
            'Cellpose bridge': 'Cellpose 桥接',
            // environment discovery
            'not runnable': '无法运行',
            'cellpose not installed': '未安装 cellpose',
            'could not query packages': '无法查询已安装的程序包',
            'cellpose not installed, and Python %s.%s is newer than cellpose supports': '未安装 cellpose，且 Python %s.%s 版本过新，cellpose 尚不支持',
            'probe timed out': '检测超时',
            'No Python with Cellpose was found.': '没有找到装有 Cellpose 的 Python。',
            'The most promising interpreter is:': '最合适的解释器是：',
            'Install Cellpose into it:': '在其中安装 Cellpose：',
            'For GPU, install a CUDA build of PyTorch first — see the Cellpose README.': '如需使用 GPU，请先安装 CUDA 版的 PyTorch，详见 Cellpose 的 README。',
            'Every interpreter found is Python 3.13 or newer, which Cellpose does not\nsupport yet. Create an environment on Python 3.10-3.12, for example:': '找到的解释器都是 Python 3.13 或更新版本，Cellpose 暂不支持。\n请用 Python 3.10-3.12 新建一个环境，例如：',
            'Then reopen this panel; the environment will be found automatically.': '然后重新打开本面板，会自动找到该环境。',
            'Looking for a Python with Cellpose…': '正在查找装有 Cellpose 的 Python…',
            'Searching project folders…': '正在搜索项目文件夹…',
            'Found %s usable environments': '找到 %s 个可用环境',
            'Found %s usable environment': '找到 %s 个可用环境',
            '. GPU is available.': '。GPU 可用。',
            '. No GPU detected, Cellpose will use the CPU.': '。未检测到 GPU，Cellpose 将使用 CPU。',
            '  If yours is missing, try Search project folders.': '如果没有你的环境，请试试“搜索项目文件夹”。',
            'No usable environment found anywhere.': '所有位置都没有找到可用的环境。',
            'None found in the usual places. Try Search project folders.': '常用位置中没有找到。请试试“搜索项目文件夹”。',
            'Probed %s interpreters in %.1f s%s:': '已检测 %s 个解释器，用时 %.1f s%s：',
            ' (deep search)': '（深度搜索）',
            '[ok]   ': '[可用] ',
            '[skip] ': '[跳过] ',
            // measuring
            'could not read tile at (%s, %s)': '无法读取位于 (%s, %s) 的分块',
            'preparing tile at (%s, %s): %s: %s': '准备位于 (%s, %s) 的分块时出错：%s: %s',
            'addIntensityMeasurements returned no measurements': 'addIntensityMeasurements 没有返回任何测量值',
            'measuring a cell: %s: %s': '测量细胞时出错：%s: %s',
            'tile failed: %s': '分块处理失败：%s',
            // controls
            'Open an image before running this script.': '请先打开一张图像再运行此脚本。',
            '(none)': '（无）',
            'Use GPU': '使用 GPU',
            'Measure intensities after segmenting': '分割后测量强度',
            'Replace cells already in the region': '替换区域内已有的细胞',
            '0 = keep the outlines as Cellpose returned them. The cells will have no nucleus, so only whole-object intensities can be measured.': '0 = 保留 Cellpose 返回的轮廓。这些细胞没有细胞核，只能测量整个对象的强度。',
            ' (%.2f µm)': '（%.2f µm）',
            'max cell/nucleus is 1, so that cap is off and the whole distance is applied.': '细胞/细胞核最大比为 1，不设上限，按设定距离完整扩展。',
            'max cell/nucleus %.1f allows at most %.1f px of growth on a %.0f px nucleus, so the expansion is limited to %.1f px and the %s px asked for is not reached. Raise max cell/nucleus, or set it to 1 to switch the cap off.': '细胞/细胞核最大比为 %.1f 时，最多只能扩展 %.1f px（细胞核 %.0f px），因此扩展被限制在 %.1f px，达不到设定的 %s px。请调高细胞/细胞核最大比，或设为 1 取消此上限。',
            'max cell/nucleus %.1f allows up to %.1f px of growth on a %.0f px nucleus, so it does not limit this expansion.': '细胞/细胞核最大比为 %.1f 时，最多可扩展 %.1f px（细胞核 %.0f px），不会限制本次扩展。',
            'max cell/nucleus %.1f caps growth at %.0f%% of each nucleus\'s own radius, and with diameter 0 that radius is whatever Cellpose estimates per nucleus, so the limit cannot be shown as a fixed number of pixels. Set it to 1 to switch the cap off.': '细胞/细胞核最大比 %.1f 把扩展上限设为每个细胞核自身半径的 %.0f%%；直径为 0 时，半径由 Cellpose 对每个细胞核分别估计，因此无法换算成固定的像素数。设为 1 可取消此上限。',
            'Each nucleus grows by %s px%s, clipped so neighbouring cells do not overlap. Nucleus and cytoplasm are then measured separately, and the Phenotype Caller can gate each marker on whichever compartment suits it. %s': '每个细胞核向外扩展 %s px%s，并经过裁剪，相邻细胞互不重叠。之后细胞核和细胞质分开测量，表型判定可为每个 marker 选择合适的区室设门。%s',
            'cellpose %s ignores the channel flags, so only the nucleus channel is used': 'cellpose %s 不使用通道参数，因此只用细胞核通道',
            'Preview on current view': '在当前视野预览',
            'Measure existing cells': '测量已有细胞',
            'Segment selected region (or whole image)': '分割所选区域（或整张图）',
            'Rescan': '重新扫描',
            'Search project folders…': '搜索项目文件夹…',
            'model': '模型',
            'diameter': '直径',
            'flow': 'flow 阈值',
            'cellprob': 'cellprob 阈值',
            'cytoplasm expansion (px)': '细胞质扩展（px）',
            'max cell/nucleus': '细胞/细胞核最大比',
            'size': '大小',
            'tile': '分块',
            'Adds intensities to cells that are already here, without segmenting again': '为已有细胞补测强度，不重新分割',
            '1. Python environment': '1. Python 环境',
            '2. Channels': '2. 通道',
            'Nucleus:': '细胞核：',
            'Cytoplasm:': '细胞质：',
            '3. Parameters': '3. 参数',
            'Diameter 0 lets Cellpose estimate it. Check on a preview before running the whole image.': '直径设为 0 时由 Cellpose 自动估计。请先在预览上确认，再对整张图运行。',
            '4. Run': '4. 运行',
            'Log': '日志',
            // segmentation run
            'Select a usable Python environment first.': '请先选择一个可用的 Python 环境。',
            'Choose at least a nucleus channel.': '请至少选择一个细胞核通道。',
            'Preview: region %sx%s at (%s, %s)': '预览：区域 %sx%s，位于 (%s, %s)',
            'Full run: region %sx%s at (%s, %s)': '完整运行：区域 %sx%s，位于 (%s, %s)',
            'Step 1/4 — cutting %s tile(s) of up to %s px (%s px margin)': '步骤 1/4 — 切分为 %s 个分块，每块最大 %s px（重叠边距 %s px）',
            'Writing tiles %s/%s': '正在写出分块 %s/%s',
            '  wrote %s PNG (%.1f MB total)': '  已写出 %s 个 PNG（共 %.1f MB）',
            'Step 2/4 — running Cellpose (%s)': '步骤 2/4 — 运行 Cellpose（%s）',
            'Cellpose is running…': 'Cellpose 正在运行…',
            '  Cellpose finished in %.0f s': '  Cellpose 运行完毕，用时 %.0f s',
            '  cellpose exited with code %s': '  cellpose 已退出，返回码 %s',
            'Cellpose failed (exit %s)': 'Cellpose 运行失败（返回码 %s）',
            'Cellpose ran out of system memory (RAM, not GPU memory).': 'Cellpose 系统内存不足（是内存 RAM，不是显存）。',
            'This is usually QuPath rather than Cellpose: the JVM is capped at half\nthe machine\'s RAM and never releases what it has taken, so a long\nsession starves the Cellpose process.': '这通常是 QuPath 而不是 Cellpose 造成的：JVM 最多占用本机一半内存，占用后不会释放，所以 QuPath 运行久了，Cellpose 进程就分不到内存。',
            'Save the project, restart QuPath, and run this first. Lowering the tile\nsize also reduces what Cellpose needs per image.': '请保存项目，重启 QuPath，然后先运行这一步。调小分块大小也能降低 Cellpose 每张图所需的内存。',
            'Cellpose ran out of GPU memory.': 'Cellpose 显存不足。',
            'Lower the tile size, or untick Use GPU to fall back to the CPU.': '请调小分块大小，或取消勾选“使用 GPU”改用 CPU。',
            'Cellpose failed (exit %s). See the log.': 'Cellpose 运行失败（返回码 %s）。详见日志。',
            'Step 3/4 — reading masks and measuring intensities': '步骤 3/4 — 读取掩膜并测量强度',
            'tile %s: %s': '分块 %s：%s',
            'Processing tiles %s/%s': '正在处理分块 %s/%s',
            'Growing nuclei into cells…': '正在将细胞核扩展为细胞…',
            '  grew %s nuclei into %s cells by %.1f px in %.1f s': '  已将 %s 个细胞核扩展为 %s 个细胞，扩展 %.1f px，用时 %.1f s',
            '  ! %s nuclei could not be expanded and were dropped': '  ! %s 个细胞核无法扩展，已舍弃',
            'Measuring nucleus and cytoplasm…': '正在测量细胞核和细胞质…',
            'Measuring compartments, tile %s/%s': '正在测量各区室，分块 %s/%s',
            '  measured intensities on %s cells': '  已测量 %s 个细胞的强度',
            '  measured intensities on %s of %s cells': '  已测量 %s 个细胞的强度（共 %s 个）',
            'Segmentation worked, but measuring intensities failed:': '分割成功，但测量强度失败：',
            'The cells were still added. See the log for detail.': '细胞仍已添加。详见日志。',
            '  dropped %s cells outside the selected annotation': '  舍弃了所选标注之外的 %s 个细胞',
            '  %s cells in %.1f s (%s dropped as overlap duplicates)': '  共 %s 个细胞，用时 %.1f s（另有 %s 个重叠区重复细胞已舍弃）',
            'Step 4/4 — adding cells to the image': '步骤 4/4 — 将细胞添加到图像',
            'Cellpose ran but produced no cells. Try adjusting the diameter.': 'Cellpose 已运行，但没有得到任何细胞。请尝试调整直径。',
            '  replaced %s cell(s) already in the region': '  替换了区域内已有的 %s 个细胞',
            'Done — %s cells are in the image.': '完成 — 已向图像添加 %s 个细胞。',
            'Done — %s cells': '完成 — %s 个细胞',
            'Added %s cells from the preview region, replacing %s.': '已从预览区域添加 %s 个细胞，替换了原有的 %s 个。',
            'Added %s cells from the preview region.': '已从预览区域添加 %s 个细胞。',
            'Added %s cells, replacing %s.': '已添加 %s 个细胞，替换了原有的 %s 个。',
            'Added %s cells.': '已添加 %s 个细胞。',
            '  error: %s': '  错误：%s',
            // measuring existing cells
            'There are no cells in this image yet.': '这张图中还没有细胞。',
            'Measuring %s existing cells…': '正在测量 %s 个已有细胞…',
            '  %s have a nucleus, so nucleus, cytoplasm, membrane and whole cell are measured': '  其中 %s 个有细胞核，将分别测量细胞核、细胞质、细胞膜和整个细胞',
            '  these are outlines without a nucleus, so only whole-object intensities are measured': '  这些是没有细胞核的轮廓，只测量整个对象的强度',
            '  tile %s/%s, %s cells': '  分块 %s/%s，%s 个细胞',
            'measured %s cells in %.1f s; %s of %s now carry measurements': '已测量 %s 个细胞，用时 %.1f s；%s / %s 个细胞现已带有测量值',
            'No measurements could be added. See the log.': '未能添加任何测量值。详见日志。',
            '%s of %s cells now carry intensity measurements.': '%s / %s 个细胞现已带有强度测量值。',
    ]
}


// ---------------------------------------------------------------------------
// Finding a usable Python
// ---------------------------------------------------------------------------

class PythonEnv {
    String path
    String pythonVersion
    String cellposeVersion
    int cellposeMajor = 0   // 4 for Cellpose-SAM, 3 for the cyto/nuclei models
    boolean torchCuda
    String problem          // null when the environment is usable

    boolean isUsable() { problem == null }

    /** Models this Cellpose offers. v4 replaced the cyto family with one SAM model. */
    List<String> models() {
        return cellposeMajor >= 4 ? ['cpsam', 'cpsam_v2', 'cpdino'] : ['cyto3', 'cyto2', 'cyto', 'nuclei']
    }

    /** v4 ignores --chan/--chan2, so there is no point offering a cytoplasm channel. */
    boolean usesChannelFlags() { cellposeMajor < 4 }

    /** A short name for the dropdown. */
    String describe() {
        if (usable)
            return "${label()}   —   Python ${pythonVersion}, cellpose ${cellposeVersion}${torchCuda ? ', GPU' : ', CPU'}"
        return "${label()}   —   Python ${pythonVersion ?: '?'}, ${problem}"
    }

    /** The environment name rather than the whole path, which is usually long. */
    String label() {
        def f = new File(path)
        def parent = f.getParentFile()
        // .../envs/cellpose-sam/python.exe  or  .../myproj/.venv/Scripts/python.exe
        if (parent?.getName()?.equalsIgnoreCase('Scripts')) {
            def venv = parent.getParentFile()
            def proj = venv?.getParentFile()
            return proj ? "${proj.getName()}/${venv.getName()}" : (venv?.getName() ?: path)
        }
        return parent?.getName() ?: path
    }

    String toString() { describe() }
}


class PythonFinder {

    /** Run a command with a timeout; returns [exitCode, stdout+stderr]. */
    static List run(List<String> cmd, long timeoutSeconds) {
        return run(cmd, timeoutSeconds, null)
    }

    /**
     * Run a command with a timeout, streaming each output line to onLine as it
     * arrives. Cellpose prints a live progress bar, and without streaming it
     * only appears once the whole run has finished, which reads as a freeze.
     */
    static List run(List<String> cmd, long timeoutSeconds, Closure onLine) {
        try {
            def pb = new ProcessBuilder(cmd)
            pb.redirectErrorStream(true)
            def proc = pb.start()
            def out = new StringBuilder()
            def reader = new Thread({
                proc.inputStream.eachLine { line ->
                    out.append(line).append('\n')
                    if (onLine != null) {
                        try {
                            onLine.call(line)
                        } catch (Exception ignored) {
                        }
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

    /** The interpreter inside a virtualenv or conda env directory, if there is one. */
    private static File interpreterIn(File dir) {
        if (dir == null || !dir.isDirectory())
            return null
        def win = new File(dir, 'Scripts/python.exe')
        if (win.isFile()) return win
        def conda = new File(dir, 'python.exe')
        if (conda.isFile()) return conda
        def unix = new File(dir, 'bin/python')
        if (unix.isFile()) return unix
        return null
    }

    /**
     * Recursively look for virtualenvs under a root, bounded by depth and a
     * wall-clock budget so a deep project tree cannot stall the panel.
     */
    private static void scanForVenvs(File root, int depth, long deadline, Set<String> out) {
        if (root == null || !root.isDirectory() || depth < 0 || System.currentTimeMillis() > deadline)
            return
        def name = root.getName()
        // Never descend into these; they are large and never hold an env we want
        if (name in ['node_modules', '.git', '__pycache__', 'site-packages', '.cache'])
            return
        def here = interpreterIn(root)
        if (here != null) {
            out.add(here.absolutePath)
            return          // an env does not contain other envs
        }
        def children = root.listFiles({ f -> f.isDirectory() } as FileFilter)
        if (children == null)
            return
        for (File c : children) {
            if (System.currentTimeMillis() > deadline) return
            scanForVenvs(c, depth - 1, deadline, out)
        }
    }

    /**
     * Candidate interpreters.
     *
     * Cellpose ends up in a lot of places: conda and micromamba environments,
     * uv-managed runtimes, project-local .venv folders, and the per-user
     * Python that python.org installs under LOCALAPPDATA. Fixed lists miss most
     * of them, so this combines known locations with a bounded search of the
     * roots the user actually keeps projects in.
     */
    static List<String> candidates(List<String> extraRoots = []) {
        def out = new LinkedHashSet<String>()
        def home = System.getProperty('user.home')
        def localAppData = System.getenv('LOCALAPPDATA') ?: "${home}/AppData/Local"
        def appData = System.getenv('APPDATA') ?: "${home}/AppData/Roaming"

        // Whatever the user picked last time
        def remembered = java.util.prefs.Preferences.userRoot()
                .node('qupath/cellpose-bridge').get('python', null)
        if (remembered && new File(remembered).isFile())
            out.add(remembered)

        // Conda / mamba style roots, wherever they live
        def condaRoots = []
        ["${home}/anaconda3", "${home}/miniconda3", "${home}/miniforge3", "${home}/mambaforge",
         "${home}/micromamba", 'C:/ProgramData/anaconda3', 'C:/ProgramData/miniconda3',
         'C:/ProgramData/miniforge3'].each { condaRoots.add(it as String) }
        // ... and any the user pointed us at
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

        // uv-managed runtimes
        ["${appData}/uv/python", "${localAppData}/uv/python"].each { root ->
            new File(root as String).listFiles({ f -> f.isDirectory() } as FileFilter)?.each {
                def p = interpreterIn(it)
                if (p != null) out.add(p.absolutePath)
            }
        }

        // python.org per-user installs, and all-users installs
        new File("${localAppData}/Programs/Python").listFiles({ f -> f.isDirectory() } as FileFilter)?.each {
            def p = new File(it, 'python.exe')
            if (p.isFile()) out.add(p.absolutePath)
        }
        (8..15).each { minor ->
            ["C:/Python3${minor}/python.exe", "C:/Program Files/Python3${minor}/python.exe"].each {
                if (new File(it as String).isFile()) out.add(it as String)
            }
        }

        // Project-local virtualenvs. Bounded so this never becomes a disk crawl.
        long deadline = System.currentTimeMillis() + 20_000
        extraRoots.each { r -> scanForVenvs(new File(r as String), 4, deadline, out) }

        // Whatever is on PATH, last
        ['python', 'python3'].each { out.add(it) }
        return out.toList()
    }

    /** Roots worth searching for project virtualenvs, by default. */
    static List<String> defaultSearchRoots() {
        def out = []
        def home = System.getProperty('user.home')
        out.add(home)
        // Any other fixed drive's top level often holds project trees
        File.listRoots().each { r ->
            def p = r.getAbsolutePath()
            if (!p.toUpperCase().startsWith('C')) out.add(p)
        }
        return out
    }

    /** Interrogate one interpreter. Never throws. */
    static PythonEnv probe(String python) {
        def env = new PythonEnv(path: python)
        def (int rc, String ver) = run([python, '--version'], 15)
        if (rc != 0) {
            env.problem = I18n.t(Zh.M, 'not runnable')
            return env
        }
        env.pythonVersion = ver.trim().replaceAll(/^Python\s+/, '')

        // The probe goes into a temp file rather than being passed with -c.
        // On Windows, ProcessBuilder mangles double quotes inside an argument,
        // which silently corrupts an inline script and makes every interpreter
        // look broken. A file has no quoting to get wrong.
        //
        // Output is a pipe-delimited line, not JSON: QuPath bundles groovy-core,
        // groovy-jsr223 and groovy-xml but not groovy-json, so JsonSlurper is
        // unavailable inside the script editor.
        def probeFile = File.createTempFile('qupath-cellpose-probe', '.py')
        probeFile.deleteOnExit()
        // torch is by far the slowest import, so it is only attempted when
        // cellpose is present. Most interpreters on a machine have neither, and
        // this is what keeps a scan of dozens of environments bearable.
        probeFile.setText('''import sys
cu = "0"
try:
    import cellpose
    cp = getattr(cellpose, "version", "?")
except Exception:
    cp = ""
if cp:
    try:
        import torch
        cu = "1" if torch.cuda.is_available() else "0"
    except Exception:
        cu = "0"
print("CPINFO|%d.%d|%s|%s" % (sys.version_info[0], sys.version_info[1], cp, cu))
''', 'UTF-8')

        def (int rc2, String out) = run([python, probeFile.absolutePath], 120)
        probeFile.delete()
        def line = out.readLines().find { it.startsWith('CPINFO|') }
        if (line == null) {
            env.problem = out.contains('ModuleNotFoundError') ? I18n.t(Zh.M, 'cellpose not installed')
                    : I18n.t(Zh.M, 'could not query packages')
            return env
        }
        def fields = line.split('\\|', -1)
        String cpVersion = fields.length > 2 ? fields[2] : ''
        env.torchCuda = fields.length > 3 && fields[3] == '1'
        if (cpVersion.isEmpty()) {
            // The most common reason, and the one with a specific fix
            def parts = (env.pythonVersion ?: '0.0').tokenize('.')
            int major = parts[0] as Integer
            int minor = parts.size() > 1 ? parts[1] as Integer : 0
            if (major > 3 || (major == 3 && minor >= 13))
                env.problem = I18n.t(Zh.M, 'cellpose not installed, and Python %s.%s is newer than cellpose supports',
                        major, minor)
            else
                env.problem = I18n.t(Zh.M, 'cellpose not installed')
            return env
        }
        env.cellposeVersion = cpVersion
        try {
            env.cellposeMajor = cpVersion.tokenize('.')[0] as Integer
        } catch (Exception ignored) {
            env.cellposeMajor = 0
        }
        return env
    }

    /**
     * Probe every candidate, in parallel. A machine can easily hold a dozen
     * environments and each probe imports torch, so doing this serially would
     * take the better part of a minute.
     */
    static List<PythonEnv> findAll(List<String> extraRoots = defaultSearchRoots()) {
        def cands = candidates(extraRoots)
        def pool = java.util.concurrent.Executors.newFixedThreadPool(
                Math.min(8, Math.max(2, Runtime.getRuntime().availableProcessors())))
        try {
            def futures = cands.collect { c -> pool.submit({ probe(c) } as java.util.concurrent.Callable) }
            def envs = []
            futures.eachWithIndex { f, i ->
                try {
                    envs.add(f.get(180, java.util.concurrent.TimeUnit.SECONDS))
                } catch (Exception ignored) {
                    envs.add(new PythonEnv(path: cands[i], problem: I18n.t(Zh.M, 'probe timed out')))
                }
            }
            // One entry per distinct interpreter. The same python.exe is often
            // reachable by several routes (a remembered path, a scan hit, a
            // symlinked uv runtime), so compare resolved paths, not strings.
            def seen = new HashSet<String>()
            return envs.findAll {
                String key
                try {
                    key = new File(it.path).getCanonicalPath().toLowerCase()
                } catch (Exception ignored) {
                    key = it.path.toLowerCase()
                }
                return seen.add(key)
            }
                    .sort { a, b ->
                        int byUsable = (a.usable ? 0 : 1) <=> (b.usable ? 0 : 1)
                        if (byUsable != 0) return byUsable
                        return (b.cellposeVersion ?: '') <=> (a.cellposeVersion ?: '')
                    }
        } finally {
            pool.shutdownNow()
        }
    }

    /** Remember the chosen interpreter so the next run starts with it. */
    static void remember(String python) {
        try {
            java.util.prefs.Preferences.userRoot().node('qupath/cellpose-bridge').put('python', python)
        } catch (Exception ignored) {
        }
    }

    /** Instructions for getting a working environment, given what was found. */
    static String advice(List<PythonEnv> envs) {
        if (envs.any { it.usable })
            return ''
        def best = envs.find { it.pythonVersion && !(it.pythonVersion ==~ /^3\.1[3-9].*/) }
        def sb = new StringBuilder()
        sb.append(I18n.t(Zh.M, 'No Python with Cellpose was found.')).append('\n\n')
        if (best) {
            sb.append(I18n.t(Zh.M, 'The most promising interpreter is:'))
                    .append("\n  ${best.path}  (Python ${best.pythonVersion})\n\n")
            sb.append(I18n.t(Zh.M, 'Install Cellpose into it:'))
                    .append("\n  \"${best.path}\" -m pip install cellpose\n\n")
            sb.append(I18n.t(Zh.M, 'For GPU, install a CUDA build of PyTorch first — see the Cellpose README.')).append('\n')
        } else {
            sb.append(I18n.t(Zh.M, 'Every interpreter found is Python 3.13 or newer, which Cellpose does not\nsupport yet. Create an environment on Python 3.10-3.12, for example:')).append('\n')
            sb.append('  conda create -n cellpose python=3.11 -y\n')
            sb.append('  conda activate cellpose\n')
            sb.append('  pip install cellpose\n')
        }
        sb.append('\n').append(I18n.t(Zh.M, 'Then reopen this panel; the environment will be found automatically.'))
        return sb.toString()
    }
}


// ---------------------------------------------------------------------------
// Running Cellpose on a region
// ---------------------------------------------------------------------------

class CellposeRunner {

    /**
     * Write the requested region as a 2-channel 8-bit PNG for Cellpose.
     * Channel order is (cytoplasm, nucleus), matching Cellpose's --chan/--chan2.
     */
    static File writeTile(ImageServer<BufferedImage> server, RegionRequest request,
                          int cytoChannel, int nucleusChannel, File dir, String name) {
        def img = server.readRegion(request)
        int w = img.getWidth(), h = img.getHeight()
        def out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        def raster = img.getRaster()

        def norm = { int channel ->
            if (channel < 0) return null
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    double v = raster.getSampleDouble(x, y, channel)
                    if (v < lo) lo = v
                    if (v > hi) hi = v
                }
            double range = Math.max(hi - lo, 1e-9)
            def arr = new int[w * h]
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                    arr[y * w + x] = (int) Math.round(255.0 * (raster.getSampleDouble(x, y, channel) - lo) / range)
            return arr
        }

        def cyto = norm(cytoChannel)
        def nuc = norm(nucleusChannel)
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int i = y * w + x
                int r = cyto == null ? 0 : cyto[i]
                int g = nuc == null ? 0 : nuc[i]
                out.setRGB(x, y, (r << 16) | (g << 8))
            }
        def file = new File(dir, name + '.png')
        ImageIO.write(out, 'PNG', file)
        return file
    }

    /**
     * Build the Cellpose command line for the version actually installed.
     *
     * Cellpose 4 (SAM) replaced the cyto/nuclei family with a single model and
     * marks --chan and --chan2 as "Deprecated in v4.0.1+, not used". Passing v3
     * arguments to v4 asks for a model that no longer exists, so the major
     * version has to drive this.
     */
    static List<String> command(String python, File dir, String model, double diameter,
                                boolean useGpu, double flowThreshold, double cellprobThreshold,
                                int cellposeMajor) {
        def cmd = [python, '-m', 'cellpose',
                   '--dir', dir.absolutePath,
                   '--pretrained_model', model,
                   '--save_tif', '--no_npy',
                   '--flow_threshold', String.valueOf(flowThreshold),
                   '--cellprob_threshold', String.valueOf(cellprobThreshold),
                   '--verbose']
        if (cellposeMajor < 4)
            cmd.addAll(['--chan', '1', '--chan2', '2'])
        if (diameter > 0)
            cmd.addAll(['--diameter', String.valueOf(diameter)])
        if (useGpu)
            cmd.add('--use_gpu')
        return cmd
    }

    /**
     * Split a region into overlapping tiles.
     *
     * Sending a whole image as one tile does not work: an 8-channel float image
     * of 5604x4200 is about 750 MB just to read, and Cellpose has to load its
     * own copy. When the allocation fails, OpenCV's imread returns null rather
     * than raising, and Cellpose reports only "could not read image file".
     *
     * Tiles overlap so that a cell straddling a seam is still seen whole by at
     * least one tile.
     */
    /**
     * Tiles paired with the core each one owns, as [tileRequest, [x0,y0,x1,y1]].
     *
     * Cores come first: they are a plain grid of `step` squares over the region,
     * so they partition it with no gap and no overlap by construction. Each tile
     * is then its core grown by `margin` on every side and clipped to the
     * region, which is what gives Cellpose enough context to segment a cell that
     * straddles a core boundary.
     *
     * Deriving cores from tiles instead is what produced sliver tiles 36 px
     * wide at the right edge, and cores that could overlap once a final tile was
     * pushed back to stay full size.
     */
    static List tilesAndCores(RegionRequest request, int tileSize, int margin) {
        int x0 = request.getX(), y0 = request.getY()
        int x1 = x0 + request.getWidth(), y1 = y0 + request.getHeight()
        int step = Math.max(32, tileSize - 2 * margin)
        def out = []
        for (int cy = y0; cy < y1; cy += step) {
            for (int cx = x0; cx < x1; cx += step) {
                int cw = Math.min(step, x1 - cx)
                int ch = Math.min(step, y1 - cy)
                if (cw <= 0 || ch <= 0) continue
                int tx = Math.max(x0, cx - margin)
                int ty = Math.max(y0, cy - margin)
                int tw = Math.min(x1, cx + cw + margin) - tx
                int th = Math.min(y1, cy + ch + margin) - ty
                out.add([RegionRequest.createInstance(request.getPath(), request.getDownsample(), tx, ty, tw, th),
                         [cx, cy, cx + cw, cy + ch] as double[]])
            }
        }
        return out
    }

    static final List MEASURE_STATS = [ObjectMeasurements.Measurements.MEAN,
                                       ObjectMeasurements.Measurements.MEDIAN,
                                       ObjectMeasurements.Measurements.STD_DEV,
                                       ObjectMeasurements.Measurements.MAX,
                                       ObjectMeasurements.Measurements.MIN]
    static final List MEASURE_COMPARTMENTS = [ObjectMeasurements.Compartments.CELL]

    /**
     * Compartments to measure once cells have a nucleus and a boundary.
     *
     * All four are measured rather than a chosen one, because which compartment
     * a marker belongs in is a per-marker decision made later: CD8 is
     * membranous, FoxP3 nuclear, and the Phenotype Caller can only offer that
     * choice for compartments that are already in the measurement list.
     */
    static final List MEASURE_COMPARTMENTS_CELL = [ObjectMeasurements.Compartments.NUCLEUS,
                                                   ObjectMeasurements.Compartments.CYTOPLASM,
                                                   ObjectMeasurements.Compartments.MEMBRANE,
                                                   ObjectMeasurements.Compartments.CELL]

    /**
     * Grow each nucleus into a cell, so cytoplasm and membrane exist to measure.
     *
     * Cellpose returns one outline per cell. On a nuclear channel that outline
     * is the nucleus, and a nucleus alone has no cytoplasm: QuPath derives
     * cytoplasm as the cell boundary minus the nucleus, so without a boundary
     * there is nothing for a membrane marker to be measured in.
     *
     * Expanding by a fixed distance is the usual estimate, and on its own it is
     * wrong wherever cells touch -- neighbouring rings simply overlap, and the
     * same pixels get counted for both. CellTools clips each expanded boundary
     * to the cell's Voronoi face, so a boundary between two nuclei is drawn
     * midway between them instead. This is what QuPath's own cell expansion
     * does, so the result matches cells produced by Analyze -> Cell detection.
     *
     * nucleusScale caps how far a small nucleus may grow, in multiples of its
     * own size; without it a lone nucleus in open tissue expands the full
     * distance in every direction while a crowded one barely grows.
     */
    static List<PathObject> expandToCells(Collection<PathObject> nuclei, double distancePixels,
                                          double nucleusScale) {
        if (nuclei == null || nuclei.isEmpty() || distancePixels <= 0)
            return nuclei == null ? [] : new ArrayList<PathObject>(nuclei)
        return CellTools.detectionsToCells(nuclei, distancePixels, nucleusScale)
    }

    /**
     * Add per-channel intensity measurements to the cells found in one tile.
     *
     * Cellpose returns outlines only, so without this the cells carry no
     * intensities and nothing downstream can phenotype them.
     *
     * Measuring straight against the slide server costs about 50 ms per cell,
     * because every cell triggers its own read. The tile has already been
     * decoded once, so it is wrapped as a small in-memory server and the cells
     * are measured against that instead: about 0.3 ms per cell, for identical
     * values. Over a slide's worth of cells that is the difference between
     * half an hour and a few seconds.
     *
     * Cells arrive in slide coordinates, so a temporary copy shifted into tile
     * coordinates is what actually gets measured; the measurements are then
     * copied onto the real cell, whose geometry is left untouched.
     */
    static int measureTile(ImageServer<BufferedImage> server, RegionRequest tile,
                           List<PathObject> cells, List<String> problems, List compartments) {
        if (cells == null || cells.isEmpty())
            return 0
        def wrapped
        try {
            def img = server.readRegion(tile)
            if (img == null) {
                problems?.add(I18n.t(Zh.M, 'could not read tile at (%s, %s)', tile.getX(), tile.getY()))
                return 0
            }
            wrapped = new WrappedBufferedImageServer('cellpose-tile', img, server.getMetadata().getChannels())
        } catch (Throwable t) {
            problems?.add(I18n.t(Zh.M, 'preparing tile at (%s, %s): %s: %s', tile.getX(), tile.getY(),
                    t.getClass().getSimpleName(), t.getMessage()))
            return 0
        }
        int done = 0
        for (PathObject cell : cells) {
            try {
                def local = cell.getROI().translate(-tile.getX(), -tile.getY())
                // A cell's compartments are derived from both its ROIs, so the
                // nucleus has to be shifted into tile coordinates as well; a
                // temporary detection would measure the whole object and the
                // compartment measurements would silently never appear.
                def temp
                def nucleus = cell instanceof PathCellObject ? ((PathCellObject) cell).getNucleusROI() : null
                if (nucleus != null)
                    temp = PathObjects.createCellObject(local,
                            nucleus.translate(-tile.getX(), -tile.getY()), null, null)
                else
                    temp = PathObjects.createDetectionObject(local)
                ObjectMeasurements.addIntensityMeasurements(wrapped, temp, 1.0,
                        MEASURE_STATS, compartments)
                def names = temp.getMeasurementList().getNames()
                if (names.isEmpty()) {
                    // Nothing was produced, which is the failure the user
                    // eventually sees as "the cells carry no intensity
                    // measurements". Report it rather than counting it as done.
                    problems?.add(I18n.t(Zh.M, 'addIntensityMeasurements returned no measurements'))
                    return done
                }
                cell.getMeasurementList().putAll(temp.getMeasurementList())
                done++
            } catch (Throwable t) {
                // Report the first failure and stop; a per-cell error repeated
                // thousands of times is never a different problem.
                problems?.add(I18n.t(Zh.M, 'measuring a cell: %s: %s', t.getClass().getSimpleName(), t.getMessage()))
                return done
            }
        }
        return done
    }

    /**
     * Measure cells that are already in the hierarchy, however they got there.
     *
     * Useful when segmentation ran without measuring, or when the cells came
     * from somewhere else entirely: re-segmenting only to obtain intensities
     * would throw away work for no reason.
     *
     * Cells are grouped by tile so each region of the slide is read once, and
     * the tiles are then processed in parallel. Reading dominates -- a
     * 1024x1024 tile of 8-channel float takes about 470 ms against about
     * 0.6 ms to measure a cell -- so overlapping reads with measurement is
     * where the time goes. Each cell belongs to exactly one tile, so no two
     * threads ever touch the same object.
     */
    static int measureExisting(ImageServer<BufferedImage> server, Collection<PathObject> cells,
                               int tileSize, List<String> problems, List compartments, Closure progress) {
        def withRoi = cells.findAll { it.getROI() != null }
        if (withRoi.isEmpty())
            return 0

        def buckets = [:]
        for (PathObject c : withRoi) {
            def roi = c.getROI()
            int tx = ((int) (roi.getCentroidX() / tileSize)) * tileSize
            int ty = ((int) (roi.getCentroidY() / tileSize)) * tileSize
            buckets.computeIfAbsent([tx, ty], { k -> [] }).add(c)
        }

        int nThreads = Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() - 1))
        def pool = java.util.concurrent.Executors.newFixedThreadPool(nThreads)
        def total = new java.util.concurrent.atomic.AtomicInteger(0)
        def finished = new java.util.concurrent.atomic.AtomicInteger(0)
        def safeProblems = java.util.Collections.synchronizedList(problems ?: [])
        try {
            def futures = buckets.entrySet().collect { e ->
                pool.submit({
                    int tx = e.key[0], ty = e.key[1]
                    // Pad so a cell straddling a tile edge is still fully inside
                    // the read. Cells are bucketed by centroid, so the overhang
                    // is however far a cell reaches past its own centroid --
                    // which a fixed pad cannot know, and an expanded cell can
                    // exceed. A cell only partly inside the read would be
                    // measured against the pixels that were read and quietly get
                    // the wrong intensity. Half the bounding box is not that
                    // distance: a cell clipped to its Voronoi face is neither
                    // convex nor symmetric, so its centroid can sit well off the
                    // centre of its own bounds.
                    double overhang = 0
                    for (PathObject c : e.value) {
                        def r = c.getROI()
                        double cx = r.getCentroidX(), cy = r.getCentroidY()
                        overhang = Math.max(overhang, Math.max(
                                cx - r.getBoundsX(), r.getBoundsX() + r.getBoundsWidth() - cx))
                        overhang = Math.max(overhang, Math.max(
                                cy - r.getBoundsY(), r.getBoundsY() + r.getBoundsHeight() - cy))
                    }
                    int pad = (int) Math.ceil(overhang) + 8
                    int x0 = Math.max(0, tx - pad), y0 = Math.max(0, ty - pad)
                    int x1 = Math.min(server.getWidth(), tx + tileSize + pad)
                    int y1 = Math.min(server.getHeight(), ty + tileSize + pad)
                    if (x1 > x0 && y1 > y0) {
                        def tile = RegionRequest.createInstance(server.getPath(), 1.0, x0, y0, x1 - x0, y1 - y0)
                        total.addAndGet(measureTile(server, tile, e.value, safeProblems, compartments))
                    }
                    if (progress != null)
                        progress.call(finished.incrementAndGet(), buckets.size(), total.get())
                    return null
                } as java.util.concurrent.Callable)
            }
            futures.each {
                try {
                    it.get()
                } catch (Exception ex) {
                    safeProblems.add(I18n.t(Zh.M, 'tile failed: %s', ex.getCause()?.getMessage() ?: ex.getMessage()))
                }
            }
        } finally {
            pool.shutdown()
        }
        return total.get()
    }

    /** Read one named Cellpose mask back into detections at slide coordinates. */
    static List<PathObject> readMask(File maskFile, RegionRequest request) {
        return maskFile == null || !maskFile.isFile() ? [] : readMaskImpl(maskFile, request)
    }

    /** Read the single Cellpose mask in a folder, for the one-tile case. */
    static List<PathObject> readMasks(File dir, RegionRequest request) {
        def mask = dir.listFiles()?.find { it.getName().endsWith('_cp_masks.tif') }
        return mask == null ? [] : readMaskImpl(mask, request)
    }

    /**
     * Convert a label mask into detections.
     *
     * ContourTracing traces one label value per call -- passing a range returns
     * nothing -- so a mask with several hundred cells needs several hundred
     * calls. Handing it the whole tile each time costs (labels x tile area) and
     * takes minutes for a slide. So each label is first reduced to its bounding
     * box, and only that much is traced, which makes the total roughly linear in
     * the number of pixels.
     */
    private static List<PathObject> readMaskImpl(File mask, RegionRequest request) {
        def img = ImageIO.read(mask)
        if (img == null)
            return []
        int w = img.getWidth(), h = img.getHeight()
        def raster = img.getRaster()

        // One pass: bounding box of every label present
        int[] minX = null, minY = null, maxX = null, maxY = null
        int maxLabel = 0
        int[] rowBuf = new int[w]
        for (int y = 0; y < h; y++) {
            raster.getSamples(0, y, w, 1, 0, rowBuf)
            for (int x = 0; x < w; x++) {
                int v = rowBuf[x]
                if (v <= 0) continue
                if (v > maxLabel) {
                    int newSize = Math.max(v + 1, maxLabel * 2 + 8)
                    minX = minX == null ? new int[newSize] : Arrays.copyOf(minX, newSize)
                    minY = minY == null ? new int[newSize] : Arrays.copyOf(minY, newSize)
                    maxX = maxX == null ? new int[newSize] : Arrays.copyOf(maxX, newSize)
                    maxY = maxY == null ? new int[newSize] : Arrays.copyOf(maxY, newSize)
                    for (int i = maxLabel + 1; i < newSize; i++) {
                        minX[i] = Integer.MAX_VALUE; minY[i] = Integer.MAX_VALUE
                        maxX[i] = -1; maxY[i] = -1
                    }
                    maxLabel = v
                }
                if (x < minX[v]) minX[v] = x
                if (x > maxX[v]) maxX[v] = x
                if (y < minY[v]) minY[v] = y
                if (y > maxY[v]) maxY[v] = y
            }
        }
        if (maxLabel == 0)
            return []

        double ds = request.getDownsample()
        def cells = []
        for (int label = 1; label <= maxLabel; label++) {
            if (maxX[label] < 0)
                continue                     // label not present
            int bx = minX[label], by = minY[label]
            int bw = maxX[label] - bx + 1, bh = maxY[label] - by + 1
            float[] sub = new float[bw * bh]
            for (int y = 0; y < bh; y++) {
                raster.getSamples(bx, by + y, bw, 1, 0, rowBuf)
                for (int x = 0; x < bw; x++)
                    if (rowBuf[x] == label)
                        sub[y * bw + x] = (float) label
            }
            def subRequest = RegionRequest.createInstance(request.getPath(), ds,
                    (int) Math.round(request.getX() + bx * ds),
                    (int) Math.round(request.getY() + by * ds),
                    (int) Math.round(bw * ds), (int) Math.round(bh * ds))
            def found = ContourTracing.createDetections(
                    SimpleImages.createFloatImage(sub, bw, bh), subRequest, label, label)
            if (found)
                cells.addAll(found)
        }
        return cells
    }
}

class CellposeBridgePanel {

    private static final PANEL_TITLE = 'Cellpose bridge'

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

        def server = viewer.getImageData().getServer()
        def channelNames = (0..<server.nChannels()).collect { server.getChannel(it).getName() }

        // ---------------------------------------------------------------------------
        // UI
        // ---------------------------------------------------------------------------

        Platform.runLater {

            for (Window w : new ArrayList<Window>(Window.getWindows()))
                if (w instanceof Stage && (PANEL_TITLE == ((Stage) w).getTitle() || tr(PANEL_TITLE) == ((Stage) w).getTitle()))
                    ((Stage) w).close()

            def comboEnv = new ComboBox<PythonEnv>()
            comboEnv.setMaxWidth(Double.MAX_VALUE)
            def labelEnv = new Label(tr('Looking for a Python with Cellpose…'))
            labelEnv.setWrapText(true)
            def spinner = new ProgressIndicator()
            spinner.setPrefSize(18, 18)

            def areaAdvice = new TextArea()
            areaAdvice.setEditable(false)
            areaAdvice.setWrapText(true)
            areaAdvice.setPrefRowCount(6)
            areaAdvice.setVisible(false)
            areaAdvice.setManaged(false)

            def comboNucleus = new ComboBox<String>()
            comboNucleus.getItems().add('(none)')
            comboNucleus.getItems().addAll(channelNames)
            comboNucleus.getSelectionModel().select(
                    channelNames.find { it ==~ /(?i).*dapi.*/ } ?: (channelNames ? channelNames[0] : '(none)'))
            comboNucleus.setMaxWidth(Double.MAX_VALUE)
            // '(none)' is compared in channelIndex, so only its display is translated
            comboNucleus.setConverter([toString: { String s -> s == null ? '' : (s == '(none)' ? tr('(none)') : s) },
                                       fromString: { String s -> s }] as javafx.util.StringConverter<String>)

            def labelCytoNote = new Label()
            labelCytoNote.setStyle('-fx-text-fill: #8a6d3b; -fx-font-size: 11px;')
            labelCytoNote.setWrapText(true)
            labelCytoNote.setVisible(false)
            labelCytoNote.setManaged(false)

            def comboCyto = new ComboBox<String>()
            comboCyto.getItems().add('(none)')
            comboCyto.getItems().addAll(channelNames)
            comboCyto.getSelectionModel().select('(none)')
            comboCyto.setMaxWidth(Double.MAX_VALUE)
            comboCyto.setConverter([toString: { String s -> s == null ? '' : (s == '(none)' ? tr('(none)') : s) },
                                    fromString: { String s -> s }] as javafx.util.StringConverter<String>)

            // Populated from whichever environment is selected: v4 offers cpsam, v3 the cyto family
            def comboModel = new ComboBox<String>()

            def spinDiameter = new Spinner<Double>()
            spinDiameter.setValueFactory(new SpinnerValueFactory.DoubleSpinnerValueFactory(0, 500, 30, 5))
            spinDiameter.setEditable(true)
            spinDiameter.setPrefWidth(100)

            def spinFlow = new Spinner<Double>()
            spinFlow.setValueFactory(new SpinnerValueFactory.DoubleSpinnerValueFactory(0, 3, 0.4, 0.1))
            spinFlow.setEditable(true)
            spinFlow.setPrefWidth(90)

            def spinProb = new Spinner<Double>()
            spinProb.setValueFactory(new SpinnerValueFactory.DoubleSpinnerValueFactory(-6, 6, 0, 0.5))
            spinProb.setEditable(true)
            spinProb.setPrefWidth(90)

            def cbGpu = new CheckBox(tr('Use GPU'))

            // Without this the cells have outlines but no intensities, and the
            // Phenotype Caller has nothing to threshold.
            def cbMeasure = new CheckBox(tr('Measure intensities after segmenting'))
            cbMeasure.setSelected(true)

            // Segmenting the same region twice otherwise leaves two overlapping copies
            // of every cell, which reads as the count climbing with each run.
            def cbReplace = new CheckBox(tr('Replace cells already in the region'))
            cbReplace.setSelected(true)

            // On a nuclear channel Cellpose outlines nuclei, and a nucleus has no
            // cytoplasm to measure. Growing it into a cell is what gives a membrane
            // marker somewhere to be measured. 0 keeps the outlines as they came back.
            def spinExpand = new Spinner<Double>()
            spinExpand.setValueFactory(new SpinnerValueFactory.DoubleSpinnerValueFactory(0, 50, 0, 0.5))
            spinExpand.setEditable(true)
            spinExpand.setPrefWidth(90)

            // QuPath caps growth at (scale - 1) x the nucleus radius, which silently
            // overrides the distance above whenever it is the smaller of the two. 1
            // switches the cap off, so the typed distance is what is applied.
            def spinNucleusScale = new Spinner<Double>()
            spinNucleusScale.setValueFactory(new SpinnerValueFactory.DoubleSpinnerValueFactory(1, 5, 1.0, 0.1))
            spinNucleusScale.setEditable(true)
            spinNucleusScale.setPrefWidth(90)

            def labelExpandNote = new Label()
            labelExpandNote.setStyle('-fx-text-fill: #666; -fx-font-size: 11px;')
            labelExpandNote.setWrapText(true)

            // The distance is in pixels, to match diameter above, but a biologically
            // sensible expansion is a distance in tissue -- so the micron equivalent is
            // shown when the image is calibrated.
            def describeExpand = {
                double px = spinExpand.getValue() ?: 0d
                if (px <= 0) {
                    labelExpandNote.setText(tr('0 = keep the outlines as Cellpose returned them. The cells will have no nucleus, so only whole-object intensities can be measured.'))
                    return
                }
                def cal = server.getPixelCalibration()
                String inMicrons = ''
                if (cal != null && cal.hasPixelSizeMicrons())
                    inMicrons = tr(' (%.2f µm)', px * cal.getAveragedPixelSizeMicrons())
                double scale = spinNucleusScale.getValue() ?: 1d
                double diameter = spinDiameter.getValue() ?: 0d
                String capNote
                if (scale <= 1) {
                    capNote = tr('max cell/nucleus is 1, so that cap is off and the whole distance is applied.')
                } else if (diameter > 0) {
                    double cap = (scale - 1) * diameter / 2
                    capNote = px > cap
                            ? tr('max cell/nucleus %.1f allows at most %.1f px of growth on a %.0f px nucleus, so the expansion is limited to %.1f px and the %s px asked for is not reached. Raise max cell/nucleus, or set it to 1 to switch the cap off.',
                                    scale, cap, diameter, cap, px)
                            : tr('max cell/nucleus %.1f allows up to %.1f px of growth on a %.0f px nucleus, so it does not limit this expansion.',
                                    scale, cap, diameter)
                } else {
                    capNote = tr('max cell/nucleus %.1f caps growth at %.0f%% of each nucleus\'s own radius, and with diameter 0 that radius is whatever Cellpose estimates per nucleus, so the limit cannot be shown as a fixed number of pixels. Set it to 1 to switch the cap off.',
                            scale, (scale - 1) * 100)
                }
                labelExpandNote.setText(tr('Each nucleus grows by %s px%s, clipped so neighbouring cells do not overlap. Nucleus and cytoplasm are then measured separately, and the Phenotype Caller can gate each marker on whichever compartment suits it. %s',
                        px, inMicrons, capNote))
            }
            spinExpand.valueProperty().addListener({ o, ov, nv -> describeExpand() })
            spinNucleusScale.valueProperty().addListener({ o, ov, nv -> describeExpand() })
            spinDiameter.valueProperty().addListener({ o, ov, nv -> describeExpand() })
            describeExpand()

            def spinPreview = new Spinner<Integer>()
            spinPreview.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(128, 2048, 512, 128))
            spinPreview.setPrefWidth(100)

            // Full runs are tiled. A whole image sent as one piece exhausts memory, and
            // Cellpose then reports only that it could not read the file.
            def spinTile = new Spinner<Integer>()
            spinTile.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(256, 4096, 1024, 256))
            spinTile.setPrefWidth(100)

            def log = new TextArea()
            log.setEditable(false)
            log.setWrapText(false)
            log.setPrefRowCount(16)
            log.setStyle('-fx-font-family: monospace; -fx-font-size: 11px;')

            def say = { String msg -> Platform.runLater { log.appendText(msg + '\n') } }

            // A single always-visible status line, so a long run never looks frozen.
            // The log scrolls; this does not, and it carries the live progress.
            def labelProgress = new Label('')
            labelProgress.setStyle('-fx-font-weight: bold;')
            def lastStatusAt = new java.util.concurrent.atomic.AtomicLong(0)
            // Coalescing drops an update rather than deferring it, so the last message
            // of a burst is lost -- which left the line reading "Processing tiles 33/35"
            // on a run that had actually finished, and made a completed run look hung.
            // Anything that marks a step, and so is the last word until the next one,
            // is therefore sent with force.
            def setStatus = { String msg, boolean force = false ->
                // Cellpose emits progress lines faster than the UI can repaint, so
                // coalesce to at most ~20 updates a second.
                long now = System.currentTimeMillis()
                if (!force && now - lastStatusAt.get() < 50)
                    return
                lastStatusAt.set(now)
                Platform.runLater { labelProgress.setText(msg) }
            }

            // Adapt the controls to the selected environment. Cellpose 4 uses one SAM
            // model and ignores the channel flags, so the options that only apply to
            // v3 are disabled rather than left there doing nothing.
            //
            // This must be declared before `discover`, which calls it: a Groovy closure
            // only captures locals that already exist when it is created, so a later
            // declaration would fall through to method dispatch and fail at runtime.
            def applyEnv = { PythonEnv env ->
                if (env == null || !env.usable) {
                    comboModel.getItems().clear()
                    return
                }
                comboModel.getItems().setAll(env.models())
                comboModel.getSelectionModel().selectFirst()
                cbGpu.setSelected(env.torchCuda)
                cbGpu.setDisable(!env.torchCuda)
                boolean v3 = env.usesChannelFlags()
                comboCyto.setDisable(!v3)
                labelCytoNote.setText(v3 ? '' :
                        tr('cellpose %s ignores the channel flags, so only the nucleus channel is used', env.cellposeVersion))
                labelCytoNote.setVisible(!v3)
                labelCytoNote.setManaged(!v3)
                PythonFinder.remember(env.path)
            }

            comboEnv.valueProperty().addListener({ o, ov, nv -> applyEnv(nv) })

            // ---- environment discovery -------------------------------------------
            // Two passes. The quick one looks only at conda roots, uv runtimes, the
            // per-user Python location and PATH, and finishes in a couple of seconds so
            // the panel is usable immediately. Cellpose often lives in a project's own
            // .venv though, and finding those means walking directories, so that is a
            // second pass the user asks for.
            def discover = { boolean deep ->
                comboEnv.getItems().clear()
                labelEnv.setText(deep ? tr('Searching project folders…') : tr('Looking for a Python with Cellpose…'))
                spinner.setVisible(true); spinner.setManaged(true)
                areaAdvice.setVisible(false); areaAdvice.setManaged(false)
                Thread.start {
                    long t0 = System.currentTimeMillis()
                    def envs = PythonFinder.findAll(deep ? PythonFinder.defaultSearchRoots() : [])
                    double secs = (System.currentTimeMillis() - t0) / 1000.0
                    Platform.runLater {
                        comboEnv.getItems().setAll(envs)
                        def usable = envs.findAll { it.usable }
                        if (usable) {
                            comboEnv.getSelectionModel().select(usable[0])
                            applyEnv(usable[0])
                            labelEnv.setText((usable.size() > 1 ? tr('Found %s usable environments', usable.size())
                                    : tr('Found %s usable environment', usable.size())) +
                                    (usable[0].torchCuda ? tr('. GPU is available.') : tr('. No GPU detected, Cellpose will use the CPU.')) +
                                    (deep ? '' : tr('  If yours is missing, try Search project folders.')))
                        } else {
                            labelEnv.setText(deep ? tr('No usable environment found anywhere.')
                                    : tr('None found in the usual places. Try Search project folders.'))
                            areaAdvice.setText(PythonFinder.advice(envs))
                            areaAdvice.setVisible(true); areaAdvice.setManaged(true)
                        }
                        spinner.setVisible(false); spinner.setManaged(false)
                        say(tr('Probed %s interpreters in %.1f s%s:', envs.size(), secs,
                                deep ? tr(' (deep search)') : ''))
                        envs.each { say('  ' + (it.usable ? tr('[ok]   ') : tr('[skip] ')) + it.describe()) }
                    }
                }
            }
            discover(false)

            def channelIndex = { ComboBox<String> combo ->
                def v = combo.getValue()
                return (v == null || v == '(none)') ? -1 : channelNames.indexOf(v)
            }

            def bridgeBusy = [value: false]
            def runSegmentation = { boolean previewOnly ->
                if (bridgeBusy.value) return
                def env = comboEnv.getValue()
                if (env == null || !env.usable) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Select a usable Python environment first.'))
                    return
                }
                int nuc = channelIndex(comboNucleus)
                int cyto = channelIndex(comboCyto)
                if (nuc < 0 && cyto < 0) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Choose at least a nucleus channel.'))
                    return
                }

                def v = getCurrentViewer()
                def imageData = v.getImageData()
                def srv = imageData.getServer()

                RegionRequest request
                // The ROI actually segmented, when it is not simply the request's box.
                // Replacing previous cells uses it, so that running on one annotation
                // cannot delete cells sitting in its bounding box but outside it.
                def regionRoi = null
                if (previewOnly) {
                    int size = spinPreview.getValue()
                    int cx = (int) v.getCenterPixelX(), cy = (int) v.getCenterPixelY()
                    int x = Math.max(0, Math.min(srv.getWidth() - size, cx - size / 2 as int))
                    int y = Math.max(0, Math.min(srv.getHeight() - size, cy - size / 2 as int))
                    request = RegionRequest.createInstance(srv.getPath(), 1.0, x, y,
                            Math.min(size, srv.getWidth()), Math.min(size, srv.getHeight()))
                } else {
                    def sel = v.getHierarchy().getSelectionModel().getSelectedObject()
                    if (sel != null && sel.isAnnotation() && sel.getROI() != null) {
                        regionRoi = sel.getROI()
                        request = RegionRequest.createInstance(srv.getPath(), 1.0, regionRoi)
                    } else
                        request = RegionRequest.createInstance(srv.getPath(), 1.0,
                                0, 0, srv.getWidth(), srv.getHeight())
                }

                say('\n' + (previewOnly
                        ? tr('Preview: region %sx%s at (%s, %s)', request.getWidth(), request.getHeight(), request.getX(), request.getY())
                        : tr('Full run: region %sx%s at (%s, %s)', request.getWidth(), request.getHeight(), request.getX(), request.getY())))

                bridgeBusy.value = true
                Thread.start {
                    def dir = null
                    try {
                        dir = java.nio.file.Files.createTempDirectory('qupath-cellpose').toFile()
                    try {
                        int tileSize = spinTile.getValue()
                        int margin = Math.min(tileSize / 8 as int, 64)
                        def pairs = CellposeRunner.tilesAndCores(request, tileSize, margin)
                        say(tr('Step 1/4 — cutting %s tile(s) of up to %s px (%s px margin)', pairs.size(), tileSize, margin))

                        // Every tile is written first and Cellpose runs once over the
                        // folder, so the model is loaded once rather than per tile.
                        pairs.eachWithIndex { pr, i ->
                            CellposeRunner.writeTile(srv, pr[0], cyto, nuc, dir, String.format('tile_%04d', i))
                            if ((i + 1) % 5 == 0 || i == pairs.size() - 1)
                                setStatus(tr('Writing tiles %s/%s', i + 1, pairs.size()), i == pairs.size() - 1)
                        }
                        long written = dir.listFiles().sum { it.length() } ?: 0L
                        say(tr('  wrote %s PNG (%.1f MB total)', pairs.size(), written / 1048576.0))

                        def cmd = CellposeRunner.command(env.path, dir, comboModel.getValue(),
                                spinDiameter.getValue(), cbGpu.isSelected(),
                                spinFlow.getValue(), spinProb.getValue(), env.cellposeMajor)
                        say(tr('Step 2/4 — running Cellpose (%s)', env.torchCuda && cbGpu.isSelected() ? 'GPU' : 'CPU'))
                        say('  ' + cmd.join(' '))
                        setStatus(tr('Cellpose is running…'), true)
                        long t0 = System.currentTimeMillis()
                        // Stream Cellpose's own output so its progress bar is visible live.
                        // Once a traceback starts, everything is echoed: its frame lines
                        // match none of the keywords below, so filtering them leaves the
                        // exception without the context that explains where it came from.
                        def inTraceback = new java.util.concurrent.atomic.AtomicBoolean(false)
                        def (int rc, String out) = PythonFinder.run(cmd, 7200, { String line ->
                            def t = line.trim()
                            if (t.isEmpty())
                                return
                            if (t.startsWith('Traceback (most recent call last)'))
                                inTraceback.set(true)
                            if (inTraceback.get()) {
                                say('  | ' + t)
                                return
                            }
                            // The progress bar is a status update; other lines go to the log
                            if (t.contains('%|') || t.contains('it/s'))
                                setStatus('Cellpose: ' + t.replaceAll(/^.*?(\d+%\|.*)/, '$1'))
                            else if (t =~ /(?i)(using|running|loading|completed|error|traceback|warning)/)
                                say('  | ' + t)
                        })
                        long ms = System.currentTimeMillis() - t0
                        say(tr('  Cellpose finished in %.0f s', ms / 1000.0))
                        if (rc != 0) {
                            say(tr('  cellpose exited with code %s', rc))
                            setStatus(tr('Cellpose failed (exit %s)', rc), true)

                            // Two failures dominate here and they have opposite fixes, so
                            // they are told apart rather than both reported as "exit 1".
                            // A numpy MemoryError is host RAM, not the GPU, and it is
                            // usually QuPath itself that exhausted it: the JVM is capped
                            // at half the machine's memory and does not hand any back, so
                            // a long session leaves the Cellpose child process with
                            // nothing -- which is why it can fail on an allocation of a
                            // few MB while the GPU sits nearly empty.
                            String advice
                            if (out =~ /(?i)(MemoryError|Unable to allocate|cannot allocate memory)/)
                                advice = tr('Cellpose ran out of system memory (RAM, not GPU memory).') + '\n\n' +
                                        tr('This is usually QuPath rather than Cellpose: the JVM is capped at half\nthe machine\'s RAM and never releases what it has taken, so a long\nsession starves the Cellpose process.') + '\n\n' +
                                        tr('Save the project, restart QuPath, and run this first. Lowering the tile\nsize also reduces what Cellpose needs per image.')
                            else if (out =~ /(?i)(CUDA out of memory|CUBLAS_STATUS_ALLOC_FAILED)/)
                                advice = tr('Cellpose ran out of GPU memory.') + '\n\n' +
                                        tr('Lower the tile size, or untick Use GPU to fall back to the CPU.')
                            else
                                advice = tr('Cellpose failed (exit %s). See the log.', rc)
                            Platform.runLater { Dialogs.showErrorMessage(tr(PANEL_TITLE), advice) }
                            return
                        }
                        say(tr('Step 3/4 — reading masks and measuring intensities'))

                        // Each tile keeps only the cells whose centroid lies in its core,
                        // which partitions the region and so cannot double-count a cell
                        // that two overlapping tiles both saw.
                        // Tiles are independent, and both tracing a mask and measuring
                        // are dominated by work that parallelises cleanly, so they are
                        // processed together across threads. Each tile owns its own
                        // cells, so no two threads touch the same object.
                        def measureProblems = java.util.Collections.synchronizedList([])
                        boolean doMeasure = cbMeasure.isSelected()
                        // Expansion clips each cell to its Voronoi face, so it needs
                        // every neighbour, including the ones that came from the tile
                        // next door. Done per tile it would expand cells across a seam
                        // into space a neighbouring tile's cell already owns, so it
                        // waits until all tiles are assembled -- and measuring has to
                        // wait with it, since the compartments do not exist until then.
                        double expandPx = (spinExpand.getValue() ?: 0d) as double
                        boolean doExpand = expandPx > 0
                        double nucleusScale = (spinNucleusScale.getValue() ?: 1d) as double
                        def droppedCount = new java.util.concurrent.atomic.AtomicInteger(0)
                        def outsideCount = new java.util.concurrent.atomic.AtomicInteger(0)
                        def measuredCount = new java.util.concurrent.atomic.AtomicInteger(0)
                        def perTile = new java.util.concurrent.ConcurrentHashMap()
                        int nThreads = Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() - 1))
                        def pool = java.util.concurrent.Executors.newFixedThreadPool(nThreads)
                        try {
                            def futures = (0..<pairs.size()).collect { i ->
                                pool.submit({
                                    def pr = pairs[i]
                                    def tileRequest = (RegionRequest) pr[0]
                                    double[] core = (double[]) pr[1]
                                    def maskFile = new File(dir, String.format('tile_%04d_cp_masks.tif', i))
                                    def found = CellposeRunner.readMask(maskFile, tileRequest)
                                    def keep = []
                                    found.each { c ->
                                        double cx = c.getROI().getCentroidX(), cy = c.getROI().getCentroidY()
                                        if (!(cx >= core[0] && cx < core[2] && cy >= core[1] && cy < core[3]))
                                            droppedCount.incrementAndGet()
                                        // The request is the annotation's bounding box, so a
                                        // tile core can hold cells that lie outside the shape
                                        // the user selected. Expansion needs them anyway, as
                                        // Voronoi neighbours, so it discards its own after
                                        // growing; here there is nothing to lose by it.
                                        else if (!doExpand && regionRoi != null && !regionRoi.contains(cx, cy))
                                            outsideCount.incrementAndGet()
                                        else
                                            keep.add(c)
                                    }
                                    if (doMeasure && !doExpand && !keep.isEmpty())
                                        measuredCount.addAndGet(
                                                CellposeRunner.measureTile(srv, tileRequest, keep, measureProblems,
                                                        CellposeRunner.MEASURE_COMPARTMENTS))
                                    perTile.put(i, keep)
                                    return null
                                } as java.util.concurrent.Callable)
                            }
                            futures.eachWithIndex { f, i ->
                                try {
                                    f.get()
                                } catch (Exception ex) {
                                    measureProblems.add(tr('tile %s: %s', i, ex.getCause()?.getMessage() ?: ex.getMessage()))
                                }
                                boolean last = i == futures.size() - 1
                                if ((i + 1) % 3 == 0 || last)
                                    setStatus(tr('Processing tiles %s/%s', i + 1, futures.size()), last)
                            }
                        } finally {
                            pool.shutdown()
                        }
                        // Reassemble in tile order so a run is reproducible
                        def cells = []
                        (0..<pairs.size()).each { i -> cells.addAll(perTile.get(i) ?: []) }
                        int dropped = droppedCount.get()

                        if (doExpand && !cells.isEmpty()) {
                            setStatus(tr('Growing nuclei into cells…'), true)
                            int nBefore = cells.size()
                            long te = System.currentTimeMillis()
                            def expanded = CellposeRunner.expandToCells(cells, expandPx, nucleusScale)
                            say(tr('  grew %s nuclei into %s cells by %.1f px in %.1f s',
                                    nBefore, expanded.size(), expandPx,
                                    (System.currentTimeMillis() - te) / 1000.0))
                            if (expanded.size() < nBefore)
                                say(tr('  ! %s nuclei could not be expanded and were dropped', nBefore - expanded.size()))
                            cells = expanded

                            // Only now can the cells outside the selected annotation go:
                            // dropping them before expansion would leave the cells just
                            // inside the boundary without the neighbours that stop them
                            // growing outwards, so a kept cell would get a wrong shape.
                            // Before measuring rather than at add time, since measuring
                            // is the expensive step and these are about to be discarded.
                            if (regionRoi != null) {
                                int nInside = cells.size()
                                cells = cells.findAll { c ->
                                    def roi = (c instanceof PathCellObject ? ((PathCellObject) c).getNucleusROI() : null)
                                            ?: c.getROI()
                                    return roi == null || regionRoi.contains(roi.getCentroidX(), roi.getCentroidY())
                                }
                                outsideCount.addAndGet(nInside - cells.size())
                            }

                            if (doMeasure) {
                                setStatus(tr('Measuring nucleus and cytoplasm…'), true)
                                measuredCount.set(CellposeRunner.measureExisting(srv, cells, tileSize,
                                        measureProblems, CellposeRunner.MEASURE_COMPARTMENTS_CELL,
                                        { i, total, done -> setStatus(tr('Measuring compartments, tile %s/%s', i, total)) }))
                            }
                        }
                        int measured = measuredCount.get()
                        if (doMeasure) {
                            if (measureProblems.isEmpty())
                                say(tr('  measured intensities on %s cells', measured))
                            else {
                                say(tr('  measured intensities on %s of %s cells', measured, cells.size()))
                                measureProblems.unique().take(3).each { say('  ! ' + it) }
                                Platform.runLater {
                                    Dialogs.showErrorMessage(tr(PANEL_TITLE),
                                            tr('Segmentation worked, but measuring intensities failed:') + '\n\n' +
                                                    measureProblems.unique().take(3).join('\n') +
                                                    '\n\n' + tr('The cells were still added. See the log for detail.'))
                                }
                            }
                        }
                        int outside = outsideCount.get()
                        if (outside > 0)
                            say(tr('  dropped %s cells outside the selected annotation', outside))
                        say(tr('  %s cells in %.1f s (%s dropped as overlap duplicates)',
                                cells.size(), ms / 1000.0, dropped))

                        say(tr('Step 4/4 — adding cells to the image'))
                        setStatus(tr('Step 4/4 — adding cells to the image'), true)
                        Platform.runLater {
                            if (cells.isEmpty()) {
                                Dialogs.showErrorMessage(tr(PANEL_TITLE),
                                        tr('Cellpose ran but produced no cells. Try adjusting the diameter.'))
                                return
                            }
                            def hierarchy = imageData.getHierarchy()

                            // Without this a second run over the same region leaves the
                            // previous cells in place underneath the new ones, so the
                            // count grows every time even though nothing new was found.
                            int removed = 0
                            if (cbReplace.isSelected()) {
                                def stale = hierarchy.getDetectionObjects().findAll { det ->
                                    def roi = det.getROI()
                                    if (roi == null)
                                        return false
                                    double cx = roi.getCentroidX(), cy = roi.getCentroidY()
                                    if (regionRoi != null)
                                        return regionRoi.contains(cx, cy)
                                    return cx >= request.getX() && cx < request.getX() + request.getWidth() &&
                                            cy >= request.getY() && cy < request.getY() + request.getHeight()
                                }
                                if (!stale.isEmpty()) {
                                    hierarchy.removeObjects(stale, true)
                                    removed = stale.size()
                                }
                            }

                            hierarchy.addObjects(cells)
                            // Detections added to the root stay there, so a cell inside
                            // an annotation is not counted as part of it until the
                            // hierarchy is resolved.
                            hierarchy.resolveHierarchy()
                            hierarchy.fireHierarchyChangedEvent(hierarchy)
                            v.repaintEntireImage()
                            if (removed > 0)
                                say(tr('  replaced %s cell(s) already in the region', removed))
                            // The log otherwise just stops, with no way to tell a
                            // finished run from one that died partway through.
                            say(tr('Done — %s cells are in the image.', cells.size()))
                            setStatus(tr('Done — %s cells', cells.size()), true)
                            String added
                            if (previewOnly)
                                added = removed > 0 ? tr('Added %s cells from the preview region, replacing %s.', cells.size(), removed)
                                        : tr('Added %s cells from the preview region.', cells.size())
                            else
                                added = removed > 0 ? tr('Added %s cells, replacing %s.', cells.size(), removed)
                                        : tr('Added %s cells.', cells.size())
                            Dialogs.showInfoNotification(tr(PANEL_TITLE), added)
                        }
                    } catch (Exception ex) {
                        say(tr('  error: %s', ex.getMessage()))
                        Platform.runLater { Dialogs.showErrorMessage(tr(PANEL_TITLE), ex) }
                    } finally {
                        dir.listFiles()?.each { it.delete() }
                        dir.delete()
                    }
                    } finally {
                        Platform.runLater { bridgeBusy.value = false }
                    }
                }
            }

            def btnPreview = new Button(tr('Preview on current view'))
            btnPreview.setOnAction({ e -> runSegmentation(true) })
            def btnMeasureExisting = new Button(tr('Measure existing cells'))
            btnMeasureExisting.setOnAction({ e ->
                def v = getCurrentViewer()
                def imageData = v?.getImageData()
                if (imageData == null)
                    return
                def existing = imageData.getHierarchy().getDetectionObjects()
                if (existing.isEmpty()) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('There are no cells in this image yet.'))
                    return
                }
                // Cells that already have a nucleus can be measured per compartment;
                // plain outlines cannot, and asking for compartments there would return
                // nothing at all rather than falling back to the whole object.
                int nWithNucleus = existing.count { it instanceof PathCellObject && it.getNucleusROI() != null }
                def compartments = nWithNucleus > 0 ? CellposeRunner.MEASURE_COMPARTMENTS_CELL
                        : CellposeRunner.MEASURE_COMPARTMENTS
                log.clear()
                say(tr('Measuring %s existing cells…', existing.size()))
                say(nWithNucleus > 0
                        ? tr('  %s have a nucleus, so nucleus, cytoplasm, membrane and whole cell are measured', nWithNucleus)
                        : tr('  these are outlines without a nucleus, so only whole-object intensities are measured'))
                btnMeasureExisting.setDisable(true)
                Thread.start {
                    def problems = []
                    long t0 = System.currentTimeMillis()
                    int n = 0
                    try {
                        n = CellposeRunner.measureExisting(imageData.getServer(), existing,
                                spinTile.getValue(), problems, compartments,
                                { i, total, done -> if (i % 5 == 0 || i == total) say(tr('  tile %s/%s, %s cells', i, total, done)) })
                    } catch (Throwable t) {
                        problems.add("${t.getClass().getSimpleName()}: ${t.getMessage()}".toString())
                    }
                    double secs = (System.currentTimeMillis() - t0) / 1000.0
                    int measuredNow = existing.count { !it.getMeasurementList().getNames().isEmpty() }
                    say(tr('measured %s cells in %.1f s; %s of %s now carry measurements',
                            n, secs, measuredNow, existing.size()))
                    problems.unique().take(3).each { say('  ! ' + it) }
                    Platform.runLater {
                        btnMeasureExisting.setDisable(false)
                        imageData.getHierarchy().fireObjectMeasurementsChangedEvent(
                                imageData.getHierarchy(), new ArrayList<>(existing))
                        if (measuredNow == 0)
                            Dialogs.showErrorMessage(tr(PANEL_TITLE),
                                    tr('No measurements could be added. See the log.'))
                        else
                            Dialogs.showInfoNotification(tr(PANEL_TITLE),
                                    tr('%s of %s cells now carry intensity measurements.', measuredNow, existing.size()))
                    }
                }
            })

            def btnRun = new Button(tr('Segment selected region (or whole image)'))
            btnRun.setOnAction({ e -> runSegmentation(false) })
            def btnRescan = new Button(tr('Rescan'))
            btnRescan.setOnAction({ e -> log.clear(); discover(false) })

            def btnDeep = new Button(tr('Search project folders…'))
            btnDeep.setOnAction({ e -> log.clear(); discover(true) })

            // ---- layout ---------------------------------------------------------
            def row = { String text, javafx.scene.Node... nodes ->
                def l = new Label(text); l.setMinWidth(130)
                def box = new HBox(6); box.setAlignment(Pos.CENTER_LEFT)
                box.getChildren().add(l); box.getChildren().addAll(nodes)
                nodes.each { HBox.setHgrow(it, Priority.SOMETIMES) }
                return box
            }

            def envHeader = new HBox(8, spinner, labelEnv)
            envHeader.setAlignment(Pos.CENTER_LEFT)

            def envBox = new HBox(6, comboEnv, btnRescan, btnDeep)
            envBox.setAlignment(Pos.CENTER_LEFT)
            HBox.setHgrow(comboEnv, Priority.ALWAYS)

            def paramBox = new HBox(6, new Label(tr('model')), comboModel,
                    new Label(tr('diameter')), spinDiameter,
                    new Label(tr('flow')), spinFlow,
                    new Label(tr('cellprob')), spinProb, cbGpu)
            paramBox.setAlignment(Pos.CENTER_LEFT)

            def measureBox = new HBox(12, cbMeasure, cbReplace)
            measureBox.setAlignment(Pos.CENTER_LEFT)

            def expandBox = new HBox(6, new Label(tr('cytoplasm expansion (px)')), spinExpand,
                    new Label(tr('max cell/nucleus')), spinNucleusScale)
            expandBox.setAlignment(Pos.CENTER_LEFT)

            def actions = new HBox(8, btnPreview, new Label(tr('size')), spinPreview,
                    new Separator(javafx.geometry.Orientation.VERTICAL), btnRun,
                    new Label(tr('tile')), spinTile)
            def actions2 = new HBox(8, btnMeasureExisting,
                    new Label(tr('Adds intensities to cells that are already here, without segmenting again')))
            actions2.setAlignment(Pos.CENTER_LEFT)
            actions.setAlignment(Pos.CENTER_LEFT)

            // Controls go in the top pane, the log in the bottom. Previously the whole
            // panel was a single ScrollPane, so the log's Vgrow never took effect and
            // it stayed ten rows tall no matter how large the window was. A SplitPane
            // gives the log real estate and lets the user drag to make it larger still.
            def controls = new VBox(10)
            controls.setPadding(new Insets(12))
            controls.getChildren().addAll(
                    new Label(tr('1. Python environment')),
                    envHeader, envBox, areaAdvice,
                    new Separator(),
                    new Label(tr('2. Channels')),
                    row(tr('Nucleus:'), comboNucleus),
                    row(tr('Cytoplasm:'), comboCyto),
                    labelCytoNote,
                    new Separator(),
                    new Label(tr('3. Parameters')),
                    paramBox,
                    measureBox,
                    expandBox,
                    labelExpandNote,
                    new Label(tr('Diameter 0 lets Cellpose estimate it. Check on a preview before running the whole image.')),
                    new Separator(),
                    new Label(tr('4. Run')),
                    actions,
                    actions2
            )
            def controlsScroll = new ScrollPane(controls)
            controlsScroll.setFitToWidth(true)

            def logHeader = new HBox(8, new Label(tr('Log')), labelProgress)
            logHeader.setAlignment(Pos.CENTER_LEFT)
            def logBox = new VBox(4, logHeader, log)
            logBox.setPadding(new Insets(6, 12, 12, 12))
            VBox.setVgrow(log, Priority.ALWAYS)

            def split = new javafx.scene.control.SplitPane()
            split.setOrientation(javafx.geometry.Orientation.VERTICAL)
            split.getItems().addAll(controlsScroll, logBox)
            split.setDividerPositions(0.62)

            def stage = new Stage()
            stage.setTitle(tr(PANEL_TITLE))
            stage.initOwner(qupath.getStage())
            stage.setScene(new Scene(split, 900, 940))
            if (present != null) present(stage, { bridgeBusy.value || btnMeasureExisting.isDisabled() })
            else stage.show()
        }
    }
}
