package qupath.ext.spatialtoolkit.panels.phenotype

/**
 * Phenotype Caller for QuPath
 *
 * Turns per-cell marker intensities into phenotype classifications, one
 * threshold per marker, with the histogram and the threshold visible while you
 * set them.
 *
 * Two decisions shape this tool:
 *
 * Each marker is gated independently and the classification is assembled from
 * whichever gates a cell passes. There is no list of allowed combinations to
 * order, so a CD8+PD1+ cell can never be silently absorbed by a "CD8+" entry
 * listed above it.
 *
 * The result is a QuPath composite class ("CD8: PD1"), not a flat name like
 * "CD8+/PD1+". Composite classes are what QuPath itself and the other tools in
 * this toolkit read, and QuPath derives the colour on its own.
 *
 * Otsu gives the starting threshold. It is shown on the histogram and can be
 * overridden, because an automatic threshold you cannot see is a threshold you
 * cannot check.
 *
 * Tested against QuPath 0.7.0.
 */

import javafx.application.Platform
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Scene
import javafx.scene.chart.AreaChart
import javafx.scene.chart.NumberAxis
import javafx.scene.chart.XYChart
import javafx.scene.control.Button
import javafx.scene.control.ButtonBar
import javafx.scene.control.ButtonType
import javafx.scene.control.CheckBox
import javafx.scene.control.ComboBox
import javafx.scene.control.Dialog
import javafx.scene.control.Label
import javafx.scene.control.ScrollPane
import javafx.scene.control.Separator
import javafx.scene.control.TableColumn
import javafx.scene.control.TableView
import javafx.scene.control.TextField
import javafx.scene.control.cell.PropertyValueFactory
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.FileChooser
import javafx.stage.Stage
import javafx.stage.Window
import java.awt.BasicStroke
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import qupath.fx.dialogs.Dialogs
import qupath.lib.display.settings.DisplaySettingUtils
import qupath.lib.gui.viewer.OverlayOptions
import qupath.lib.gui.viewer.overlays.AbstractOverlay
import qupath.lib.images.ImageData
import qupath.lib.objects.PathObject
import qupath.lib.objects.classes.PathClass
import qupath.lib.objects.classes.PathClassTools
import qupath.lib.regions.ImageRegion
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
        'Phenotype caller': '表型判定',
        'Open an image before running this script.': '请先打开一张图像，再运行此脚本。',
        'No detections found. Run cell detection first.': '未找到检测对象。请先运行细胞检测。',
        'The cells carry no intensity measurements.\n\nCellpose and other segmentation tools produce outlines only. Add the\nintensities first — the Cellpose Bridge can do it with "Measure\nintensities after segmenting", or use Analyze -> Cell detection.': '这些细胞没有强度测量值。\n\nCellpose 等分割工具只生成轮廓。请先补上强度测量值：\n在 Cellpose 桥接 中勾选“分割后测量强度”（Measure intensities after segmenting），\n或使用 Analyze -> Cell detection。',
        'Nucleus': '细胞核',
        'Cytoplasm': '细胞质',
        'Membrane': '细胞膜',
        'Cell': '整个细胞',
        'Whole object (no compartments)': '整个对象（无区室）',
        'Log scale': '对数坐标',
        'Use': '使用',
        'Compartment': '区室',
        'Measurement': '测量值',
        'Threshold': '阈值',
        'Positive': '阳性',
        'Adjust image to threshold': '按阈值调整图像显示',
        'Outline positive cells': '勾勒阳性细胞',
        'Intensity': '强度',
        'Cell count': '细胞数',
        'Select a marker row to see its histogram.': '选中一行 marker 即可查看其直方图。',
        'Set': '设定',
        'No values found for %s': '%s 没有任何数值',
        'Intensity (log scale)': '强度（对数坐标）',
        'threshold = %.4f  (drag me)': '阈值 = %.4f（可拖动）',
        '%s   %s of %s cells have a value   min %.4f   median %.4f   p99 %.4f   max %.4f   positive %s (%s of all cells, %s of those with a value)': '%s   有测量值 %s / 共 %s 个细胞   最小 %.4f   中位数 %.4f   p99 %.4f   最大 %.4f   阳性 %s（占全部细胞 %s，占有测量值的 %s）',
        '%s  (%s cells with a value)': '%s（%s 个有测量值）',
        'Otsu could not find a split for this marker.': 'Otsu 无法为这个 marker 找到分割点。',
        'Enter a number for the threshold.': '阈值请输入一个数字。',
        '%s has no %s measurement.\n\nMeasure that compartment first — the Cellpose Bridge does it when\nthe cytoplasm expansion is greater than 0.': '%s 没有“%s”的测量值。\n\n请先测量该区室：Cellpose 桥接 在细胞质扩展\n大于 0 时会测量它。',
        '%s: compartment set to %s, threshold re-set by Otsu to %.4f.': '%s：区室改为%s，阈值已按 Otsu 重新计算为 %.4f。',
        'Otsu for all markers': '全部 marker 用 Otsu',
        'optional class for cells with no positive marker': '可选：没有任何阳性 marker 的细胞归入此分类',
        'Preview counts': '预览计数',
        'Set a threshold for at least one marker first.': '请先为至少一个 marker 设定阈值。',
        '(unclassified)': '（未分类）',
        'Would assign — ': '预计分配：',
        '   … and %s more': '   … 另有 %s 类',
        'Apply classifications': '应用分类',
        ' Thresholds auto-saved for Spatial Figures (%s).': '阈值已自动保存，供空间作图使用（%s）。',
        ' Open a project image so thresholds can be auto-saved for Spatial Figures.': '请打开项目中的图像，阈值才能自动保存供空间作图使用。',
        'Classified %s cells into %s classes.': '已将 %s 个细胞分为 %s 类。',
        '%s cells carry gate names in their classes (%s). Applying will remove them. The Phenotype viewer will offer to add them back when you press Update.':
                '有 %s 个细胞的分类里带着门的名称（%s）。应用分类会把这些名称去掉。之后在表型查看器里点“更新门测量值”时，可以选择加回去。',
        'Apply': '应用',
        'Cancel': '取消',
        'Save thresholds…': '保存阈值…',
        'Load thresholds…': '载入阈值…',
        'Apply to other images…': '套用到其他图像…',
        'Save the compartment, threshold and on/off of every marker to a CSV file (Spatial Figures reads it too).': '把每个 marker 的区室、阈值和是否勾选保存成 CSV 文件（空间作图也能读）。',
        'Fill the table from a thresholds CSV saved here or by Apply classifications. Classifications change only when you press Apply classifications.': '从这里保存的、或“应用分类”自动写出的阈值 CSV 填回表格。细胞分类要点“应用分类”才会改变。',
        'Classify other images of the project with these thresholds, as Apply classifications does here.': '用这组阈值给项目里的其他图像分类，效果和在这里点“应用分类”一样。',
        'Save thresholds': '保存阈值',
        'Load thresholds': '载入阈值',
        'Saved the thresholds of %s markers to %s.': '已把 %s 个 marker 的阈值保存到 %s。',
        'Could not save %s: %s': '无法保存 %s：%s',
        'Could not read %s: %s': '无法读取 %s：%s',
        '%s has no thresholds: it needs a header line with marker and threshold columns.': '%s 里没有阈值：第一行要有 marker 和 threshold 两列。',
        'Loaded thresholds for %s markers from %s.': '已载入 %s 个 marker 的阈值（%s）。',
        'Not on this image, skipped: %s.': '这张图上没有，已跳过：%s。',
        'Compartment not measured on this image, left unchanged: %s.': '这张图上没测这个区室，保持不变：%s。',
        'Not in the file, left unchanged: %s.': '文件里没有，保持不变：%s。',
        'Classifications change only when you press Apply classifications.': '细胞分类要点“应用分类”才会改变。',
        'Open a project to apply the thresholds to its other images.': '请先打开项目，才能把阈值套用到项目里的其他图像。',
        'The project has no other images.': '项目里没有其他图像。',
        'Apply these thresholds to other images': '把这组阈值套用到其他图像',
        'Tick the images to classify with these thresholds (%s markers in use). Each one is classified as Apply classifications does here, its thresholds are stored with it, and it is saved. Gate names added by the Phenotype viewer are removed from its classes.':
                '勾选要用这组阈值分类的图像（用到 %s 个 marker）。每张图都会像在这里点“应用分类”一样重新分类，阈值随图保存，并保存图像。表型查看器加进分类的门名会被去掉。',
        'Select all': '全选',
        '%s (this image: use Apply classifications)': '%s（当前图像：请用“应用分类”）',
        '%s (open in a viewer: close it first)': '%s（正在查看器中打开：请先关闭）',
        'Tick at least one image.': '请至少勾选一张图像。',
        'Applying to image %s of %s: %s…': '正在套用第 %s / %s 张：%s…',
        'Applied to %s of %s images.': '已套用到 %s / %s 张图像。',
        '%s: %s cells, %s classes': '%s：%s 个细胞，%s 类',
        '%s: skipped, no cells': '%s：已跳过，没有细胞',
        '%s: skipped, no measurement \'%s\'': '%s：已跳过，没有测量值“%s”',
        '%s: skipped, could not open or save (%s)': '%s：已跳过，无法打开或保存（%s）',
        'Threshold:': '阈值：',
        'Negative class:': '阴性分类：',
        'Keep other classes': '保留其他分类',
        'Keep class names that are not markers, such as Tumor or Stroma from a QuPath object classifier: a Tumor cell positive for CD8 becomes Tumor: CD8. Gate names the Phenotype viewer added are still removed. Untick to rebuild every class from the markers alone.':
                '保留不是 marker 名的分类，比如 QuPath 对象分类器分出的 Tumor 或 Stroma：CD8 阳性的 Tumor 细胞会变成 Tumor: CD8。表型查看器加进去的门名仍会去掉。取消勾选则完全按 marker 重新生成每个细胞的分类。',
        '%s cells   ·   %s markers detected from the image channels   ·   compartments available: %s': '%s 个细胞   ·   从图像通道识别出 %s 个 marker   ·   可用区室：%s',
        'Drag the threshold line on the chart. Outlines follow the cells in the current view while you drag; counts, the table and the rest of the slide update when you release. With the preview switches ticked, only DAPI and this marker are shown, everything below the threshold is blacked out, and passing cells are outlined.': '在图上拖动阈值线。拖动时轮廓只跟随当前视野中的细胞；松开鼠标后，计数、表格和整张切片的其余部分才会更新。勾选预览开关后，只显示 DAPI 和当前 marker，低于阈值的部分全部变黑，并勾勒出超过阈值的细胞。',
    ]
}


// ---------------------------------------------------------------------------
// Thresholding
// ---------------------------------------------------------------------------

