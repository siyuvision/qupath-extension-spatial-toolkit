package qupath.ext.spatialtoolkit.panels.viewer

/**
 * Phenotype Viewer for QuPath
 *
 * A flow-cytometry style look at classified cells: one marker against another
 * (or UMAP from Spatial Figures). Plot every cell, the cells positive or
 * negative for one marker, or the cells of a saved gate; draw a gate with the
 * lasso or a rectangle and its cells are outlined on the image. The table
 * lists the classes of the cells in view: tick the ones to outline, and give
 * any of them its own colour. Under the plot, a short key and value table sums
 * those cells up: how many, their share, and how many pass each marker.
 *
 * The panel only reads QuPath's selection (annotations set the scope); it
 * never changes it.
 *
 * A gate is only a picture until it is saved. "Save gate" writes it into the
 * data QuPath itself counts and exports:
 *   - every cell of the image gets "Gate: <name>" = 1 inside, 0 outside
 *   - every annotation in scope gets "Gate <name>: cells" and "... % of cells"
 * Classifications are untouched unless "Add to classes" is pressed.
 *
 * Those values are a snapshot. Re-segmenting, or changing a threshold the gate
 * depends on, leaves them behind; the panel then says which gates no longer
 * match and "Update gate measurements" rewrites them, after checking that the
 * result would still mean what the gate meant. Nothing is rewritten unasked.
 *
 * Thresholds and compartments come from the Phenotype Caller's settings on the
 * same image, so the quadrant lines are the gates that made the phenotypes.
 *
 * Tested against QuPath 0.7.0.
 */

import javafx.application.Platform
import javafx.beans.property.ReadOnlyStringWrapper
import javafx.collections.FXCollections
import javafx.geometry.Insets
import javafx.geometry.Orientation
import javafx.geometry.Pos
import javafx.scene.Scene
import javafx.scene.canvas.Canvas
import javafx.scene.control.Button
import javafx.scene.control.ButtonBar
import javafx.scene.control.ButtonType
import javafx.scene.control.CheckBox
import javafx.scene.control.ColorPicker
import javafx.scene.control.ComboBox
import javafx.scene.control.ContentDisplay
import javafx.scene.control.ContextMenu
import javafx.scene.control.Dialog
import javafx.scene.control.Label
import javafx.scene.control.ListCell
import javafx.scene.control.MenuItem
import javafx.scene.control.SelectionMode
import javafx.scene.control.Separator
import javafx.scene.control.SplitPane
import javafx.scene.control.TableCell
import javafx.scene.control.TableColumn
import javafx.scene.control.TableRow
import javafx.scene.control.TableView
import javafx.scene.control.SeparatorMenuItem
import javafx.scene.control.cell.CheckBoxTableCell
import javafx.scene.control.ToggleButton
import javafx.scene.control.ToggleGroup
import javafx.scene.control.Tooltip
import javafx.scene.image.PixelFormat
import javafx.scene.image.WritableImage
import javafx.scene.input.Clipboard
import javafx.scene.input.ClipboardContent
import javafx.scene.input.KeyCode
import javafx.scene.input.MouseButton
import javafx.scene.layout.HBox
import javafx.scene.layout.Pane
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.scene.paint.Color
import javafx.stage.FileChooser
import javafx.stage.Stage
import java.awt.BasicStroke
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.prep.PreparedGeometryFactory
import qupath.fx.dialogs.Dialogs
import qupath.lib.gui.viewer.OverlayOptions
import qupath.lib.gui.viewer.overlays.AbstractOverlay
import qupath.lib.images.ImageData
import qupath.lib.objects.PathObject
import qupath.lib.objects.classes.PathClass
import qupath.lib.objects.classes.PathClassTools
import qupath.lib.objects.hierarchy.events.PathObjectSelectionListener
import qupath.lib.regions.ImageRegion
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
// Chinese text, keyed by the English shown in the English interface
// ---------------------------------------------------------------------------

class Zh {
    static final Map<String, String> M = [
        'Phenotype viewer': '表型查看器',
        'Open an image before running this script.': '请先打开一张图像，再运行此脚本。',
        'No cells found. Segment cells first.': '未找到细胞。请先做细胞分割。',
        'The cells carry no marker intensities.\n\nMeasure intensities when segmenting (InstanSeg / Cellpose Bridge),\nor run Spatial Figures → Cluster with UMAP to plot UMAP instead.': '细胞上没有 marker 强度测量值。\n\n请在分割时测量强度（InstanSeg / Cellpose 桥接），\n或在空间作图中运行聚类并勾选 UMAP，改为绘制 UMAP。',
        'Enter a name.': '请输入名称。',
        'A gate name cannot contain ":" or control characters.': '门名称不能包含 ":" 或控制字符。',
        '\'%s\' is reserved.': '“%s”是保留名称。',
        '\'%s\' is a marker. Pick a name that is not a marker or channel.': '“%s”是 marker 名。请换一个不与 marker 或通道重名的名称。',
        'Cells already carry a class called \'%s\'. Pick another name.': '细胞已有名为“%s”的分类。请换一个名称。',
        'Follow selection': '跟随选择',
        'Selecting annotations in QuPath sets the scope. Selecting cells does not change it.': '在 QuPath 中选中标注即设定范围；选中细胞不会改变范围。',
        'Refresh from selection': '按当前选择刷新',
        'Whole image': '整张图',
        'Scope: whole image (%s cells)': '范围：整张图（%s 个细胞）',
        'Annotation': '标注',
        'Scope: %s — %s cells': '范围：%s — %s 个细胞',
        'No annotation is selected. Use "Whole image" to plot every cell.': '未选中标注。点“整张图”可绘制所有细胞。',
        'Markers': 'marker 强度',
        'UMAP': 'UMAP',
        'Log scale': '对数坐标',
        'Reset zoom': '重置缩放',
        '  (log scale)': '  （对数坐标）',
        'UMAP: run Spatial figures → Cluster with UMAP and "Write cluster and UMAP to measurements" ticked.': 'UMAP：请在空间作图中运行聚类，并勾选 UMAP 和“将聚类和 UMAP 写入测量值”。',
        'Plot:': '绘图：',
        'Choose markers to plot.': '请选择要绘制的 marker。',
        'Unclassified': '未分类',
        '%s cells plotted': '已绘制 %s 个细胞',
        '%s: %s cells plotted': '%s：已绘制 %s 个细胞',
        ', %s left out for a missing value': '，%s 个因缺少数值未纳入',
        '. Showing a sample of about %s; gates always count every cell.': '。仅显示约 %s 个的抽样；门始终统计全部细胞。',
        '.': '。',
        'Lasso': '套索',
        'Rectangle': '矩形',
        'Clear': '清除',
        'Class': '分类',
        'In gate': '门内',
        '%s of gate': '占门内 %s',
        'Cells': '细胞数',
        '%s of listed cells': '占所列细胞 %s',
        'Shown': '图上',
        'Colour': '颜色',
        'All classes': '全选',
        'Default colour': '恢复默认颜色',
        'Yellow': '黄色',
        'Green': '绿色',
        'Red': '红色',
        'Magenta': '品红',
        'Cyan': '青色',
        'White': '白色',
        'Tick: outline every class on the image. Untick: clear every tick, then tick the classes you want.': '勾选：在图像上勾出全部分类。取消：清空所有勾，再逐个勾选想看的分类。',
        'Tick the classes to outline. Double-click a row for that class alone (with Shift or Ctrl: add or remove it). Click a colour to pick any colour, or right-click a row for a named colour or the default.':
                '打勾选择要在图上勾出的分类。双击一行只看这一类（按住 Shift 或 Ctrl 双击：加选或去掉）。点颜色块可任选颜色；右键某一行可直接选常用颜色或恢复默认颜色。',
        'On the image: %s of %s classes (%s cells).': '图上显示 %s / %s 个分类（%s 个细胞）。',
        'On the image: all %s classes (%s cells).': '图上显示全部 %s 个分类（%s 个细胞）。',
        'All cells in scope': '范围内全部细胞',
        'Cells:': '细胞：',
        'Plot all cells in scope, or one group of them: the cells positive or negative for a marker (Phenotype caller threshold), the cells with or without a class (such as Tumor from a QuPath object classifier), or the cells of a saved gate. A gate drawn while a group is shown is nested in it.':
                '画范围内的全部细胞，或其中一群：某个 marker 阳性或阴性的细胞（按表型判定的阈值）、带或不带某个分类的细胞（比如 QuPath 对象分类器分出的 Tumor），或某个已保存门里的细胞。在显示某一群细胞时画的新门，会嵌套在这一群之下。',
        'Markers (Phenotype caller)': '标记物（表型判定）',
        'Classes': '分类',
        'Saved gates': '已保存的门',
        '+ : cells whose class includes %s': '+：分类中含有 %s 的细胞',
        '− : cells whose class does not include %s (unclassified cells included)': '−：分类中不含 %s 的细胞（包括未分类的细胞）',
        '+ : cells at or above the %s threshold set in the Phenotype caller': '+：达到或高于表型判定中 %s 阈值的细胞（阳性）',
        '− : cells below the %s threshold (cells without a value are left out)': '−：低于 %s 阈值的细胞（阴性；没有该测量值的细胞不计入）',
        'Gate \'%s\' is inside %s, but no cell carries the class %s now. Run the classifier again (with Keep other classes ticked in the Phenotype caller), or delete and redraw the gate.':
                '门“%s”画在 %s 里，但现在没有细胞带 %s 这个分类。请重新运行分类器（并在表型判定中勾选“保留其他分类”），或删除这个门后重画。',
        'Gate %s: %s cells plotted': '门 %s：已绘制 %s 个细胞',
        'No gate drawn: the table lists all %s cells in scope. Left-drag on the plot to draw a gate.':
                '还没有画门：表格列出范围内全部 %s 个细胞。在图上按住左键拖动即可画门。',
        'No gate drawn: the table lists the %s cells of %s (%.1f%% of the cells in scope). Left-drag on the plot to gate inside them.':
                '还没有画门：表格列出 %s 个细胞，即 %s 的全部细胞（占范围内细胞的 %.1f%%）。在图上按住左键拖动，可在其中再画门。',
        '%s: in %s (%s cells), %s are inside (%.1f%%); %.1f%% of all cells in scope':
                '%s：在 %s（%s 个细胞）中有 %s 个在门内（%.1f%%）；占范围内全部细胞的 %.1f%%',
        'Gate \'%s\' has nested gates (%s). Delete those first.': '门“%s”下还有嵌套的门（%s），请先删除它们。',
        'No cells in the gate.': '门内没有细胞。',
        'Show on image': '在图像上显示',
        'Save gate…': '保存门…',
        'Delete gate': '删除门',
        'Add to classes': '加入分类',
        'Remove from classes': '从分类中移除',
        'Export gated cells CSV…': '导出门内细胞 CSV…',
        'Write "Gate: <name>" on every cell of the image (1 inside, 0 outside) and the count and %s on each annotation in scope.': '在全图每个细胞上写入 "Gate: <name>"（门内为 1，门外为 0），并在范围内每个标注上写入计数和 %s。',
        'Add the gate name to the classification of the gated cells, so the other tools can pick them as a phenotype.': '把门名称加入门内细胞的分类，其他工具即可把它们当作一种表型选用。',
        'Remove the gate name from every cell\'s classification.': '从所有细胞的分类中移除该门名称。',
        'Current drawing': '当前绘制',
        '%s: %d of %d cells (%.1f%%)': '%s：%d / %d 个细胞（%.1f%%）',
        '\nDrawn on %s vs %s%s.': '\n绘制坐标：%s vs %s%s。',
        ' (log)': '（对数）',
        'Update gate measurements': '更新门测量值',
        'Name for this gate': '门名称',
        'Replace the saved gate \'%s\'?': '要替换已保存的门“%s”吗？',
        ' and on %s annotation(s)': '及 %s 个标注',
        ' (no annotation in scope, so cell measurements only)': '（范围内没有标注，因此只写入细胞测量值）',
        'Gate \'%s\': %s of %s cells. Written as \'%s\' on cells%s. Press Ctrl+S to keep it.': '门“%s”：%s / %s 个细胞。已作为“%s”写入细胞%s。按 Ctrl+S 保存。',
        'Delete gate \'%s\' and its measurements?': '要删除门“%s”及其测量值吗？',
        '%s cells have \'%s\' in their classification. Remove it from them too?': '有 %s 个细胞的分类中含有“%s”。也从这些细胞中移除吗？',
        'Added \'%s\' to the classification of %s cells. Other tools can now use \'%s+\'. Press Ctrl+S to keep it.': '已把“%s”加入 %s 个细胞的分类。其他工具现在可以使用“%s+”。按 Ctrl+S 保存。',
        'Removed \'%s\' from the classification of %s cells.': '已把“%s”从 %s 个细胞的分类中移除。',
        'Export gated cells': '导出门内细胞',
        'Saved %s cells to %s': '已将 %s 个细胞保存到 %s',
        'Gate': '门',
        'Composition': '分类组成',
        'Group statistics — %s': '群体统计 — %s',
        'Update': '更新',
        'Cancel': '取消',
        'current drawing': '当前绘制',
        'Gate \'%s\' is inside %s, but %s has no threshold now. Set it in the Phenotype caller, or delete and redraw the gate.':
                '门“%s”画在 %s 里，但 %s 现在没有阈值。请在表型判定中设好阈值，或删除这个门后重画。',
        'Parent gate \'%s\' no longer exists. Delete and redraw \'%s\'.': '上级门“%s”已经不存在。请删除“%s”后重画。',
        'Measurement \'%s\' is missing on %s cells (was the compartment changed?). Switch it back in the Phenotype caller, or redraw the gate on the new measurement.':
                '测量值“%s”在 %s 个细胞上缺失（是不是改过区室？）。请在表型判定中改回去，或在新的测量值上重画这个门。',
        'Gate \'%s\' was drawn on \'%s\', but %s is now measured as \'%s\' (the compartment was changed). Switch it back in the Phenotype caller, or redraw the gate on the new measurement.':
                '门“%s”画在“%s”上，但 %s 现在用的测量值是“%s”（区室改过了）。请在表型判定中改回去，或在新的测量值上重画这个门。',
        'A class or marker called \'%s\' now exists. Delete the gate and save it under another name.':
                '现在已有名为“%s”的分类或 marker。请删除这个门，换一个名称重新保存。',
        '%s saved gates no longer match the data: %s. Select one and press Update.': '有 %s 个已保存的门和当前数据对不上：%s。选中其中一个，点“更新门测量值”。',
        '1 saved gate no longer matches the data: %s. Select it and press Update.': '有 1 个已保存的门和当前数据对不上：%s。选中它，点“更新门测量值”。',
        'Not written for the current cells.': '当前这批细胞上还没有写入这个门的测量值。',
        'Out of date: stored %s cells, now %s.': '已过期：存的是 %s 个细胞，现在是 %s 个。',
        'Out of date: %s cells have a different value now.': '已过期：有 %s 个细胞的值和现在算出来的不一样。',
        'Out of date: the classes of %s cells do not match the gate.': '已过期：有 %s 个细胞的分类和门对不上。',
        '%s: %s → %s cells (%s).': '%s：%s → %s 个细胞（%s）。',
        'Check on the scatter plot that the gate still covers the population.': '请在散点图上确认这个门还圈得住原来那群细胞。',
        '%s cells have no value for \'%s\' and will get no gate value.': '有 %s 个细胞没有“%s”的数值，不会写入门测量值。',
        'Nested gates will be updated too: %s.': '下级门会一起更新：%s。',
        'Nested gate \'%s\' will not be updated: %s': '下级门“%s”不会更新：%s',
        'Classes will follow: %s cells gain \'%s\', %s lose it.': '分类会跟着改：%s 个细胞加上“%s”，%s 个细胞去掉它。',
        'Add \'%s\' back to the classes of the %s gated cells': '把“%s”加回这 %s 个门内细胞的分类',
        'Updated %s (%s cells). Press Ctrl+S to keep it.': '已更新 %s（%s 个细胞）。按 Ctrl+S 保存。',
        'Updated %s (%s cells) and %s nested gate(s). Press Ctrl+S to keep it.': '已更新 %s（%s 个细胞）和 %s 个下级门。按 Ctrl+S 保存。',
        'Key': '项目',
        'Value': '数值',
        '%s cells': '%s 细胞',
        '%s (%s; %s of cells with a value)': '%s（%s；占有测量值的 %s）',
        '%s of scope': '占范围 %s',
        '%s of parent': '占上级 %s',
        '%s classes': '%s 个分类',
        'Computing…': '计算中…',
        'No cells': '无细胞',
        'Copy all': '复制全部',
        'Cells of the group at or above each marker\'s Phenotype Caller threshold, and their share of the group.': '这群细胞里达到或高于各 marker 表型判定阈值的细胞数，以及占这群细胞的百分比。',
        'Left-drag: draw a gate · Scroll: zoom · Right-drag: pan': '左键拖动：画门 · 滚轮：缩放 · 右键拖动：平移',
    ]
}


// ---------------------------------------------------------------------------
// Measurement names (same class as Spatial Figures)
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
// Per-image settings (same class as the Phenotype Caller)
// ---------------------------------------------------------------------------

class ImageSettings {

    private static final String FIELD = '\u001F'
    private static final String RECORD = '\u001E'

    static Map<String, String> load(imageData, String key) {
        try {
            def raw = imageData?.getProperty(key)
            if (!(raw instanceof String) || raw.isEmpty())
                return [:]
            def out = [:]
            raw.split(RECORD).each { rec ->
                if (!rec) return
                int i = rec.indexOf(FIELD)
                if (i > 0)
                    out[rec.substring(0, i)] = rec.substring(i + 1)
            }
            return out
        } catch (Exception ignored) {
            return [:]
        }
    }

