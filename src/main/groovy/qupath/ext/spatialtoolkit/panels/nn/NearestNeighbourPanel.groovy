package qupath.ext.spatialtoolkit.panels.nn

/**
 * Nearest Neighbour Explorer for QuPath
 *
 * A QuPath-native equivalent of the Nearest Neighbor Explorer in Akoya's
 * phenoptrReports: pick two phenotypes, and every cell of phenotype A is drawn
 * as a coloured dot linked to its nearest phenotype-B neighbour.
 *
 * Phenotypes are derived from QuPath's composite classifications, e.g.
 * "Ignore*: Region*: CD68 (Opal 620)" contributes the marker CD68. Classes
 * ending in "*" (Ignore*, Region*) are treated as non-markers and dropped.
 *
 * The phenotype boxes are editable and accept simple expressions:
 *     CD8+                 cells positive for CD8
 *     CD8+ & PD1+          double positive (exhausted T cells)
 *     CK+ & PDL1-          PD-L1 negative tumour cells
 *
 * Drawing happens in a custom overlay layer, so no objects are added to the
 * hierarchy and switching phenotypes is just a repaint.
 *
 * Tested against QuPath 0.7.0.
 */

import javafx.application.Platform
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Scene
import javafx.scene.control.Button
import javafx.scene.control.CheckBox
import javafx.scene.control.ColorPicker
import javafx.scene.control.ComboBox
import javafx.scene.control.Label
import javafx.scene.control.Separator
import javafx.scene.control.Slider
import javafx.scene.control.Spinner
import javafx.scene.control.SpinnerValueFactory
import javafx.scene.layout.GridPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.scene.paint.Color as FxColor
import javafx.stage.DirectoryChooser
import javafx.stage.Stage
import javafx.stage.Window
import java.awt.BasicStroke
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.image.BufferedImage
import java.util.concurrent.CountDownLatch
import qupath.fx.dialogs.Dialogs
import qupath.lib.gui.images.servers.RenderedImageServer
import qupath.lib.gui.viewer.OverlayOptions
import qupath.lib.gui.viewer.overlays.AbstractOverlay
import qupath.lib.images.ImageData
import qupath.lib.images.writers.ImageWriterTools
import qupath.lib.objects.PathObject
import qupath.lib.objects.classes.PathClassTools
import qupath.lib.regions.ImageRegion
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
// Chinese text, keyed by the English source string it replaces.
// ---------------------------------------------------------------------------

class Zh {
    static final Map<String, String> M = [
        'Nearest neighbour explorer': '最近邻分析',
        'Nearest B to each A': '每个 A 的最近 B',
        'Nearest A to each B': '每个 B 的最近 A',
        'Mutual nearest neighbours': '互为最近邻',
        'Whole image': '整张图',
        'Current view': '当前视野',
        'Selected annotation': '选中的标注',
        'Click a marker to cycle:  ✓ positive  →  – negative  →  blank (any)': '点击 marker 循环切换：✓ 阳性 → – 阴性 → 空白（不限）',
        'Phenotype %s': '表型 %s',
        '+  Add phenotype': '+  添加表型',
        '(nothing selected)': '（未选择）',
        'Phenotype %s duplicates an earlier row and was skipped.': '表型 %s 与前面的行重复，已跳过。',
        'Phenotype %s has nothing selected.': '表型 %s 没有选择任何 marker。',
        'Open an image before running this script.': '运行此脚本前请先打开一张图像。',
        'No detections found. Run cell detection and classification first.': '未找到检测对象。请先运行细胞检测和分类。',
        'Enter a phenotype for both boxes, e.g. CD8+ and CD68+': '请为两个框都输入表型，例如 CD8+ 和 CD68+',
        'No cells matched (%s: %s, %s: %s)': '没有匹配的细胞（%s：%s，%s：%s）',
        'px (uncalibrated!)': 'px（未校准！）',
        '%s × %s cells, no links within the distance limit': '%s × %s 个细胞，最大距离内没有连线',
        '%s: %s   %s: %s   links: %s   median %.1f %s': '%s：%s   %s：%s   连线：%s   中位数 %.1f %s',
        'Select an annotation first, or choose a different save area.': '请先选择一个标注，或选择其他保存范围。',
        'First phenotype:': '第一个表型：',
        'Second phenotype:': '第二个表型：',
        'Show links': '显示连线',
        'Save data with image': '同时保存数据',
        'Previous image': '上一张图像',
        'Next image': '下一张图像',
        'Compute': '计算',
        'Stop': '停止',
        'Selected annotation only': '仅限选中的标注',
        'Inputs changed — press Compute.': '输入已更改，请点击“计算”。',
        'No image open.': '未打开图像。',
        'Select markers for both phenotypes. They must not be identical.': '请为两个表型选择 marker，两者不能相同。',
        'Select an annotation first, or untick "Selected annotation only".': '请先选择一个标注，或取消勾选“仅限选中的标注”。',
        'Computing…': '计算中…',
        'Stopped.': '已停止。',
        'Compute failed: %s': '计算失败：%s',
        'Write distances as measurements': '将距离写为测量值',
        'Wrote %s distance measurements. See Measure → Show measurement maps.': '已写入 %s 个距离测量值。可在 Measure → Show measurement maps 中查看。',
        'Choose an output folder': '选择输出文件夹',
        'Save image': '保存图像',
        'Saved to %s': '已保存到 %s',
        'Save all': '全部保存',
        'Save all will open, compute and export every image in the project (%s images), one after another.': '“全部保存”会依次打开项目中的每张图像（共 %s 张），逐一计算并导出。',
        'Each image must already have its cells segmented and classified — any image without them will export an empty result.': '每张图像都必须已完成细胞分割和分类，否则导出的结果为空。',
        'This can take a while. Continue?': '这可能需要一段时间。是否继续？',
        'Choose an output folder for all fields': '为所有视野选择输出文件夹',
        'Saved %s fields to %s': '已将 %s 个视野保存到 %s',
        'Colour 1:': '颜色 1：',
        'Colour 2:': '颜色 2：',
        'Link colour:': '连线颜色：',
        'Available markers: %s': '可用 marker：%s',
        '(none)': '（无）',
        'Field:': '视野：',
        'Show nearest as:': '最近邻方向：',
        'Max distance (µm):': '最大距离（µm）：',
        'Dot size:': '点大小：',
        'Line width:': '线宽：',
        'Save area:': '保存范围：',
        'Press Compute to draw links. Max distance 0 means no limit.': '点击“计算”绘制连线。最大距离为 0 表示不限。',
    ]
}



// ---------------------------------------------------------------------------
// Overlay: draws the dots and links. Coordinates are full-resolution image
// pixels; stroke widths and dot radii are scaled by the downsample so they keep
// a constant on-screen size at any zoom level.
// ---------------------------------------------------------------------------

class NearestNeighbourOverlay extends AbstractOverlay {

    List<double[]> links = new ArrayList<>()      // [x1, y1, x2, y2]
    List<double[]> pointsA = new ArrayList<>()    // [x, y]
    List<double[]> pointsB = new ArrayList<>()
    List<double[]> heatPoints = new ArrayList<>() // [x, y, distanceMicrons] for the source cells
    double heatMin = 0, heatMax = 1               // distance range for the heatmap colour scale
    double heatAlpha = 210                        // opacity of the heatmap layer (grey base + cells)