class Gate {

    /**
     * Whether a cell with this value is positive: at or above the threshold, as
     * QuPath's own single measurement classifier has it. A cell without a value
     * is not. The test for it has to be explicit, because Groovy compares
     * doubles with compareTo, where NaN is greater than every number.
     *
     * The Phenotype viewer has the same function; keep the two alike.
     */
    static boolean isPositive(double value, double threshold) {
        return !Double.isNaN(value) && !Double.isNaN(threshold) && value >= threshold
    }

    /**
     * Otsu's threshold over a histogram of the values.
     *
     * Fluorescence intensities are heavily right-skewed: most cells sit in a
     * narrow noise peak near zero and the positives trail off over a long tail.
     * With linear bins spanning the full range, that noise peak collapses into
     * the first few bins and the threshold can only land on a coarse grid, so
     * this uses a generous bin count and optionally works on log1p values,
     * where the two populations are closer to symmetric.
     */
    static double otsu(List<Double> values, boolean logScale, int nBins) {
        if (values == null || values.isEmpty())
            return Double.NaN
        def vals = logScale ? values.collect { Math.log1p(Math.max(0d, it)) } : values
        double lo = vals.min(), hi = vals.max()
        if (!(hi > lo))
            return Double.NaN

        int[] hist = new int[nBins]
        double scale = (nBins - 1) / (hi - lo)
        for (double v : vals)
            hist[(int) Math.round((v - lo) * scale)]++

        long n = vals.size()
        double total = 0
        for (int i = 0; i < nBins; i++) total += (double) i * hist[i]

        double sumB = 0
        long wB = 0
        double best = -1
        int bestIdx = -1
        for (int i = 0; i < nBins; i++) {
            wB += hist[i]
            if (wB == 0) continue
            long wF = n - wB
            if (wF == 0) break
            sumB += (double) i * hist[i]
            double mB = sumB / wB
            double mF = (total - sumB) / wF
            double between = (double) wB * (double) wF * (mB - mF) * (mB - mF)
            if (between > best) {
                best = between
                bestIdx = i
            }
        }
        if (bestIdx < 0)
            return Double.NaN
        // The lowest bin holds the background alone when most cells share one
        // value, often 0. Its centre is the minimum, which every cell reaches,
        // so use its upper edge instead.
        double t = lo + (bestIdx == 0 ? 0.5d : bestIdx) / scale
        return logScale ? Math.expm1(t) : t
    }

    /**
     * Histogram as [binCentre, count] pairs, ready to plot.
     *
     * On log scale the bin centres are returned as log1p values, i.e. in axis
     * space rather than intensity space. Converting them back to intensity and
     * plotting on a linear axis crushes the region that matters: for the CD8
     * channel of a real image, 87% of cells sit in the leftmost 1.4% of the
     * axis and a sensible threshold lands at 8.9%. In log space the same
     * threshold sits at 30% and that dense region spans 6.7%, which is what
     * makes the threshold line draggable at all.
     *
     * Use {@link #toAxis} and {@link #fromAxis} to move between the two spaces.
     */
    static List<double[]> histogram(List<Double> values, boolean logScale, int nBins) {
        if (values == null || values.isEmpty())
            return []
        def vals = logScale ? values.collect { Math.log1p(Math.max(0d, it)) } : values
        double lo = vals.min(), hi = vals.max()
        if (!(hi > lo))
            return []
        int[] hist = new int[nBins]
        double scale = (nBins - 1) / (hi - lo)
        for (double v : vals)
            hist[(int) Math.round((v - lo) * scale)]++
        def out = []
        for (int i = 0; i < nBins; i++)
            out.add([lo + i / scale, (double) hist[i]] as double[])
        return out
    }

    /** Intensity -> axis coordinate. */
    static double toAxis(double intensity, boolean logScale) {
        return logScale ? Math.log1p(Math.max(0d, intensity)) : intensity
    }

    /** Axis coordinate -> intensity. */
    static double fromAxis(double axisValue, boolean logScale) {
        return logScale ? Math.expm1(axisValue) : axisValue
    }
}

class GateOverlay extends AbstractOverlay {

    List<PathObject> passing = []
    java.awt.Color color = new java.awt.Color(255, 230, 0)
    double lineWidth = 1.5

    GateOverlay(OverlayOptions options) {
        super(options)
        setOpacity(1.0)
    }

    @Override
    void paintOverlay(Graphics2D g, ImageRegion region, double downsample,
                      ImageData<BufferedImage> imageData, boolean paintCompletely) {
        def cells = passing
        if (cells.isEmpty())
            return
        // Constant on-screen thickness regardless of zoom
        double stroke = Math.max(lineWidth * downsample, downsample * 0.5)
        double pad = stroke * 2
        double x0 = Double.NEGATIVE_INFINITY, y0 = Double.NEGATIVE_INFINITY
        double x1 = Double.POSITIVE_INFINITY, y1 = Double.POSITIVE_INFINITY
        if (region != null) {
            x0 = region.getX() - pad; y0 = region.getY() - pad
            x1 = region.getX() + region.getWidth() + pad
            y1 = region.getY() + region.getHeight() + pad
        }
        Graphics2D g2d = (Graphics2D) g.create()
        try {
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            setAlphaComposite(g2d)
            g2d.setColor(color)
            g2d.setStroke(new BasicStroke((float) stroke))
            for (PathObject cell : cells) {
                def roi = cell.getROI()
                if (roi == null) continue
                // Cull off-screen cells; a slide can hold tens of thousands
                if (roi.getBoundsX() > x1 || roi.getBoundsX() + roi.getBoundsWidth() < x0) continue
                if (roi.getBoundsY() > y1 || roi.getBoundsY() + roi.getBoundsHeight() < y0) continue
                def shape = roi.getShape()
                if (shape != null)
                    g2d.draw(shape)
            }
        } finally {
            g2d.dispose()
        }
    }
}

class MarkerRow {
    private final javafx.beans.property.SimpleBooleanProperty use = new javafx.beans.property.SimpleBooleanProperty(true)
    private final javafx.beans.property.SimpleStringProperty marker = new javafx.beans.property.SimpleStringProperty()
    // The full channel name, kept because the short marker name cannot be
    // mapped back to it reliably and switching compartment has to look up
    // another measurement for the same channel.
    private final javafx.beans.property.SimpleStringProperty channel = new javafx.beans.property.SimpleStringProperty()
    private final javafx.beans.property.SimpleStringProperty compartment = new javafx.beans.property.SimpleStringProperty()
    private final javafx.beans.property.SimpleStringProperty measurement = new javafx.beans.property.SimpleStringProperty()
    private final javafx.beans.property.SimpleDoubleProperty threshold = new javafx.beans.property.SimpleDoubleProperty(Double.NaN)
    private final javafx.beans.property.SimpleIntegerProperty positive = new javafx.beans.property.SimpleIntegerProperty(0)
    private final javafx.beans.property.SimpleStringProperty percent = new javafx.beans.property.SimpleStringProperty('')

    MarkerRow(String m, String ch, String comp, String meas) {
        marker.set(m); channel.set(ch); compartment.set(comp); measurement.set(meas)
    }

    javafx.beans.property.SimpleBooleanProperty useProperty() { use }
    javafx.beans.property.SimpleStringProperty markerProperty() { marker }
    javafx.beans.property.SimpleStringProperty channelProperty() { channel }
    javafx.beans.property.SimpleStringProperty compartmentProperty() { compartment }
    javafx.beans.property.SimpleStringProperty measurementProperty() { measurement }
    javafx.beans.property.SimpleDoubleProperty thresholdProperty() { threshold }
    javafx.beans.property.SimpleIntegerProperty positiveProperty() { positive }
    javafx.beans.property.SimpleStringProperty percentProperty() { percent }

    boolean getUse() { use.get() }
    String getMarker() { marker.get() }
    String getChannel() { channel.get() }
    String getCompartment() { compartment.get() }
    String getMeasurement() { measurement.get() }
    double getThreshold() { threshold.get() }
    int getPositive() { positive.get() }
    String getPercent() { percent.get() }
    void setThreshold(double v) { threshold.set(v) }
    void setPositive(int v) { positive.set(v) }
    void setPercent(String v) { percent.set(v) }
    void setMeasurement(String v) { measurement.set(v) }
    void setCompartment(String v) { compartment.set(v) }
}

class CompartmentCell extends javafx.scene.control.TableCell<MarkerRow, String> {
    private final javafx.scene.control.ComboBox<String> combo = new javafx.scene.control.ComboBox<String>()
    private final Closure choices
    private boolean updating = false

    CompartmentCell(javafx.util.StringConverter<String> converter, Closure choices) {
        this.choices = choices
        combo.setConverter(converter)
        combo.setMaxWidth(Double.MAX_VALUE)
        combo.valueProperty().addListener({ o, ov, nv ->
            if (updating || nv == null)
                return
            MarkerRow row = currentRow()
            if (row == null || nv == row.getCompartment())
                return
            getTableView().getSelectionModel().select(row)
            row.setCompartment((String) nv)
        } as javafx.beans.value.ChangeListener)
        setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY)
    }

    private MarkerRow currentRow() {
        def tv = getTableView()
        int i = getIndex()
        if (tv == null || i < 0 || i >= tv.getItems().size())
            return null
        return tv.getItems().get(i)
    }

    @Override
    protected void updateItem(String item, boolean empty) {
        super.updateItem(item, empty)
        MarkerRow row = currentRow()
        if (empty || item == null || row == null) {
            setGraphic(null)
            return
        }
        updating = true
        try {
            List<String> wanted = (List<String>) choices.call(row.getChannel())
            if (combo.getItems() != wanted)
                combo.getItems().setAll(wanted)
            combo.setValue(item)
        } finally {
            updating = false
        }
        setGraphic(combo)
    }
}


// ---------------------------------------------------------------------------
// Remembering settings for one image
//
// A threshold is a decision about this slide, not a preference: staining varies
// between batches, so carrying one slide's CD8 cut-off to the next would change
// the answer without showing that it had. These therefore live on the ImageData,
// which means they travel in the .qpdata alongside the objects they describe.
//
// Things that are genuinely about taste rather than about the slide -- dot
// colours, line widths, whether the log axis starts on -- belong in QuPath's
// user preferences instead, and should not come through here.
//
// A flat map of strings, delimited with control characters that cannot occur in
// a marker or measurement name. Deliberately not JSON: QuPath bundles
// groovy-core but not groovy-json.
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

class PhenotypeCallerPanel {