    static void save(imageData, String key, Map<String, String> values) {
        try {
            if (imageData == null)
                return
            if (values.isEmpty()) {
                imageData.removeProperty(key)
                return
            }
            def sb = new StringBuilder()
            values.each { k, v ->
                if (k == null || v == null) return
                if (sb.length() > 0) sb.append(RECORD)
                sb.append(k).append(FIELD).append(v)
            }
            imageData.setProperty(key, sb.toString())
        } catch (Exception ignored) {
        }
    }
}


// ---------------------------------------------------------------------------
// A gate: a polygon in the plotted (transformed) coordinates of two axes.
//
// Stored with the axes it was drawn on, so its cells are the same whichever
// axes are on screen later. Saved on the image as plain text, one record per
// gate: x measurement, y measurement, log flag, "x,y;x,y;..." points, the
// parent gate's name (empty for a gate drawn on all cells in scope), and
// whether its name was added to the cells' classes.
//
// A gate with a parent is nested, as in flow cytometry: its cells are the
// parent's cells that also fall inside its own polygon.
// ---------------------------------------------------------------------------

class CellGate {

    private static final String SEP = '\u001D'

    String name
    String xMeas
    String yMeas
    boolean log
    List<double[]> points = []
    String parent
    /** "Add to classes" was pressed for this gate: its name is one of the cells' class components. */
    boolean inClasses
    /** Read from a record older than that flag; the classes on the cells have to say. */
    boolean inClassesUnknown
    private Path2D.Double cached

    Path2D.Double path() {
        if (cached == null) {
            def p = new Path2D.Double()
            for (int i = 0; i < points.size(); i++) {
                double[] pt = points[i]
                if (i == 0) p.moveTo(pt[0], pt[1])
                else p.lineTo(pt[0], pt[1])
            }
            p.closePath()
            cached = p
        }
        return cached
    }

    boolean sameAxes(String x, String y, boolean lg) {
        return xMeas == x && yMeas == y && log == lg
    }

    CellGate named(String n) {
        return new CellGate(name: n, xMeas: xMeas, yMeas: yMeas, log: log, points: points, parent: parent,
                inClasses: inClasses, inClassesUnknown: inClassesUnknown)
    }

    String encode() {
        def pts = points.collect { double[] p -> "${p[0]},${p[1]}" }.join(';')
        return [xMeas, yMeas, String.valueOf(log), pts, parent ?: '', String.valueOf(inClasses)].join(SEP)
    }

    static CellGate decode(String name, String text) {
        try {
            def f = text.split(SEP, -1)
            if (f.length < 4) return null
            def pts = []
            for (String rec : f[3].split(';')) {
                if (!rec) continue
                def xy = rec.split(',')
                pts.add([Double.parseDouble(xy[0]), Double.parseDouble(xy[1])] as double[])
            }
            if (pts.size() < 3) return null
            // Gates saved before nesting existed have four fields, and before
            // the classes flag five
            return new CellGate(name: name, xMeas: f[0], yMeas: f[1],
                    log: Boolean.parseBoolean(f[2]), points: pts,
                    parent: f.length > 4 && f[4] ? f[4] : null,
                    inClasses: f.length > 5 && Boolean.parseBoolean(f[5]),
                    inClassesUnknown: f.length <= 5)
        } catch (Exception ignored) {
            return null
        }
    }
}


// ---------------------------------------------------------------------------
// Axis transform and ticks.
//
// The log axis is a signed log1p, the same transform the Phenotype Caller's
// "Log scale" histogram uses for positive values, so a threshold sits where
// the caller showed it.
// ---------------------------------------------------------------------------

class AxisMath {

    /**
     * Whether a cell with this value is positive: at or above the threshold, as
     * QuPath's own single measurement classifier has it. A cell without a value
     * is not. The test for it has to be explicit, because Groovy compares
     * doubles with compareTo, where NaN is greater than every number.
     *
     * The Phenotype caller has the same function; keep the two alike.
     */
    static boolean isPositive(double value, double threshold) {
        return !Double.isNaN(value) && !Double.isNaN(threshold) && value >= threshold
    }

    static double fwd(double v, boolean log) {
        if (!log) return v
        return v >= 0 ? Math.log1p(v) : -Math.log1p(-v)
    }

    static double inv(double v, boolean log) {
        if (!log) return v
        return v >= 0 ? Math.expm1(v) : -Math.expm1(-v)
    }

    /** Ticks in plotted units. A log axis gets round raw values (0, 1, 2, 3, 5, 10, ...). */
    static List<Double> ticks(double lo, double hi, boolean log) {
        def out = []
        if (!(hi > lo)) return out
        if (log) {
            def raw = [0d]
            for (int e = -2; e <= 6; e++)
                for (double m : [1d, 2d, 3d, 5d]) {
                    double v = m * Math.pow(10, e)
                    raw.add(v)
                    raw.add(-v)
                }
            def inRange = raw.collect { fwd(it as double, true) }.findAll { it >= lo && it <= hi }.sort()
            if (inRange.size() > 8)
                inRange = raw.findAll { double v -> v == 0d || Math.abs(Math.log10(Math.abs(v)) % 1) < 1e-9 }
                        .collect { fwd(it as double, true) }.findAll { it >= lo && it <= hi }.sort()
            return inRange
        }
        double raw = (hi - lo) / 6
        double mag = Math.pow(10, Math.floor(Math.log10(raw)))
        double norm = raw / mag
        double step = (norm < 1.5 ? 1 : norm < 3 ? 2 : norm < 7 ? 5 : 10) * mag
        double t = Math.ceil(lo / step) * step
        while (t <= hi + step * 1e-9) {
            out.add(Math.abs(t) < step * 1e-9 ? 0d : t)
            t += step
        }
        return out
    }

    /** Log ticks ordered 0, decades, then 5, 2, 3 multiples; linear ticks unchanged. */
    static List<Double> byImportance(List<Double> ticks, boolean log) {
        if (!log) return ticks
        def rank = { double t ->
            double raw = Math.abs(inv(t, true))
            if (raw < 1e-12) return 0
            double m = raw / Math.pow(10, Math.floor(Math.log10(raw)))
            if (Math.abs(m - 1) < 1e-6) return 1
            if (Math.abs(m - 5) < 1e-6) return 2
            if (Math.abs(m - 2) < 1e-6) return 3
            return 4
        }
        return ticks.sort(false) { a, b -> rank(a) <=> rank(b) ?: Math.abs(a) <=> Math.abs(b) }
    }

    static String fmt(double v) {
        double a = Math.abs(v)
        if (a == 0) return '0'
        if (a >= 10000 || a < 0.01) return String.format(Locale.ROOT, '%.1e', v)
        if (a >= 100) return String.format(Locale.ROOT, '%.0f', v)
        if (a >= 10) return String.format(Locale.ROOT, '%.1f', v)
        return String.format(Locale.ROOT, '%.2f', v)
    }
}


// ---------------------------------------------------------------------------
// The two loops that touch every cell, statically compiled so a slide's worth
// of points redraws while dragging.
// ---------------------------------------------------------------------------

class ScatterMath {

    /** Paint 2x2 px points into an ARGB buffer, 75 % over what is already there. */
    @groovy.transform.CompileStatic
    static void render(int[] buf, int w, int h, double[] tx, double[] ty, int[] col, int[] order,
                       int step, double x0, double x1, double y0, double y1) {
        double sx = w / (x1 - x0)
        double sy = h / (y1 - y0)
        for (int k = 0; k < order.length; k += step) {
            int i = order[k]
            int px = (int) Math.floor((tx[i] - x0) * sx)
            int py = (int) Math.floor((y1 - ty[i]) * sy)
            if (px < 0 || py < 0 || px >= w || py >= h) continue
            int c = col[i]
            blend(buf, w, h, px, py, c)
            blend(buf, w, h, px + 1, py, c)
            blend(buf, w, h, px, py + 1, c)
            blend(buf, w, h, px + 1, py + 1, c)
        }
    }

    @groovy.transform.CompileStatic
    private static void blend(int[] buf, int w, int h, int x, int y, int c) {
        if (x >= w || y >= h) return
        int idx = y * w + x
        int b = buf[idx]
        int r = ((((c >> 16) & 255) * 3) + ((b >> 16) & 255)) >> 2
        int g = ((((c >> 8) & 255) * 3) + ((b >> 8) & 255)) >> 2
        int bl = (((c & 255) * 3) + (b & 255)) >> 2
        buf[idx] = -16777216 | (r << 16) | (g << 8) | bl
    }

    /** Which of the first n points lie inside the path. */
    @groovy.transform.CompileStatic
    static boolean[] inside(double[] tx, double[] ty, int n, Path2D path) {
        def b = path.getBounds2D()
        double x0 = b.getMinX(), x1 = b.getMaxX(), y0 = b.getMinY(), y1 = b.getMaxY()
        boolean[] out = new boolean[n]
        for (int i = 0; i < n; i++) {
            double x = tx[i], y = ty[i]
            if (x < x0 || x > x1 || y < y0 || y > y1) continue
            out[i] = path.contains(x, y)
        }
        return out
    }
}


// ---------------------------------------------------------------------------
// Gated cells on the image: outlines when zoomed in, dots when zoomed out.
// Draws only; never changes classifications or the selection.
// ---------------------------------------------------------------------------

class GatedCellsOverlay extends AbstractOverlay {

    /** The cells to outline, grouped by colour: [java.awt.Color, List of cells] pairs. */
    List<List> groups = []
    // Wider than QuPath's own cell outlines, which can be the same colour
    double lineWidth = 2.5

    GatedCellsOverlay(OverlayOptions options) {
        super(options)
        setOpacity(1.0)
    }

    @Override
    void paintOverlay(Graphics2D g, ImageRegion region, double downsample,
                      ImageData<BufferedImage> imageData, boolean paintCompletely) {
        def list = groups
        if (list == null || list.isEmpty())
            return
        double stroke = Math.max(lineWidth * downsample, downsample * 0.5)
        double pad = Math.max(stroke * 2, downsample * 4)
        double x0 = Double.NEGATIVE_INFINITY, y0 = Double.NEGATIVE_INFINITY
        double x1 = Double.POSITIVE_INFINITY, y1 = Double.POSITIVE_INFINITY
        if (region != null) {
            x0 = region.getX() - pad; y0 = region.getY() - pad
            x1 = region.getX() + region.getWidth() + pad
            y1 = region.getY() + region.getHeight() + pad
        }
        // Zoomed out, outlines merge into a smear; a dot per cell stays readable
        boolean dots = downsample > 4
        double r = 2.5 * downsample
        def dot = new Ellipse2D.Double()
        Graphics2D g2d = (Graphics2D) g.create()
        try {
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            setAlphaComposite(g2d)
            // Class colours can be dark, and a dark line is lost on a fluorescence
            // image. A white line under every outline first, then the colours.
            def halo = new java.awt.Color(255, 255, 255, 230)
            for (int pass = 0; pass < 2; pass++) {
                boolean under = pass == 0
                g2d.setStroke(new BasicStroke((float) (under ? stroke * 1.9 : stroke)))
                double rr = under ? r * 1.35 : r
                for (List group : list) {
                    g2d.setColor(under ? halo : (java.awt.Color) group[0])
                    for (PathObject cell : (List<PathObject>) group[1]) {
                        def roi = cell.getROI()
                        if (roi == null) continue
                        if (roi.getBoundsX() > x1 || roi.getBoundsX() + roi.getBoundsWidth() < x0) continue
                        if (roi.getBoundsY() > y1 || roi.getBoundsY() + roi.getBoundsHeight() < y0) continue
                        if (dots) {
                            dot.setFrame(roi.getCentroidX() - rr, roi.getCentroidY() - rr, 2 * rr, 2 * rr)
                            g2d.fill(dot)
                        } else {
                            def shape = roi.getShape()
                            if (shape != null)
                                g2d.draw(shape)
                        }
                    }
                }
            }
        } finally {
            g2d.dispose()
        }
    }
}


// ---------------------------------------------------------------------------
// The colour column of the class table: a swatch that opens a colour picker.
// ---------------------------------------------------------------------------

class SwatchCell extends TableCell<List, String> {

    private final ColorPicker picker = new ColorPicker()
    private final Closure colourOf
    private final Closure onPick
    private boolean updating = false

    /** colourOf(row) gives the row's colour; onPick(row, colour) is called when the user picks another. */
    SwatchCell(Closure colourOf, Closure onPick) {
        this.colourOf = colourOf
        this.onPick = onPick
        picker.getStyleClass().add('button')
        picker.setStyle('-fx-color-label-visible: false; -fx-padding: 0 2 0 2;')
        picker.valueProperty().addListener({ o, was, now ->
            if (updating || now == null)
                return
            List row = currentRow()
            if (row != null)
                this.onPick.call(row, now)
        } as javafx.beans.value.ChangeListener)
        setContentDisplay(ContentDisplay.GRAPHIC_ONLY)
    }

    private List currentRow() {
        def tv = getTableView()
        int i = getIndex()
        if (tv == null || i < 0 || i >= tv.getItems().size())
            return null
        return (List) tv.getItems().get(i)
    }

    @Override
    protected void updateItem(String item, boolean empty) {
        super.updateItem(item, empty)
        List row = currentRow()
        if (empty || row == null) {
            setGraphic(null)
            return
        }
        updating = true
        try {
            picker.setValue((Color) colourOf.call(row))
        } finally {
            updating = false
        }
        setGraphic(picker)
    }
}


// ---------------------------------------------------------------------------
// An entry of the "Cells:" list: group titles are greyed and cannot be picked,
// the entries under them are set in. The closed box shows the plain text.
// ---------------------------------------------------------------------------

class ShowInCell extends ListCell<String> {

    private final Closure textOf
    private final Closure kindOf
    private final boolean inList

    /** textOf(item): what is shown; kindOf(item): "title", "plain" (stands alone) or "entry". */
    ShowInCell(Closure textOf, Closure kindOf, boolean inList) {
        this.textOf = textOf
        this.kindOf = kindOf
        this.inList = inList
    }

    @Override
    protected void updateItem(String item, boolean empty) {
        super.updateItem(item, empty)
        setText(empty ? null : (String) textOf.call(item))
        String kind = empty ? 'plain' : (String) kindOf.call(item)
        setDisable(inList && kind == 'title')
        if (!inList || kind == 'plain')
            setStyle('')
        else if (kind == 'title')
            setStyle('-fx-text-fill: #777; -fx-font-weight: bold; -fx-padding: 4 4 1 4;')
        else
            setStyle('-fx-padding: 2 4 2 18;')
    }
}

class PhenotypeViewerPanel {