    // Cached aggregate of heatPoints into cells, rebuilt only when the zoom or the
    // data changes so that panning at a fixed zoom reuses it. Also the bounding box
    // of the source cells, used to grey in the analysed region.
    private java.util.Map<Long, double[]> heatCache = null
    private double heatCacheCell = -1
    private Object heatCacheSource = null
    private double heatBoxMinX = 0, heatBoxMinY = 0, heatBoxMaxX = 0, heatBoxMaxY = 0
    private double heatCountMax = 1               // busiest cell's link count, for the colour scale
    private java.awt.geom.Area heatClip = null    // cached annotation outline to clip the heatmap to
    private Object heatClipSource = null

    java.awt.Color colorA = java.awt.Color.RED
    java.awt.Color colorB = new java.awt.Color(30, 120, 255)
    java.awt.Color colorLink = java.awt.Color.WHITE

    double dotSize = 3.0        // on-screen radius, pixels
    double lineWidth = 1.0      // on-screen stroke width, pixels
    java.awt.geom.Area fixedClip = null
    boolean fixedClipEnabled = false
    boolean showLinks = true

    // Level-of-detail thresholds, in downsample (image px per screen px). Zooming
    // out past these hides links (they blur into noise and cost the most) and then
    // switches the scatter for a distance heatmap. Dots are always thinned to at
    // most one per small on-screen cell, so a whole-slide view never paints the
    // same pixels hundreds of times.
    double linkHideDownsample = 6.0
    double heatmapDownsample = 16.0
    double thinGapPx = 2.5      // min on-screen gap between drawn dots, pixels
    double heatCellPx = 6.0     // on-screen size of a heatmap cell, pixels

    NearestNeighbourOverlay(OverlayOptions options) {
        super(options)
        setOpacity(1.0)
    }