    private static final PANEL_TITLE = 'Phenotype caller'
    private static final THRESHOLDS_PREFS = java.util.prefs.Preferences.userRoot().node('qupath.ia4u.spatial')
    private static final THRESHOLDS_FILENAME = 'phenotype_thresholds.csv'
    private static final VIEWER_GATES_KEY = 'spatialtoolkit.viewer.gates.v1'
    private static final DISPLAY_FLOOR_FRACTION = 0.65d
    private static final CELL_COMPARTMENTS = ['Nucleus', 'Cytoplasm', 'Membrane', 'Cell']
    private static final WHOLE_OBJECT = 'Whole object (no compartments)'

    static void show(QuPathGUI gui, Closure present = null) {
        def tr = { String en, Object... args -> I18n.t(Zh.M, en, args) }

        /**
         * Outlines the cells that pass the current gate.
         *
         * Adjusting the channel display shows whether a threshold sits above the noise,
         * but not which cells it actually selects -- the threshold is on a cell mean
         * while the display is per pixel, so a cell whose mean sits on the threshold
         * has roughly half its pixels blacked out. Outlining the passing cells answers
         * the other half of the question.
         *
         * Classifications are deliberately not touched: nothing should alter the user's
         * data before they press Apply. While the threshold line is being dragged the
         * passing list is only the cells in the current view; the full slide is filled
         * in when the mouse is released.
         */

        /** One marker's gate: which measurement, what threshold, is it in use. */

        /**
         * The Compartment column: a drop-down that is always shown and takes effect
         * the moment a compartment is picked. ComboBoxTableCell only committed on a
         * click inside its pop-up or on Enter, so a choice made any other way looked
         * taken but was dropped, and the threshold never changed.
         */

        // ---------------------------------------------------------------------------
        // Discovering markers and measurements
        // ---------------------------------------------------------------------------

        /** Strip a channel suffix so "CD8 (Opal 540)" reads as "CD8". */
        def shortMarker = { String channel ->
            channel?.replaceAll(/\s*\(\s*Opal\s*\d+\s*\)\s*$/, '')?.trim()
        }

        /**
         * Which compartment a measurement belongs to, from its name.
         *
         * Read from the name rather than the objects because the name is what the gate
         * has to address, and because the same image can hold measurements made at
         * different times under different conventions. Three turn up:
         *
         *   "Nucleus: CD8 (Opal 540): Mean"   QuPath 0.6+, compartment first
         *   "CD8 (Opal 540): Nucleus: Mean"   the legacy order, still selectable
         *   "CD8 (Opal 540): Mean"            no compartment, i.e. the whole object
         */
        def compartmentOf = { String measurement ->
            if (measurement == null)
                return WHOLE_OBJECT
            String lower = measurement.toLowerCase()
            def hit = CELL_COMPARTMENTS.find { lower.startsWith(it.toLowerCase() + ':') }
            if (hit != null)
                return hit
            hit = CELL_COMPARTMENTS.find { lower.contains(': ' + it.toLowerCase() + ':') }
            return hit ?: WHOLE_OBJECT
        }

        /**
         * Whether a measurement belongs to a channel. The channel has to be one whole
         * ": "-separated part of the name, not a substring of it: otherwise
         * "Channel 1" also matches "Cell: Channel 10: Mean", and because that name
         * sorts first, Channel 1 would be gated on Channel 10's intensities.
         */
        def namesChannel = { String measurement, String channel ->
            if (!measurement || !channel)
                return false
            return measurement.split(': ').any { it == channel }
        }

        // ---------------------------------------------------------------------------
        // Entry checks
        // ---------------------------------------------------------------------------

        def qupath = gui
        def viewer = getCurrentViewer()
        if (viewer == null || viewer.getImageData() == null) {
            Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Open an image before running this script.'))
            return
        }
        def detections = viewer.getHierarchy().getDetectionObjects()
        if (detections.isEmpty()) {
            Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('No detections found. Run cell detection first.'))
            return
        }

        // The image this panel belongs to, captured once. Settings are written back to
        // it rather than to whatever the viewer happens to be showing later, so
        // switching images mid-session cannot file one slide's thresholds under another.
        def panelImageData = viewer.getImageData()

        // Channels of the image give the marker names
        def server = viewer.getImageData().getServer()
        def channels = (0..<server.nChannels()).collect { server.getChannel(it).getName() }

        // Collect every measurement name present, from a sample of cells
        def allMeasurements = new TreeSet<String>()
        int scanned = 0
        for (PathObject det : detections) {
            allMeasurements.addAll(det.getMeasurementList().getNames())
            if (++scanned >= 200) break
        }

        // A measurement counts as an intensity if it names one of the image channels.
        // Matching on a compartment prefix instead would miss cells that came from
        // segmentation rather than QuPath's own cell detection: those are plain
        // detections with no nucleus, and QuPath then names their measurements
        // "CD8 (Opal 540): Mean" with no "Cell:" in front.
        def intensityMeasurements = allMeasurements.findAll { m ->
            channels.any { ch -> ch && m.contains(ch) }
        }.toList().sort()

        if (intensityMeasurements.isEmpty()) {
            Dialogs.showErrorMessage(tr(PANEL_TITLE),
                    tr('The cells carry no intensity measurements.\n\nCellpose and other segmentation tools produce outlines only. Add the\nintensities first — the Cellpose Bridge can do it with "Measure\nintensities after segmenting", or use Analyze -> Cell detection.'))
            return
        }

        // Only compartments that are really present are offered. Listing all four
        // regardless would let a user gate on a cytoplasm that was never measured, and
        // every cell would come back negative with nothing to explain why.
        def compartmentsPresent = CELL_COMPARTMENTS.findAll { c ->
            intensityMeasurements.any { compartmentOf(it) == c }
        }
        if (intensityMeasurements.any { compartmentOf(it) == WHOLE_OBJECT })
            compartmentsPresent.add(WHOLE_OBJECT)

        // Prefer a real whole-cell compartment when the segmentation produced one
        // (InstanSeg, QuPath cell detection): 'Cell' is the sensible default there.
        // Whole object is only the fallback for outline-only detections that have no
        // compartments at all (Cellpose and the like), where it is the only thing
        // present anyway.
        def defaultCompartment = ['Cell', 'Nucleus', 'Cytoplasm', 'Membrane', WHOLE_OBJECT]
                .find { compartmentsPresent.contains(it) } ?: WHOLE_OBJECT

        // `save` is filled in once the controls it reads exist; everything that
        // changes a setting calls it through here rather than referring to a closure
        // declared further down, which would not be in scope yet.
        def state = [rows: [], values: [:], range: [:], savedDisplay: null, overlay: null,
                 save: null, restoring: false, thresholdSeries: null, histStats: null,
                 // negative class names used before on this image: never a class to keep
                 formerNegatives: new HashSet<String>()]

        // ---------------------------------------------------------------------------
        // UI
        // ---------------------------------------------------------------------------