    private static final PANEL_TITLE = 'Phenotype viewer'
    private static final CELL_COMPARTMENTS = ['Nucleus', 'Cytoplasm', 'Membrane', 'Cell']
    private static final WHOLE_OBJECT = 'Whole object'
    private static final PHENOTYPE_KEY = 'spatialtoolkit.phenotype.v1'
    private static final GATES_KEY = 'spatialtoolkit.viewer.gates.v1'
    private static final VIEW_KEY = 'spatialtoolkit.viewer.v1'
    private static final GATE_PREFIX = 'Gate: '
    private static final UMAP_X = 'SpatialFigures: UMAP 1'
    private static final UMAP_Y = 'SpatialFigures: UMAP 2'
    private static final CURRENT_GATE = 'Current drawing'
    private static final ALL_CELLS = 'All cells in scope'
    private static final MODE_MARKERS = 'Markers'
    private static final MODE_UMAP = 'UMAP'
    private static final MAX_DRAWN = 200000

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
        def hierarchy = imageData.getHierarchy()
        def server = imageData.getServer()
        def detections = new ArrayList<PathObject>(hierarchy.getDetectionObjects().findAll { it.getROI() != null })
        if (detections.isEmpty()) {
            Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('No cells found. Segment cells first.'))
            return
        }

        def cal = server.getPixelCalibration()
        boolean calibrated = cal.hasPixelSizeMicrons()
        double pxUm = calibrated ? cal.getAveragedPixelSizeMicrons() : 1d
        def imageName = server.getMetadata()?.getName() ?: 'image'
        def channels = (0..<server.nChannels()).collect { server.getChannel(it).getName() }

        // Measurement names, from cells spread over the whole list: UMAP and gate
        // measurements can sit on only some of the cells.
        def allMeasurements = new TreeSet<String>()
        int scanStep = Math.max(1, (int) (detections.size() / 2000))
        for (int i = 0; i < detections.size(); i += scanStep)
            allMeasurements.addAll(detections[i].getMeasurementList().getNames())

        def intensityMeasurements = allMeasurements.findAll { m ->
            channels.any { ch -> ch && Meas.namesChannel(m, ch) }
        }.toList().sort()
        def compartmentsPresent = CELL_COMPARTMENTS.findAll { c ->
            intensityMeasurements.any { Meas.compartmentOf(it) == c }
        }
        if (intensityMeasurements.any { Meas.compartmentOf(it) == WHOLE_OBJECT })
            compartmentsPresent.add(WHOLE_OBJECT)
        def defaultCompartment = ['Cell', 'Nucleus', 'Cytoplasm', 'Membrane', WHOLE_OBJECT]
                .find { compartmentsPresent.contains(it) } ?: WHOLE_OBJECT

        // What the Phenotype Caller stored on this image: per marker compartment,
        // threshold, and whether it showed a log scale.
        def phenoSettings = ImageSettings.load(imageData, PHENOTYPE_KEY)
        def markers = new LinkedHashMap<String, Map>()
        for (String ch : channels) {
            def m = Meas.shortMarker(ch)
            if (!m || m ==~ /(?i)(dapi|autofluorescence|af)/) continue
            String inherited = phenoSettings["row.${m}.compartment".toString()]
            if (inherited != null && inherited.startsWith('Whole object')) inherited = WHOLE_OBJECT
            String meas = null
            for (String c : [inherited ?: defaultCompartment, defaultCompartment] + compartmentsPresent) {
                meas = Meas.measurementFor(intensityMeasurements, ch, c)
                if (meas != null) break
            }
            if (meas == null) continue
            // A threshold belongs to the measurement it was set on; drop it if this
            // marker fell back to another compartment.
            double thr = Double.NaN
            def t = phenoSettings["row.${m}.threshold".toString()]
            if (t && inherited && Meas.compartmentOf(meas) == inherited) {
                try { thr = Double.parseDouble(t) } catch (NumberFormatException ignored) { }
            }
            // Unticked in the caller: it takes no part in the classes, so it defines no population
            String used = phenoSettings["row.${m}.use".toString()]
            markers.put(m, [channel: ch, measurement: meas, threshold: thr, use: used == null || Boolean.parseBoolean(used)])
        }
        boolean hasUmap = allMeasurements.contains(UMAP_X) && allMeasurements.contains(UMAP_Y)
        if (markers.isEmpty() && !hasUmap) {
            Dialogs.showErrorMessage(tr(PANEL_TITLE),
                    tr('The cells carry no marker intensities.\n\nMeasure intensities when segmenting (InstanSeg / Cellpose Bridge),\nor run Spatial Figures → Cluster with UMAP to plot UMAP instead.'))
            return
        }
        boolean defaultLog = phenoSettings['logScale'] != null ? Boolean.parseBoolean(phenoSettings['logScale']) : true

        def state = [
                scopeAnns  : [],
                scopeCells : detections,
                annCells   : [:],
                axisCache  : [:],
                plot       : null,     // [axes, data, col, order, quad]
                view       : null,     // [x0, x1, y0, y1] in plotted units
                full       : null,
                current    : null,     // the gate being drawn, not saved
                gates      : new LinkedHashMap<String, CellGate>(),
                active     : null,
                showIn     : null,     // the population plotted: a saved gate's name, a marker population key, or null for all
                members    : [],       // cells of the active gate, or of the whole population when none is drawn
                wholeScope : true,     // members is simply every cell in scope
                classFilter: null,     // the classes outlined on the image (a set of names), or null for all
                filterByUser: false,   // the user ticked classes; otherwise the default for the view applies
                shown      : [],       // the cells outlined on the image
                drawing    : null,
                panLast    : null,
                restoring  : false,
                redrawQueued: false
        ]
        ImageSettings.load(imageData, GATES_KEY).each { k, v ->
            def g = CellGate.decode(k, v)
            if (g != null) state.gates.put(k, g)
        }

        def escCsv = { String s -> '"' + (s ?: '').replace('"', '""') + '"' }

        // ---------------------------------------------------------------------------
        // Scope: the cells of the selected annotations, or the whole image
        // ---------------------------------------------------------------------------

        /** Cells whose centroid falls inside the annotation, cached per ROI. */
        def cellsInAnnotation = { PathObject ann ->
            if (ann == null || ann.getROI() == null) return []
            def roi = ann.getROI()
            def key = System.identityHashCode(roi)
            def hit = state.annCells[key]
            if (hit != null) return hit
            def g = roi.getGeometry()
            def prepared = PreparedGeometryFactory.prepare(g)
            def factory = g.getFactory()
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
            state.annCells[key] = out
            return out
        }

        def computeScopeCells = {
            def anns = state.scopeAnns as List
            if (anns == null || anns.isEmpty())
                return detections
            def seen = new LinkedHashSet<PathObject>()
            for (PathObject ann : anns)
                seen.addAll(cellsInAnnotation(ann))
            return new ArrayList<PathObject>(seen)
        }

        // ---------------------------------------------------------------------------
        // Axis data and gate membership
        //
        // Which cells a gate holds does not depend on the scope: a cell is inside when
        // its own two values fall in the gate's shape and it belongs to the gate's
        // parent. The scope only decides which cells are looked at. So everything here
        // works on a "context": a list of cells with a cache of its own. The plot and
        // the tables use the scope; gate measurements are written, and checked, on the
        // whole image.
        // ---------------------------------------------------------------------------

        def scopeContext = { [cells: state.scopeCells, cache: state.axisCache, gates: state.gates] }
        /** Every cell of the image, with a fresh cache: never mixed with the scope's. */
        def wholeContext = { [cells: detections, cache: new HashMap(), gates: state.gates] }

        /**
         * Values of two measurements for the context's cells. Cells missing either are
         * left out; missingX and missingY say how many lack each one.
         */
        def axisDataIn = { Map ctx, String xMeas, String yMeas, boolean log ->
            def key = xMeas + '\u001F' + yMeas + '\u001F' + log
            def hit = ctx.cache[key]
            if (hit != null) return hit
            def cells = ctx.cells as List<PathObject>
            int size = cells.size()
            double[] rx = new double[size]
            double[] ry = new double[size]
            double[] tx = new double[size]
            double[] ty = new double[size]
            def objs = new ArrayList<PathObject>(size)
            int n = 0, missingX = 0, missingY = 0
            for (PathObject c : cells) {
                def ml = c.getMeasurementList()
                double a = ml.getOrDefault(xMeas, Double.NaN)
                double b = ml.getOrDefault(yMeas, Double.NaN)
                boolean noA = Double.isNaN(a) || Double.isInfinite(a)
                boolean noB = Double.isNaN(b) || Double.isInfinite(b)
                if (noA) missingX++
                if (noB) missingY++
                if (noA || noB)
                    continue
                objs.add(c)
                rx[n] = a
                ry[n] = b
                tx[n] = AxisMath.fwd(a, log)
                ty[n] = AxisMath.fwd(b, log)
                n++
            }
            def res = [objs: objs, n: n, excluded: size - n, missingX: missingX, missingY: missingY,
                       rx: Arrays.copyOf(rx, n), ry: Arrays.copyOf(ry, n),
                       tx: Arrays.copyOf(tx, n), ty: Arrays.copyOf(ty, n)]
            ctx.cache[key] = res
            return res
        }
        def axisData = { String xMeas, String yMeas, boolean log -> axisDataIn(scopeContext(), xMeas, yMeas, log) }

        // ---------------------------------------------------------------------------
        // Marker populations: the cells at or above (or below) one marker's Phenotype
        // Caller threshold. They need no drawing, so they are not saved gates; a key
        // such as "M:+:CD8" stands for one wherever a gate name would. It cannot clash
        // with a gate name, because those may not contain ":".
        // ---------------------------------------------------------------------------

        def popKey = { String marker, boolean positive -> 'M:' + (positive ? '+' : '-') + ':' + marker }
        // Class populations: the cells whose class carries a name that is neither a
        // marker nor a gate, such as "Tumor" from a QuPath object classifier, or not.
        // A class name holds no ":", so "C:+:Tumor" cannot clash with anything either.
        def classKey = { String name, boolean positive -> 'C:' + (positive ? '+' : '-') + ':' + name }
        def isPopKey = { String key ->
            key != null && key.length() >= 5 && (key.startsWith('M:') || key.startsWith('C:')) && key.substring(3, 4) == ':'
        }
        def isClassKey = { String key -> isPopKey(key) && key.startsWith('C:') }

        /** [marker, positive, measurement, threshold] for a usable population key, else null. */
        def markerPop = { String key ->
            if (!isPopKey(key) || isClassKey(key))
                return null
            String m = key.substring(4)
            def info = markers[m]
            if (info == null || !info.use || Double.isNaN(info.threshold as double))
                return null
            return [marker: m, positive: key.substring(2, 3) == '+', measurement: info.measurement, threshold: info.threshold]
        }

        /**
         * Class names on the cells that are neither a marker nor a gate: what a
         * classifier left. Read from the cells by scanClasses, not on every call.
         */
        state.classNames = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER)
        // The caller's negative class ("no marker positive") is the caller's, not a classifier's
        def callerNegatives = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER)
        if (phenoSettings['negativeClass']) callerNegatives.add(phenoSettings['negativeClass'] as String)
        (phenoSettings['negativesUsed'] ?: '').split('\u001D').each { if (it) callerNegatives.add(it) }
        def scanClasses = {
            def seen = new HashSet<PathClass>()
            def names = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER)
            for (PathObject det : detections) {
                def pc = det.getPathClass()
                if (pc != null && seen.add(pc))
                    names.addAll(PathClassTools.splitNames(pc))
            }
            names.removeAll(markers.keySet())
            names.removeAll(channels.findAll { it != null })
            names.removeAll(state.gates.keySet())
            names.removeAll(callerNegatives)
            boolean changed = names != state.classNames
            // Replaced, not refilled: the gate check reads it on another thread
            state.classNames = names
            return changed
        }
        scanClasses()

        /** [name, positive] for a class population whose name the cells still carry, else null. */
        def classPop = { String key ->
            if (!isClassKey(key))
                return null
            String name = key.substring(4)
            return (state.classNames as Set<String>).contains(name) ? [name: name, positive: key.substring(2, 3) == '+'] : null
        }

        /** Any population that can be used now: [kind, name, positive], else null. */
        def popInfo = { String key ->
            def mp = markerPop(key)
            if (mp != null) return [kind: 'marker', name: mp.marker, positive: mp.positive]
            def cp = classPop(key)
            if (cp != null) return [kind: 'class', name: cp.name, positive: cp.positive]
            return null
        }
        def popKeyOf = { Map info, boolean positive ->
            info.kind == 'class' ? classKey(info.name as String, positive) : popKey(info.name as String, positive)
        }

        /** "CD8+" or "Tumor-", whether or not the population can be used now. */
        def popLabel = { String key ->
            return isPopKey(key) ? key.substring(4) + (key.substring(2, 3) == '+' ? '+' : '-') : key
        }

        /**
         * Cells of the context in a marker population, by the caller's own rule
         * "value >= threshold". A cell without a value is in neither population.
         * A class population: the cells whose class carries the name, or not
         * (unclassified cells included). Read afresh, as classes can change.
         */
        def markerCellsIn = { Map ctx, String key ->
            def cp = classPop(key)
            if (cp != null) {
                String name = cp.name
                boolean positive = cp.positive
                def known = new HashMap<PathClass, Boolean>()
                def out = new LinkedHashSet<PathObject>()
                for (PathObject c : ctx.cells as List<PathObject>) {
                    def pc = c.getPathClass()
                    boolean has = false
                    if (pc != null) {
                        Boolean hit = known.get(pc)
                        if (hit == null) {
                            hit = PathClassTools.splitNames(pc).any { it.equalsIgnoreCase(name) }
                            known.put(pc, hit)
                        }
                        has = hit.booleanValue()
                    }
                    if (has == positive) out.add(c)
                }
                return out
            }
            def mp = markerPop(key)
            if (mp == null) return null
            def cacheKey = 'pop\u001F' + key
            def hit = ctx.cache[cacheKey]
            if (hit != null) return hit
            String meas = mp.measurement
            double thr = mp.threshold as double
            boolean positive = mp.positive
            def out = new LinkedHashSet<PathObject>()
            for (PathObject c : ctx.cells as List<PathObject>) {
                double v = c.getMeasurementList().getOrDefault(meas, Double.NaN)
                if (Double.isNaN(v)) continue
                if (AxisMath.isPositive(v, thr) == positive) out.add(c)
            }
            ctx.cache[cacheKey] = out
            return out
        }
        def markerCells = { String key -> markerCellsIn(scopeContext(), key) }

        /**
         * The gates from the top level down to g, the marker population the top one
         * sits in (top), and what is in the way (missing): a gate that was saved inside
         * a population or gate that cannot be found now. Only a gate saved with no
         * parent is a gate on all cells; a parent that has gone is never read as none.
         */
        def resolveChain = { CellGate g, Map gates = null ->
            def all = gates ?: (state.gates as Map)
            def chain = []
            def seen = new HashSet<String>()
            if (g.name) seen.add(g.name)
            def cur = g
            String top = null
            def missing = null
            while (true) {
                chain.add(0, cur)
                String p = cur.parent
                if (!p) break
                if (isPopKey(p)) {
                    if (popInfo(p) == null) missing = [of: cur, parent: p, marker: true]
                    else top = p
                    break
                }
                def up = all[p] as CellGate
                if (up == null || !seen.add(p)) {
                    missing = [of: cur, parent: p, marker: false]
                    break
                }
                cur = up
            }
            return [chain: chain, top: top, missing: missing]
        }
        def gateChain = { CellGate g -> resolveChain(g).chain }

        /**
         * Cells of the context inside a gate, each level judged on the axes it was
         * drawn on. A nested gate keeps only the cells that are also inside every gate
         * above it, and the top gate may itself sit in a marker population. universe:
         * the cells the gate was judged against (the parent's cells, or every cell),
         * with values on its axes. parentCount: the parent's cells. A gate whose parent
         * cannot be found holds no cells, and says so in missing.
         */
        def membersIn = { Map ctx, CellGate g ->
            if (g == null)
                return [members: [], universe: 0, mask: null, data: null, parent: null, parentCount: 0, missing: null]
            def rc = resolveChain(g, ctx.gates as Map)
            def d = axisDataIn(ctx, g.xMeas, g.yMeas, g.log)
            if (rc.missing != null)
                return [members: [], universe: 0, mask: new boolean[d.n as int], data: d, parent: null,
                        parentCount: 0, parentCells: null, missing: rc.missing]
            def chain = rc.chain
            String topParent = rc.top
            Set<PathObject> allowed = markerCellsIn(ctx, topParent) as Set<PathObject>
            for (int k = 0; k < chain.size() - 1; k++) {
                CellGate level = chain[k]
                def ld = axisDataIn(ctx, level.xMeas, level.yMeas, level.log)
                boolean[] lm = ScatterMath.inside(ld.tx as double[], ld.ty as double[], ld.n as int, level.path())
                def next = new HashSet<PathObject>()
                for (int i = 0; i < lm.length; i++) {
                    PathObject c = ld.objs[i]
                    if (lm[i] && (allowed == null || allowed.contains(c)))
                        next.add(c)
                }
                allowed = next
            }
            boolean[] mask = ScatterMath.inside(d.tx as double[], d.ty as double[], d.n as int, g.path())
            def out = new ArrayList<PathObject>()
            int universe = 0
            for (int i = 0; i < mask.length; i++) {
                PathObject c = d.objs[i]
                if (allowed != null && !allowed.contains(c)) {
                    mask[i] = false
                    continue
                }
                universe++
                if (mask[i]) out.add(c)
            }
            return [members: out, universe: universe, mask: mask, data: d,
                    parent: chain.size() > 1 ? chain[chain.size() - 2].name : (allowed != null ? topParent : null),
                    parentCount: allowed == null ? 0 : allowed.size(), parentCells: allowed, missing: null]
        }
        def membersOf = { CellGate g -> membersIn(scopeContext(), g) }

        /** Saved gates whose parent is the named gate. */
        def childrenOf = { String name ->
            state.gates.values().findAll { it.parent == name }*.name
        }

        /** Every saved gate below the named one, parents before their children. */
        def descendantsOf = { String name ->
            def out = new ArrayList<CellGate>()
            def pending = new ArrayList<String>([name])
            def seen = new HashSet<String>([name])
            while (!pending.isEmpty()) {
                String at = pending.remove(0)
                for (String child : childrenOf(at)) {
                    if (!seen.add(child)) continue
                    out.add(state.gates[child] as CellGate)
                    pending.add(child)
                }
            }
            return out
        }

        /** The cells of a population (marker population or saved gate), or null for every cell in scope. */
        def populationCells = { String key ->
            if (key == null) return null
            def viaMarker = markerCells(key)
            if (viaMarker != null) return viaMarker as Set<PathObject>
            def g = state.gates[key]
            return g == null ? null : new LinkedHashSet<PathObject>(membersOf(g).members as List<PathObject>)
        }

        def activeGate = {
            state.active == null ? state.current : state.gates[state.active]
        }

        /** Class components across every cell, for checking gate names against them. */
        def classComponents = {
            def seen = new HashSet<PathClass>()
            def names = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER)
            for (PathObject det : detections) {
                def pc = det.getPathClass()
                if (pc != null && seen.add(pc))
                    names.addAll(PathClassTools.splitNames(pc))
            }
            return names
        }

        // Gates saved before the classes flag existed: the cells say whether the name
        // was added to their classes. Nothing is written back for this.
        state.gates.values().findAll { it.inClassesUnknown }.with { List<CellGate> unknown ->
            if (unknown.isEmpty()) return
            def carried = classComponents()
            unknown.each { CellGate g ->
                g.inClasses = carried.any { it == g.name }
                g.inClassesUnknown = false
            }
        }

        /** Problem with a new gate name, or null. A gate name becomes a class component, so it must not clash. */
        def gateNameProblem = { String name ->
            if (!name) return tr('Enter a name.')
            if (name.contains(':') || name.toCharArray().any { (it as int) < 32 })
                return tr('A gate name cannot contain ":" or control characters.')
            // The translated label too: the gate list shows it for the current drawing
            if (name.equalsIgnoreCase(CURRENT_GATE) || name.equalsIgnoreCase(tr(CURRENT_GATE)))
                return tr('\'%s\' is reserved.', tr(CURRENT_GATE))
            // "CD8+" and "CD8-" are how the marker populations are listed
            // and "Tumor+" and "Tumor-" the class populations
            if ((markers.keySet() + (state.classNames as Set<String>)).any { name.equalsIgnoreCase(it + '+') || name.equalsIgnoreCase(it + '-') })
                return tr('\'%s\' is reserved.', name)
            if (markers.keySet().any { it.equalsIgnoreCase(name) } || channels.any { it?.equalsIgnoreCase(name) })
                return tr('\'%s\' is a marker. Pick a name that is not a marker or channel.', name)
            if (!state.gates.containsKey(name) && classComponents().contains(name))
                return tr('Cells already carry a class called \'%s\'. Pick another name.', name)
            return null
        }

        /** Remove one component from every cell's class. Returns the cells changed. */
        def stripFromClasses = { String name ->
            def changed = []
            for (PathObject det : detections) {
                def pc = det.getPathClass()
                if (pc == null) continue
                def parts = PathClassTools.splitNames(pc)
                if (!parts.contains(name)) continue
                def rest = parts.findAll { it != name }
                det.setPathClass(rest.isEmpty() ? null : PathClass.fromCollection(rest))
                changed.add(det)
            }
            return changed
        }

        def saveGates = {
            def out = new LinkedHashMap<String, String>()
            state.gates.each { k, g -> out.put(k, g.encode()) }
            ImageSettings.save(imageData, GATES_KEY, out)
        }

        def num = { Number n -> String.format(Locale.ROOT, '%,d', n as long) }

        /** For each cell, whether its class carries the name as one of its components. */
        def classCarrier = { String name ->
            def known = new HashMap<PathClass, Boolean>()
            return { PathObject det ->
                def pc = det.getPathClass()
                if (pc == null) return false
                Boolean hit = known.get(pc)
                if (hit == null) {
                    hit = PathClassTools.splitNames(pc).contains(name)
                    known.put(pc, hit)
                }
                return hit.booleanValue()
            }
        }

        /**
         * Why a saved gate cannot be written now: reasons for which the values would
         * be wrong rather than merely different. Empty when it can.
         */
        def gateBlocks = { Map ctx, CellGate g ->
            def out = []
            def rc = resolveChain(g, ctx.gates as Map)
            if (rc.missing != null) {
                CellGate of = rc.missing.of as CellGate
                String ofName = of.name ?: tr('current drawing')
                String p = rc.missing.parent
                out.add(!rc.missing.marker
                        ? tr('Parent gate \'%s\' no longer exists. Delete and redraw \'%s\'.', p, ofName)
                        : isClassKey(p)
                        ? tr('Gate \'%s\' is inside %s, but no cell carries the class %s now. Run the classifier again (with Keep other classes ticked in the Phenotype caller), or delete and redraw the gate.',
                        ofName, popLabel(p), p.substring(4))
                        : tr('Gate \'%s\' is inside %s, but %s has no threshold now. Set it in the Phenotype caller, or delete and redraw the gate.',
                        ofName, popLabel(p), p.substring(4)))
            }
            // The axes of the gate and of every gate above it
            int total = (ctx.cells as List).size()
            def current = markers.values().collect { it.measurement as String } as Set
            def seenMeas = new HashSet<String>()
            for (CellGate level : rc.chain as List<CellGate>) {
                def d = axisDataIn(ctx, level.xMeas, level.yMeas, level.log)
                [[level.xMeas, d.missingX], [level.yMeas, d.missingY]].each { pair ->
                    String meas = pair[0]
                    int missing = pair[1] as int
                    if (!seenMeas.add(meas)) return
                    // The caller now reads this marker from another compartment: the
                    // gate is on a measurement nothing else uses any more
                    def moved = markers.find { k, v -> v.measurement != meas && Meas.namesChannel(meas, v.channel as String) }
                    if (moved != null && !current.contains(meas)) {
                        out.add(tr('Gate \'%s\' was drawn on \'%s\', but %s is now measured as \'%s\' (the compartment was changed). Switch it back in the Phenotype caller, or redraw the gate on the new measurement.',
                                level.name ?: tr('current drawing'), meas, moved.key, moved.value.measurement))
                        return
                    }
                    // Gone from every cell, or from many of them. A measurement the
                    // caller uses now, or UMAP, can be absent on some cells for good
                    // reason (no nucleus, not clustered): that is reported, not refused.
                    boolean expected = current.contains(meas) || meas == UMAP_X || meas == UMAP_Y
                    if (total > 0 && (missing == total || (!expected && missing > 0.05d * total)))
                        out.add(tr('Measurement \'%s\' is missing on %s cells (was the compartment changed?). Switch it back in the Phenotype caller, or redraw the gate on the new measurement.',
                                meas, num(missing)))
                }
            }
            // The name must still be free; the gate's own class name does not count
            String name = g.name
            if (name) {
                boolean taken = markers.keySet().any { it.equalsIgnoreCase(name) || name.equalsIgnoreCase(it + '+') || name.equalsIgnoreCase(it + '-') } ||
                        channels.any { it?.equalsIgnoreCase(name) }
                if (!taken && !g.inClasses) {
                    def carries = classCarrier(name)
                    taken = (ctx.cells as List<PathObject>).any { carries(it) }
                }
                if (taken)
                    out.add(tr('A class or marker called \'%s\' now exists. Delete the gate and save it under another name.', name))
            }
            return out
        }

        /**
         * A saved gate against what the cells carry: the cells it holds now, the values
         * stored for it, and how the two differ. Reads only. stale: the stored values,
         * or the classes for a gate added to them, are not what would be written now.
         */
        def gateStatusIn = { Map ctx, CellGate g ->
            String cellName = GATE_PREFIX + g.name
            def blocks = gateBlocks(ctx, g)
            def cells = ctx.cells as List<PathObject>
            if (!blocks.isEmpty()) {
                int stored = 0, any = 0
                for (PathObject det : cells) {
                    double v = det.getMeasurementList().getOrDefault(cellName, Double.NaN)
                    if (Double.isNaN(v)) continue
                    any++
                    if (v == 1d) stored++
                }
                return [name: g.name, blocks: blocks, stored: stored, any: any, now: 0, differ: 0, gain: 0, lose: 0, named: 0,
                        missing: [], stale: true]
            }
            def m = membersIn(ctx, g)
            def inside = new HashSet<PathObject>(m.members as List<PathObject>)
            def valued = new HashSet<PathObject>(m.data.objs as List<PathObject>)
            def carries = classCarrier(g.name)
            int stored = 0, any = 0, differ = 0, gain = 0, lose = 0, named = 0
            for (PathObject det : cells) {
                double v = det.getMeasurementList().getOrDefault(cellName, Double.NaN)
                boolean has = !Double.isNaN(v)
                if (has) {
                    any++
                    if (v == 1d) stored++
                }
                boolean member = inside.contains(det)
                // A cell with both axis values should read 1 or 0; one without, nothing
                if (valued.contains(det) ? (!has || v != (member ? 1d : 0d)) : has)
                    differ++
                if (g.inClasses) {
                    boolean c = carries(det)
                    if (c) named++
                    if (member && !c) gain++
                    if (!member && c) lose++
                }
            }
            def missing = []
            if ((m.data.missingX as int) > 0) missing.add([g.xMeas, m.data.missingX])
            if ((m.data.missingY as int) > 0 && g.yMeas != g.xMeas) missing.add([g.yMeas, m.data.missingY])
            return [name: g.name, blocks: [], stored: stored, any: any, now: inside.size(), differ: differ,
                    gain: gain, lose: lose, named: named, missing: missing,
                    stale: differ > 0 || gain > 0 || lose > 0]
        }

        /**
         * Write a saved gate into cell and annotation measurements. Cells: every cell
         * of the image, whatever the scope (ctx is the whole image); a cell without a
         * value on the gate's axes gets none. Annotations: the ones in scope; what was
         * written on the others stays.
         */
        def writeGateMeasurements = { Map ctx, CellGate g ->
            def m = membersIn(ctx, g)
            def inside = new HashSet<PathObject>(m.members as List<PathObject>)
            def universe = new HashSet<PathObject>(m.data.objs as List<PathObject>)
            def cellName = GATE_PREFIX + g.name
            int noValue = 0
            for (PathObject det : detections) {
                def ml = det.getMeasurementList()
                if (universe.contains(det)) {
                    ml.put(cellName, inside.contains(det) ? 1d : 0d)
                } else {
                    ml.removeMeasurements(cellName)
                    noValue++
                }
            }
            hierarchy.fireObjectMeasurementsChangedEvent(hierarchy, detections)

            def annCount = "Gate ${g.name}: cells".toString()
            def annPct = "Gate ${g.name}: % of cells".toString()
            def annParentPct = "Gate ${g.name}: % of parent".toString()
            def parentSet = m.parentCells as Set<PathObject>
            def anns = state.scopeAnns as List<PathObject>
            for (PathObject ann : anns) {
                def annCells = cellsInAnnotation(ann)
                def cs = annCells.findAll { universe.contains(it) }
                int k = cs.count { inside.contains(it) } as int
                ann.getMeasurementList().put(annCount, (double) k)
                ann.getMeasurementList().put(annPct, cs.isEmpty() ? Double.NaN : 100d * k / cs.size())
                // Nested gate: also its share of the parent's cells in this annotation
                if (parentSet != null) {
                    int p = annCells.count { parentSet.contains(it) } as int
                    ann.getMeasurementList().put(annParentPct, p == 0 ? Double.NaN : 100d * k / p)
                } else {
                    ann.getMeasurementList().removeMeasurements(annParentPct)
                }
            }
            if (!anns.isEmpty())
                hierarchy.fireObjectMeasurementsChangedEvent(hierarchy, new ArrayList<PathObject>(anns))
            return [inGate: inside.size(), universe: m.universe, anns: anns.size(), noValue: noValue, inside: inside]
        }

        /** Make the cells whose class carries the gate's name exactly the given cells. Returns the cells changed. */
        def syncGateClasses = { String name, Set<PathObject> inside ->
            def changed = []
            for (PathObject det : detections) {
                def pc = det.getPathClass()
                def parts = pc == null ? [] : PathClassTools.splitNames(pc)
                boolean carries = parts.contains(name)
                boolean member = inside.contains(det)
                if (carries == member) continue
                def next = member ? (parts + [name]) : parts.findAll { it != name }
                det.setPathClass(next.isEmpty() ? null : PathClass.fromCollection(next))
                changed.add(det)
            }
            return changed
        }

        def removeGateMeasurements = { String name ->
            def cellName = GATE_PREFIX + name
            for (PathObject det : detections)
                det.getMeasurementList().removeMeasurements(cellName)
            hierarchy.fireObjectMeasurementsChangedEvent(hierarchy, detections)
            def allAnns = new ArrayList<PathObject>(hierarchy.getAnnotationObjects())
            for (PathObject ann : allAnns)
                ann.getMeasurementList().removeMeasurements("Gate ${name}: cells".toString(), "Gate ${name}: % of cells".toString(),
                        "Gate ${name}: % of parent".toString())
            if (!allAnns.isEmpty())
                hierarchy.fireObjectMeasurementsChangedEvent(hierarchy, allAnns)
        }

        // ---------------------------------------------------------------------------
        // UI
        // ---------------------------------------------------------------------------

        Platform.runLater {

            def viewSettings = ImageSettings.load(imageData, VIEW_KEY)
            def labelStatus = new Label()
            labelStatus.setWrapText(true)
            labelStatus.setStyle('-fx-text-fill: #444;')
            // Saved gates that no longer match the data; hidden when all of them do
            def labelStale = new Label()
            labelStale.setWrapText(true)
            labelStale.setStyle('-fx-text-fill: #b35900;')
            labelStale.setVisible(false)
            labelStale.setManaged(false)

            // Calls into closures declared further down
            def redrawRef = [run: {}]
            def axesChangedRef = [run: {}]
            def refreshActiveRef = [run: {}]
            def rebuildPlotRef = [run: {}]
            def describeScopeRef = [run: {}]

            // ---- scope bar --------------------------------------------------------

            def labelScope = new Label()
            labelScope.setWrapText(true)
            labelScope.setStyle('-fx-text-fill: #2c6fbb;')
            def cbFollow = new CheckBox(tr('Follow selection'))
            cbFollow.setSelected(true)
            cbFollow.setTooltip(new Tooltip(tr('Selecting annotations in QuPath sets the scope. Selecting cells does not change it.')))
            def btnRefreshScope = new Button(tr('Refresh from selection'))
            def btnWhole = new Button(tr('Whole image'))

            def applyScope = { List anns ->
                state.scopeAnns = anns ?: []
                state.scopeCells = computeScopeCells()
                state.axisCache = [:]
                state.current = null
                describeScopeRef.run.call()
                rebuildPlotRef.run.call()
                refreshActiveRef.run.call()
                redrawRef.run.call()
            }

            def describeScope = {
                def anns = state.scopeAnns as List
                if (anns == null || anns.isEmpty()) {
                    labelScope.setText(tr('Scope: whole image (%s cells)', detections.size()))
                    return
                }
                def parts = anns.collect { PathObject a ->
                    def name = a.getName() ?: a.getPathClass()?.toString() ?: tr('Annotation')
                    "${name} (${cellsInAnnotation(a).size()})"
                }
                labelScope.setText(tr('Scope: %s — %s cells', parts.join(' · '), (state.scopeCells as List).size()))
            }
            describeScopeRef.run = describeScope

            /** Annotations in the selection set the scope; a selection without any is ignored. */
            def refreshScopeFromSelection = {
                def sel = hierarchy.getSelectionModel().getSelectedObjects()
                        .findAll { it.isAnnotation() && it.getROI() != null && !it.getROI().isEmpty() }
                if (sel.isEmpty())
                    return false
                if (new HashSet(sel) == new HashSet(state.scopeAnns as List))
                    return true
                applyScope(sel as List)
                return true
            }
            btnRefreshScope.setOnAction({ e ->
                if (!refreshScopeFromSelection())
                    labelStatus.setText(tr('No annotation is selected. Use "Whole image" to plot every cell.'))
            })
            btnWhole.setOnAction({ e -> applyScope([]) })

            def selectionListener = { PathObject nowSelected, PathObject previous, Collection all ->
                Platform.runLater {
                    if (cbFollow.isSelected())
                        refreshScopeFromSelection()
                }
            } as PathObjectSelectionListener
            hierarchy.getSelectionModel().addPathObjectSelectionListener(selectionListener)

            def scopeBar = new HBox(10, cbFollow, btnRefreshScope, btnWhole, labelScope)
            scopeBar.setAlignment(Pos.CENTER_LEFT)

            // ---- axis controls ----------------------------------------------------

            def comboMode = new ComboBox<String>()
            if (!markers.isEmpty()) comboMode.getItems().add(MODE_MARKERS)
            if (hasUmap) comboMode.getItems().add(MODE_UMAP)
            def comboX = new ComboBox<String>(FXCollections.observableArrayList(markers.keySet() as List))
            def comboY = new ComboBox<String>(FXCollections.observableArrayList(markers.keySet() as List))
            def cbLog = new CheckBox(tr('Log scale'))
            // Items stay English (compared and saved); only what is shown is translated
            comboMode.setConverter([toString: { String s -> s == null ? '' : tr(s) }, fromString: { String s -> s }] as javafx.util.StringConverter<String>)
            def btnResetView = new Button(tr('Reset zoom'))

            // Which cells the plot shows: every cell in scope, the cells positive or
            // negative for one marker, the cells with or without one class, or one
            // saved gate's cells. Gates drawn while a population is shown are nested in it.
            def comboShowIn = new ComboBox<String>()
            // Three groups with their titles: room for them without scrolling
            comboShowIn.setVisibleRowCount(16)
            comboShowIn.setTooltip(new Tooltip(tr('Plot all cells in scope, or one group of them: the cells positive or negative for a marker (Phenotype caller threshold), the cells with or without a class (such as Tumor from a QuPath object classifier), or the cells of a saved gate. A gate drawn while a group is shown is nested in it.')))
            // Group titles in the list: shown, never picked. A key holding ":" cannot
            // be a gate name, and "H:" is neither a marker nor a class population.
            def HEADERS = ['H:Markers': 'Markers (Phenotype caller)', 'H:Classes': 'Classes', 'H:Gates': 'Saved gates']
            def isHeader = { String s -> s != null && HEADERS.containsKey(s) }
            // Positive or negative, for the marker or class population in the list
            def signGroup = new ToggleGroup()
            def tbPositive = new ToggleButton('+')
            def tbNegative = new ToggleButton('−')
            tbPositive.setToggleGroup(signGroup)
            tbNegative.setToggleGroup(signGroup)
            def tipPositive = new Tooltip()
            def tipNegative = new Tooltip()
            tbPositive.setTooltip(tipPositive)
            tbNegative.setTooltip(tipNegative)
            signGroup.selectedToggleProperty().addListener({ o, was, now -> if (now == null) was.setSelected(true) })
            def signBox = new HBox(0, tbPositive, tbNegative)
            def gatePath = { String name ->
                if (isPopKey(name)) return popLabel(name)
                def g = state.gates[name]
                if (g == null) return name
                def chain = gateChain(g)
                def names = new ArrayList<String>(chain*.name)
                String topParent = (chain[0] as CellGate).parent
                if (isPopKey(topParent)) names.add(0, popLabel(topParent))
                return names.join(' › ')
            }
            def showInText = { String s ->
                s == null ? '' : s == ALL_CELLS ? tr(ALL_CELLS) : isHeader(s) ? tr(HEADERS[s] as String) : gatePath(s)
            }
            comboShowIn.setConverter([toString: showInText, fromString: { String s -> s }] as javafx.util.StringConverter<String>)
            // Titles are greyed and cannot be clicked; the entries under them are set in
            // ("All cells in scope" stands alone, level with the titles)
            def showInKind = { String s -> isHeader(s) ? 'title' : s == ALL_CELLS ? 'plain' : 'entry' }
            comboShowIn.setCellFactory({ lv -> new ShowInCell(showInText, showInKind, true) } as javafx.util.Callback)
            comboShowIn.setButtonCell(new ShowInCell(showInText, showInKind, false))
            // The + / − pair is there while a marker or class population is on screen;
            // hovering says what each side means for that kind
            def syncSign = {
                boolean was = state.restoring
                state.restoring = true
                def now = popInfo(state.showIn)
                signBox.setVisible(now != null)
                signBox.setManaged(now != null)
                if (now != null) {
                    (now.positive ? tbPositive : tbNegative).setSelected(true)
                    if (now.kind == 'class') {
                        tipPositive.setText(tr('+ : cells whose class includes %s', now.name))
                        tipNegative.setText(tr('− : cells whose class does not include %s (unclassified cells included)', now.name))
                    } else {
                        tipPositive.setText(tr('+ : cells at or above the %s threshold set in the Phenotype caller', now.name))
                        tipNegative.setText(tr('− : cells below the %s threshold (cells without a value are left out)', now.name))
                    }
                }
                state.restoring = was
            }
            def refreshShowIn = {
                boolean was = state.restoring
                state.restoring = true
                scanClasses()
                // One entry per marker with a threshold, and per class; it reads CD8-
                // instead of CD8+ while the negative side is the one on screen
                def cur = popInfo(state.showIn)
                def pops = markers.keySet().findAll { markerPop(popKey(it as String, true)) != null }.collect { String m ->
                    popKey(m, !(cur != null && cur.kind == 'marker' && cur.name == m && !cur.positive))
                }
                def classPops = (state.classNames as Set<String>).collect { String c ->
                    classKey(c, !(cur != null && cur.kind == 'class' && c.equalsIgnoreCase(cur.name as String) && !cur.positive))
                }
                def gateNames = state.gates.keySet() as List
                def items = [ALL_CELLS]
                if (!pops.isEmpty()) items += ['H:Markers'] + pops
                if (!classPops.isEmpty()) items += ['H:Classes'] + classPops
                if (!gateNames.isEmpty()) items += ['H:Gates'] + gateNames
                comboShowIn.getItems().setAll(items)
                comboShowIn.setValue(state.showIn != null && items.contains(state.showIn) ? state.showIn : ALL_CELLS)
                state.showIn = comboShowIn.getValue() == ALL_CELLS ? null : comboShowIn.getValue()
                syncSign()
                state.restoring = was
            }
            state.showIn = viewSettings['showIn'] ?: null
            refreshShowIn()

            def markerNames = markers.keySet() as List
            def pick = { String saved, String fallback, List options ->
                saved != null && options.contains(saved) ? saved : fallback
            }
            state.restoring = true
            comboMode.setValue(pick(viewSettings['mode'], comboMode.getItems()[0], comboMode.getItems()))
            if (!markerNames.isEmpty()) {
                comboX.setValue(pick(viewSettings['x'], markerNames[0], markerNames))
                comboY.setValue(pick(viewSettings['y'], markerNames.size() > 1 ? markerNames[1] : markerNames[0], markerNames))
            }
            cbLog.setSelected(viewSettings['log'] != null ? Boolean.parseBoolean(viewSettings['log']) : defaultLog)
            state.restoring = false

            def saveView = {
                if (state.restoring) return
                def map = ImageSettings.load(imageData, VIEW_KEY)
                map.putAll([mode: comboMode.getValue() ?: '', x: comboX.getValue() ?: '', y: comboY.getValue() ?: '',
                            log: String.valueOf(cbLog.isSelected()), showIn: state.showIn ?: ''])
                ImageSettings.save(imageData, VIEW_KEY, map)
            }

            def currentAxes = {
                if (comboMode.getValue() == MODE_UMAP)
                    return [x: UMAP_X, y: UMAP_Y, log: false, xLabel: 'UMAP 1', yLabel: 'UMAP 2', xMarker: null, yMarker: null]
                def xm = comboX.getValue(), ym = comboY.getValue()
                if (xm == null || ym == null) return null
                boolean log = cbLog.isSelected()
                String suffix = log ? tr('  (log scale)') : ''
                return [x: markers[xm].measurement, y: markers[ym].measurement, log: log,
                        xLabel: "${xm} — ${markers[xm].measurement}${suffix}".toString(),
                        yLabel: "${ym} — ${markers[ym].measurement}${suffix}".toString(),
                        xMarker: xm, yMarker: ym]
            }

            def umapHint = new Label(hasUmap ? '' : tr('UMAP: run Spatial figures → Cluster with UMAP and "Write cluster and UMAP to measurements" ticked.'))
            umapHint.setStyle('-fx-text-fill: #888;')
            def updateAxisControls = {
                boolean umap = comboMode.getValue() == MODE_UMAP
                comboX.setDisable(umap)
                comboY.setDisable(umap)
                cbLog.setDisable(umap)
            }
            updateAxisControls()

            def axisBar = new HBox(8, new Label(tr('Cells:')), comboShowIn, signBox, new Label(tr('Plot:')), comboMode, new Label('X:'), comboX, new Label('Y:'), comboY,
                    cbLog, btnResetView)
            axisBar.setAlignment(Pos.CENTER_LEFT)

            // ---- plot -------------------------------------------------------------

            double padL = 64, padR = 14, padT = 12, padB = 44
            def plotPane = new Pane()
            plotPane.setMinSize(380, 320)
            plotPane.setPrefSize(700, 560)
            def base = new Canvas(700, 560)
            def top = new Canvas(700, 560)
            plotPane.getChildren().addAll(base, top)
            base.widthProperty().bind(plotPane.widthProperty())
            base.heightProperty().bind(plotPane.heightProperty())
            top.widthProperty().bind(plotPane.widthProperty())
            top.heightProperty().bind(plotPane.heightProperty())

            def plotW = { Math.max(10d, base.getWidth() - padL - padR) }
            def plotH = { Math.max(10d, base.getHeight() - padT - padB) }
            def toSX = { double x -> def v = state.view; padL + (x - v[0]) / (v[1] - v[0]) * plotW() }
            def toSY = { double y -> def v = state.view; padT + (v[3] - y) / (v[3] - v[2]) * plotH() }
            def toDX = { double sx -> def v = state.view; v[0] + (sx - padL) / plotW() * (v[1] - v[0]) }
            def toDY = { double sy -> def v = state.view; v[3] - (sy - padT) / plotH() * (v[3] - v[2]) }
            def insidePlot = { double sx, double sy ->
                sx >= padL && sx <= padL + plotW() && sy >= padT && sy <= padT + plotH()
            }

            def GATE_COLOURS = ['#d62728', '#1f77b4', '#2ca02c', '#9467bd', '#ff7f0e', '#8c564b', '#e377c2']
            // Every point the same colour: the classes are read from the table and
            // the image, not from dozens of shades on the plot
            int POINT_COLOUR = 0x3f6fb5

            def rebuildPlot = {
                def ax = currentAxes()
                if (ax == null) {
                    state.plot = null
                    return
                }
                def d = axisData(ax.x, ax.y, ax.log)
                // Keep only the cells of the population being shown
                def keep = populationCells(state.showIn) as Set<PathObject>
                int shownTotal = 0
                if (keep != null) {
                    shownTotal = keep.size()
                    int dn = d.n as int
                    double[] frx = new double[dn]
                    double[] fry = new double[dn]
                    double[] ftx = new double[dn]
                    double[] fty = new double[dn]
                    def fobjs = new ArrayList<PathObject>()
                    int m = 0
                    for (int i = 0; i < dn; i++) {
                        PathObject c = d.objs[i]
                        if (!keep.contains(c)) continue
                        fobjs.add(c)
                        frx[m] = d.rx[i] as double
                        fry[m] = d.ry[i] as double
                        ftx[m] = d.tx[i] as double
                        fty[m] = d.ty[i] as double
                        m++
                    }
                    d = [objs: fobjs, n: m, excluded: shownTotal - m,
                         rx: Arrays.copyOf(frx, m), ry: Arrays.copyOf(fry, m),
                         tx: Arrays.copyOf(ftx, m), ty: Arrays.copyOf(fty, m)]
                }
                int n = d.n as int
                int[] order = new int[n]
                for (int i = 0; i < n; i++) order[i] = i
                // Shuffle once, so that drawing every k-th point of a huge plot is a fair sample
                def rnd = new Random(42)
                for (int i = n - 1; i > 0; i--) {
                    int j = rnd.nextInt(i + 1)
                    int tmp = order[i]; order[i] = order[j]; order[j] = tmp
                }
                double[] tx = d.tx
                double[] ty = d.ty
                double[] rx = d.rx
                double[] ry = d.ry
                double x0 = Double.POSITIVE_INFINITY, x1 = Double.NEGATIVE_INFINITY
                double y0 = Double.POSITIVE_INFINITY, y1 = Double.NEGATIVE_INFINITY
                for (int i = 0; i < n; i++) {
                    if (tx[i] < x0) x0 = tx[i]
                    if (tx[i] > x1) x1 = tx[i]
                    if (ty[i] < y0) y0 = ty[i]
                    if (ty[i] > y1) y1 = ty[i]
                }
                if (n == 0) { x0 = 0; x1 = 1; y0 = 0; y1 = 1 }
                if (x1 - x0 < 1e-9) { x0 -= 0.5; x1 += 0.5 }
                if (y1 - y0 < 1e-9) { y0 -= 0.5; y1 += 0.5 }
                double mx = (x1 - x0) * 0.03, my = (y1 - y0) * 0.03
                state.full = [x0 - mx, x1 + mx, y0 - my, y1 + my] as double[]
                state.view = Arrays.copyOf(state.full as double[], 4)

                // Quadrant counts on raw values, the same "v >= threshold" rule as the caller
                double tX = ax.xMarker ? (markers[ax.xMarker].threshold as double) : Double.NaN
                double tY = ax.yMarker ? (markers[ax.yMarker].threshold as double) : Double.NaN
                int pp = 0, pn = 0, np = 0, nn = 0
                if (!Double.isNaN(tX) || !Double.isNaN(tY)) {
                    for (int i = 0; i < n; i++) {
                        boolean xp = AxisMath.isPositive(rx[i], tX)
                        boolean yp = AxisMath.isPositive(ry[i], tY)
                        if (xp && yp) pp++
                        else if (xp) pn++
                        else if (yp) np++
                        else nn++
                    }
                }
                int[] col = new int[n]
                Arrays.fill(col, POINT_COLOUR)
                state.plot = [axes: ax, data: d, col: col, order: order, tX: tX, tY: tY, quad: [pp, pn, np, nn]]
                int drawn = Math.min(n, MAX_DRAWN)
                String plotted = keep == null ? tr('%s cells plotted', n)
                        : popInfo(state.showIn) != null ? tr('%s: %s cells plotted', gatePath(state.showIn), n)
                        : tr('Gate %s: %s cells plotted', gatePath(state.showIn), n)
                labelStatus.setText(plotted +
                        (d.excluded > 0 ? tr(', %s left out for a missing value', d.excluded) : '') +
                        (n > MAX_DRAWN ? tr('. Showing a sample of about %s; gates always count every cell.', drawn) : tr('.')))
            }
            rebuildPlotRef.run = rebuildPlot

            def drawBase = {
                def gc = base.getGraphicsContext2D()
                double w = base.getWidth(), h = base.getHeight()
                gc.setFill(Color.WHITE)
                gc.fillRect(0, 0, w, h)
                def p = state.plot
                if (p == null || w < padL + padR + 10 || h < padT + padB + 10) {
                    gc.setFill(Color.GRAY)
                    gc.fillText(tr('Choose markers to plot.'), 20, 30)
                    return
                }
                def v = state.view as double[]
                int pw = (int) plotW(), ph = (int) plotH()
                int[] buf = new int[pw * ph]
                Arrays.fill(buf, -1)
                int n = p.data.n as int
                int step = Math.max(1, (int) Math.ceil(n / (double) MAX_DRAWN))
                ScatterMath.render(buf, pw, ph, p.data.tx as double[], p.data.ty as double[], p.col as int[],
                        p.order as int[], step, v[0], v[1], v[2], v[3])
                def img = new WritableImage(pw, ph)
                img.getPixelWriter().setPixels(0, 0, pw, ph, PixelFormat.getIntArgbInstance(), buf, 0, pw)
                gc.drawImage(img, padL, padT)

                gc.setStroke(Color.rgb(80, 80, 80))
                gc.setLineWidth(1)
                gc.strokeRect(padL + 0.5, padT + 0.5, pw, ph)
                gc.setFill(Color.rgb(60, 60, 60))
                boolean log = p.axes.log as boolean
                // A log axis packs ticks such as 0, 0.01 and 0.02 into a few pixels.
                // Place the important ones first (0, then 1, 10, ..., then 5, 2, 3) and
                // drop any tick whose label would touch one already placed.
                def xSpans = []
                for (double t : AxisMath.byImportance(AxisMath.ticks(v[0], v[1], log), log)) {
                    double sx = toSX(t)
                    def s = AxisMath.fmt(AxisMath.inv(t, log))
                    double half = s.length() * 3
                    if (xSpans.any { double[] r -> sx - half < r[1] + 8 && sx + half > r[0] - 8 }) continue
                    gc.strokeLine(sx, padT + ph, sx, padT + ph + 4)
                    gc.fillText(s, sx - half, padT + ph + 16)
                    xSpans.add([sx - half, sx + half] as double[])
                }
                def ys = []
                for (double t : AxisMath.byImportance(AxisMath.ticks(v[2], v[3], log), log)) {
                    double sy = toSY(t)
                    if (ys.any { double y -> Math.abs(y - sy) < 16 }) continue
                    gc.strokeLine(padL - 4, sy, padL, sy)
                    def s = AxisMath.fmt(AxisMath.inv(t, log))
                    gc.fillText(s, padL - 8 - s.length() * 6, sy + 4)
                    ys.add(sy)
                }
                def xl = p.axes.xLabel as String
                gc.fillText(xl, padL + pw / 2d - xl.length() * 3, padT + ph + 36)
                def yl = p.axes.yLabel as String
                gc.save()
                gc.translate(14, padT + ph / 2d + yl.length() * 3)
                gc.rotate(-90)
                gc.fillText(yl, 0, 0)
                gc.restore()
            }

            def strokeGate = { gc, CellGate g, Color colour, double width, boolean fill ->
                if (g == null || g.points.size() < 2) return
                double[] xs = g.points.collect { double[] pt -> toSX(pt[0]) } as double[]
                double[] ys = g.points.collect { double[] pt -> toSY(pt[1]) } as double[]
                if (fill) {
                    gc.setFill(Color.color(colour.getRed(), colour.getGreen(), colour.getBlue(), 0.12))
                    gc.fillPolygon(xs, ys, xs.length)
                }
                gc.setStroke(colour)
                gc.setLineWidth(width)
                gc.strokePolygon(xs, ys, xs.length)
            }

            def drawOverlay = {
                def gc = top.getGraphicsContext2D()
                double w = top.getWidth(), h = top.getHeight()
                gc.clearRect(0, 0, w, h)
                def p = state.plot
                if (p == null) return
                gc.save()
                gc.beginPath()
                gc.rect(padL, padT, plotW(), plotH())
                gc.clip()

                def ax = p.axes
                boolean log = ax.log as boolean
                double tX = p.tX as double, tY = p.tY as double
                gc.setStroke(Color.rgb(200, 30, 30, 0.9))
                gc.setLineWidth(1.2)
                gc.setLineDashes(6, 4)
                if (!Double.isNaN(tX)) {
                    double sx = toSX(AxisMath.fwd(tX, log))
                    gc.strokeLine(sx, padT, sx, padT + plotH())
                }
                if (!Double.isNaN(tY)) {
                    double sy = toSY(AxisMath.fwd(tY, log))
                    gc.strokeLine(padL, sy, padL + plotW(), sy)
                }
                gc.setLineDashes(null)

                // Saved gates drawn on these axes, then the active one on top
                int gi = 0
                state.gates.each { String name, CellGate g ->
                    def colour = Color.web(GATE_COLOURS[gi++ % GATE_COLOURS.size()])
                    if (!g.sameAxes(ax.x as String, ax.y as String, log) || g.parent != state.showIn) return
                    boolean isActive = state.active == name
                    strokeGate(gc, g, colour, isActive ? 2.5 : 1.2, isActive)
                    double[] first = g.points[0]
                    gc.setFill(colour)
                    gc.fillText(name, toSX(first[0]) + 4, toSY(first[1]) - 4)
                }
                def cur = state.current as CellGate
                if (cur != null && cur.sameAxes(ax.x as String, ax.y as String, log) && cur.parent == state.showIn)
                    strokeGate(gc, cur, Color.BLACK, state.active == null ? 2.0 : 1.0, state.active == null)

                def dr = state.drawing
                if (dr != null && dr.pts.size() >= 2) {
                    def pts = dr.pts as List<double[]>
                    gc.setStroke(Color.BLACK)
                    gc.setLineWidth(1.5)
                    gc.setLineDashes(4, 3)
                    if (dr.tool == 'Rectangle') {
                        double ax0 = toSX(pts[0][0]), ay0 = toSY(pts[0][1]), ax1 = toSX(pts[1][0]), ay1 = toSY(pts[1][1])
                        gc.strokeRect(Math.min(ax0, ax1), Math.min(ay0, ay1), Math.abs(ax1 - ax0), Math.abs(ay1 - ay0))
                    } else {
                        double[] xs = pts.collect { double[] pt -> toSX(pt[0]) } as double[]
                        double[] ys = pts.collect { double[] pt -> toSY(pt[1]) } as double[]
                        gc.strokePolyline(xs, ys, xs.length)
                    }
                    gc.setLineDashes(null)
                }
                gc.restore()

                // Quadrant percentages, in the corners
                int n = p.data.n as int
                if (n > 0 && (!Double.isNaN(tX) || !Double.isNaN(tY))) {
                    def q = p.quad as List<Integer>
                    def pct = { int k -> String.format(Locale.ROOT, '%d (%.1f%%)', k, 100d * k / n) }
                    String xm = ax.xMarker, ym = ax.yMarker
                    gc.setFill(Color.rgb(170, 20, 20))
                    double l = padL + 6, r = padL + plotW() - 6, t = padT + 16, b = padT + plotH() - 8
                    def put = { String s, double x, double y, boolean right ->
                        gc.fillText(s, right ? x - s.length() * 6.2 : x, y)
                    }
                    if (!Double.isNaN(tX) && !Double.isNaN(tY)) {
                        put("${xm}+ ${ym}+  ${pct(q[0])}", r, t, true)
                        put("${xm}- ${ym}+  ${pct(q[2])}", l, t, false)
                        put("${xm}+ ${ym}-  ${pct(q[1])}", r, b, true)
                        put("${xm}- ${ym}-  ${pct(q[3])}", l, b, false)
                    } else if (!Double.isNaN(tX)) {
                        put("${xm}+  ${pct(q[0] + q[1])}", r, t, true)
                        put("${xm}-  ${pct(q[2] + q[3])}", l, t, false)
                    } else {
                        put("${ym}+  ${pct(q[0] + q[2])}", r, t, true)
                        put("${ym}-  ${pct(q[1] + q[3])}", r, b, true)
                    }
                }
            }

            def redraw = {
                drawBase()
                drawOverlay()
            }
            redrawRef.run = redraw

            // ---- group statistics ---------------------------------------------------
            // A short key and value table, like the one at QuPath's bottom left, for
            // the cells the class table lists (or the classes ticked there): how many
            // they are, their share of the scope and of what they sit in, and how many
            // pass each marker's threshold. Counted off the UI thread; a newer request
            // makes an older one give up, so only the last answer is shown.

            def requestStatsRef = [run: {}]
            def statsGeneration = new java.util.concurrent.atomic.AtomicLong()
            def labelStatsTitle = new Label(tr('Group statistics — %s', ''))
            labelStatsTitle.setStyle('-fx-font-weight: bold;')
            def labelStatsBusy = new Label()
            labelStatsBusy.setStyle('-fx-text-fill: #888;')
            def statsTable = new TableView<List>()
            statsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY)
            statsTable.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE)
            statsTable.setTooltip(new Tooltip(tr('Cells of the group at or above each marker\'s Phenotype Caller threshold, and their share of the group.')))
            def statsHeaders = [tr('Key'), tr('Value')]
            statsHeaders.eachWithIndex { String title, int idx ->
                def col = new TableColumn<List, String>(title)
                col.setCellValueFactory({ cdf -> new ReadOnlyStringWrapper(cdf.getValue()[idx] as String) })
                col.setSortable(false)
                statsTable.getColumns().add(col)
            }
            statsTable.setPlaceholder(new Label(tr('No cells')))
            // Tab-separated with the header row, so it pastes straight into a spreadsheet
            def copyStats = { List<List> rows ->
                if (rows.isEmpty()) return
                def content = new ClipboardContent()
                content.putString(([statsHeaders] + rows).collect { (it as List).join('\t') }.join('\n'))
                Clipboard.getSystemClipboard().setContent(content)
            }
            statsTable.setOnKeyPressed({ e ->
                if (e.isShortcutDown() && e.getCode() == KeyCode.C) {
                    copyStats(new ArrayList<List>(statsTable.getSelectionModel().getSelectedItems()))
                    e.consume()
                }
            })
            def itemCopyAll = new MenuItem(tr('Copy all'))
            itemCopyAll.setOnAction({ e -> copyStats(new ArrayList<List>(statsTable.getItems())) })
            statsTable.setContextMenu(new ContextMenu(itemCopyAll))

            def requestStats = {
                long generation = statsGeneration.incrementAndGet()
                def members = state.members as List<PathObject>
                def only = state.classFilter as Set<String>
                boolean byClass = only != null && !only.isEmpty()
                String unclassified = tr('Unclassified')
                List<PathObject> cells = byClass
                        ? members.findAll { only.contains(it.getPathClass()?.toString() ?: unclassified) }
                        : new ArrayList<PathObject>(members)

                def g = state.active == null ? state.current : state.gates[state.active]
                String groupName = g != null ? ((g as CellGate).name ?: tr(CURRENT_GATE))
                        : (state.showIn == null ? tr(ALL_CELLS) : gatePath(state.showIn as String))
                String name = groupName
                if (byClass)
                    name = (only.size() <= 3 ? only.join(' + ') : tr('%s classes', only.size())) +
                            (state.wholeScope ? '' : ' · ' + groupName)
                labelStatsTitle.setText(tr('Group statistics — %s', name))

                // The group at a glance: its size, and its share of the scope and of
                // what it sits in (the gate or population for ticked classes, the
                // parent for a nested gate)
                def share = { int part, int whole -> whole == 0 ? '' : String.format(Locale.ROOT, '%.1f%%', 100d * part / whole) }
                int scopeTotal = (state.scopeCells as List).size()
                def head = [[tr('Cells'), num(cells.size())],
                            [tr('%s of scope', '%'), share(cells.size(), scopeTotal)]]
                Integer parentTotal = byClass ? (state.wholeScope ? null : members.size()) : (state.parentCount as Integer)
                if (parentTotal != null)
                    head.add([tr('%s of parent', '%'), share(cells.size(), parentTotal)])

                if (cells.isEmpty()) {
                    statsTable.setItems(FXCollections.observableArrayList())
                    labelStatsBusy.setText('')
                    return
                }
                statsTable.setItems(FXCollections.observableArrayList(head))
                // One row per marker the caller has a threshold for: the cells at or above it
                def thresholds = markers.findAll { k, v -> markerPop(popKey(k as String, true)) != null }
                        .collect { k, v -> [k as String, v.measurement as String, v.threshold as double] }
                if (thresholds.isEmpty()) {
                    labelStatsBusy.setText('')
                    return
                }
                labelStatsBusy.setText(tr('Computing…'))
                def work = {
                    try {
                        int[] above = new int[thresholds.size()]
                        int[] valued = new int[thresholds.size()]
                        int seen = 0
                        for (PathObject c : cells) {
                            // Give up as soon as a newer request has taken over
                            if ((++seen & 0x3FFF) == 0 && statsGeneration.get() != generation) return
                            def ml = c.getMeasurementList()
                            for (int i = 0; i < above.length; i++) {
                                double v = ml.getOrDefault(thresholds[i][1] as String, Double.NaN)
                                if (!Double.isNaN(v)) valued[i]++
                                if (AxisMath.isPositive(v, thresholds[i][2] as double)) above[i]++
                            }
                        }
                        def rows = new ArrayList<List>(head)
                        for (int i = 0; i < above.length; i++) {
                            // Cells without a value, such as one with no nucleus for a nuclear
                            // marker, lower the share; give the other one where it differs.
                            String ofAll = share(above[i], cells.size())
                            String ofValued = share(above[i], valued[i])
                            rows.add([tr('%s cells', (thresholds[i][0] as String) + '+'),
                                      ofValued == ofAll || valued[i] == 0 ? num(above[i]) + ' (' + ofAll + ')'
                                              : tr('%s (%s; %s of cells with a value)', num(above[i]), ofAll, ofValued)])
                        }
                        Platform.runLater {
                            if (statsGeneration.get() != generation) return
                            statsTable.setItems(FXCollections.observableArrayList(rows))
                            labelStatsBusy.setText('')
                        }
                    } catch (Throwable problem) {
                        Platform.runLater {
                            if (statsGeneration.get() == generation)
                                labelStatsBusy.setText(String.valueOf(problem.getMessage() ?: problem))
                        }
                    }
                }
                def thread = new Thread(work as Runnable, 'phenotype-viewer-stats')
                thread.setDaemon(true)
                thread.start()
            }
            requestStatsRef.run = requestStats
            def requestRedraw = {
                if (state.redrawQueued) return
                state.redrawQueued = true
                Platform.runLater {
                    state.redrawQueued = false
                    redraw()
                }
            }
            plotPane.widthProperty().addListener({ o, a, b -> requestRedraw() })
            plotPane.heightProperty().addListener({ o, a, b -> requestRedraw() })

            // ---- gate panel -------------------------------------------------------

            def toolGroup = new ToggleGroup()
            def tbLasso = new ToggleButton(tr('Lasso'))
            def tbRect = new ToggleButton(tr('Rectangle'))
            tbLasso.setToggleGroup(toolGroup)
            tbRect.setToggleGroup(toolGroup)
            tbLasso.setSelected(true)
            // Keep one tool always on
            toolGroup.selectedToggleProperty().addListener({ o, was, now -> if (now == null) was.setSelected(true) })
            def btnClear = new Button(tr('Clear'))

            def comboGate = new ComboBox<String>()
            comboGate.setMaxWidth(Double.MAX_VALUE)
            // Gate names are shown as typed; only the current-drawing entry is translated
            comboGate.setConverter([toString: { String s -> s == null ? '' : (s == CURRENT_GATE ? tr(CURRENT_GATE) : s) }, fromString: { String s -> s }] as javafx.util.StringConverter<String>)
            def labelGate = new Label()
            labelGate.setWrapText(true)
            labelGate.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE)

            // ---- saved gates against the data ---------------------------------------
            // What a gate wrote on the cells is a snapshot. Each saved gate is worked
            // out again on the whole image, off the UI thread, and compared with what
            // the cells carry. Nothing is written: a gate that no longer matches is
            // named below the plot, and explained under its label when selected.

            def labelGateNote = new Label()
            labelGateNote.setWrapText(true)
            labelGateNote.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE)
            labelGateNote.setStyle('-fx-text-fill: #b35900;')
            labelGateNote.setVisible(false)
            labelGateNote.setManaged(false)
            state.gateStatus = new LinkedHashMap<String, Map>()
            def checkGeneration = new java.util.concurrent.atomic.AtomicLong()

            def showGateNotes = {
                def all = state.gateStatus as Map<String, Map>
                def staleNames = (state.gates.keySet() as List<String>).findAll { all[it] != null && all[it].stale }
                String text = ''
                if (staleNames.size() == 1)
                    text = tr('1 saved gate no longer matches the data: %s. Select it and press Update.', staleNames[0])
                else if (staleNames.size() > 1)
                    text = tr('%s saved gates no longer match the data: %s. Select one and press Update.', staleNames.size(), staleNames.join(', '))
                labelStale.setText(text)
                labelStale.setVisible(!text.isEmpty())
                labelStale.setManaged(!text.isEmpty())

                def st = state.active == null ? null : all[state.active as String]
                String note = ''
                if (st != null && st.stale) {
                    if (!(st.blocks as List).isEmpty())
                        note = (st.blocks as List)[0] as String
                    else if ((st.any as int) == 0)
                        note = tr('Not written for the current cells.')
                    else if (st.stored != st.now)
                        note = tr('Out of date: stored %s cells, now %s.', num(st.stored as int), num(st.now as int))
                    else if ((st.differ as int) > 0)
                        note = tr('Out of date: %s cells have a different value now.', num(st.differ as int))
                    else
                        note = tr('Out of date: the classes of %s cells do not match the gate.', num((st.gain as int) + (st.lose as int)))
                }
                labelGateNote.setText(note)
                labelGateNote.setVisible(!note.isEmpty())
                labelGateNote.setManaged(!note.isEmpty())
            }

            def requestGateCheck = {
                long generation = checkGeneration.incrementAndGet()
                // A gate inside a class population needs to know which classes the cells carry now
                scanClasses()
                def gates = new LinkedHashMap<String, CellGate>(state.gates as Map<String, CellGate>)
                if (gates.isEmpty()) {
                    state.gateStatus = new LinkedHashMap<String, Map>()
                    showGateNotes()
                    return
                }
                def work = {
                    try {
                        def ctx = [cells: detections, cache: new HashMap(), gates: gates]
                        def found = new LinkedHashMap<String, Map>()
                        for (CellGate g : gates.values()) {
                            if (checkGeneration.get() != generation) return
                            found.put(g.name, gateStatusIn(ctx, g))
                        }
                        Platform.runLater {
                            if (checkGeneration.get() != generation) return
                            state.gateStatus = found
                            showGateNotes()
                        }
                    } catch (Throwable ignored) {
                        // A check that cannot finish says nothing; Update checks again before writing
                    }
                }
                def thread = new Thread(work as Runnable, 'phenotype-viewer-gates')
                thread.setDaemon(true)
                thread.start()
            }

            // The classes of the cells in view. A row is [class name, count, percent,
            // PathClass or null]. Every class is outlined in the same colour until it
            // is given its own; those choices are kept with this panel's settings on
            // the image and leave QuPath's class colours alone.
            def updateHighlightRef = [run: {}]
            def filterChangedRef = [run: {}]
            // The yellow in the top row of the colour picker, so it can be found again
            // there after a class was given another colour
            def DEFAULT_OUTLINE = Color.web('#ffff00')
            // Offered by name on a row's right-click menu: the outline colours of the
            // figure rules (references/figure-style.md), every one of them a square of
            // the colour picker. Orange (#ff8000) is left out: the picker has no such square.
            def NAMED_COLOURS = new LinkedHashMap<String, Color>([
                    Yellow : Color.web('#ffff00'),
                    Green  : Color.web('#00ff00'),
                    Red    : Color.web('#ff0000'),
                    Magenta: Color.web('#ff00ff'),
                    Cyan   : Color.web('#00ffff'),
                    White  : Color.web('#ffffff')])
            state.classColours = new HashMap<String, Color>()
            viewSettings.each { String k, String v ->
                if (!k.startsWith('colour.')) return
                try { state.classColours.put(k.substring(7), Color.web(v)) } catch (Exception ignored) { }
            }
            def packRgb = { Color c ->
                (((int) Math.round(c.getRed() * 255)) << 16) | (((int) Math.round(c.getGreen() * 255)) << 8) |
                        ((int) Math.round(c.getBlue() * 255))
            }
            // Unclassified cells go under an empty name, whatever the language
            def colourKey = { List row -> row[3] == null ? '' : row[0] as String }
            def rowColour = { List row -> (state.classColours.get(colourKey(row)) ?: DEFAULT_OUTLINE) as Color }
            /** The colour as text, e.g. "Yellow #ffff00": what the colour column holds, so it can be read without seeing it. */
            def colourText = { Color c ->
                String hex = String.format('#%06x', packRgb(c))
                String named = NAMED_COLOURS.find { k, v -> packRgb(v) == packRgb(c) }?.key
                return named == null ? hex : tr(named) + ' ' + hex
            }
            def pickRowColour = { List row, Color c ->
                String key = colourKey(row)
                def map = ImageSettings.load(imageData, VIEW_KEY)
                if (packRgb(c) == packRgb(DEFAULT_OUTLINE)) {
                    state.classColours.remove(key)
                    map.remove('colour.' + key)
                } else {
                    state.classColours.put(key, c)
                    map['colour.' + key] = String.format('#%06x', packRgb(c))
                }
                ImageSettings.save(imageData, VIEW_KEY, map)
                updateHighlightRef.run.call()
            }

            def table = new TableView<List>()
            table.setPrefHeight(220)
            table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY)
            // Only the tick boxes are edited; a tick box in a table is live only when
            // the table is editable
            table.setEditable(true)
            def classNames = { table.getItems().collect { it[0] as String } }
            /** Tick or untick one class. Every class ticked is the same as no filter. */
            def setShown = { String name, boolean on ->
                def all = classNames()
                def cur = new LinkedHashSet<String>(state.classFilter == null ? all : (state.classFilter as Set<String>))
                if (on) cur.add(name) else cur.remove(name)
                state.classFilter = cur.containsAll(all) ? null : cur
                state.filterByUser = true
                filterChangedRef.run.call()
            }
            // One tick property per class, the same object every time it is asked
            // for. A tick box bound to it and a value set on it by code (the QuPath
            // MCP sets the cell value of a Boolean column) are then one and the same,
            // and both go through setShown. When the ticks change any other way, they
            // are copied back here with syncingShown set, so that is not read as a click.
            state.shownProps = new HashMap<String, javafx.beans.property.SimpleBooleanProperty>()
            state.syncingShown = false
            def shownProperty = { String name ->
                def p = state.shownProps.get(name) as javafx.beans.property.SimpleBooleanProperty
                if (p == null) {
                    p = new javafx.beans.property.SimpleBooleanProperty(state.classFilter == null || (state.classFilter as Set).contains(name))
                    p.addListener({ o, was, now ->
                        if (!state.syncingShown)
                            setShown(name, now as boolean)
                    } as javafx.beans.value.ChangeListener)
                    state.shownProps.put(name, p)
                }
                return p
            }
            def syncShown = {
                def only = state.classFilter as Set<String>
                state.syncingShown = true
                try {
                    state.shownProps.each { String name, p -> p.set(only == null || only.contains(name)) }
                } finally {
                    state.syncingShown = false
                }
            }
            def colShown = new TableColumn<List, Boolean>(tr('Shown'))
            colShown.setCellValueFactory({ cdf -> shownProperty(cdf.getValue()[0] as String) })
            colShown.setCellFactory(CheckBoxTableCell.forTableColumn(colShown))
            colShown.setEditable(true)
            colShown.setStyle('-fx-alignment: CENTER;')
            colShown.setMaxWidth(46)
            colShown.setMinWidth(40)
            def colColour = new TableColumn<List, String>(tr('Colour'))
            colColour.setCellValueFactory({ cdf -> new ReadOnlyStringWrapper(colourText(rowColour(cdf.getValue()))) })
            // The column's text changes with the colour; refreshed once the picker is done
            colColour.setCellFactory({ col -> new SwatchCell(rowColour, { List row, Color c -> pickRowColour(row, c); Platform.runLater { table.refresh() } }) })
            colColour.setMaxWidth(56)
            colColour.setMinWidth(50)
            def colClass = new TableColumn<List, String>(tr('Class'))
            colClass.setCellValueFactory({ cdf -> new ReadOnlyStringWrapper(cdf.getValue()[0] as String) })
            def colCount = new TableColumn<List, String>(tr('In gate'))
            colCount.setCellValueFactory({ cdf -> new ReadOnlyStringWrapper(cdf.getValue()[1] as String) })
            colCount.setMaxWidth(80)
            // '%s' filled with a percent sign: a bare "% o" would read as a format specifier
            def colPct = new TableColumn<List, String>(tr('%s of gate', '%'))
            colPct.setCellValueFactory({ cdf -> new ReadOnlyStringWrapper(cdf.getValue()[2] as String) })
            colPct.setMaxWidth(120)
            colPct.setMinWidth(70)
            [colShown, colColour, colClass, colCount, colPct].each { it.setSortable(false) }
            [colColour, colClass, colCount, colPct].each { it.setEditable(false) }
            table.getColumns().addAll(colShown, colColour, colClass, colCount, colPct)
            table.setPlaceholder(new Label(tr('No cells in the gate.')))
            // Double-click a class: outline only its cells; again: back to every
            // class. With Shift or Ctrl held, add it to or take it from those shown.
            table.setRowFactory({ tv ->
                def row = new TableRow<List>()
                row.setOnMouseClicked({ e ->
                    if (e.getButton() != MouseButton.PRIMARY || e.getClickCount() != 2 || row.isEmpty())
                        return
                    String name = row.getItem()[0] as String
                    def cur = state.classFilter as Set<String>
                    if (e.isShiftDown() || e.isShortcutDown()) {
                        setShown(name, !(cur == null || cur.contains(name)))
                        return
                    }
                    boolean alone = cur != null && cur.size() == 1 && cur.contains(name)
                    state.classFilter = alone ? null : new LinkedHashSet<String>([name])
                    state.filterByUser = true
                    filterChangedRef.run.call()
                })
                // Right-click: a named colour, or back to the one every class starts
                // with. One level, no submenu: each item can be clicked by its text.
                def rowMenu = new ContextMenu()
                NAMED_COLOURS.each { String key, Color colour ->
                    def item = new MenuItem(tr(key))
                    def swatch = new javafx.scene.shape.Rectangle(12, 12, colour)
                    swatch.setStroke(Color.GRAY)
                    item.setGraphic(swatch)
                    item.setOnAction({ e ->
                        if (row.isEmpty()) return
                        pickRowColour(row.getItem(), colour)
                        table.refresh()
                    })
                    rowMenu.getItems().add(item)
                }
                def itemDefault = new MenuItem(tr('Default colour'))
                itemDefault.setOnAction({ e ->
                    if (row.isEmpty()) return
                    pickRowColour(row.getItem(), DEFAULT_OUTLINE)
                    table.refresh()
                })
                rowMenu.getItems().addAll(new SeparatorMenuItem(), itemDefault)
                row.emptyProperty().addListener({ o, was, now -> row.setContextMenu(now ? null : rowMenu) })
                return row
            })
            def cbAllClasses = new CheckBox(tr('All classes'))
            cbAllClasses.setSelected(true)
            cbAllClasses.setTooltip(new Tooltip(tr('Tick: outline every class on the image. Untick: clear every tick, then tick the classes you want.')))
            def labelShown = new Label()
            def tableHint = new Label(tr('Tick the classes to outline. Double-click a row for that class alone (with Shift or Ctrl: add or remove it). Click a colour to pick any colour, or right-click a row for a named colour or the default.'))
            tableHint.setWrapText(true)
            // Never cut the text short; the table gives up the room instead
            tableHint.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE)
            tableHint.setStyle('-fx-text-fill: #888;')

            def overlay = new GatedCellsOverlay(viewer.getOverlayOptions())
            viewer.getCustomOverlayLayers().add(overlay)
            def cbHighlight = new CheckBox(tr('Show on image'))
            cbHighlight.setSelected(true)

            def btnSave = new Button(tr('Save gate…'))
            def btnDelete = new Button(tr('Delete gate'))
            def btnAddClass = new Button(tr('Add to classes'))
            def btnRemoveClass = new Button(tr('Remove from classes'))
            def btnExport = new Button(tr('Export gated cells CSV…'))
            [btnSave, btnDelete, btnAddClass, btnRemoveClass, btnExport].each { it.setMaxWidth(Double.MAX_VALUE) }
            btnSave.setTooltip(new Tooltip(tr('Write "Gate: <name>" on every cell of the image (1 inside, 0 outside) and the count and %s on each annotation in scope.', '%')))
            btnAddClass.setTooltip(new Tooltip(tr('Add the gate name to the classification of the gated cells, so the other tools can pick them as a phenotype.')))
            btnRemoveClass.setTooltip(new Tooltip(tr('Remove the gate name from every cell\'s classification.')))

            /**
             * Outline the cells in view on the image: the classes ticked in the table,
             * each in its own colour if it was given one.
             */
            def updateHighlight = {
                def members = state.members as List<PathObject>
                def only = state.classFilter as Set<String>
                String unclassified = tr('Unclassified')
                List<PathObject> shown
                if (only != null)
                    shown = only.isEmpty() ? [] : members.findAll { only.contains(it.getPathClass()?.toString() ?: unclassified) }
                else
                    shown = members
                state.shown = shown
                int classCount = table.getItems().size()
                labelShown.setText(only == null ? tr('On the image: all %s classes (%s cells).', classCount, shown.size())
                        : tr('On the image: %s of %s classes (%s cells).', only.size(), classCount, shown.size()))
                def colours = state.classColours as Map<String, Color>
                int fallback = packRgb(DEFAULT_OUTLINE)
                def byColour = new LinkedHashMap<Integer, List<PathObject>>()
                for (PathObject c : shown) {
                    def own = colours.isEmpty() ? null : colours.get(c.getPathClass()?.toString() ?: '')
                    int key = own == null ? fallback : packRgb(own)
                    def list = byColour.get(key)
                    if (list == null) {
                        list = new ArrayList<PathObject>()
                        byColour.put(key, list)
                    }
                    list.add(c)
                }
                overlay.groups = cbHighlight.isSelected() ? byColour.collect { k, v -> [new java.awt.Color(k as int), v] } : []
                viewer.repaintEntireImage()
            }
            updateHighlightRef.run = updateHighlight
            cbHighlight.selectedProperty().addListener({ o, a, b -> updateHighlight() })

            /** The classes ticked in the table changed: tick boxes and image follow. */
            def filterChanged = {
                def only = state.classFilter as Set<String>
                state.syncingAll = true
                cbAllClasses.setSelected(only == null)
                state.syncingAll = false
                if (only != null && !only.isEmpty() && !cbHighlight.isSelected())
                    cbHighlight.setSelected(true)
                syncShown()
                updateHighlight()
                requestStatsRef.run.call()
            }
            filterChangedRef.run = filterChanged
            cbAllClasses.selectedProperty().addListener({ o, a, b ->
                if (state.syncingAll) return
                // Unticked by hand: nothing shown, ready for ticking a few classes
                state.classFilter = b ? null : new LinkedHashSet<String>()
                state.filterByUser = true
                filterChanged()
            })

            def refreshActive = {
                def g = activeGate()
                def m = membersOf(g)
                List<PathObject> members
                int universe = m.universe as int
                int scopeTotal = (state.scopeCells as List).size()
                if (g == null) {
                    // Nothing drawn: the cells in view are the whole population
                    def pop = populationCells(state.showIn)
                    members = pop == null ? (state.scopeCells as List<PathObject>) : new ArrayList<PathObject>(pop)
                    state.wholeScope = pop == null
                    labelGate.setText(pop == null
                            ? tr('No gate drawn: the table lists all %s cells in scope. Left-drag on the plot to draw a gate.', members.size())
                            : tr('No gate drawn: the table lists the %s cells of %s (%.1f%% of the cells in scope). Left-drag on the plot to gate inside them.',
                            members.size(), gatePath(state.showIn), scopeTotal == 0 ? 0d : 100d * members.size() / scopeTotal))
                } else {
                    members = m.members as List<PathObject>
                    state.wholeScope = false
                    String name = g.name ?: tr(CURRENT_GATE)
                    def p = state.plot
                    boolean onScreen = p != null && g.sameAxes(p.axes.x as String, p.axes.y as String, p.axes.log as boolean)
                    int parentCount = m.parentCount as int
                    int scopeCount = (state.scopeCells as List).size()
                    String share = m.parent != null
                            ? tr('%s: in %s (%s cells), %s are inside (%.1f%%); %.1f%% of all cells in scope', name, gatePath(m.parent as String),
                            parentCount, members.size(), parentCount == 0 ? 0d : 100d * members.size() / parentCount,
                            scopeCount == 0 ? 0d : 100d * members.size() / scopeCount)
                            : tr('%s: %d of %d cells (%.1f%%)', name, members.size(), universe,
                            universe == 0 ? 0d : 100d * members.size() / universe)
                    labelGate.setText(share +
                            (onScreen ? '' : tr('\nDrawn on %s vs %s%s.', g.xMeas, g.yMeas, g.log ? tr(' (log)') : '')))
                }
                state.members = members
                // A nested gate's parent, for its share in the group statistics
                state.parentCount = g != null && m.parent != null ? (m.parentCount as Integer) : null
                // Composition by classification
                String unclassified = tr('Unclassified')
                def inGate = new HashMap<String, Integer>()
                def classOf = new HashMap<String, PathClass>()
                for (PathObject c : members) {
                    def pc = c.getPathClass()
                    def k = pc?.toString() ?: unclassified
                    inGate.put(k, (inGate.get(k) ?: 0) + 1)
                    if (pc != null) classOf.put(k, pc)
                }
                def rows = inGate.entrySet().sort { -it.value }.collect { e ->
                    [e.key, String.valueOf(e.value),
                     String.format(Locale.ROOT, '%.1f', 100d * e.value / members.size()), classOf.get(e.key)]
                }
                // Classes the user picked that have left the view are dropped. With none
                // of them left, or with no pick at all, the default applies: every class
                // of a gate or population, and none while the table lists every cell in
                // scope, where outlining everything would single out nothing.
                if (state.filterByUser && state.classFilter != null) {
                    def picked = state.classFilter as Set<String>
                    def kept = new LinkedHashSet<String>(picked.findAll { inGate.containsKey(it) })
                    if (kept.isEmpty() && !picked.isEmpty())
                        state.filterByUser = false
                    else
                        state.classFilter = !kept.isEmpty() && kept.size() == inGate.size() ? null : kept
                }
                if (!state.filterByUser)
                    state.classFilter = state.wholeScope ? new LinkedHashSet<String>() : null
                state.syncingAll = true
                cbAllClasses.setSelected(state.classFilter == null)
                state.syncingAll = false
                colCount.setText(g == null ? tr('Cells') : tr('In gate'))
                colPct.setText(g == null ? tr('%s of listed cells', '%') : tr('%s of gate', '%'))
                table.setItems(FXCollections.observableArrayList(rows))
                syncShown()

                boolean saved = state.active != null
                btnSave.setDisable(g == null)
                btnSave.setText(saved ? tr('Update gate measurements') : tr('Save gate…'))
                btnDelete.setDisable(!saved)
                btnAddClass.setDisable(!saved || members.isEmpty())
                btnRemoveClass.setDisable(!saved)
                btnExport.setDisable(g == null || members.isEmpty())
                btnClear.setDisable(state.current == null)
                updateHighlight()
                drawOverlay()
                showGateNotes()
                requestStatsRef.run.call()
            }
            refreshActiveRef.run = refreshActive

            def refreshGateCombo = { String select ->
                state.restoring = true
                comboGate.getItems().setAll([CURRENT_GATE] + (state.gates.keySet() as List))
                comboGate.setValue(select != null && state.gates.containsKey(select) ? select : CURRENT_GATE)
                state.active = comboGate.getValue() == CURRENT_GATE ? null : comboGate.getValue()
                state.restoring = false
                refreshShowIn()
            }

            /** Put the axes back to the ones a saved gate was drawn on, if this image still has them. */
            def applyAxesOf = { CellGate g ->
                def p = state.plot
                if (p != null && g.sameAxes(p.axes.x as String, p.axes.y as String, p.axes.log as boolean))
                    return
                state.restoring = true
                try {
                    if (g.xMeas == UMAP_X && g.yMeas == UMAP_Y && hasUmap) {
                        comboMode.setValue(MODE_UMAP)
                    } else {
                        def xm = markers.find { k, v -> v.measurement == g.xMeas }?.key
                        def ym = markers.find { k, v -> v.measurement == g.yMeas }?.key
                        if (xm == null || ym == null) return
                        comboMode.setValue(MODE_MARKERS)
                        comboX.setValue(xm)
                        comboY.setValue(ym)
                        cbLog.setSelected(g.log)
                    }
                } finally {
                    state.restoring = false
                }
                axesChangedRef.run.call(false)
            }

            comboGate.valueProperty().addListener({ o, was, now ->
                if (state.restoring || now == null) return
                state.active = now == CURRENT_GATE ? null : now
                state.classFilter = null
                state.filterByUser = false
                def g = activeGate()
                if (g != null && state.active != null) {
                    // The population it was drawn in; one that no longer exists counts as all cells
                    String home = g.parent != null && (state.gates.containsKey(g.parent) || popInfo(g.parent) != null) ? g.parent : null
                    if (home != state.showIn) {
                        state.showIn = home
                        refreshShowIn()
                        saveView()
                        rebuildPlot()
                        redraw()
                    }
                    applyAxesOf(g)
                }
                refreshActive()
            })

            btnClear.setOnAction({ e ->
                state.current = null
                state.classFilter = null
                state.filterByUser = false
                refreshGateCombo(null)
                refreshActive()
            })

            // ---- axis change ------------------------------------------------------

            def axesChanged = { boolean clearDrawing ->
                if (clearDrawing) {
                    state.current = null
                    state.classFilter = null
                    state.filterByUser = false
                }
                updateAxisControls()
                saveView()
                rebuildPlot()
                refreshActive()
                redraw()
            }
            axesChangedRef.run = axesChanged
            comboShowIn.valueProperty().addListener({ o, a, b ->
                if (state.restoring || b == null) return
                // A group title reached with the arrow keys: stay where we were
                if (isHeader(b)) {
                    Platform.runLater { refreshShowIn() }
                    return
                }
                state.showIn = b == ALL_CELLS ? null : b
                syncSign()
                axesChanged(true)
                // Tidy the list (a marker left on its negative side reads + again)
                // once the combo box has finished with this change
                Platform.runLater { refreshShowIn() }
            })
            // Classes a classifier added since the list was filled show up when it opens
            comboShowIn.setOnShowing({ e -> if (scanClasses()) refreshShowIn() })
            // + / −: the other side of the marker or class population on screen
            signGroup.selectedToggleProperty().addListener({ o, was, now ->
                if (state.restoring || now == null) return
                def cur = popInfo(state.showIn)
                boolean positive = now.is(tbPositive)
                if (cur == null || cur.positive == positive) return
                state.showIn = popKeyOf(cur, positive)
                refreshShowIn()
                axesChanged(true)
            })
            [comboMode, comboX, comboY].each { combo ->
                combo.valueProperty().addListener({ o, a, b -> if (!state.restoring) axesChanged(true) })
            }
            cbLog.selectedProperty().addListener({ o, a, b -> if (!state.restoring) axesChanged(true) })
            btnResetView.setOnAction({ e ->
                if (state.full != null) {
                    state.view = Arrays.copyOf(state.full as double[], 4)
                    redraw()
                }
            })

            // ---- mouse: draw with the left button, pan with the right, zoom with the wheel

            top.setOnMousePressed({ e ->
                if (state.plot == null) return
                if (e.getButton() == MouseButton.PRIMARY && insidePlot(e.getX(), e.getY())) {
                    def tool = tbRect.isSelected() ? 'Rectangle' : 'Lasso'
                    def pt = [toDX(e.getX()), toDY(e.getY())] as double[]
                    state.drawing = [tool: tool, pts: tool == 'Rectangle' ? [pt, pt] : [pt], lastX: e.getX(), lastY: e.getY()]
                } else if (e.getButton() != MouseButton.PRIMARY) {
                    state.panLast = [e.getX(), e.getY()]
                }
            })
            top.setOnMouseDragged({ e ->
                def dr = state.drawing
                if (dr != null) {
                    def pt = [toDX(e.getX()), toDY(e.getY())] as double[]
                    if (dr.tool == 'Rectangle') {
                        dr.pts[1] = pt
                    } else if (Math.hypot(e.getX() - dr.lastX, e.getY() - dr.lastY) >= 2) {
                        dr.pts.add(pt)
                        dr.lastX = e.getX()
                        dr.lastY = e.getY()
                    }
                    drawOverlay()
                    return
                }
                def last = state.panLast
                if (last != null && state.view != null) {
                    def v = state.view as double[]
                    double dx = (e.getX() - last[0]) / plotW() * (v[1] - v[0])
                    double dy = (e.getY() - last[1]) / plotH() * (v[3] - v[2])
                    state.view = [v[0] - dx, v[1] - dx, v[2] + dy, v[3] + dy] as double[]
                    state.panLast = [e.getX(), e.getY()]
                    requestRedraw()
                }
            })
            top.setOnMouseReleased({ e ->
                state.panLast = null
                def dr = state.drawing
                if (dr == null) return
                state.drawing = null
                def pts = dr.pts as List<double[]>
                List<double[]> poly
                if (dr.tool == 'Rectangle') {
                    double ax0 = pts[0][0], ay0 = pts[0][1], ax1 = pts[1][0], ay1 = pts[1][1]
                    boolean big = Math.abs(toSX(ax1) - toSX(ax0)) > 3 && Math.abs(toSY(ay1) - toSY(ay0)) > 3
                    poly = big ? [[ax0, ay0] as double[], [ax1, ay0] as double[], [ax1, ay1] as double[], [ax0, ay1] as double[]] : null
                } else {
                    poly = pts.size() >= 3 ? pts : null
                }
                def ax = state.plot?.axes
                if (poly == null || ax == null) {
                    drawOverlay()
                    return
                }
                state.current = new CellGate(name: null, xMeas: ax.x, yMeas: ax.y, log: ax.log as boolean, points: poly,
                        parent: state.showIn)
                // A new gate starts with every class outlined
                state.classFilter = null
                state.filterByUser = false
                refreshGateCombo(null)
                refreshActive()
            })
            top.setOnScroll({ e ->
                if (state.view == null || !insidePlot(e.getX(), e.getY()) || e.getDeltaY() == 0) return
                def v = state.view as double[]
                double f = e.getDeltaY() > 0 ? 1 / 1.2 : 1.2
                double cx = toDX(e.getX()), cy = toDY(e.getY())
                state.view = [cx - (cx - v[0]) * f, cx + (v[1] - cx) * f, cy - (cy - v[2]) * f, cy + (v[3] - cy) * f] as double[]
                requestRedraw()
            })

            // ---- gate actions -----------------------------------------------------

            /** The changes an update would make, and any choices, for the user to accept. True to go ahead. */
            def confirmUpdate = { List<String> lines, List<CheckBox> choices ->
                def dialog = new Dialog<ButtonType>()
                def owner = labelStatus.getScene()?.getWindow()
                if (owner != null) dialog.initOwner(owner)
                dialog.setTitle(tr(PANEL_TITLE))
                def go = new ButtonType(tr('Update'), ButtonBar.ButtonData.OK_DONE)
                def stop = new ButtonType(tr('Cancel'), ButtonBar.ButtonData.CANCEL_CLOSE)
                dialog.getDialogPane().getButtonTypes().setAll(go, stop)
                def box = new VBox(8)
                lines.each { String line ->
                    def label = new Label(line)
                    label.setWrapText(true)
                    label.setMaxWidth(560)
                    box.getChildren().add(label)
                }
                box.getChildren().addAll(choices)
                dialog.getDialogPane().setContent(box)
                return dialog.showAndWait().orElse(stop) == go
            }

            /**
             * Rewrite a saved gate's measurements, with the gates nested in it, on the
             * whole image. First the checks: anything that would make the values wrong
             * refuses the update and says how to put it right; anything that merely
             * changes them is listed for the user to accept. Returns the cells in the
             * gate and the number of nested gates written, or null if nothing was.
             */
            def updateGate = { CellGate g ->
                scanClasses()
                def ctx = wholeContext()
                def st = gateStatusIn(ctx, g)
                if (!(st.blocks as List).isEmpty()) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), (st.blocks as List).join('\n\n'))
                    return null
                }
                def nested = descendantsOf(g.name).collect { CellGate k -> [gate: k, status: gateStatusIn(ctx, k)] }
                def ready = nested.findAll { (it.status.blocks as List).isEmpty() }

                def lines = []
                int stored = st.stored as int, now = st.now as int
                if (stored != now) {
                    int diff = now - stored
                    String line = tr('%s: %s → %s cells (%s).', g.name, num(stored), num(now), (diff > 0 ? '+' : '−') + num(Math.abs(diff)))
                    if (Math.abs(diff) >= 10 && Math.abs(diff) > 0.2d * stored)
                        // Chinese sentences follow one another without a space
                        line += (I18n.zh() ? '' : ' ') + tr('Check on the scatter plot that the gate still covers the population.')
                    lines.add(line)
                }
                (st.missing as List).each { pair ->
                    lines.add(tr('%s cells have no value for \'%s\' and will get no gate value.', num(pair[1] as int), pair[0]))
                }
                // Nested gates are rewritten with their parent; the ones whose values
                // will change are named
                def moving = ready.findAll { it.status.stale }
                if (!moving.isEmpty())
                    lines.add(tr('Nested gates will be updated too: %s.', moving.collect {
                        (it.gate.name as String) + ' (' + num(it.status.stored as int) + ' → ' + num(it.status.now as int) + ')'
                    }.join(', ')))
                nested.findAll { !(it.status.blocks as List).isEmpty() }.each {
                    lines.add(tr('Nested gate \'%s\' will not be updated: %s', it.gate.name, (it.status.blocks as List)[0]))
                }
                // A gate whose name was added to the classes keeps them in step. If the
                // name has gone from every class (the caller's Apply rebuilds them),
                // putting it back is offered rather than done.
                def all = [[gate: g, status: st]] + ready
                def choices = []
                def addBack = new HashMap<String, CheckBox>()
                all.each { item ->
                    CellGate k = item.gate as CellGate
                    def s = item.status
                    if (!k.inClasses) return
                    if ((s.named as int) == 0) {
                        if ((s.now as int) > 0) {
                            def box = new CheckBox(tr('Add \'%s\' back to the classes of the %s gated cells', k.name, num(s.now as int)))
                            box.setSelected(true)
                            choices.add(box)
                            addBack.put(k.name, box)
                        }
                    } else if ((s.gain as int) + (s.lose as int) > 0) {
                        lines.add(tr('Classes will follow: %s cells gain \'%s\', %s lose it.', num(s.gain as int), k.name, num(s.lose as int)))
                    }
                }
                if ((!lines.isEmpty() || !choices.isEmpty()) && !confirmUpdate(lines, choices))
                    return null

                def reclassified = new LinkedHashSet<PathObject>()
                boolean flagsChanged = false
                int inGate = 0
                all.each { item ->
                    CellGate k = item.gate as CellGate
                    def s = item.status
                    def r = writeGateMeasurements(ctx, k)
                    if (k.is(g)) inGate = r.inGate as int
                    if (!k.inClasses) return
                    if ((s.named as int) == 0) {
                        def box = addBack.get(k.name)
                        if (box == null) return
                        if (!box.isSelected()) {
                            // Declined: the gate is no longer one whose name lives in the classes
                            k.inClasses = false
                            flagsChanged = true
                            return
                        }
                    }
                    reclassified.addAll(syncGateClasses(k.name, r.inside as Set<PathObject>))
                }
                if (flagsChanged) saveGates()
                if (!reclassified.isEmpty())
                    hierarchy.fireObjectClassificationsChangedEvent(hierarchy, new ArrayList<PathObject>(reclassified))
                return [inGate: inGate, nested: moving.size()]
            }
            def updatedText = { CellGate g, Map done ->
                (done.nested as int) > 0
                        ? tr('Updated %s (%s cells) and %s nested gate(s). Press Ctrl+S to keep it.', g.name, num(done.inGate as int), done.nested)
                        : tr('Updated %s (%s cells). Press Ctrl+S to keep it.', g.name, num(done.inGate as int))
            }

            btnSave.setOnAction({ e ->
                def g = activeGate()
                if (g == null) return
                if (state.active == null) {
                    def name = Dialogs.showInputDialog(tr(PANEL_TITLE), tr('Name for this gate'), "Gate ${state.gates.size() + 1}".toString())?.trim()
                    if (name == null) return
                    def problem = gateNameProblem(name)
                    if (problem) {
                        Dialogs.showErrorMessage(tr(PANEL_TITLE), problem)
                        return
                    }
                    CellGate old = state.gates[name] as CellGate
                    if (old != null &&
                            !Dialogs.showConfirmDialog(tr(PANEL_TITLE), tr('Replace the saved gate \'%s\'?', name)))
                        return
                    g = g.named(name)
                    if (old != null) {
                        // A new shape under an old name takes over that gate's values,
                        // nested gates and class name, so it goes through the same
                        // checks as an update. Refused or cancelled: the old gate stays.
                        g.inClasses = old.inClasses
                        state.gates.put(name, g)
                        def done = updateGate(g)
                        if (done == null) {
                            state.gates.put(name, old)
                            return
                        }
                        saveGates()
                        state.current = null
                        refreshGateCombo(name)
                        refreshActive()
                        requestGateCheck()
                        labelStatus.setText(updatedText(g, done))
                        return
                    }
                    state.gates.put(name, g)
                    saveGates()
                    state.current = null
                    refreshGateCombo(name)
                    def r = writeGateMeasurements(wholeContext(), g)
                    refreshActive()
                    requestGateCheck()
                    def where = r.anns > 0 ? tr(' and on %s annotation(s)', r.anns) : tr(' (no annotation in scope, so cell measurements only)')
                    Dialogs.showInfoNotification(tr(PANEL_TITLE),
                            tr('Gate \'%s\': %s of %s cells. Written as \'%s\' on cells%s. Press Ctrl+S to keep it.', g.name, r.inGate, r.universe, GATE_PREFIX + g.name, where))
                    return
                }
                def done = updateGate(g)
                if (done == null) return
                refreshActive()
                requestGateCheck()
                labelStatus.setText(updatedText(g, done))
            })

            btnDelete.setOnAction({ e ->
                def name = state.active
                if (name == null) return
                def nested = childrenOf(name)
                if (!nested.isEmpty()) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Gate \'%s\' has nested gates (%s). Delete those first.', name, nested.join(', ')))
                    return
                }
                if (!Dialogs.showConfirmDialog(tr(PANEL_TITLE), tr('Delete gate \'%s\' and its measurements?', name)))
                    return
                removeGateMeasurements(name)
                int withClass = detections.count { d -> d.getPathClass() != null && PathClassTools.splitNames(d.getPathClass()).contains(name) } as int
                if (withClass > 0 && Dialogs.showConfirmDialog(tr(PANEL_TITLE),
                        tr('%s cells have \'%s\' in their classification. Remove it from them too?', withClass, name))) {
                    def changed = stripFromClasses(name)
                    hierarchy.fireObjectClassificationsChangedEvent(hierarchy, changed)
                }
                state.gates.remove(name)
                saveGates()
                boolean wasShown = state.showIn == name
                refreshGateCombo(null)
                requestGateCheck()
                // The deleted gate was the population on screen: back to all cells
                if (wasShown)
                    axesChanged(false)
                else
                    refreshActive()
            })

            btnAddClass.setOnAction({ e ->
                def name = state.active as String
                if (name == null) return
                CellGate g = state.gates[name] as CellGate
                // Like the gate's measurements, on every cell of the image
                scanClasses()
                def ctx = wholeContext()
                def blocks = gateBlocks(ctx, g)
                if (!blocks.isEmpty()) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), blocks.join('\n\n'))
                    return
                }
                def inside = new HashSet<PathObject>(membersIn(ctx, g).members as List<PathObject>)
                // Cells that left the gate lose the name
                def changed = syncGateClasses(name, inside)
                g.inClasses = true
                saveGates()
                if (!changed.isEmpty())
                    hierarchy.fireObjectClassificationsChangedEvent(hierarchy, new ArrayList<PathObject>(changed))
                refreshActive()
                requestGateCheck()
                Dialogs.showInfoNotification(tr(PANEL_TITLE),
                        tr('Added \'%s\' to the classification of %s cells. Other tools can now use \'%s+\'. Press Ctrl+S to keep it.', name, inside.size(), name))
            })

            btnRemoveClass.setOnAction({ e ->
                def name = state.active as String
                if (name == null) return
                def changed = stripFromClasses(name)
                (state.gates[name] as CellGate).inClasses = false
                saveGates()
                if (!changed.isEmpty())
                    hierarchy.fireObjectClassificationsChangedEvent(hierarchy, changed)
                refreshActive()
                requestGateCheck()
                labelStatus.setText(tr('Removed \'%s\' from the classification of %s cells.', name, changed.size()))
            })

            btnExport.setOnAction({ e ->
                def g = activeGate()
                if (g == null) return
                def m = membersOf(g)
                def d = m.data
                boolean[] mask = m.mask
                def chooser = new FileChooser()
                chooser.setTitle(tr('Export gated cells'))
                def safe = (g.name ?: 'gate').replaceAll(/[^A-Za-z0-9_.\-]+/, '_')
                chooser.setInitialFileName("${imageName}_${safe}_cells.csv")
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter('CSV', '*.csv'))
                def file = chooser.showSaveDialog(qupath.getStage())
                if (file == null) return
                String unit = calibrated ? 'um' : 'px'
                def sb = new StringBuilder()
                sb.append(['image', 'cell_id', "centroid_x_${unit}", "centroid_y_${unit}", 'classification', g.xMeas, g.yMeas]
                        .collect { escCsv(it as String) }.join(',')).append('\n')
                int rows = 0
                for (int i = 0; i < mask.length; i++) {
                    if (!mask[i]) continue
                    PathObject c = d.objs[i]
                    def roi = c.getROI()
                    sb.append(escCsv(imageName)).append(',')
                            .append(c.getID().toString()).append(',')
                            .append(String.format(Locale.ROOT, '%.4f', roi.getCentroidX() * pxUm)).append(',')
                            .append(String.format(Locale.ROOT, '%.4f', roi.getCentroidY() * pxUm)).append(',')
                            .append(escCsv(c.getPathClass()?.toString())).append(',')
                            .append(String.format(Locale.ROOT, '%.6f', d.rx[i] as double)).append(',')
                            .append(String.format(Locale.ROOT, '%.6f', d.ry[i] as double)).append('\n')
                    rows++
                }
                file.setText(sb.toString(), 'UTF-8')
                Dialogs.showInfoNotification(tr(PANEL_TITLE), tr('Saved %s cells to %s', rows, file.getName()))
            })

            // ---- layout -----------------------------------------------------------

            def toolBox = new HBox(6, tbLasso, tbRect, btnClear)
            // The table's heading sits right above it, with nothing in between: the
            // QuPath MCP names a control after the label just before it, so the table
            // can be addressed as control="Composition". Its two switches go below.
            def labelComposition = new Label(tr('Composition'))
            def compositionBar = new HBox(12, cbAllClasses, cbHighlight)
            compositionBar.setAlignment(Pos.CENTER_LEFT)
            def side = new VBox(8,
                    new Label(tr('Gate')), comboGate, toolBox, labelGate, labelGateNote,
                    labelComposition, table, compositionBar, labelShown, tableHint,
                    btnSave, btnDelete,
                    new Separator(), btnAddClass, btnRemoveClass,
                    new Separator(), btnExport)
            side.setPrefWidth(390)
            side.setMinWidth(330)
            VBox.setVgrow(table, Priority.ALWAYS)

            def hint = new Label(tr('Left-drag: draw a gate · Scroll: zoom · Right-drag: pan'))
            hint.setStyle('-fx-text-fill: #888;')
            def plotBox = new VBox(4, plotPane, hint)
            VBox.setVgrow(plotPane, Priority.ALWAYS)
            def statsBar = new HBox(10, labelStatsTitle, labelStatsBusy)
            statsBar.setAlignment(Pos.CENTER_LEFT)
            statsBar.setPadding(new Insets(4, 0, 0, 0))
            def statsBox = new VBox(4, statsBar, statsTable)
            VBox.setVgrow(statsTable, Priority.ALWAYS)
            statsBox.setMinHeight(80)
            // Plot above, statistics below, with a divider to drag
            def leftSplit = new SplitPane(plotBox, statsBox)
            leftSplit.setOrientation(Orientation.VERTICAL)
            leftSplit.setDividerPositions(0.74d)
            leftSplit.setStyle('-fx-background-color: transparent; -fx-padding: 0; -fx-box-border: transparent;')
            HBox.setHgrow(leftSplit, Priority.ALWAYS)
            def centre = new HBox(12, leftSplit, side)
            VBox.setVgrow(centre, Priority.ALWAYS)

            def root = new VBox(8, scopeBar, axisBar, umapHint, new Separator(), centre, labelStale, labelStatus)
            root.setPadding(new Insets(10))

            def stage = new Stage()
            stage.setTitle(tr(PANEL_TITLE))
            stage.initOwner(qupath.getStage())
            stage.setScene(new Scene(root, 1160, 820))
            stage.setOnHidden({ e ->
                // Any statistics or gate checks still running are no longer wanted
                statsGeneration.incrementAndGet()
                checkGeneration.incrementAndGet()
                hierarchy.getSelectionModel().removePathObjectSelectionListener(selectionListener)
                for (def v : qupath.getViewerManager().getAllViewers()) {
                    v.getCustomOverlayLayers().remove(overlay)
                    v.repaintEntireImage()
                }
            })
            if (present != null) present(stage, { false })
            else stage.show()

            // Scope from whatever annotations are selected now, else the whole image
            def annsNow = hierarchy.getSelectionModel().getSelectedObjects()
                    .findAll { it.isAnnotation() && it.getROI() != null && !it.getROI().isEmpty() }
            state.scopeAnns = annsNow as List
            state.scopeCells = computeScopeCells()
            describeScope()
            refreshGateCombo(null)
            rebuildPlot()
            refreshActive()
            requestRedraw()
            requestGateCheck()
        }
    }
}