    @Override
    void paintOverlay(Graphics2D g, ImageRegion region, double downsample,
                      ImageData<BufferedImage> imageData, boolean paintCompletely) {

        if (links.isEmpty() && pointsA.isEmpty() && pointsB.isEmpty() && heatPoints.isEmpty())
            return

        double radius = Math.max(dotSize * downsample, downsample * 0.5)
        double stroke = Math.max(lineWidth * downsample, downsample * 0.25)
        double pad = Math.max(radius, stroke) * 2

        // Visible bounds, padded so partially-visible marks still get drawn
        double x0 = Double.NEGATIVE_INFINITY, y0 = Double.NEGATIVE_INFINITY
        double x1 = Double.POSITIVE_INFINITY, y1 = Double.POSITIVE_INFINITY
        if (region != null) {
            x0 = region.getX() - pad
            y0 = region.getY() - pad
            x1 = region.getX() + region.getWidth() + pad
            y1 = region.getY() + region.getHeight() + pad
        }

        Graphics2D g2d = (Graphics2D) g.create()
        try {
            setAlphaComposite(g2d)

            // Zoomed far out: a scatter of hundreds of thousands of dots is both
            // unreadable and slow, so show the nearest-neighbour distance as a
            // heatmap instead.
            if (downsample >= heatmapDownsample && !heatPoints.isEmpty()) {
                paintHeatmap(g2d, imageData, downsample, x0, y0, x1, y1)
                return
            }

            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2d.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)

            // Links first, so the dots sit on top of the line ends
            if (showLinks && downsample < linkHideDownsample && !links.isEmpty()) {
                g2d.setColor(colorLink)
                g2d.setStroke(new BasicStroke((float) stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND))
                def line = new Line2D.Double()
                for (double[] l : links) {
                    if (Math.max(l[0], l[2]) < x0 || Math.min(l[0], l[2]) > x1) continue
                    if (Math.max(l[1], l[3]) < y0 || Math.min(l[1], l[3]) > y1) continue
                    line.setLine(l[0], l[1], l[2], l[3])
                    g2d.draw(line)
                }
            }

            double gap = Math.max(radius, thinGapPx * downsample)
            paintDots(g2d, pointsB, colorB, radius, gap, x0, y0, x1, y1)
            paintDots(g2d, pointsA, colorA, radius, gap, x0, y0, x1, y1)

        } finally {
            g2d.dispose()
        }
    }

    // Draw each phenotype's dots, but at most one per `gap`-sized cell so that a
    // zoomed-out view collapses overlapping points instead of overdrawing them.
    private static void paintDots(Graphics2D g2d, List<double[]> pts, java.awt.Color color,
                                  double radius, double gap, double x0, double y0, double x1, double y1) {
        if (pts.isEmpty())
            return
        boolean thin = gap > 0 && x0 > Double.NEGATIVE_INFINITY && x1 < Double.POSITIVE_INFINITY
        boolean[] seen = null
        int rows = 0
        long gx0 = 0, gy0 = 0
        if (thin) {
            int cols = (int) ((x1 - x0) / gap) + 2
            rows = (int) ((y1 - y0) / gap) + 2
            seen = new boolean[cols * rows]
            gx0 = (long) Math.floor(x0 / gap)
            gy0 = (long) Math.floor(y0 / gap)
        }
        g2d.setColor(color)
        def ellipse = new Ellipse2D.Double()
        for (double[] p : pts) {
            if (p[0] < x0 || p[0] > x1 || p[1] < y0 || p[1] > y1) continue
            if (thin) {
                int ix = (int) ((long) Math.floor(p[0] / gap) - gx0)
                int iy = (int) ((long) Math.floor(p[1] / gap) - gy0)
                int k = ix * rows + iy
                if (k < 0 || k >= seen.length) continue
                if (seen[k]) continue
                seen[k] = true
            }
            ellipse.setFrame(p[0] - radius, p[1] - radius, radius * 2, radius * 2)
            g2d.fill(ellipse)
        }
    }

    // Colour each on-screen cell by how many nearest-neighbour links fall in it:
    // blue = few, red = many. The distance limit already bounds what counts as a
    // neighbour, so the interesting signal is where those neighbours are dense, not
    // how far apart they are. The whole analysed region gets a grey base first, so
    // a cell with no links reads as "none" rather than letting the fluorescence
    // show through and look like a hot cell.
    private void paintHeatmap(Graphics2D g2d, ImageData<BufferedImage> imageData, double downsample,
                              double x0, double y0, double x1, double y1) {
        double cell = heatCellPx * downsample
        if (cell <= 0 || heatPoints.isEmpty())
            return

        // Rebuild the aggregate only when the zoom (cell size) or the data changes.
        // Panning at a fixed zoom reuses it, so dragging no longer re-bins 100k+
        // points every frame.
        if (heatCache == null || heatCacheCell != cell || !heatPoints.is(heatCacheSource)) {
            def acc = new java.util.HashMap<Long, double[]>()   // key -> [sumDistance, count]
            double mnx = Double.MAX_VALUE, mny = Double.MAX_VALUE
            double mxx = -Double.MAX_VALUE, mxy = -Double.MAX_VALUE
            for (double[] hp : heatPoints) {
                long gx = (long) Math.floor(hp[0] / cell)
                long gy = (long) Math.floor(hp[1] / cell)
                long key = (gx << 32) | (gy & 0xffffffffL)
                double[] a = acc.get(key)
                if (a == null) { a = [0d, 0d] as double[]; acc.put(key, a) }
                a[0] += hp[2]; a[1] += 1
                if (hp[0] < mnx) mnx = hp[0]
                if (hp[0] > mxx) mxx = hp[0]
                if (hp[1] < mny) mny = hp[1]
                if (hp[1] > mxy) mxy = hp[1]
            }
            double mc = 1
            for (double[] a : acc.values()) if (a[1] > mc) mc = a[1]
            heatCache = acc; heatCacheCell = cell; heatCacheSource = heatPoints
            heatBoxMinX = mnx; heatBoxMinY = mny; heatBoxMaxX = mxx; heatBoxMaxY = mxy
            heatCountMax = mc
        }

        int alpha = (int) Math.max(0, Math.min(255, heatAlpha))

        // Grey base so empty cells read as "none". Clip it (and the cells below) to
        // the annotations when there are any, so it follows the tissue outline with
        // a smooth edge instead of a bounding rectangle; otherwise use the box.
        def clip = annotationClip(imageData)
        g2d.setColor(new java.awt.Color(80, 80, 80, alpha))
        if (clip != null) {
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2d.fill(clip)
            g2d.clip(clip)
        } else {
            double bx0 = Math.max(x0, heatBoxMinX), by0 = Math.max(y0, heatBoxMinY)
            double bx1 = Math.min(x1, heatBoxMaxX + cell), by1 = Math.min(y1, heatBoxMaxY + cell)
            if (bx1 > bx0 && by1 > by0)
                g2d.fillRect((int) Math.floor(bx0), (int) Math.floor(by0),
                        (int) Math.ceil(bx1 - bx0), (int) Math.ceil(by1 - by0))
        }
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF)

        int size = (int) Math.ceil(cell)
        boolean finite = x0 > Double.NEGATIVE_INFINITY && x1 < Double.POSITIVE_INFINITY
        heatCache.each { Long key, double[] a ->
            long gx = ((long) key) >> 32
            long gy = ((long) key) & 0xffffffffL
            double cx = gx * cell, cy = gy * cell
            if (finite && (cx + cell < x0 || cx > x1 || cy + cell < y0 || cy > y1)) return
            // Link count -> colour. sqrt spreads the low end so sparse cells are
            // still visible instead of a few busy cells owning the whole scale.
            double t = Math.sqrt(a[1] / heatCountMax)
            t = t < 0 ? 0d : (t > 1 ? 1d : t)
            java.awt.Color c = java.awt.Color.getHSBColor((float) ((1.0 - t) * 0.66), 0.85f, 0.9f)
            g2d.setColor(new java.awt.Color(c.getRed(), c.getGreen(), c.getBlue(), alpha))
            g2d.fillRect((int) Math.floor(cx), (int) Math.floor(cy), size, size)
        }
    }

    // The region to confine the heatmap to: the selected annotations if any are
    // selected, otherwise all annotations, as one combined shape in image pixels.
    // Null when the image has no annotations, so the caller falls back to the box.
    // The Area is cached and rebuilt only when the set of annotation ROIs changes.
    private java.awt.geom.Area annotationClip(ImageData<BufferedImage> imageData) {
        if (fixedClipEnabled) return fixedClip
        def hierarchy = imageData?.getHierarchy()
        if (hierarchy == null)
            return null
        def sel = hierarchy.getSelectionModel().getSelectedObjects()
                .findAll { it != null && it.isAnnotation() && it.getROI() != null }
        def anns = sel ? sel : hierarchy.getAnnotationObjects().findAll { it.getROI() != null }
        if (anns.isEmpty()) {
            heatClip = null; heatClipSource = null
            return null
        }
        def rois = anns.collect { it.getROI() }
        if (heatClip == null || rois != heatClipSource) {
            def area = new java.awt.geom.Area()
            for (def roi : rois)
                area.add(new java.awt.geom.Area(roi.getShape()))
            heatClip = area
            heatClipSource = rois
        }
        return heatClip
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

class NearestNeighbourPanel {

    private static final PANEL_TITLE = 'Nearest neighbour explorer'
    private static final OVERLAY_TAG = 'NearestNeighbourOverlay'
    private static final DIR_A_TO_B = 'Nearest B to each A'
    private static final DIR_B_TO_A = 'Nearest A to each B'
    private static final DIR_MUTUAL = 'Mutual nearest neighbours'
    private static final REGION_WHOLE = 'Whole image'
    private static final REGION_VIEW = 'Current view'
    private static final REGION_ANNOTATION = 'Selected annotation'

    static void show(QuPathGUI gui, Closure present = null) {
        // ---------------------------------------------------------------------------
        // Entry point checks
        // ---------------------------------------------------------------------------

        // Text shown to the user: Chinese from Zh.M when the language is Chinese.
        def tr = { String en, Object... args -> I18n.t(Zh.M, en, args) }

        def qupath = gui
        def viewer = getCurrentViewer()
        if (viewer == null || viewer.getImageData() == null) {
            Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Open an image before running this script.'))
            return
        }
        if (viewer.getHierarchy().getDetectionObjects().isEmpty()) {
            Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('No detections found. Run cell detection and classification first.'))
            return
        }

        // ---------------------------------------------------------------------------
        // Shared mutable state, read and written from the FX thread
        // ---------------------------------------------------------------------------

        def state = [
                overlay   : null,
                // [source, target, distanceMicrons, xSrc, ySrc, xTgt, yTgt]; x/y in image pixels
                pairs     : [],
                countA    : 0,
                countB    : 0,
                exprA     : null,
                exprB     : null,
                exprSource: null,
                exprTarget: null,
                // Per-image snapshot of coordinates + phenotype bitmasks, built once on the
                // FX thread so the nearest-neighbour work can run off it in the background.
                snap      : null,
                // Current background compute thread and its cancel flag, plus a generation
                // counter so a result whose inputs already changed is dropped on arrival.
                worker    : null,
                cancelled : null,
                jobGen    : 0,
        ]

        def pixelSize = { ImageData imageData ->
            def cal = imageData.getServer().getPixelCalibration()
            if (!cal.hasPixelSizeMicrons())
                return [1.0d, 1.0d, false]
            return [cal.getPixelWidthMicrons(), cal.getPixelHeightMicrons(), true]
        }

        /**
         * Snapshot every detection once, on the FX thread, into plain arrays: pixel and
         * micron centroids, and a phenotype bitmask over the image's markers. Reading the
         * hierarchy here (not in the background) keeps QuPath objects off the worker
         * thread; everything after this is pure arithmetic on the arrays.
         *
         * The bitmask lets a later phenotype change re-filter with a bit test instead of
         * another pass of string parsing, and each distinct PathClass is parsed once
         * rather than once per cell.
         */
        def buildSnapshot = { ImageData imageData, List clipRois ->
            def detections = imageData.getHierarchy().getDetectionObjects()
            def (double pw, double ph, boolean calibrated) = pixelSize(imageData)

            // Optional limit to the selected annotation(s): keep only cells whose centroid
            // lies inside. Done here, before classification, so the whole pipeline runs on
            // the smaller list rather than filtering after the fact.
            boolean limited = clipRois != null && !clipRois.isEmpty()
            def area = null
            if (limited) {
                area = new java.awt.geom.Area()
                for (def roi : clipRois) area.add(new java.awt.geom.Area(roi.getShape()))
            }

            // Marker -> bit index, from the markers actually present (cap at 64 for the
            // long mask; multiplex panels never come close).
            def markers = Pheno.collectMarkers(detections)
            def markerIndex = new HashMap<String, Integer>()
            markers.eachWithIndex { m, i -> if (i < 64) markerIndex.put(((String) m).toLowerCase(), i) }

            // Classify each distinct PathClass once, not each of hundreds of thousands
            // of cells. markersOf already lower-cases its names.
            def bitsOfClass = new HashMap<Object, Long>()

            int n = detections.size()
            double[] xp = new double[n], yp = new double[n]
            double[] xu = new double[n], yu = new double[n]
            long[] bits = new long[n]
            PathObject[] objs = new PathObject[n]

            int k = 0
            for (PathObject det : detections) {
                def roi = det.getROI()
                if (roi == null) continue
                double cx = roi.getCentroidX(), cy = roi.getCentroidY()
                if (limited && !area.contains(cx, cy)) continue
                def pc = det.getPathClass()
                Long b = bitsOfClass.get(pc)
                if (b == null) {
                    long v = 0L
                    for (String mk : Pheno.markersOf(det)) {
                        def idx = markerIndex.get(mk)
                        if (idx != null) v |= (1L << idx)
                    }
                    b = Long.valueOf(v)
                    bitsOfClass.put(pc, b)
                }
                xp[k] = cx; yp[k] = cy
                xu[k] = cx * pw; yu[k] = cy * ph
                bits[k] = b.longValue()
                objs[k] = det
                k++
            }

            return [imageData: imageData, clip: clipRois, n: k, xp: xp, yp: yp, xu: xu, yu: yu,
                    bits: bits, objs: objs, markerIndex: markerIndex, markers: markers,
                    calibrated: calibrated]
        }

        /**
         * Turn a parsed phenotype into (needMask, wantMask) over the snapshot's markers,
         * so a cell matches when `(cellBits & needMask) == wantMask`. Returns null when
         * the phenotype can never match — it requires a marker the image does not have.
         */
        def exprToMask = { List terms, Map<String, Integer> markerIndex ->
            long need = 0L, want = 0L
            for (def term : terms) {
                def idx = markerIndex.get((String) term[0])
                boolean wantPositive = (boolean) term[1]
                if (idx == null) {
                    // Unknown marker: a required positive is impossible; a required
                    // negative is always satisfied and can be dropped.
                    if (wantPositive) return null
                    continue
                }
                long bit = (1L << idx)
                need |= bit
                if (wantPositive) want |= bit
            }
            return [need, want] as long[]
        }

        /**
         * Fill nnOut/distOut with the nearest target index (and distance) for every query
         * point, splitting the work across cores. `grid` is read-only after construction
         * and the writes are to disjoint indices, so this is safe to parallelise. Checks
         * the cancel flag periodically so Stop takes effect promptly.
         */
        def parallelNearest = { grid, double[] qxu, double[] qyu, PathObject[] qObjs, double maxDist,
                                int[] nnOut, double[] distOut, double[] txu, double[] tyu, cancelled ->
            int m = qxu.length
            if (m == 0) return
            def body = { int start, int end ->
                for (int i = start; i < end; i++) {
                    if ((i & 8191) == 0 && cancelled.get()) return
                    int j = grid.nearest(qxu[i], qyu[i], maxDist, qObjs[i])
                    nnOut[i] = j
                    distOut[i] = j < 0 ? Double.NaN : Math.hypot(txu[j] - qxu[i], tyu[j] - qyu[i])
                }
            }
            int cores = Math.max(1, Runtime.getRuntime().availableProcessors() - 1)
            int p = Math.min(cores, Math.max(1, (int) (m / 20000) + 1))
            if (p == 1) {
                body(0, m)
                return
            }
            def pool = java.util.concurrent.Executors.newFixedThreadPool(p)
            try {
                def futures = []
                int chunk = (int) ((m + p - 1) / p)
                for (int s = 0; s < m; s += chunk)
                    futures << pool.submit(({ int a, int b -> body(a, b) }.curry(s, Math.min(m, s + chunk))) as Runnable)
                futures.each { it.get() }
            } finally {
                pool.shutdownNow()
            }
        }

        /**
         * Nearest-neighbour result for one phenotype pair, computed purely from a
         * snapshot's arrays. No QuPath objects are touched here except as opaque
         * references carried through for later export, so this runs on any thread.
         * Returns a map with the overlay geometry, the export pairs, and a status
         * string; or null if it was cancelled part way.
         */
        def computeResult = { Map snap, String exprTextA, String exprTextB,
                              String direction, double maxDistMicrons, cancelled ->

            def termsA = Pheno.parseExpression(exprTextA)
            def termsB = Pheno.parseExpression(exprTextB)
            if (termsA == null || termsB == null)
                return [status: tr('Enter a phenotype for both boxes, e.g. CD8+ and CD68+')]

            def markerIndex = (Map) snap.markerIndex
            long[] mA = exprToMask(termsA, markerIndex)
            long[] mB = exprToMask(termsB, markerIndex)

            int n = (int) snap.n
            long[] bits = (long[]) snap.bits
            double[] xu = (double[]) snap.xu, yu = (double[]) snap.yu
            double[] xp = (double[]) snap.xp, yp = (double[]) snap.yp
            PathObject[] objs = (PathObject[]) snap.objs

            // Cells matching each phenotype (two passes so the index arrays are exact).
            def collect = { long[] mask ->
                if (mask == null) return new int[0]
                long need = mask[0], want = mask[1]
                int c = 0
                for (int i = 0; i < n; i++) if ((bits[i] & need) == want) c++
                int[] out = new int[c]
                int t = 0
                for (int i = 0; i < n; i++) if ((bits[i] & need) == want) out[t++] = i
                return out
            }
            int[] idxA = collect(mA)
            int[] idxB = collect(mB)
            int cA = idxA.length, cB = idxB.length

            boolean calibrated = (boolean) snap.calibrated
            if (cA == 0 || cB == 0) {
                return [status  : tr('No cells matched (%s: %s, %s: %s)', exprTextA, cA, exprTextB, cB),
                        pairs   : [], links: [], ptsA: [], ptsB: [], heat: [], heatMin: 0d, heatMax: 1d,
                        countA: cA, countB: cB, exprSource: exprTextA, exprTarget: exprTextB]
            }

            // Sub-arrays for the two phenotypes (micron for distances, pixel for drawing).
            def sub = { int[] idx ->
                int c = idx.length
                double[] su = new double[c], sv = new double[c], sxp = new double[c], syp = new double[c]
                PathObject[] so = new PathObject[c]
                for (int t = 0; t < c; t++) {
                    int i = idx[t]
                    su[t] = xu[i]; sv[t] = yu[i]; sxp[t] = xp[i]; syp[t] = yp[i]; so[t] = objs[i]
                }
                return [su, sv, sxp, syp, so]
            }
            def (double[] axu, double[] ayu, double[] axp, double[] ayp, PathObject[] aObjs) = sub(idxA)
            def (double[] bxu, double[] byu, double[] bxp, double[] byp, PathObject[] bObjs) = sub(idxB)

            def gridA = new SpatialGrid(axu, ayu, aObjs)
            def gridB = new SpatialGrid(bxu, byu, bObjs)

            int[] nnOfA = new int[cA]
            double[] distOfA = new double[cA]
            parallelNearest(gridB, axu, ayu, aObjs, maxDistMicrons, nnOfA, distOfA, bxu, byu, cancelled)
            if (cancelled.get()) return null

            // Each pair is [source, target, distance, xSource, ySource, xTarget, yTarget].
            // Orientation matters: distances are stored on the source cell, and each cell
            // is the source of at most one link, so measurements never collide.
            def pairs = []
            String exprSource, exprTarget
            if (direction == DIR_A_TO_B) {
                exprSource = exprTextA; exprTarget = exprTextB
                for (int i = 0; i < cA; i++) {
                    int j = nnOfA[i]
                    if (j < 0) continue
                    pairs.add([aObjs[i], bObjs[j], distOfA[i], axp[i], ayp[i], bxp[j], byp[j]])
                }
            } else {
                int[] nnOfB = new int[cB]
                double[] distOfB = new double[cB]
                parallelNearest(gridA, bxu, byu, bObjs, maxDistMicrons, nnOfB, distOfB, axu, ayu, cancelled)
                if (cancelled.get()) return null
                if (direction == DIR_B_TO_A) {
                    exprSource = exprTextB; exprTarget = exprTextA
                    for (int j = 0; j < cB; j++) {
                        int i = nnOfB[j]
                        if (i < 0) continue
                        pairs.add([bObjs[j], aObjs[i], distOfB[j], bxp[j], byp[j], axp[i], ayp[i]])
                    }
                } else {
                    // Mutual: keep a link only when A and B pick each other (1:1).
                    exprSource = exprTextA; exprTarget = exprTextB
                    for (int i = 0; i < cA; i++) {
                        int j = nnOfA[i]
                        if (j < 0) continue
                        if (nnOfB[j] == i)
                            pairs.add([aObjs[i], bObjs[j], distOfA[i], axp[i], ayp[i], bxp[j], byp[j]])
                    }
                }
            }

            // Overlay geometry, plus the source point + distance for the zoomed-out heatmap
            def links = new ArrayList<double[]>(pairs.size())
            def heat = new ArrayList<double[]>(pairs.size())
            double hmin = Double.MAX_VALUE, hmax = -Double.MAX_VALUE
            for (def p : pairs) {
                links.add([p[3], p[4], p[5], p[6]] as double[])
                double d = (double) p[2]
                if (!Double.isNaN(d)) {
                    heat.add([(double) p[3], (double) p[4], d] as double[])
                    if (d < hmin) hmin = d
                    if (d > hmax) hmax = d
                }
            }
            def ptsA = new ArrayList<double[]>(cA)
            for (int i = 0; i < cA; i++) ptsA.add([axp[i], ayp[i]] as double[])
            def ptsB = new ArrayList<double[]>(cB)
            for (int j = 0; j < cB; j++) ptsB.add([bxp[j], byp[j]] as double[])

            // Status line
            def dists = pairs.collect { (double) it[2] }.findAll { !Double.isNaN(it) }.sort()
            def unit = calibrated ? 'µm' : tr('px (uncalibrated!)')
            String status
            if (dists.isEmpty()) {
                status = tr('%s × %s cells, no links within the distance limit', cA, cB)
            } else {
                def median = dists.size() % 2 == 1 ? dists[(int) (dists.size() / 2)]
                        : (dists[(int) (dists.size() / 2) - 1] + dists[(int) (dists.size() / 2)]) / 2.0
                status = tr('%s: %s   %s: %s   links: %s   median %.1f %s',
                        exprTextA, cA, exprTextB, cB, pairs.size(), median, unit)
            }

            return [status: status, pairs: pairs, links: links, ptsA: ptsA, ptsB: ptsB,
                    heat: heat, heatMin: (heat.isEmpty() ? 0d : hmin), heatMax: (heat.isEmpty() ? 1d : hmax),
                    countA: cA, countB: cB, exprSource: exprSource, exprTarget: exprTarget]
        }

        // ---------------------------------------------------------------------------
        // Export helpers
        // ---------------------------------------------------------------------------

        def writeCsv = { File file ->
            def sb = new StringBuilder()
            sb.append('image,phenotype_source,phenotype_target,' +
                    'source_cell_id,source_x_px,source_y_px,' +
                    'target_cell_id,target_x_px,target_y_px,distance_um\n')
            def imageName = getCurrentViewer()?.getImageData()?.getServer()?.getMetadata()?.getName() ?: ''
            def esc = { String s -> '"' + (s ?: '').replace('"', '""') + '"' }
            for (def p : state.pairs) {
                sb.append(esc(imageName)).append(',')
                        .append(esc(state.exprSource)).append(',')
                        .append(esc(state.exprTarget)).append(',')
                        .append(((PathObject) p[0]).getID()).append(',')
                        .append(String.format('%.3f', p[3])).append(',')
                        .append(String.format('%.3f', p[4])).append(',')
                        .append(((PathObject) p[1]).getID()).append(',')
                        .append(String.format('%.3f', p[5])).append(',')
                        .append(String.format('%.3f', p[6])).append(',')
                        .append(String.format('%.4f', (double) p[2])).append('\n')
            }
            file.setText(sb.toString(), 'UTF-8')
        }

        // The RegionRequest for a save mode, or null for the whole image. Current view is
        // derived from the viewer's centre, zoom and size; selected annotation from its
        // bounding box. Coordinates are clamped to the image.
        def regionFor = { v, server, String mode ->
            if (mode == REGION_VIEW) {
                double ds = v.getDownsampleFactor()
                double vw = v.getView().getWidth() * ds, vh = v.getView().getHeight() * ds
                int x = (int) Math.max(0, v.getCenterPixelX() - vw / 2)
                int y = (int) Math.max(0, v.getCenterPixelY() - vh / 2)
                int w = (int) Math.min(server.getWidth() - x, Math.ceil(vw))
                int h = (int) Math.min(server.getHeight() - y, Math.ceil(vh))
                return RegionRequest.createInstance(server.getPath(), 1.0, x, y, w, h)
            }
            if (mode == REGION_ANNOTATION) {
                def sel = v.getHierarchy().getSelectionModel().getSelectedObject()
                if (sel == null || !sel.isAnnotation() || sel.getROI() == null)
                    throw new IllegalStateException(tr('Select an annotation first, or choose a different save area.'))
                def roi = sel.getROI()
                int x = (int) Math.max(0, Math.floor(roi.getBoundsX()))
                int y = (int) Math.max(0, Math.floor(roi.getBoundsY()))
                int w = (int) Math.min(server.getWidth() - x, Math.ceil(roi.getBoundsWidth()))
                int h = (int) Math.min(server.getHeight() - y, Math.ceil(roi.getBoundsHeight()))
                return RegionRequest.createInstance(server.getPath(), 1.0, x, y, w, h)
            }
            return null   // whole image
        }

        def writeRendered = { File file, String mode ->
            def v = getCurrentViewer()
            def server = new RenderedImageServer.Builder(v)
                    .downsamples(1.0)
                    .layers(v.getOverlayLayers())
                    .build()
            try {
                def request = regionFor(v, server, mode)
                if (request == null)
                    ImageWriterTools.writeImage(server, file.getAbsolutePath())
                else
                    ImageWriterTools.writeImage(server, request, file.getAbsolutePath())
            } finally {
                server.close()
            }
        }

        /** Store the nearest-neighbour distance on each source cell as a measurement. */
        def writeMeasurements = {
            def name = "NN: ${state.exprSource} to ${state.exprTarget} (µm)".toString()
            def hierarchy = getCurrentViewer()?.getImageData()?.getHierarchy()
            if (hierarchy == null)
                return 0
            def detections = hierarchy.getDetectionObjects()
            for (PathObject det : detections)
                det.getMeasurementList().removeMeasurements(name)
            int n = 0
            for (def p : state.pairs) {
                double d = (double) p[2]
                if (Double.isNaN(d)) continue
                ((PathObject) p[0]).getMeasurementList().put(name, d)
                n++
            }
            // Measurements changed but the object tree did not, so fire the targeted
            // event rather than a full hierarchy update.
            hierarchy.fireObjectMeasurementsChangedEvent(hierarchy, detections)
            return n
        }

        def sanitize = { String s -> (s ?: 'x').replaceAll(/[^A-Za-z0-9_.\-]+/, '_') }

        // ---------------------------------------------------------------------------
        // UI
        // ---------------------------------------------------------------------------

        Platform.runLater {

            // Close a panel left over from a previous run and drop its overlay, so
            // running the script twice does not stack two layers of lines.
            for (Window w : new ArrayList<Window>(Window.getWindows())) {
                if (w instanceof Stage && (PANEL_TITLE == ((Stage) w).getTitle() || tr(PANEL_TITLE) == ((Stage) w).getTitle()))
                    ((Stage) w).close()
            }
            for (def v : qupath.getViewerManager().getAllViewers()) {
                v.getCustomOverlayLayers().removeIf({ o -> OVERLAY_TAG == o.getClass().getSimpleName() } as java.util.function.Predicate)
            }

            def activeViewer = getCurrentViewer()
            def overlay = new NearestNeighbourOverlay(activeViewer.getOverlayOptions())
            state.overlay = overlay
            activeViewer.getCustomOverlayLayers().add(overlay)

            def markers = Pheno.collectMarkers(activeViewer.getHierarchy().getDetectionObjects())
            // Exactly two phenotypes: this tool is inherently pairwise, so the selector
            // is fixed at two rows and offers no add button.
            def selector = new PhenotypeSelector(markers, false, [tr('First phenotype:'), tr('Second phenotype:')])
            // Sensible defaults for a typical immune/tumour panel
            selector.addRow(markers.find { it.equalsIgnoreCase('CD8') } ?: (markers ? markers[0] : null))
            selector.addRow(markers.find { it.equalsIgnoreCase('CD68') } ?: (markers.size() > 1 ? markers[1] : null))

            def colorA = new ColorPicker(FxColor.rgb(255, 0, 0))
            def colorB = new ColorPicker(FxColor.rgb(30, 120, 255))
            def colorLink = new ColorPicker(FxColor.WHITE)

            def comboDirection = new ComboBox<String>()
            comboDirection.getItems().setAll(DIR_A_TO_B, DIR_B_TO_A, DIR_MUTUAL)
            // Items stay English (compared in computeResult); only the display is translated.
            comboDirection.setConverter([toString: { String s -> s == null ? '' : tr(s) }, fromString: { String s -> s }] as javafx.util.StringConverter<String>)
            comboDirection.getSelectionModel().selectFirst()
            comboDirection.setMaxWidth(Double.MAX_VALUE)

            def sliderDot = new Slider(1, 8, 3)
            sliderDot.setShowTickMarks(true)
            sliderDot.setShowTickLabels(true)
            sliderDot.setMajorTickUnit(1)
            sliderDot.setMinorTickCount(0)
            sliderDot.setSnapToTicks(true)

            def sliderLine = new Slider(0.25, 4, 1)
            sliderLine.setShowTickMarks(true)
            sliderLine.setShowTickLabels(true)
            sliderLine.setMajorTickUnit(1)

            def spinnerMax = new Spinner<Double>()
            spinnerMax.setValueFactory(new SpinnerValueFactory.DoubleSpinnerValueFactory(0, 5000, 0, 10))
            spinnerMax.setEditable(true)
            spinnerMax.setPrefWidth(110)

            def cbLinks = new CheckBox(tr('Show links'))
            cbLinks.setSelected(true)

            def cbSaveData = new CheckBox(tr('Save data with image'))

            def comboRegion = new ComboBox<String>()
            comboRegion.getItems().setAll(REGION_WHOLE, REGION_VIEW, REGION_ANNOTATION)
            // Items stay English (compared in regionFor); only the display is translated.
            comboRegion.setConverter([toString: { String s -> s == null ? '' : tr(s) }, fromString: { String s -> s }] as javafx.util.StringConverter<String>)
            comboRegion.getSelectionModel().selectFirst()

            def labelStatus = new Label('')
            labelStatus.setWrapText(true)
            labelStatus.setMaxWidth(360)

            // Project navigation
            def project = qupath.getProject()
            def comboField = new ComboBox<String>()
            comboField.setMaxWidth(Double.MAX_VALUE)
            def entries = project == null ? [] : project.getImageList()
            entries.each { comboField.getItems().add(it.getImageName()) }
            def currentName = activeViewer.getImageData()?.getServer()?.getMetadata()?.getName()
            def currentEntry = entries.find { it.getImageName() == currentName }
            if (currentEntry != null)
                comboField.getSelectionModel().select(currentEntry.getImageName())
            else if (!comboField.getItems().isEmpty())
                comboField.getSelectionModel().selectFirst()

            def btnPrev = new Button('◀')
            def btnNext = new Button('▶')
            btnPrev.setMinWidth(38)
            btnNext.setMinWidth(38)
            btnPrev.setStyle('-fx-font-size: 13px;')
            btnNext.setStyle('-fx-font-size: 13px;')
            btnPrev.setTooltip(new javafx.scene.control.Tooltip(tr('Previous image')))
            btnNext.setTooltip(new javafx.scene.control.Tooltip(tr('Next image')))
            btnPrev.setDisable(entries.size() < 2)
            btnNext.setDisable(entries.size() < 2)
            comboField.setDisable(entries.isEmpty())

            def btnCompute = new Button(tr('Compute'))
            btnCompute.setMaxWidth(Double.MAX_VALUE)
            def btnStop = new Button(tr('Stop'))
            btnStop.setDisable(true)
            def cbAnnotOnly = new CheckBox(tr('Selected annotation only'))
            cbAnnotOnly.setSelected(true)

            // ---- compute + style wiring ----------------------------------------
            // Style-only changes (colours, sizes, links) just repaint — they never
            // recompute. Inputs that change the result (phenotype, direction, distance)
            // mark the panel stale and wait for Compute. The heavy work runs on a
            // background thread so the window never freezes and Stop can interrupt it.

            def suppress = [value: false]

            def fx2awt = { FxColor c ->
                new java.awt.Color((int) Math.round(c.getRed() * 255), (int) Math.round(c.getGreen() * 255),
                        (int) Math.round(c.getBlue() * 255))
            }

            def applyStyle = {
                def v = getCurrentViewer()
                if (v == null)
                    return
                // Re-attach after an image switch, which resets the custom layers
                if (!v.getCustomOverlayLayers().contains(overlay))
                    v.getCustomOverlayLayers().add(overlay)
                overlay.colorA = fx2awt(colorA.getValue())
                overlay.colorB = fx2awt(colorB.getValue())
                overlay.colorLink = fx2awt(colorLink.getValue())
                overlay.dotSize = sliderDot.getValue()
                overlay.lineWidth = sliderLine.getValue()
                overlay.showLinks = cbLinks.isSelected()
                v.repaintEntireImage()
            }

            def setBusy = { boolean b ->
                btnCompute.setDisable(b)
                btnStop.setDisable(!b)
            }

            def markStale = {
                if (!btnStop.isDisable())
                    return   // a run is in flight; leave its status alone
                labelStatus.setText(tr('Inputs changed — press Compute.'))
            }

            // Compute the result off the FX thread. Building the snapshot touches the
            // hierarchy, so that stays on FX; the nearest-neighbour work does not.
            def runCompute = {
                def v = getCurrentViewer()
                def imageData = v?.getImageData()
                if (imageData == null) {
                    labelStatus.setText(tr('No image open.'))
                    return
                }
                def exprs = selector.expressions()
                if (exprs.size() < 2) {
                    labelStatus.setText(tr('Select markers for both phenotypes. They must not be identical.'))
                    return
                }

                // Optionally limit the computation to the selected annotation(s).
                def clipRois = null
                if (cbAnnotOnly.isSelected()) {
                    def sel = imageData.getHierarchy().getSelectionModel().getSelectedObjects()
                            .findAll { it != null && it.isAnnotation() && it.getROI() != null }
                    if (!sel) {
                        labelStatus.setText(tr('Select an annotation first, or untick "Selected annotation only".'))
                        return
                    }
                    clipRois = sel.collect { it.getROI() }
                }

                // Abandon any run still in flight.
                state.cancelled?.set(true)
                state.worker?.interrupt()
                state.jobGen = (state.jobGen as int) + 1
                int gen = state.jobGen as int

                setBusy(true)
                labelStatus.setText(tr('Computing…'))
                applyStyle()

                if (state.snap == null || !state.snap.imageData.is(imageData) || state.snap.clip != clipRois)
                    state.snap = buildSnapshot(imageData, clipRois)
                def snap = state.snap

                def direction = comboDirection.getValue()
                double maxDist = (double) (spinnerMax.getValue() ?: 0d)
                def exprA = exprs[0], exprB = exprs[1]
                def cancelled = new java.util.concurrent.atomic.AtomicBoolean(false)
                state.cancelled = cancelled

                def worker = new Thread({
                    Map result = null
                    Throwable err = null
                    try {
                        result = computeResult(snap, exprA, exprB, direction, maxDist, cancelled)
                    } catch (Throwable t) {
                        err = t
                    }
                    def r = result, e = err
                    Platform.runLater {
                        if (gen != (state.jobGen as int))
                            return   // superseded by a newer run or a stop
                        setBusy(false)
                        if (cancelled.get()) { labelStatus.setText(tr('Stopped.')); return }
                        if (e != null) {
                            labelStatus.setText(tr('Compute failed: %s', e.getClass().getSimpleName()))
                            return
                        }
                        overlay.links = r.links ?: []
                        overlay.pointsA = r.ptsA ?: []
                        overlay.pointsB = r.ptsB ?: []
                        overlay.heatPoints = r.heat ?: []
                        overlay.heatMin = (double) (r.heatMin ?: 0d)
                        overlay.heatMax = (double) (r.heatMax ?: 1d)
                        state.pairs = r.pairs ?: []
                        state.exprSource = r.exprSource
                        state.exprTarget = r.exprTarget
                        state.exprA = exprA; state.exprB = exprB
                        state.countA = (r.countA ?: 0); state.countB = (r.countB ?: 0)
                        labelStatus.setText((String) r.status)
                        getCurrentViewer()?.repaintEntireImage()
                    }
                }, 'nn-explorer-compute')
                worker.setDaemon(true)
                state.worker = worker
                worker.start()
            }

            def stopCompute = {
                state.cancelled?.set(true)
                state.worker?.interrupt()
                state.jobGen = (state.jobGen as int) + 1
                setBusy(false)
                labelStatus.setText(tr('Stopped.'))
            }

            // Synchronous compute for batch export, where each field must finish before
            // its image is written. Runs on FX (a few seconds per field is fine for a
            // batch), still parallel inside.
            def computeSync = {
                def v = getCurrentViewer()
                def imageData = v?.getImageData()
                if (imageData == null)
                    return
                def exprs = selector.expressions()
                if (exprs.size() < 2)
                    return
                state.snap = buildSnapshot(imageData, null)   // batch export is always whole-image
                applyStyle()
                def r = computeResult(state.snap, exprs[0], exprs[1], comboDirection.getValue(),
                        (double) (spinnerMax.getValue() ?: 0d), new java.util.concurrent.atomic.AtomicBoolean(false))
                if (r != null) {
                    overlay.links = r.links ?: []
                    overlay.pointsA = r.ptsA ?: []
                    overlay.pointsB = r.ptsB ?: []
                    overlay.heatPoints = r.heat ?: []
                    overlay.heatMin = (double) (r.heatMin ?: 0d)
                    overlay.heatMax = (double) (r.heatMax ?: 1d)
                    state.pairs = r.pairs ?: []
                    state.exprSource = r.exprSource
                    state.exprTarget = r.exprTarget
                    labelStatus.setText((String) r.status)
                }
                v?.repaintEntireImage()
            }

            btnCompute.setOnAction({ e -> runCompute() })
            btnStop.setOnAction({ e -> stopCompute() })

            // Style controls: repaint only, no recompute.
            [colorA, colorB, colorLink].each { c -> c.valueProperty().addListener({ o, ov, nv -> applyStyle() }) }
            [sliderDot, sliderLine].each { s -> s.valueProperty().addListener({ o, ov, nv -> applyStyle() }) }
            cbLinks.selectedProperty().addListener({ o, ov, nv -> applyStyle() })

            // Result controls: wait for Compute rather than recomputing on every keystroke.
            comboDirection.valueProperty().addListener({ o, ov, nv -> markStale() })
            selector.onChange = { markStale() }
            spinnerMax.valueProperty().addListener({ o, ov, nv -> markStale() })
            cbAnnotOnly.selectedProperty().addListener({ o, ov, nv -> markStale() })

            def switchTo = { int index ->
                if (entries.isEmpty())
                    return
                int i = Math.max(0, Math.min(entries.size() - 1, index))
                suppress.value = true
                try {
                    comboField.getSelectionModel().select(i)
                } finally {
                    suppress.value = false
                }
                qupath.openImageEntry(entries.get(i))
                // New image: its snapshot is stale, runCompute rebuilds and draws.
                runCompute()
            }

            btnPrev.setOnAction({ e -> switchTo(comboField.getSelectionModel().getSelectedIndex() - 1) })
            btnNext.setOnAction({ e -> switchTo(comboField.getSelectionModel().getSelectedIndex() + 1) })
            comboField.valueProperty().addListener({ o, ov, nv ->
                if (suppress.value || nv == null)
                    return
                switchTo(comboField.getItems().indexOf(nv))
            })

            // ---- buttons --------------------------------------------------------

            def btnMeasure = new Button(tr('Write distances as measurements'))
            btnMeasure.setMaxWidth(Double.MAX_VALUE)
            btnMeasure.setOnAction({ e ->
                int n = writeMeasurements()
                Dialogs.showInfoNotification(tr(PANEL_TITLE),
                        tr('Wrote %s distance measurements. See Measure → Show measurement maps.', n))
            })

            def chooseDir = { String title ->
                def chooser = new DirectoryChooser()
                chooser.setTitle(title)
                return chooser.showDialog(qupath.getStage())
            }

            def btnSaveImage = new Button(tr('Save image'))
            btnSaveImage.setOnAction({ e ->
                def dir = chooseDir(tr('Choose an output folder'))
                if (dir == null)
                    return
                try {
                    def base = sanitize(getCurrentViewer()?.getImageData()?.getServer()?.getMetadata()?.getName()) +
                            '_' + sanitize(state.exprSource) + '_to_' + sanitize(state.exprTarget)
                    writeRendered(new File(dir, base + '.png'), comboRegion.getValue())
                    if (cbSaveData.isSelected())
                        writeCsv(new File(dir, base + '.csv'))
                    Dialogs.showInfoNotification(tr(PANEL_TITLE), tr('Saved to %s', dir.getName()))
                } catch (Exception ex) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), ex)
                }
            })

            def btnSaveAll = new Button(tr('Save all'))
            btnSaveAll.setDisable(entries.isEmpty())
            btnSaveAll.setOnAction({ e ->
                if (!Dialogs.showConfirmDialog(tr(PANEL_TITLE),
                        tr('Save all will open, compute and export every image in the project (%s images), one after another.', entries.size()) +
                        '\n\n' +
                        tr('Each image must already have its cells segmented and classified — any image without them will export an empty result.') +
                        '\n\n' +
                        tr('This can take a while. Continue?')))
                    return
                def dir = chooseDir(tr('Choose an output folder for all fields'))
                if (dir == null)
                    return
                btnSaveAll.setDisable(true)
                // Image loading has to happen on the FX thread, but blocking it in a
                // loop would freeze QuPath, so drive it from a background thread.
                Thread.start {
                    try {
                        for (def entry : entries) {
                            def latch = new CountDownLatch(1)
                            Platform.runLater {
                                try {
                                    qupath.openImageEntry(entry)
                                } finally {
                                    latch.countDown()
                                }
                            }
                            latch.await()
                            Thread.sleep(400)   // let the server finish opening
                            def latch2 = new CountDownLatch(1)
                            Platform.runLater {
                                try {
                                    computeSync()
                                    def base = sanitize(entry.getImageName()) + '_' +
                                            sanitize(state.exprSource) + '_to_' + sanitize(state.exprTarget)
                                    writeRendered(new File(dir, base + '.png'), REGION_WHOLE)
                                    if (cbSaveData.isSelected())
                                        writeCsv(new File(dir, base + '.csv'))
                                } finally {
                                    latch2.countDown()
                                }
                            }
                            latch2.await()
                        }
                        Platform.runLater {
                            Dialogs.showInfoNotification(tr(PANEL_TITLE), tr('Saved %s fields to %s', entries.size(), dir.getName()))
                        }
                    } catch (Exception ex) {
                        Platform.runLater { Dialogs.showErrorMessage(tr(PANEL_TITLE), ex) }
                    } finally {
                        Platform.runLater { btnSaveAll.setDisable(false) }
                    }
                }
            })

            // ---- layout ---------------------------------------------------------

            def labelled = { String text, javafx.scene.Node node ->
                def label = new Label(text)
                label.setMinWidth(120)
                def box = new HBox(6, label, node)
                box.setAlignment(Pos.CENTER_LEFT)
                HBox.setHgrow(node, Priority.ALWAYS)
                return box
            }

            def gridPhenotype = new GridPane()
            gridPhenotype.setHgap(8)
            gridPhenotype.setVgap(6)
            gridPhenotype.addRow(0, new Label(tr('Colour 1:')), colorA, new Label(tr('Colour 2:')), colorB)
            gridPhenotype.addRow(1, new Label(tr('Link colour:')), colorLink, cbLinks)

            def fieldBox = new HBox(6, btnPrev, comboField, btnNext)
            fieldBox.setAlignment(Pos.CENTER_LEFT)
            HBox.setHgrow(comboField, Priority.ALWAYS)

            def saveBox = new HBox(8, btnSaveImage, btnSaveAll, cbSaveData)
            saveBox.setAlignment(Pos.CENTER_LEFT)

            def computeBox = new HBox(8, btnCompute, btnStop, cbAnnotOnly)
            computeBox.setAlignment(Pos.CENTER_LEFT)
            HBox.setHgrow(btnCompute, Priority.ALWAYS)

            def root = new VBox(10)
            root.setPadding(new Insets(12))
            root.getChildren().addAll(
                    new Label(tr('Available markers: %s', markers.isEmpty() ? tr('(none)') : markers.join(', '))),
                    selector.node,
                    gridPhenotype,
                    new Separator(),
                    labelled(tr('Field:'), fieldBox),
                    new Separator(),
                    labelled(tr('Show nearest as:'), comboDirection),
                    labelled(tr('Max distance (µm):'), spinnerMax),
                    computeBox,
                    new Separator(),
                    labelled(tr('Dot size:'), sliderDot),
                    labelled(tr('Line width:'), sliderLine),
                    new Separator(),
                    btnMeasure,
                    labelled(tr('Save area:'), comboRegion),
                    saveBox,
                    new Separator(),
                    labelStatus
            )

            // A saved result is a single independently managed layer, not N annotations.
            def cbLivePreview = new CheckBox(qupath.ext.spatialtoolkit.Lang.t('Show live preview'))
            cbLivePreview.setSelected(true)
            cbLivePreview.selectedProperty().addListener({ o, a, b ->
                overlay.setOpacity(b ? 1d : 0d)
                activeViewer.repaintEntireImage()
            })
            def btnSaveLayer = new Button(qupath.ext.spatialtoolkit.Lang.t('Save result layer'))
            btnSaveLayer.disableProperty().bind(btnCompute.disableProperty())
            btnSaveLayer.setOnAction({ e ->
                if (state.snap == null || !state.snap.imageData.is(activeViewer.getImageData())) {
                    Dialogs.showErrorMessage(qupath.ext.spatialtoolkit.Lang.t(PANEL_TITLE), qupath.ext.spatialtoolkit.Lang.t('Compute a result for this image first.'))
                    return
                }
                qupath.ext.spatialtoolkit.SavedSpatialLayers.saveNearest(gui, activeViewer, overlay,
                        (String) state.exprSource, (String) state.exprTarget)
                if (!overlay.pointsA.isEmpty() || !overlay.pointsB.isEmpty()) cbLivePreview.setSelected(false)
            })
            def btnLayers = new Button(qupath.ext.spatialtoolkit.Lang.t('Saved result layers…'))
            btnLayers.setOnAction({ e -> qupath.ext.spatialtoolkit.SavedSpatialLayers.showManager(gui) })
            root.getChildren().add(new HBox(8, btnSaveLayer, cbLivePreview, btnLayers))

            def stage = new Stage()
            stage.setTitle(tr(PANEL_TITLE))
            stage.initOwner(qupath.getStage())
            stage.setScene(new Scene(root, 680, 680))
            stage.setOnHidden({ e ->
                stopCompute()
                for (def v : qupath.getViewerManager().getAllViewers()) {
                    v.getCustomOverlayLayers().remove(overlay)
                    v.repaintEntireImage()
                }
                state.overlay = null
            })
            if (present != null) present(stage, { !btnStop.isDisabled() || (btnSaveAll.isDisabled() && !entries.isEmpty()) })
            else stage.show()

            // Do not compute on open — the button is the whole point. Just attach the
            // (empty) overlay with the current style and prompt for Compute.
            applyStyle()
            labelStatus.setText(tr('Press Compute to draw links. Max distance 0 means no limit.'))
        }
    }
}