        Platform.runLater {

            for (Window w : new ArrayList<Window>(Window.getWindows()))
                if (w instanceof Stage && (PANEL_TITLE == ((Stage) w).getTitle() || Zh.M[PANEL_TITLE] == ((Stage) w).getTitle()))
                    ((Stage) w).close()

            // Compartment names are compared, saved and written to CSV in English;
            // only what is shown is translated.
            def compConverter = [toString: { String s -> s == null ? '' : tr(s) }, fromString: { String s -> s }] as javafx.util.StringConverter<String>

            def cbLog = new CheckBox(tr('Log scale'))
            cbLog.setSelected(true)
            def cbLog2 = cbLog

            def table = new TableView<MarkerRow>()
            table.setEditable(true)
            table.setPrefHeight(240)

            def colUse = new TableColumn<MarkerRow, Boolean>(tr('Use'))
            colUse.setCellValueFactory({ c -> c.getValue().useProperty() })
            colUse.setCellFactory(javafx.scene.control.cell.CheckBoxTableCell.forTableColumn(colUse))
            colUse.setEditable(true)
            colUse.setPrefWidth(45)

            def colMarker = new TableColumn<MarkerRow, String>('Marker')
            colMarker.setCellValueFactory({ c -> c.getValue().markerProperty() })
            colMarker.setPrefWidth(110)

            // Editable per marker rather than one setting for the whole panel: which
            // compartment a marker lives in is a property of the marker, so a panel
            // mixing nuclear FoxP3 with membranous CD8 needs both at once.
            // Each row lists only the compartments its channel was measured in; the
            // closure is filled in below, once measurementFor exists.
            def compChoices = [forChannel: null]
            def colComp = new TableColumn<MarkerRow, String>(tr('Compartment'))
            colComp.setCellValueFactory({ c -> c.getValue().compartmentProperty() })
            colComp.setCellFactory({ col -> new CompartmentCell(compConverter, { String ch -> compChoices.forChannel(ch) }) })
            colComp.setPrefWidth(120)

            def colMeas = new TableColumn<MarkerRow, String>(tr('Measurement'))
            colMeas.setCellValueFactory({ c -> c.getValue().measurementProperty() })
            colMeas.setPrefWidth(260)

            def colThr = new TableColumn<MarkerRow, Number>(tr('Threshold'))
            colThr.setCellValueFactory({ c -> c.getValue().thresholdProperty() })
            colThr.setPrefWidth(100)

            def colPos = new TableColumn<MarkerRow, Number>(tr('Positive'))
            colPos.setCellValueFactory({ c -> c.getValue().positiveProperty() })
            colPos.setPrefWidth(80)

            def colPct = new TableColumn<MarkerRow, String>('%')
            colPct.setCellValueFactory({ c -> c.getValue().percentProperty() })
            colPct.setPrefWidth(70)

            table.getColumns().addAll(colUse, colMarker, colComp, colMeas, colThr, colPos, colPct)

            /**
             * The mean measurement for one channel in one compartment, or null.
             *
             * A mean is what a gate wants: the threshold is compared against a single
             * number per cell, and a max or a standard deviation makes a poor gate.
             */
            def measurementFor = { String channel, String compartment ->
                def hits = intensityMeasurements.findAll {
                    namesChannel(it, channel) && compartmentOf(it) == compartment
                }
                if (hits.isEmpty())
                    return null
                def meanOnly = hits.findAll { it ==~ /(?i).*[:\s]mean\s*$/ }
                if (meanOnly.isEmpty())
                    meanOnly = hits.findAll { it.toLowerCase().contains('mean') }
                return meanOnly ? meanOnly[0] : hits[0]
            }

            /** The compartments in which a given channel was actually measured. */
            def compartmentsForChannel = { String channel ->
                return compartmentsPresent.findAll { measurementFor(channel, it) != null }
            }
            def choicesCache = [:]
            compChoices.forChannel = { String channel ->
                if (!choicesCache.containsKey(channel))
                    choicesCache[channel] = compartmentsForChannel(channel)
                return choicesCache[channel]
            }

            def rows = javafx.collections.FXCollections.observableArrayList()
            channels.each { ch ->
                def name = shortMarker(ch)
                // DAPI and autofluorescence are not phenotype markers
                if (name ==~ /(?i)(dapi|autofluorescence|af)/)
                    return
                def available = compartmentsForChannel(ch)
                if (available.isEmpty())
                    return
                // Fall back to a compartment this channel really has, so a channel
                // measured differently from the rest still gets a usable row
                def comp = available.contains(defaultCompartment) ? defaultCompartment : available[0]
                def row = new MarkerRow(name, ch, comp, measurementFor(ch, comp))
                row.useProperty().addListener({ o, was, now -> state.save?.call() })
                rows.add(row)
            }
            table.setItems(rows)
            state.rows = rows


            // Cache the values once per measurement, they do not change while the panel is open
            def valuesFor = { String meas ->
                if (state.values.containsKey(meas))
                    return state.values[meas]
                def list = new ArrayList<Double>(detections.size())
                double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY
                for (PathObject det : detections) {
                    double v = det.getMeasurementList().getOrDefault(meas, Double.NaN)
                    if (!Double.isNaN(v)) {
                        list.add(v)
                        if (v < lo) lo = v
                        if (v > hi) hi = v
                    }
                }
                state.values[meas] = list
                state.range[meas] = [
                        lo == Double.POSITIVE_INFINITY ? 0d : lo,
                        hi == Double.NEGATIVE_INFINITY ? 0d : hi
                ]
                return list
            }

            def rangeFor = { String meas ->
                if (!state.range.containsKey(meas))
                    valuesFor(meas)
                return (List) state.range[meas]
            }

            // ---- linking the threshold to the image ------------------------------
            // Deciding whether a threshold is sensible is much easier on the image than
            // on the histogram: light up DAPI and the marker, push the display minimum
            // up to the threshold, and anything below it goes black.
            // Two independent things, so two switches. Adjusting the channel display
            // and outlining the passing cells answer different questions and the user
            // may want either without the other -- and QuPath's own "Show detections"
            // does not reach a custom overlay, so the outlines need their own toggle.
            def cbAdjustDisplay = new CheckBox(tr('Adjust image to threshold'))
            cbAdjustDisplay.setSelected(true)
            def cbOutline = new CheckBox(tr('Outline positive cells'))
            cbOutline.setSelected(true)

            def gateOverlay = new GateOverlay(viewer.getOverlayOptions())
            state.overlay = gateOverlay

            // Remove a layer left by a previous run, so repeats do not stack
            viewer.getCustomOverlayLayers().removeIf(
                    { o -> 'GateOverlay' == o.getClass().getSimpleName() } as java.util.function.Predicate)
            viewer.getCustomOverlayLayers().add(gateOverlay)

            /**
             * The display entry for a channel index.
             *
             * Matching on the display name does not work: ImageDisplay appends a
             * channel marker, so a channel the server calls "PDL1 (Opal 520)" is shown
             * as "PDL1 (Opal 520) (C1)" and a string comparison never matches. The
             * channel index is unambiguous, with the original name as a fallback for
             * display types that do not carry one.
             */
            def channelFor = { display, int index, String channelName ->
                def available = display?.availableChannels()
                if (available == null)
                    return null
                def byIndex = available.find { ch ->
                    try {
                        return ch.hasProperty('channel') || ch.metaClass.respondsTo(ch, 'getChannel') ?
                                ch.getChannel() == index : false
                    } catch (Exception ignored) {
                        return false
                    }
                }
                if (byIndex != null)
                    return byIndex
                return available.find { ch ->
                    try {
                        if (ch.metaClass.respondsTo(ch, 'getOriginalChannelName'))
                            return ch.getOriginalChannelName() == channelName
                    } catch (Exception ignored) {
                    }
                    // last resort: the display name starts with the server's name
                    return ch.getName() == channelName || ch.getName()?.startsWith(channelName + ' ')
                }
            }

            /** Snapshot the user's display once, before anything is changed. */
            def rememberDisplay = {
                if (state.savedDisplay != null)
                    return
                def display = getCurrentViewer()?.getImageDisplay()
                if (display != null)
                    state.savedDisplay = DisplaySettingUtils.displayToSettings(display, 'phenotype-caller-backup')
            }

            /** Put the display back exactly as it was. */
            def restoreDisplay = {
                def display = getCurrentViewer()?.getImageDisplay()
                if (display != null && state.savedDisplay != null)
                    DisplaySettingUtils.applySettingsToDisplay(display, state.savedDisplay)
                state.savedDisplay = null
                getCurrentViewer()?.repaintEntireImage()
            }

            // A repaint is expensive, so while one is pending further drags are folded
            // into it rather than queued behind it.
            def repaintPending = [value: false]
            def requestRepaint = {
                if (repaintPending.value)
                    return
                repaintPending.value = true
                Platform.runLater {
                    repaintPending.value = false
                    getCurrentViewer()?.repaintEntireImage()
                }
            }

            /**
             * Detections overlapping the current viewer, via the hierarchy's spatial
             * index. Falls back to a bounding-box walk of the captured list if the
             * 0.6+ region query is not there.
             */
            def detectionsInView = { v ->
                if (v == null)
                    return []
                def shape
                try {
                    shape = v.getDisplayedRegionShape()
                } catch (Throwable ignored) {
                    shape = null
                }
                if (shape == null)
                    return []
                def b = shape.getBounds()
                int z = 0, tt = 0
                try {
                    z = v.getZPosition()
                    tt = v.getTPosition()
                } catch (Throwable ignored) {
                }
                def region = ImageRegion.createInstance(
                        (int) b.x, (int) b.y,
                        Math.max(1, (int) b.width), Math.max(1, (int) b.height),
                        z, tt)
                def hierarchy = v.getHierarchy()
                if (hierarchy != null) {
                    try {
                        return hierarchy.getAllDetectionsForRegion(region)
                    } catch (MissingMethodException ignored) {
                        try {
                            return hierarchy.getObjectsForRegion(
                                    qupath.lib.objects.PathDetectionObject.class, region, true)
                        } catch (Throwable ignored2) {
                        }
                    }
                }
                double x0 = b.x, y0 = b.y, x1 = b.x + b.width, y1 = b.y + b.height
                def out = new ArrayList<PathObject>()
                for (PathObject cell : detections) {
                    def roi = cell.getROI()
                    if (roi == null) continue
                    if (roi.getBoundsX() > x1 || roi.getBoundsX() + roi.getBoundsWidth() < x0) continue
                    if (roi.getBoundsY() > y1 || roi.getBoundsY() + roi.getBoundsHeight() < y0) continue
                    out.add(cell)
                }
                return out
            }

            def collectPassing = { Collection cells, String meas, double t ->
                def out = new ArrayList<PathObject>()
                if (cells == null || Double.isNaN(t))
                    return out
                for (PathObject cell : cells) {
                    if (cell == null || !cell.isDetection())
                        continue
                    double v2 = cell.getMeasurementList().getOrDefault(meas, Double.NaN)
                    if (Gate.isPositive(v2, t))
                        out.add(cell)
                }
                return out
            }

            def applyDisplay = { MarkerRow row ->
                if (row == null || !cbAdjustDisplay.isSelected())
                    return
                def display = getCurrentViewer()?.getImageDisplay()
                if (display == null)
                    return
                rememberDisplay()
                double t = row.getThreshold()
                int markerIdx = channels.findIndexOf { shortMarker(it) == row.getMarker() }
                int dapiIdx = channels.findIndexOf { it ==~ /(?i).*dapi.*/ }
                def markerInfo = markerIdx < 0 ? null : channelFor(display, markerIdx, channels[markerIdx])
                def dapiInfo = dapiIdx < 0 ? null : channelFor(display, dapiIdx, channels[dapiIdx])
                display.availableChannels().each { ch ->
                    display.setChannelSelected(ch, ch.is(markerInfo) || ch.is(dapiInfo))
                }
                if (markerInfo != null && !Double.isNaN(t)) {
                    // Floor a little below the threshold, so the margin just under
                    // the line stays visible and the cut can be judged. The outlines
                    // still mark cells at or above the full threshold, so a well-placed
                    // threshold shows outlined cells clearly brighter than the dim,
                    // un-outlined signal left showing beneath them.
                    float lo = (float) (t * DISPLAY_FLOOR_FRACTION)
                    float hi = markerInfo.getMaxDisplay()
                    if (!(hi > lo))
                        hi = (float) (lo + Math.max(Math.abs(lo) * 0.01d, 1e-3d))
                    display.setMinMaxDisplay(markerInfo, lo, hi)
                }
            }

            def applyOutlines = { MarkerRow row, boolean viewportOnly ->
                if (row == null || !cbOutline.isSelected() || Double.isNaN(row.getThreshold())) {
                    gateOverlay.passing = []
                    return
                }
                def cells = viewportOnly ? detectionsInView(getCurrentViewer()) : detections
                gateOverlay.passing = collectPassing(cells, row.getMeasurement(), row.getThreshold())
            }

            /** Full-slide preview: display + every passing cell. Used on release / Set / Apply path. */
            def applyPreview = { MarkerRow row ->
                if (row == null)
                    return
                applyDisplay(row)
                applyOutlines(row, false)
                requestRepaint()
            }

            /** Drag preview: display + cells in the current view only. Does not write PathClass. */
            def applyLivePreview = { MarkerRow row ->
                if (row == null)
                    return
                applyDisplay(row)
                applyOutlines(row, true)
                requestRepaint()
            }

            cbAdjustDisplay.selectedProperty().addListener({ o, ov, nv ->
                if (nv)
                    applyPreview(table.getSelectionModel().getSelectedItem())
                else
                    restoreDisplay()          // put the user's channels back
            })

            cbOutline.selectedProperty().addListener({ o, ov, nv ->
                if (nv)
                    applyPreview(table.getSelectionModel().getSelectedItem())
                else {
                    gateOverlay.passing = []  // drop the outlines, leave the display alone
                    requestRepaint()
                }
            })

            // ---- chart ----------------------------------------------------------
            def xAxis = new NumberAxis()
            xAxis.setLabel(tr('Intensity'))
            def yAxis = new NumberAxis()
            yAxis.setLabel(tr('Cell count'))
            def chart = new AreaChart<Number, Number>(xAxis, yAxis)
            chart.setCreateSymbols(false)
            chart.setAnimated(false)
            chart.setLegendVisible(true)
            chart.setPrefHeight(300)

            def labelStatus = new Label(tr('Select a marker row to see its histogram.'))
            labelStatus.setWrapText(true)

            def fieldThreshold = new TextField()
            fieldThreshold.setPrefWidth(110)
            def btnOtsu = new Button('Otsu')
            def btnApplyThr = new Button(tr('Set'))

            def countPositive = { MarkerRow row ->
                def vals = valuesFor(row.getMeasurement())
                double t = row.getThreshold()
                if (Double.isNaN(t))
                    return 0
                return vals.count { Gate.isPositive(it as double, t) }
            }

            def refreshRow = { MarkerRow row ->
                int pos = countPositive(row)
                row.setPositive(pos)
                row.setPercent(String.format('%.1f%%', 100.0 * pos / Math.max(detections.size(), 1)))
                table.refresh()
                state.save?.call()
            }

            // Cells without a value, such as one with no nucleus for a nuclear marker, are
            // never positive but do count in the table's %, so both shares are given.
            def writeStatus = { MarkerRow row ->
                def s = state.histStats
                if (row == null || s == null)
                    return
                labelStatus.setText(tr(
                        '%s   %s of %s cells have a value   min %.4f   median %.4f   p99 %.4f   max %.4f   positive %s (%s of all cells, %s of those with a value)',
                        row.getMarker(), s.n, detections.size(), s.min, s.median, s.p99, s.max,
                        row.getPositive(), row.getPercent(),
                        String.format('%.1f%%', 100.0 * row.getPositive() / Math.max(s.n as int, 1))))
            }

            def drawChart = { MarkerRow row ->
                chart.getData().clear()
                state.thresholdSeries = null
                if (row == null)
                    return
                def vals = valuesFor(row.getMeasurement())
                if (vals.isEmpty()) {
                    labelStatus.setText(tr('No values found for %s', row.getMeasurement()))
                    return
                }
                boolean log = cbLog2.isSelected()
                def hist = Gate.histogram(vals, log, 128)
                def s = new XYChart.Series<Number, Number>()
                s.setName(tr('%s  (%s cells with a value)', row.getMarker(), vals.size()))
                hist.each { h -> s.getData().add(new XYChart.Data<Number, Number>((Number) h[0], (Number) h[1])) }
                chart.getData().add(s)
                xAxis.setLabel(log ? tr('Intensity (log scale)') : tr('Intensity'))

                double t = row.getThreshold()
                if (!Double.isNaN(t)) {
                    double maxCount = hist.collect { it[1] }.max() ?: 1d
                    // Bin centres are in axis space, so the line has to be too
                    double tAxis = Gate.toAxis(t, log)
                    def line = new XYChart.Series<Number, Number>()
                    line.setName(tr('threshold = %.4f  (drag me)', t))
                    line.getData().add(new XYChart.Data<Number, Number>((Number) tAxis, (Number) 0d))
                    line.getData().add(new XYChart.Data<Number, Number>((Number) tAxis, (Number) maxCount))
                    chart.getData().add(line)
                    state.thresholdSeries = line
                }
                def sorted = vals.sort(false)
                state.histStats = [
                        n     : vals.size(),
                        min   : sorted[0],
                        median: sorted[(int) (sorted.size() / 2)],
                        p99   : sorted[(int) Math.min(sorted.size() - 1, sorted.size() * 0.99)],
                        max   : sorted[-1]
                ]
                writeStatus(row)
            }

            def moveThresholdLine = { double t ->
                def series = state.thresholdSeries
                if (series == null || series.getData().size() < 2)
                    return
                double tAxis = Gate.toAxis(t, cbLog2.isSelected())
                series.getData().get(0).setXValue(tAxis)
                series.getData().get(1).setXValue(tAxis)
                series.setName(tr('threshold = %.4f  (drag me)', t))
            }

            def selected = { table.getSelectionModel().getSelectedItem() }

            table.getSelectionModel().selectedItemProperty().addListener({ o, ov, nv ->
                if (nv != null) {
                    fieldThreshold.setText(Double.isNaN(nv.getThreshold()) ? '' : String.format('%.4f', nv.getThreshold()))
                    drawChart(nv)
                    applyPreview(nv)
                }
            })

            // ---- dragging the threshold line ------------------------------------
            // The line is the fastest way to explore a threshold, so it is draggable;
            // the grab only starts near it, otherwise a stray click in the plot would
            // jump the threshold somewhere arbitrary.
            //
            // While the mouse is down, only the histogram line, the channel display
            // and the cells in the current view are updated. Counts, the table, saved
            // settings and the full-slide outline wait until release. Apply is still
            // the only path that writes PathClass.
            def dragging = [value: false, moved: false]

            def axisValueAt = { double sceneX, double sceneY ->
                def local = xAxis.sceneToLocal(sceneX, sceneY)
                return ((Number) xAxis.getValueForDisplay(local.getX())).doubleValue()
            }

            def setThresholdFromAxis = { MarkerRow row, double axisValue ->
                double t = Gate.fromAxis(axisValue, cbLog2.isSelected())
                def lohi = rangeFor(row.getMeasurement())
                t = Math.max((double) lohi[0], Math.min((double) lohi[1], t))
                row.setThreshold(t)
                fieldThreshold.setText(String.format('%.4f', t))
                moveThresholdLine(t)
                applyLivePreview(row)
            }

            def commitThreshold = { MarkerRow row ->
                if (row == null)
                    return
                refreshRow(row)
                writeStatus(row)
                applyPreview(row)
            }

            def finishDrag = {
                boolean finish = dragging.value && dragging.moved
                dragging.value = false
                dragging.moved = false
                def sc = chart.getScene()
                if (sc != null && dragging.releaseHandler != null)
                    sc.removeEventFilter(javafx.scene.input.MouseEvent.MOUSE_RELEASED, dragging.releaseHandler)
                if (finish)
                    commitThreshold(table.getSelectionModel().getSelectedItem())
            }
            dragging.releaseHandler = { javafx.scene.input.MouseEvent e -> finishDrag() } as javafx.event.EventHandler

            chart.setOnMousePressed({ e ->
                def row = table.getSelectionModel().getSelectedItem()
                dragging.moved = false
                if (row == null || Double.isNaN(row.getThreshold())) {
                    dragging.value = false
                    return
                }
                double lineX = xAxis.getDisplayPosition(Gate.toAxis(row.getThreshold(), cbLog2.isSelected()))
                double mouseX = xAxis.sceneToLocal(e.getSceneX(), e.getSceneY()).getX()
                dragging.value = Math.abs(mouseX - lineX) <= 8
                if (dragging.value) {
                    def sc = chart.getScene()
                    if (sc != null) {
                        sc.removeEventFilter(javafx.scene.input.MouseEvent.MOUSE_RELEASED, dragging.releaseHandler)
                        sc.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_RELEASED, dragging.releaseHandler)
                    }
                }
            })

            chart.setOnMouseDragged({ e ->
                if (!dragging.value)
                    return
                def row = table.getSelectionModel().getSelectedItem()
                if (row == null)
                    return
                dragging.moved = true
                setThresholdFromAxis(row, axisValueAt(e.getSceneX(), e.getSceneY()))
            })

            chart.setOnMouseReleased({ e -> finishDrag() })

            btnOtsu.setOnAction({ e ->
                def row = selected()
                if (row == null) return
                double t = Gate.otsu(valuesFor(row.getMeasurement()), cbLog2.isSelected(), 512)
                if (Double.isNaN(t)) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Otsu could not find a split for this marker.'))
                    return
                }
                row.setThreshold(t)
                fieldThreshold.setText(String.format('%.4f', t))
                refreshRow(row)
                drawChart(row)
                applyPreview(row)
            })

            btnApplyThr.setOnAction({ e ->
                def row = selected()
                if (row == null) return
                try {
                    double t = Double.parseDouble(fieldThreshold.getText().trim())
                    row.setThreshold(t)
                    refreshRow(row)
                    drawChart(row)
                    applyPreview(row)
                } catch (NumberFormatException ignored) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Enter a number for the threshold.'))
                }
            })

            // ---- switching compartment ------------------------------------------
            // A threshold set on one compartment means nothing on another: for the same
            // marker, nuclear and membrane means differ by far more than the gap
            // between positive and negative, so carrying the number across would
            // quietly reclassify everything. Otsu is re-derived instead, which puts the
            // gate somewhere defensible and leaves it visible on the histogram.
            def compartmentGuard = [busy: false]

            def applyCompartment = { MarkerRow row, String previous ->
                if (row == null || compartmentGuard.busy)
                    return
                def meas = measurementFor(row.getChannel(), row.getCompartment())
                if (meas == null) {
                    // Offered because some other channel has it, but not measured for
                    // this one; revert rather than leave the row pointing at nothing.
                    String wanted = row.getCompartment()
                    compartmentGuard.busy = true
                    try {
                        row.setCompartment(previous)
                    } finally {
                        compartmentGuard.busy = false
                    }
                    // The change arrives from the combo box's own edit-commit event,
                    // which has not finished with the cell yet. Refreshing the table
                    // rebuilds cells underneath it, and a modal dialog runs a nested
                    // event loop before it returns, so both wait until the commit is
                    // over.
                    Platform.runLater {
                        table.refresh()
                        Dialogs.showErrorMessage(tr(PANEL_TITLE),
                                tr('%s has no %s measurement.\n\nMeasure that compartment first — the Cellpose Bridge does it when\nthe cytoplasm expansion is greater than 0.', row.getMarker(), tr(wanted)))
                    }
                    return
                }
                row.setMeasurement(meas)
                double t = Gate.otsu(valuesFor(meas), cbLog2.isSelected(), 512)
                row.setThreshold(t)
                refreshRow(row)
                if (row.is(table.getSelectionModel().getSelectedItem())) {
                    fieldThreshold.setText(Double.isNaN(t) ? '' : String.format('%.4f', t))
                    drawChart(row)
                    applyPreview(row)
                    // Say so, so a change of compartment is never silent
                    if (!state.restoring)
                        labelStatus.setText(tr('%s: compartment set to %s, threshold re-set by Otsu to %.4f.',
                                row.getMarker(), tr(row.getCompartment()), t) + '\n' + labelStatus.getText())
                }
                table.refresh()
            }

            rows.each { row ->
                row.compartmentProperty().addListener({ o, ov, nv -> applyCompartment(row, (String) ov) })
            }

            def btnOtsuAll = new Button(tr('Otsu for all markers'))
            btnOtsuAll.setOnAction({ e ->
                rows.each { row ->
                    double t = Gate.otsu(valuesFor(row.getMeasurement()), cbLog2.isSelected(), 512)
                    if (!Double.isNaN(t)) {
                        row.setThreshold(t)
                        refreshRow(row)
                    }
                }
                if (selected() != null) {
                    fieldThreshold.setText(String.format('%.4f', selected().getThreshold()))
                    drawChart(selected())
                    applyPreview(selected())
                }
            })

            cbLog2.selectedProperty().addListener({ o, ov, nv -> drawChart(selected()) })

            // ---- apply ----------------------------------------------------------

            def fieldNegative = new TextField('')
            fieldNegative.setPromptText(tr('optional class for cells with no positive marker'))
            fieldNegative.setPrefWidth(260)
            // Classes that are not markers, such as Tumor from a QuPath object
            // classifier, stay on the cells: a Tumor cell positive for CD8 becomes
            // "Tumor: CD8". Unticked, classes are rebuilt from the markers alone.
            def cbKeepOther = new CheckBox(tr('Keep other classes'))
            cbKeepOther.setSelected(true)
            cbKeepOther.setTooltip(new javafx.scene.control.Tooltip(tr('Keep class names that are not markers, such as Tumor or Stroma from a QuPath object classifier: a Tumor cell positive for CD8 becomes Tumor: CD8. Gate names the Phenotype viewer added are still removed. Untick to rebuild every class from the markers alone.')))

            // ---------------------------------------------------------------------
            // Restoring what was set last time on this image
            // ---------------------------------------------------------------------

            def settingsKey = 'spatialtoolkit.phenotype.v1'

            /** What is stored on an image for this panel: every row, the log scale, the negative class. */
            def settingsMap = {
                def out = [:]
                state.rows.each { r ->
                    def m = r.getMarker()
                    out["row.${m}.compartment".toString()] = r.getCompartment() ?: ''
                    out["row.${m}.use".toString()] = String.valueOf(r.getUse())
                    // NaN means "not set yet", which has to survive the round trip --
                    // writing it as 0 would restore a threshold nobody chose.
                    out["row.${m}.threshold".toString()] =
                            Double.isNaN(r.getThreshold()) ? '' : String.format('%.10g', r.getThreshold())
                }
                out['logScale'] = String.valueOf(cbLog2.isSelected())
                out['negativeClass'] = fieldNegative?.getText()?.trim() ?: ''
                out['keepOtherClasses'] = String.valueOf(cbKeepOther.isSelected())
                // Negative classes Apply has given: dropped, not kept, if the name changes
                out['negativesUsed'] = (state.formerNegatives as Set<String>).join('\u001D')
                return out
            }
            def saveSettings = {
                if (state.restoring)
                    return
                ImageSettings.save(panelImageData, settingsKey, settingsMap())
            }

            def restoreSettings = {
                def saved = ImageSettings.load(panelImageData, settingsKey)
                if (saved.isEmpty())
                    return false
                state.restoring = true
                try {
                    state.rows.each { r ->
                        def m = r.getMarker()
                        def comp = saved["row.${m}.compartment".toString()]
                        // A compartment the image no longer has would leave the row
                        // pointing at a measurement that does not exist.
                        if (comp && compartmentsForChannel(r.getChannel()).contains(comp)) {
                            r.setCompartment(comp)
                            r.setMeasurement(measurementFor(r.getChannel(), comp))
                        }
                        def use = saved["row.${m}.use".toString()]
                        if (use != null)
                            r.useProperty().set(Boolean.parseBoolean(use))
                        def t = saved["row.${m}.threshold".toString()]
                        if (t != null && !t.isEmpty()) {
                            try {
                                r.setThreshold(Double.parseDouble(t))
                            } catch (NumberFormatException ignored) {
                            }
                        }
                    }
                    def log = saved['logScale']
                    if (log != null)
                        cbLog2.setSelected(Boolean.parseBoolean(log))
                    def neg = saved['negativeClass']
                    if (neg != null) {
                        fieldNegative.setText(neg)
                        if (neg) state.formerNegatives.add(neg.toLowerCase())
                    }
                    def keep = saved['keepOtherClasses']
                    if (keep != null)
                        cbKeepOther.setSelected(Boolean.parseBoolean(keep))
                    (saved['negativesUsed'] ?: '').split('\u001D').each { if (it) state.formerNegatives.add(it.toLowerCase()) }
                } finally {
                    state.restoring = false
                }
                return true
            }

            state.save = saveSettings
            cbLog2.selectedProperty().addListener({ o, was, now -> state.save?.call() })
            fieldNegative.textProperty().addListener({ o, was, now -> state.save?.call() })
            cbKeepOther.selectedProperty().addListener({ o, was, now -> state.save?.call() })

            restoreSettings()
            // Count the positives for the thresholds just restored; the table would
            // otherwise show 0 until a row is touched, and a saved file would say so too
            rows.each { refreshRow(it) }

            def labelPreview = new Label('')
            labelPreview.setWrapText(true)

            /**
             * Names never kept from a cell's old class (lower case): every marker of
             * the table, the negative class now and before, and the given gate names.
             */
            def dropNames = { Collection gateNames, String negName, Collection formerNegs ->
                def out = new HashSet<String>()
                rows.each { out.add(it.getMarker().toLowerCase()) }
                gateNames.each { out.add((it as String).toLowerCase()) }
                formerNegs.each { if (it) out.add((it as String).toLowerCase()) }
                if (negName) out.add(negName.toLowerCase())
                return out
            }

            /**
             * A cell's new class: the names it keeps from its old class (when keep is
             * on), then the markers it is positive for, or the negative class when
             * there are none. memo: old class -> names kept, shared over the cells.
             */
            def classFor = { PathClass old, List positives, String negName, Set<String> drop, boolean keep, Map memo ->
                List kept = []
                if (keep && old != null) {
                    kept = memo.get(old) as List
                    if (kept == null) {
                        kept = PathClassTools.splitNames(old).findAll { !drop.contains(it.toLowerCase()) }
                        memo.put(old, kept)
                    }
                }
                def parts = kept + (positives.isEmpty() ? (negName ? [negName] : []) : positives)
                return parts.isEmpty() ? null : PathClass.fromCollection(parts)
            }

            def buildClasses = {
                def active = rows.findAll { it.getUse() && !Double.isNaN(it.getThreshold()) }
                if (active.isEmpty())
                    return null
                def counts = new TreeMap<String, Integer>()
                def assignment = new HashMap<PathObject, PathClass>()
                String negName = fieldNegative.getText()?.trim()
                boolean keep = cbKeepOther.isSelected()
                def drop = dropNames(ImageSettings.load(panelImageData, VIEWER_GATES_KEY).keySet(), negName,
                        state.formerNegatives as Set<String>)
                def memo = new HashMap<PathClass, List>()
                for (PathObject det : detections) {
                    def ml = det.getMeasurementList()
                    def positives = []
                    for (MarkerRow row : active) {
                        double v = ml.getOrDefault(row.getMeasurement(), Double.NaN)
                        if (Gate.isPositive(v, row.getThreshold()))
                            positives.add(row.getMarker())
                    }
                    PathClass pc = classFor(det.getPathClass(), positives, negName, drop, keep, memo)
                    assignment.put(det, pc)
                    def key = pc == null ? '(unclassified)' : pc.toString()
                    counts[key] = (counts[key] ?: 0) + 1
                }
                return [assignment: assignment, counts: counts]
            }

            def btnPreview = new Button(tr('Preview counts'))
            btnPreview.setOnAction({ e ->
                def r = buildClasses()
                if (r == null) {
                    labelPreview.setText(tr('Set a threshold for at least one marker first.'))
                    return
                }
                def lines = r.counts.sort { -it.value }.collect { k, v ->
                    String.format('%s: %d (%.1f%%)', k == '(unclassified)' ? tr('(unclassified)') : k, v, 100.0 * v / detections.size())
                }
                labelPreview.setText(tr('Would assign — ') + lines.take(14).join('   ') +
                        (lines.size() > 14 ? tr('   … and %s more', lines.size() - 14) : ''))
            })

            /**
             * The thresholds as CSV, one line per marker. Columns are read by name
             * (Spatial Figures, Load thresholds), so "use" could be added at the end.
             * positives: marker -> positive cells on the image the file describes.
             */
            def thresholdsCsv = { Map positives, int total ->
                def sb = new StringBuilder('marker,compartment,measurement,threshold,log_scale,positive,total,use\n')
                rows.each { row ->
                    sb.append('"').append(row.getMarker()).append('","')
                            .append(row.getCompartment()).append('","')
                            .append(row.getMeasurement()).append('",')
                            // Full precision: a file loaded back gives the same positives
                            .append(Double.isNaN(row.getThreshold()) ? '' : String.valueOf(row.getThreshold()))
                            .append(',').append(cbLog2.isSelected())
                            .append(',').append(positives[row.getMarker()] ?: 0)
                            .append(',').append(total)
                            .append(',').append(row.getUse()).append('\n')
                }
                return sb.toString()
            }
            def thresholdsCsvText = {
                thresholdsCsv(rows.collectEntries { [(it.getMarker()): it.getPositive()] }, detections.size())
            }
            /** Prefer the open image's project entry folder; fall back to the project directory. */
            def defaultThresholdsFile = {
                try {
                    def entry = getProjectEntry()
                    def entryPath = entry?.getEntryPath()
                    if (entryPath != null)
                        return entryPath.resolve(THRESHOLDS_FILENAME).toFile()
                } catch (Throwable ignored) { }
                try {
                    def project = getProject()
                    def projFile = project?.getPath()?.toFile()
                    if (projFile != null) {
                        def parent = projFile.isFile() ? projFile.getParentFile() : projFile
                        if (parent != null)
                            return new File(parent, THRESHOLDS_FILENAME)
                    }
                } catch (Throwable ignored) { }
                return null
            }
            def autoSaveThresholds = {
                def file = defaultThresholdsFile()
                if (file == null) return null
                file.getParentFile()?.mkdirs()
                file.setText(thresholdsCsvText(), 'UTF-8')
                THRESHOLDS_PREFS.put('phenotype_thresholds', file.getAbsolutePath())
                return file
            }

            /**
             * Gate names the Phenotype viewer added to the cells' classes ("Add to
             * classes"). Applying rebuilds every class from the markers alone, so these
             * names go, and with them the phenotype the other tools were picking.
             */
            def gateNamesInClasses = {
                def names = ImageSettings.load(panelImageData, VIEWER_GATES_KEY).keySet()
                def found = new LinkedHashSet<String>()
                int cells = 0
                if (names.isEmpty()) return [names: found, cells: cells]
                def perClass = new HashMap<PathClass, List<String>>()
                for (PathObject det : detections) {
                    def pc = det.getPathClass()
                    if (pc == null) continue
                    def hit = perClass.get(pc)
                    if (hit == null) {
                        hit = PathClassTools.splitNames(pc).findAll { names.contains(it) }
                        perClass.put(pc, hit)
                    }
                    if (hit.isEmpty()) continue
                    cells++
                    found.addAll(hit)
                }
                return [names: found, cells: cells]
            }

            def btnApply = new Button(tr('Apply classifications'))
            btnApply.setOnAction({ e ->
                def r = buildClasses()
                if (r == null) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Set a threshold for at least one marker first.'))
                    return
                }
                def carried = gateNamesInClasses()
                if ((carried.cells as int) > 0) {
                    def dialog = new Dialog<ButtonType>()
                    def owner = btnApply.getScene()?.getWindow()
                    if (owner != null) dialog.initOwner(owner)
                    dialog.setTitle(tr(PANEL_TITLE))
                    def go = new ButtonType(tr('Apply'), ButtonBar.ButtonData.OK_DONE)
                    def stop = new ButtonType(tr('Cancel'), ButtonBar.ButtonData.CANCEL_CLOSE)
                    dialog.getDialogPane().getButtonTypes().setAll(go, stop)
                    def message = new Label(tr('%s cells carry gate names in their classes (%s). Applying will remove them. The Phenotype viewer will offer to add them back when you press Update.',
                            carried.cells, (carried.names as Collection).join(', ')))
                    message.setWrapText(true)
                    message.setMaxWidth(520)
                    dialog.getDialogPane().setContent(message)
                    if (dialog.showAndWait().orElse(stop) != go)
                        return
                    // A gate saved before the viewer recorded "added to classes" is only
                    // known to be one by the classes about to be rebuilt. Note it on the
                    // gate's record (its sixth field), so the viewer can still offer
                    // the name back. Fields are separated by U+001D.
                    def gates = ImageSettings.load(panelImageData, VIEWER_GATES_KEY)
                    boolean noted = false
                    (carried.names as Collection<String>).each { String name ->
                        def fields = new ArrayList<String>((gates[name] as String).split('\u001D', -1) as List<String>)
                        if (fields.size() >= 6) return
                        while (fields.size() < 5) fields.add('')
                        fields.add('true')
                        gates[name] = fields.join('\u001D')
                        noted = true
                    }
                    if (noted)
                        ImageSettings.save(panelImageData, VIEWER_GATES_KEY, gates)
                }
                r.assignment.each { det, pc -> det.setPathClass(pc) }
                String negUsed = fieldNegative.getText()?.trim()
                if (negUsed && state.formerNegatives.add(negUsed.toLowerCase()))
                    state.save?.call()
                def hierarchy = getCurrentViewer().getImageData().getHierarchy()
                hierarchy.fireObjectClassificationsChangedEvent(hierarchy, new ArrayList<>(r.assignment.keySet()))
                getCurrentViewer().repaintEntireImage()
                def saved = autoSaveThresholds()
                def extra = saved != null
                        ? tr(' Thresholds auto-saved for Spatial Figures (%s).', saved.getName())
                        : tr(' Open a project image so thresholds can be auto-saved for Spatial Figures.')
                Dialogs.showInfoNotification(tr(PANEL_TITLE),
                        tr('Classified %s cells into %s classes.', r.assignment.size(), r.counts.size()) + extra)
            })

            // ---- thresholds to and from files, and onto other images ------------

            def labelFile = new Label('')
            labelFile.setWrapText(true)
            labelFile.setStyle('-fx-text-fill: #2c6fbb;')

            /** Where a threshold file is offered first: the project folder, else none. */
            def projectFolder = {
                try {
                    def p = getProject()?.getPath()?.toFile()
                    if (p != null)
                        return p.isFile() ? p.getParentFile() : p
                } catch (Throwable ignored) { }
                return null
            }
            String imageBase = (server.getMetadata()?.getName() ?: 'image').replaceAll(/\s+-\s+resolution\s+#\d+$/, '')
                    .replaceAll(/\.[A-Za-z0-9]+$/, '').replaceAll(/[^A-Za-z0-9_.\-]+/, '_').replaceAll(/_+/, '_').replaceAll(/^_|_$/, '')

            def btnSaveThr = new Button(tr('Save thresholds…'))
            btnSaveThr.setTooltip(new javafx.scene.control.Tooltip(tr('Save the compartment, threshold and on/off of every marker to a CSV file (Spatial Figures reads it too).')))
            btnSaveThr.setOnAction({ e ->
                def chooser = new FileChooser()
                chooser.setTitle(tr('Save thresholds'))
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter('CSV', '*.csv'))
                def dir = projectFolder()
                if (dir != null && dir.isDirectory()) chooser.setInitialDirectory(dir)
                chooser.setInitialFileName(imageBase + '_thresholds.csv')
                def file = chooser.showSaveDialog(btnSaveThr.getScene()?.getWindow())
                if (file == null) return
                try {
                    file.setText(thresholdsCsvText(), 'UTF-8')
                    labelFile.setText(tr('Saved the thresholds of %s markers to %s.', rows.count { !Double.isNaN(it.getThreshold()) }, file.getName()))
                } catch (Exception ex) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Could not save %s: %s', file.getName(), ex.getMessage() ?: ex))
                }
            })

            /** One CSV line into fields; quoted fields may hold commas and doubled quotes. */
            def splitCsv = { String line ->
                def out = []
                def sb = new StringBuilder()
                boolean quoted = false
                for (int i = 0; i < line.length(); i++) {
                    char ch = line.charAt(i)
                    if (quoted) {
                        if (ch == '"' as char) {
                            if (i + 1 < line.length() && line.charAt(i + 1) == '"' as char) { sb.append('"'); i++ }
                            else quoted = false
                        } else sb.append(ch)
                    } else if (ch == '"' as char) {
                        quoted = true
                    } else if (ch == ',' as char) {
                        out.add(sb.toString()); sb.setLength(0)
                    } else sb.append(ch)
                }
                out.add(sb.toString())
                return out
            }

            def btnLoadThr = new Button(tr('Load thresholds…'))
            btnLoadThr.setTooltip(new javafx.scene.control.Tooltip(tr('Fill the table from a thresholds CSV saved here or by Apply classifications. Classifications change only when you press Apply classifications.')))
            btnLoadThr.setOnAction({ e ->
                def chooser = new FileChooser()
                chooser.setTitle(tr('Load thresholds'))
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter('CSV', '*.csv'))
                def dir = projectFolder()
                if (dir != null && dir.isDirectory()) chooser.setInitialDirectory(dir)
                def file = chooser.showOpenDialog(btnLoadThr.getScene()?.getWindow())
                if (file == null) return
                List<String> lines
                try {
                    lines = file.readLines('UTF-8').findAll { it.trim() }
                } catch (Exception ex) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Could not read %s: %s', file.getName(), ex.getMessage() ?: ex))
                    return
                }
                def header = lines.isEmpty() ? [] : splitCsv(lines[0].replace('\uFEFF', '')).collect { it.trim().toLowerCase() }
                int iMarker = header.indexOf('marker')
                int iThr = header.indexOf('threshold')
                int iComp = header.indexOf('compartment')
                int iUse = header.indexOf('use')
                int iLog = header.indexOf('log_scale')
                if (iMarker < 0 || iThr < 0) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('%s has no thresholds: it needs a header line with marker and threshold columns.', file.getName()))
                    return
                }
                def loaded = []
                def notHere = []
                def noComp = []
                def inFile = new HashSet<String>()
                String logValue = null
                for (String line : lines.drop(1)) {
                    def f = splitCsv(line)
                    String marker = f.size() > iMarker ? f[iMarker].trim() : ''
                    if (!marker) continue
                    inFile.add(marker.toLowerCase())
                    MarkerRow row = rows.find { it.getMarker() == marker } ?: rows.find { it.getMarker().equalsIgnoreCase(marker) }
                    if (row == null) {
                        notHere.add(marker)
                        continue
                    }
                    String comp = iComp >= 0 && f.size() > iComp ? f[iComp].trim() : ''
                    if (comp.startsWith('Whole object')) comp = WHOLE_OBJECT
                    if (comp && comp != row.getCompartment()) {
                        // A threshold belongs to its compartment: without that
                        // measurement here, neither is taken
                        if (!compartmentsForChannel(row.getChannel()).contains(comp)) {
                            noComp.add(row.getMarker() + ' (' + tr(comp) + ')')
                            continue
                        }
                        // Switching recomputes Otsu; the file's threshold comes next
                        row.setCompartment(comp)
                    }
                    String thr = f.size() > iThr ? f[iThr].trim() : ''
                    double value = Double.NaN
                    if (thr) {
                        try { value = Double.parseDouble(thr) } catch (NumberFormatException ignored) { }
                    }
                    row.setThreshold(value)
                    if (iUse >= 0 && f.size() > iUse && f[iUse].trim())
                        row.useProperty().set(Boolean.parseBoolean(f[iUse].trim()))
                    if (iLog >= 0 && f.size() > iLog && f[iLog].trim())
                        logValue = f[iLog].trim()
                    refreshRow(row)
                    loaded.add(row.getMarker())
                }
                if (logValue != null)
                    cbLog2.setSelected(Boolean.parseBoolean(logValue))
                def untouched = rows.findAll { !inFile.contains(it.getMarker().toLowerCase()) }*.getMarker()
                def sel = table.getSelectionModel().getSelectedItem()
                if (sel != null) {
                    fieldThreshold.setText(Double.isNaN(sel.getThreshold()) ? '' : String.format('%.4f', sel.getThreshold()))
                    drawChart(sel)
                    applyPreview(sel)
                }
                table.refresh()
                state.save?.call()
                def parts = [tr('Loaded thresholds for %s markers from %s.', loaded.size(), file.getName())]
                if (!notHere.isEmpty()) parts.add(tr('Not on this image, skipped: %s.', notHere.join(', ')))
                if (!noComp.isEmpty()) parts.add(tr('Compartment not measured on this image, left unchanged: %s.', noComp.join(', ')))
                if (!untouched.isEmpty()) parts.add(tr('Not in the file, left unchanged: %s.', untouched.join(', ')))
                parts.add(tr('Classifications change only when you press Apply classifications.'))
                labelFile.setText(parts.join(' '))
            })

            /**
             * Classify one other image with the rows as they are now. Returns a line
             * for the report. Nothing is written when a measurement is missing.
             */
            def applyToEntry = { entry, List active, Map settings, String negName ->
                String name = entry.getImageName()
                def data = entry.readImageData()
                try {
                    def hierarchy = data.getHierarchy()
                    def cells = new ArrayList<PathObject>(hierarchy.getDetectionObjects())
                    if (cells.isEmpty())
                        return [ok: false, line: tr('%s: skipped, no cells', name)]
                    // Every marker in use must be measured here, or its cells would
                    // all read as negative without anything saying so
                    def carried = new HashSet<String>()
                    for (int i = 0; i < Math.min(cells.size(), 200); i++)
                        carried.addAll(cells[i].getMeasurementList().getNames())
                    def missing = active.find { !carried.contains(it.measurement) }
                    if (missing != null)
                        return [ok: false, line: tr('%s: skipped, no measurement \'%s\'', name, missing.measurement)]
                    // Gate names in the classes go with the rebuild; note them on the
                    // gate records, as Apply classifications does here
                    def gates = ImageSettings.load(data, VIEWER_GATES_KEY)
                    def gateNames = gates.keySet()
                    def noted = new LinkedHashSet<String>()
                    def positives = [:]
                    def classes = new HashSet<String>()
                    // That image's own negative classes from before go, like this one's
                    def before = ImageSettings.load(data, settingsKey)
                    def formerNeg = new HashSet<String>()
                    if (before['negativeClass']) formerNeg.add(before['negativeClass'] as String)
                    (before['negativesUsed'] ?: '').split('\u001D').each { if (it) formerNeg.add(it) }
                    def drop = dropNames(gateNames, negName, formerNeg + (state.formerNegatives as Set<String>))
                    def memo = new HashMap<PathClass, List>()
                    boolean keep = Boolean.parseBoolean(settings['keepOtherClasses'] as String)
                    for (PathObject det : cells) {
                        def pc = det.getPathClass()
                        if (pc != null && !gateNames.isEmpty())
                            noted.addAll(qupath.lib.objects.classes.PathClassTools.splitNames(pc).findAll { gateNames.contains(it) })
                        def ml = det.getMeasurementList()
                        def pos = []
                        for (def a : active) {
                            double v = ml.getOrDefault(a.measurement as String, Double.NaN)
                            if (Gate.isPositive(v, a.threshold as double)) {
                                pos.add(a.marker)
                                positives[a.marker] = (positives[a.marker] ?: 0) + 1
                            }
                        }
                        def newClass = classFor(pc, pos, negName, drop, keep, memo)
                        det.setPathClass(newClass)
                        classes.add(newClass == null ? '' : newClass.toString())
                    }
                    noted.each { String g ->
                        def fields = new ArrayList<String>((gates[g] as String).split('\u001D', -1) as List<String>)
                        if (fields.size() >= 6) return
                        while (fields.size() < 5) fields.add('')
                        fields.add('true')
                        gates[g] = fields.join('\u001D')
                    }
                    if (!noted.isEmpty())
                        ImageSettings.save(data, VIEWER_GATES_KEY, gates)
                    def stored = new LinkedHashMap(settings)
                    def used = new LinkedHashSet<String>(formerNeg.collect { it.toLowerCase() })
                    used.addAll(state.formerNegatives as Set<String>)
                    if (negName) used.add(negName.toLowerCase())
                    stored['negativesUsed'] = used.join('\u001D')
                    ImageSettings.save(data, settingsKey, stored)
                    def folder = entry.getEntryPath()?.toFile()
                    if (folder != null) {
                        folder.mkdirs()
                        new File(folder, THRESHOLDS_FILENAME).setText(thresholdsCsv(positives, cells.size()), 'UTF-8')
                    }
                    entry.saveImageData(data)
                    return [ok: true, line: tr('%s: %s cells, %s classes', name, cells.size(), classes.size())]
                } finally {
                    try { data.getServer().close() } catch (Throwable ignored) { }
                }
            }

            def btnApplyOthers = new Button(tr('Apply to other images…'))
            btnApplyOthers.setTooltip(new javafx.scene.control.Tooltip(tr('Classify other images of the project with these thresholds, as Apply classifications does here.')))
            btnApplyOthers.setOnAction({ e ->
                def project = getProject()
                if (project == null) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Open a project to apply the thresholds to its other images.'))
                    return
                }
                def active = rows.findAll { it.getUse() && !Double.isNaN(it.getThreshold()) }.collect {
                    [marker: it.getMarker(), measurement: it.getMeasurement(), threshold: it.getThreshold()]
                }
                if (active.isEmpty()) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Set a threshold for at least one marker first.'))
                    return
                }
                def here = project.getEntry(panelImageData)
                // Images open in a viewer are left out: writing them here would be
                // undone, or undo something, when the viewer saves its own copy
                def open = qupath.getViewerManager().getAllViewers().collect { v ->
                    def d = v.getImageData()
                    d == null ? null : project.getEntry(d)
                }.findAll { it != null }
                def entries = new ArrayList(project.getImageList())
                if (entries.findAll { it != here }.isEmpty()) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('The project has no other images.'))
                    return
                }
                def boxes = []
                def list = new VBox(4)
                entries.each { entry ->
                    String name = entry.getImageName()
                    def box = new CheckBox(name)
                    box.setUserData(entry)
                    if (entry == here) {
                        box.setText(tr('%s (this image: use Apply classifications)', name))
                        box.setDisable(true)
                    } else if (open.contains(entry)) {
                        box.setText(tr('%s (open in a viewer: close it first)', name))
                        box.setDisable(true)
                    } else {
                        boxes.add(box)
                    }
                    list.getChildren().add(box)
                }
                def selectAll = new CheckBox(tr('Select all'))
                def syncing = [busy: false]
                selectAll.selectedProperty().addListener({ o, was, now ->
                    if (syncing.busy) return
                    syncing.busy = true
                    boxes.each { it.setSelected(now) }
                    syncing.busy = false
                })
                boxes.each { b ->
                    b.selectedProperty().addListener({ o, was, now ->
                        if (syncing.busy) return
                        syncing.busy = true
                        selectAll.setSelected(boxes.every { it.isSelected() })
                        syncing.busy = false
                    })
                }
                def intro = new Label(tr('Tick the images to classify with these thresholds (%s markers in use). Each one is classified as Apply classifications does here, its thresholds are stored with it, and it is saved. Gate names added by the Phenotype viewer are removed from its classes.', active.size()))
                intro.setWrapText(true)
                intro.setMaxWidth(560)
                def scrollList = new ScrollPane(list)
                scrollList.setFitToWidth(true)
                scrollList.setPrefViewportHeight(Math.min(360, Math.max(80, entries.size() * 26)))
                def dialog = new Dialog<ButtonType>()
                def owner = btnApplyOthers.getScene()?.getWindow()
                if (owner != null) dialog.initOwner(owner)
                dialog.setTitle(tr('Apply these thresholds to other images'))
                def go = new ButtonType(tr('Apply'), ButtonBar.ButtonData.OK_DONE)
                def stop = new ButtonType(tr('Cancel'), ButtonBar.ButtonData.CANCEL_CLOSE)
                dialog.getDialogPane().getButtonTypes().setAll(go, stop)
                dialog.getDialogPane().setContent(new VBox(10, intro, selectAll, scrollList))
                if (dialog.showAndWait().orElse(stop) != go)
                    return
                def chosen = boxes.findAll { it.isSelected() }.collect { it.getUserData() }
                if (chosen.isEmpty()) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Tick at least one image.'))
                    return
                }
                def settings = settingsMap()
                String negName = fieldNegative.getText()?.trim()
                def buttons = [btnApply, btnApplyOthers, btnLoadThr]
                buttons.each { it.setDisable(true) }
                def work = {
                    def report = []
                    int done = 0
                    chosen.eachWithIndex { entry, int i ->
                        Platform.runLater { labelPreview.setText(tr('Applying to image %s of %s: %s…', i + 1, chosen.size(), entry.getImageName())) }
                        try {
                            def r = applyToEntry(entry, active, settings, negName)
                            report.add(r.line)
                            if (r.ok) done++
                        } catch (Throwable ex) {
                            report.add(tr('%s: skipped, could not open or save (%s)', entry.getImageName(), ex.getMessage() ?: ex.getClass().getSimpleName()))
                        }
                    }
                    Platform.runLater {
                        buttons.each { it.setDisable(false) }
                        String summary = tr('Applied to %s of %s images.', done, chosen.size())
                        labelPreview.setText(summary)
                        Dialogs.showMessageDialog(tr(PANEL_TITLE), summary + '\n\n' + report.join('\n'))
                    }
                }
                def thread = new Thread(work as Runnable, 'phenotype-caller-apply-others')
                thread.setDaemon(true)
                thread.start()
            })

            // ---- layout ---------------------------------------------------------

            def thrBox = new HBox(6, new Label(tr('Threshold:')), fieldThreshold, btnApplyThr, btnOtsu,
                    new Separator(javafx.geometry.Orientation.VERTICAL), btnOtsuAll, cbLog2,
                    new Separator(javafx.geometry.Orientation.VERTICAL), cbAdjustDisplay, cbOutline)
            thrBox.setAlignment(Pos.CENTER_LEFT)

            def negBox = new HBox(6, new Label(tr('Negative class:')), fieldNegative,
                    new Separator(javafx.geometry.Orientation.VERTICAL), cbKeepOther)
            negBox.setAlignment(Pos.CENTER_LEFT)

            def actions = new HBox(8, btnPreview, btnApply, new Separator(javafx.geometry.Orientation.VERTICAL), btnApplyOthers)
            actions.setAlignment(Pos.CENTER_LEFT)

            def fileBox = new HBox(8, btnSaveThr, btnLoadThr)
            fileBox.setAlignment(Pos.CENTER_LEFT)

            def root = new VBox(10)
            root.setPadding(new Insets(12))
            root.getChildren().addAll(
                    new Label(tr('%s cells   ·   %s markers detected from the image channels   ·   compartments available: %s',
                            detections.size(), rows.size(), compartmentsPresent.collect { tr(it) }.join(', '))),
                    table,
                    fileBox,
                    labelFile,
                    thrBox,
                    chart,
                    new Label(tr('Drag the threshold line on the chart. Outlines follow the cells in the current view while you drag; counts, the table and the rest of the slide update when you release. With the preview switches ticked, only DAPI and this marker are shown, everything below the threshold is blacked out, and passing cells are outlined.')),
                    labelStatus,
                    new Separator(),
                    negBox,
                    actions,
                    labelPreview
            )
            VBox.setVgrow(chart, Priority.ALWAYS)

            def scroll = new ScrollPane(root)
            scroll.setFitToWidth(true)

            def stage = new Stage()
            stage.setTitle(tr(PANEL_TITLE))
            stage.initOwner(qupath.getStage())
            stage.setScene(new Scene(scroll, 900, 940))
            // Leave the image exactly as it was found
            stage.setOnHidden({ e ->
                def sc = chart.getScene()
                if (sc != null && dragging.releaseHandler != null)
                    sc.removeEventFilter(javafx.scene.input.MouseEvent.MOUSE_RELEASED, dragging.releaseHandler)
                qupath.getViewerManager().getAllViewers().each { v ->
                    v.getCustomOverlayLayers().remove(gateOverlay)
                }
                restoreDisplay()
            })
            if (present != null) present(stage, { false })
            else stage.show()

            if (!rows.isEmpty())
                table.getSelectionModel().selectFirst()
        }
    }
}
