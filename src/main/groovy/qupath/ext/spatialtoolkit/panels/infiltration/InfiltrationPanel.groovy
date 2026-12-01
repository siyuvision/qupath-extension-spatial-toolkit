package qupath.ext.spatialtoolkit.panels.infiltration

/**
 * Infiltration Analyzer for QuPath
 *
 * Select a tumour annotation and this splits it into concentric bands
 * (inside and outside the boundary), counts cells of each phenotype per band,
 * and plots an infiltration profile: cell density against signed distance to
 * the tumour boundary, negative inside and positive outside.
 *
 * The band geometry follows the approach in Pete Bankhead's "three regions"
 * post, generalised to any number of bands and clipped to the image bounds so
 * that densities are not diluted by area that falls off the slide.
 *
 * Densities, not raw counts, are plotted. Bands further from the boundary
 * cover more area, so raw counts systematically overstate what is far away.
 *
 * Tested against QuPath 0.7.0.
 */

import javafx.application.Platform
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Scene
import javafx.scene.chart.BarChart
import javafx.scene.chart.CategoryAxis
import javafx.scene.chart.LineChart
import javafx.scene.chart.NumberAxis
import javafx.scene.chart.XYChart
import javafx.scene.control.Button
import javafx.scene.control.CheckBox
import javafx.scene.control.ComboBox
import javafx.scene.control.Label
import javafx.scene.control.ScrollPane
import javafx.scene.control.Separator
import javafx.scene.control.Spinner
import javafx.scene.control.SpinnerValueFactory
import javafx.scene.control.TextField
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.DirectoryChooser
import javafx.stage.Stage
import javafx.stage.Window
import org.locationtech.jts.geom.Geometry
import org.locationtech.jts.geom.GeometryFactory
import org.locationtech.jts.geom.prep.PreparedGeometry
import org.locationtech.jts.geom.prep.PreparedGeometryFactory
import org.locationtech.jts.operation.distance.IndexedFacetDistance
import qupath.fx.dialogs.Dialogs
import qupath.lib.images.ImageData
import qupath.lib.objects.PathObject
import qupath.lib.objects.PathObjects
import qupath.lib.objects.PathObjectTools
import qupath.lib.objects.classes.PathClassTools
import qupath.lib.roi.GeometryTools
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
// Chinese text, keyed by the English it replaces.
// ---------------------------------------------------------------------------

class Zh {
    static final Map<String, String> M = [
        'Infiltration analyzer': '浸润分析',
        'Click a marker to cycle:  ✓ positive  →  – negative  →  blank (any)': '点击 marker 循环切换：✓ 阳性 → – 阴性 → 空白（不限）',
        'Phenotype %s': '表型 %s',
        '+  Add phenotype': '+  添加表型',
        '(nothing selected)': '（未选择）',
        'Phenotype %s duplicates an earlier row and was skipped.': '表型 %s 与前面的行重复，已跳过。',
        'Phenotype %s has nothing selected.': '表型 %s 没有选择任何 marker。',
        'Open an image before running this script.': '请先打开一张图像，再运行此脚本。',
        'No detections found. Run cell detection and classification first.': '未找到检测对象。请先运行细胞检测和分类。',
        'This image has no pixel size in microns, so band widths and densities cannot be computed.\nSet it in the Image tab first.': '此图像没有以微米为单位的像素尺寸，无法计算环带宽度和密度。\n请先在 Image 选项卡中设置。',
        'Tumour area %s mm²   |   %s': '肿瘤面积 %s mm²   |   %s',
        'No image open.': '未打开图像。',
        'Select a tumour annotation, then press "Use selected annotation".': '请选择一个肿瘤标注，然后点击“使用选中的标注”。',
        'The annotation being used was deleted. Select the new one and press "Use selected annotation".': '当前使用的标注已被删除。请选择新的标注，然后点击“使用选中的标注”。',
        'Enter at least one phenotype, e.g. CD8+': '请至少设置一个表型，例如 CD8+',
        'Inner %s': '内侧 %s',
        'Outer %s': '外侧 %s',
        '(none selected)': '（未选择）',
        'Use selected annotation': '使用选中的标注',
        'optional: name of a tissue annotation to clip to': '可选：用于裁剪的组织标注名称',
        'Signed distance to tumour boundary (µm)   ← inside | outside →': '到肿瘤边界的带符号距离（µm）   ← 肿瘤内 | 肿瘤外 →',
        'Density (cells/mm²)': '密度（细胞数/mm²）',
        'Infiltration profile': '浸润曲线',
        'Density per band': '各环带密度',
        'unnamed annotation': '未命名标注',
        'Select an annotation in the viewer first.': '请先在视图中选择一个标注。',
        'That is a band generated by this tool. Select the original tumour annotation.': '这是本工具生成的环带。请选择原始的肿瘤标注。',
        'Follow selection': '跟随选择',
        'Create band annotations': '创建环带标注',
        'Nothing computed yet.': '尚未计算任何结果。',
        'Created %s band annotations.': '已创建 %s 个环带标注。',
        'Write distances as measurements': '将距离写入测量值',
        'Wrote %s signed distances. See Measure → Show measurement maps.': '已写入 %s 个带符号距离。可在 Measure → Show measurement maps 中查看。',
        'Export CSV': '导出 CSV',
        'Choose an output folder': '选择输出文件夹',
        'Saved 2 CSV files to %s': '已将 2 个 CSV 文件保存到 %s',
        'width µm': '宽度 µm',
        'inner': '内侧',
        'outer': '外侧',
        'bin µm': '分箱 µm',
        'range ±µm': '范围 ±µm',
        'Available markers: %s': '可用 marker：%s',
        '(none)': '（无）',
        'Tumour region:': '肿瘤区：',
        'Phenotypes': '表型',
        'Bands:': '环带：',
        'Clip to annotation:': '裁剪到标注：',
        'Profile:': '曲线：',
        'Select a tumour annotation in the viewer, then press "Use selected annotation".': '请在视图中选择一个肿瘤标注，然后点击“使用选中的标注”。',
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
// Geometry: concentric bands around a boundary
// ---------------------------------------------------------------------------

class Bands {

    /**
     * Signed band edges in pixels, from the innermost band outwards.
     * Inside the tumour is negative, outside is positive, so a band running
     * from -300 to -150 px is the second ring in from the boundary.
     */
    static List<double[]> edges(double bandWidthPx, int nInner, int nOuter) {
        def out = []
        for (int i = nInner; i >= 1; i--)
            out.add([-i * bandWidthPx, -(i - 1) * bandWidthPx] as double[])
        for (int i = 0; i < nOuter; i++)
            out.add([i * bandWidthPx, (i + 1) * bandWidthPx] as double[])
        return out
    }

    /**
     * The region between two signed distances from the tumour boundary.
     * buffer(d) with negative d erodes, with positive d dilates, so the band
     * is simply the difference of the two buffers. Clipped to `clip` when given.
     */
    static Geometry band(Geometry tumour, double from, double to, Geometry clip) {
        def outer = to == 0d ? tumour : tumour.buffer(to)
        def inner = from == 0d ? tumour : tumour.buffer(from)
        def g = outer.difference(inner)
        if (clip != null && !g.isEmpty())
            g = g.intersection(clip)
        return g
    }

    /**
     * Human-readable label for a band, in microns, expressed as depth from the
     * boundary. Math.abs matters here: negating an edge that sits exactly on the
     * boundary yields -0.0, which would print as "-0".
     */
    static String label(double fromPx, double toPx, double pixelSize) {
        double a = fromPx * pixelSize, b = toPx * pixelSize
        if (b <= 0)
            return String.format('Inner %.0f–%.0f µm', Math.abs(b), Math.abs(a))
        return String.format('Outer %.0f–%.0f µm', Math.abs(a), Math.abs(b))
    }
}

class InfiltrationPanel {

    private static final PANEL_TITLE = 'Infiltration analyzer'
    private static final BAND_PREFIX = 'Band: '

    static void show(QuPathGUI gui, Closure present = null) {
        def tr = { String en, Object... args -> I18n.t(Zh.M, en, args) }

        // ---------------------------------------------------------------------------
        // Entry point checks
        // ---------------------------------------------------------------------------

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

        def calCheck = viewer.getImageData().getServer().getPixelCalibration()
        if (!calCheck.hasPixelSizeMicrons()) {
            Dialogs.showErrorMessage(tr(PANEL_TITLE),
                    tr('This image has no pixel size in microns, so band widths and densities cannot be computed.\nSet it in the Image tab first.'))
            return
        }

        // ---------------------------------------------------------------------------
        // Shared state
        // ---------------------------------------------------------------------------

        def state = [
                tumour     : null,      // PathObject of the selected tumour annotation
                regionRows : [],        // [label, phenotype, count, areaMm2, density]
                profileRows: [],        // [binStartUm, binEndUm, areaMm2, phenotype, count, density]
                distances  : [:],       // PathObject -> signed distance in microns
                tumourName : null,
                // Cached phenotype-independent work (bands, per-cell distances, bin areas),
                // rebuilt only when the annotation or geometry parameters change, so a
                // phenotype change only re-tallies. Plus each cell's markers by PathClass.
                geom       : null,
                markers    : null,
                markersImage: null,
        ]

        def pixelSizeOf = { ImageData imageData ->
            imageData.getServer().getPixelCalibration().getAveragedPixelSizeMicrons()
        }

        /** Image rectangle as a geometry, used to clip bands that run off the slide. */
        def imageGeometry = { ImageData imageData, plane ->
            def server = imageData.getServer()
            def roi = qupath.lib.roi.ROIs.createRectangleROI(0, 0, server.getWidth(), server.getHeight(), plane)
            return roi.getGeometry()
        }

        /** Optional tissue annotation to clip against, matched by name. */
        def tissueGeometry = { ImageData imageData, String name ->
            if (name == null || name.trim().isEmpty())
                return null
            def match = imageData.getHierarchy().getAnnotationObjects().find {
                name.equalsIgnoreCase(it.getName()) ||
                        (it.getPathClass() != null && name.equalsIgnoreCase(it.getPathClass().toString()))
            }
            return match?.getROI()?.getGeometry()
        }

        // ---------------------------------------------------------------------------
        // Core computation
        // ---------------------------------------------------------------------------

        /**
         * The heavy, phenotype-independent half: band geometries and areas, each cell's
         * signed distance to the boundary, and bin areas. All of this depends only on the
         * tumour annotation and the geometry parameters, so it is cached and reused across
         * phenotype changes. Returns a map the tally step reads.
         */
        def buildGeom = { ImageData imageData, PathObject tumour, double bandWidthUm, int nInner,
                          int nOuter, double binWidthUm, double profileRangeUm, String tissueName, def sig ->

            double pixelSize = pixelSizeOf(imageData)
            double areaPerPixelMm2 = pixelSize * pixelSize / 1_000_000d
            double bandWidthPx = bandWidthUm / pixelSize

            def plane = tumour.getROI().getImagePlane()
            Geometry tumourGeom = tumour.getROI().getGeometry()
            Geometry clip = imageGeometry(imageData, plane)
            def tissue = tissueGeometry(imageData, tissueName)
            if (tissue != null)
                clip = clip.intersection(tissue)

            // Only cells near the tumour can land in a band or a profile bin; the rest are
            // irrelevant. Pre-filter with the tumour bounding box grown by the analysis
            // reach (outermost band or profile range) — a cheap rectangle test — so the
            // distance computation and tallies run on a few thousand cells, not the whole
            // slide. The inward reach is covered already: interior cells sit in the box.
            def troi = tumour.getROI()
            double reachPx = Math.max(nOuter * bandWidthPx, profileRangeUm / pixelSize) + bandWidthPx
            double bxMin = troi.getBoundsX() - reachPx
            double byMin = troi.getBoundsY() - reachPx
            double bxMax = troi.getBoundsX() + troi.getBoundsWidth() + reachPx
            double byMax = troi.getBoundsY() + troi.getBoundsHeight() + reachPx
            def detections = new ArrayList<PathObject>()
            for (PathObject det : imageData.getHierarchy().getDetectionObjects()) {
                def r = det.getROI()
                if (r == null) continue
                double cx = r.getCentroidX(), cy = r.getCentroidY()
                if (cx < bxMin || cx > bxMax || cy < byMin || cy > byMax) continue
                detections.add(det)
            }

            // ---- Bands (geometry, label, area, ROI) ------------------------------
            def bandEdges = Bands.edges(bandWidthPx, nInner, nOuter)
            def bandGeoms = []
            def bandLabels = []
            def bandAreas = []
            def bandROIs = []
            for (double[] edge : bandEdges) {
                def g = Bands.band(tumourGeom, edge[0], edge[1], clip)
                bandGeoms.add(g)
                bandLabels.add(Bands.label(edge[0], edge[1], pixelSize))
                bandAreas.add(g.isEmpty() ? 0d : g.getArea() * areaPerPixelMm2)
                bandROIs.add(g.isEmpty() ? null : GeometryTools.geometryToROI(g, plane))
            }

            // ---- Signed distance for every cell ----------------------------------
            // IndexedFacetDistance indexes the boundary once; PreparedGeometry answers
            // contains() quickly. Negative inside the tumour.
            def boundary = tumourGeom.getBoundary()
            def facet = new IndexedFacetDistance(boundary)
            PreparedGeometry prepared = PreparedGeometryFactory.prepare(tumourGeom)
            def gf = new GeometryFactory()
            def distances = [:]
            for (PathObject det : detections) {
                def roi = det.getROI()
                if (roi == null) continue
                def pt = gf.createPoint(new org.locationtech.jts.geom.Coordinate(roi.getCentroidX(), roi.getCentroidY()))
                double d = facet.distance(pt) * pixelSize
                distances[det] = prepared.contains(pt) ? -d : d
            }

            // ---- Bin areas -------------------------------------------------------
            int nBins = (int) Math.max(2, Math.round(2 * profileRangeUm / binWidthUm))
            double startUm = -profileRangeUm
            def binAreas = new double[nBins]
            for (int i = 0; i < nBins; i++) {
                double fromUm = startUm + i * binWidthUm
                double toUm = fromUm + binWidthUm
                def g = Bands.band(tumourGeom, fromUm / pixelSize, toUm / pixelSize, clip)
                binAreas[i] = g.isEmpty() ? 0d : g.getArea() * areaPerPixelMm2
            }

            return [sig: sig, plane: plane, detections: detections, distances: distances,
                    bandGeoms: bandGeoms, bandLabels: bandLabels, bandAreas: bandAreas, bandROIs: bandROIs,
                    nBins: nBins, startUm: startUm, binWidthUm: binWidthUm, binAreas: binAreas,
                    tumourAreaMm2: tumourGeom.getArea() * areaPerPixelMm2]
        }

        /** Each cell's markers, one lookup per PathClass rather than per cell. */
        def markersByClass = { detections ->
            def m = new HashMap<Object, Set<String>>()
            for (PathObject det : detections) {
                def pc = det.getPathClass()
                if (!m.containsKey(pc))
                    m.put(pc, Pheno.markersOf(det))
            }
            return m
        }

        /**
         * The light, phenotype-dependent half: which cells match each phenotype, the
         * per-band counts, and the distance-binned profile. Reads the cached geometry, so
         * changing a phenotype only runs this. Returns what the UI renders.
         */
        def tally = { Map geom, Map terms, Map markers ->
            def detections = geom.detections

            def membership = [:]
            for (String p : terms.keySet())
                membership[p] = new ArrayList<PathObject>()
            for (PathObject det : detections) {
                if (det.getROI() == null) continue
                def mk = markers.get(det.getPathClass())
                if (mk == null) mk = Pheno.markersOf(det)
                for (def e : terms.entrySet()) {
                    if (Pheno.matches(mk, e.value))
                        membership[e.key].add(det)
                }
            }

            def regionRows = []
            def bandSeries = [:]
            for (String p : terms.keySet())
                bandSeries[p] = []
            for (int b = 0; b < geom.bandGeoms.size(); b++) {
                def roi = geom.bandROIs[b]
                double areaMm2 = geom.bandAreas[b]
                for (String p : terms.keySet()) {
                    int count = roi != null ? PathObjectTools.filterByROIContainsCentroid(roi, membership[p]).size() : 0
                    double density = areaMm2 > 0 ? count / areaMm2 : 0d
                    regionRows.add([geom.bandLabels[b], p, count, areaMm2, density])
                    bandSeries[p].add([geom.bandLabels[b], density])
                }
            }

            def distances = geom.distances
            int nBins = (int) geom.nBins
            double startUm = (double) geom.startUm, binWidthUm = (double) geom.binWidthUm
            double[] binAreas = (double[]) geom.binAreas
            def profileRows = []
            def profileSeries = [:]
            for (def e : terms.entrySet()) {
                String p = e.key
                def counts = new int[nBins]
                for (PathObject det : membership[p]) {
                    Double d = distances[det]
                    if (d == null) continue
                    int idx = (int) Math.floor((d - startUm) / binWidthUm)
                    if (idx >= 0 && idx < nBins)
                        counts[idx]++
                }
                def pts = []
                for (int i = 0; i < nBins; i++) {
                    double fromUm = startUm + i * binWidthUm
                    double density = binAreas[i] > 0 ? counts[i] / binAreas[i] : 0d
                    profileRows.add([fromUm, fromUm + binWidthUm, binAreas[i], p, counts[i], density])
                    if (binAreas[i] > 0)
                        pts.add([fromUm + binWidthUm / 2d, density])
                }
                profileSeries[p] = pts
            }

            state.regionRows = regionRows
            state.profileRows = profileRows

            def counts = terms.keySet().collect { "${it}: ${membership[it].size()}" }.join('   ')
            def status = tr('Tumour area %s mm²   |   %s', String.format('%.3f', geom.tumourAreaMm2), counts)
            return [status: status, bandSeries: bandSeries, profileSeries: profileSeries,
                    bandLabels: geom.bandLabels, bandGeoms: geom.bandGeoms, plane: geom.plane]
        }

        /**
         * Orchestrate: reuse the cached geometry when only the phenotype changed, rebuild
         * it when the annotation or a geometry parameter changed, then tally.
         * Returns [status, bandSeries, profileSeries] for the UI to render.
         */
        def recompute = { List<String> phenotypes, double bandWidthUm, int nInner, int nOuter,
                          double binWidthUm, double profileRangeUm, String tissueName ->

            def v = getCurrentViewer()
            def imageData = v?.getImageData()
            if (imageData == null)
                return [status: tr('No image open.')]

            def tumour = state.tumour
            if (tumour == null || tumour.getROI() == null)
                return [status: tr('Select a tumour annotation, then press "Use selected annotation".')]

            // Holding a reference to the annotation is not enough: deleting it from the
            // hierarchy leaves this reference alive, and we would silently keep
            // measuring the geometry of a region that no longer exists.
            if (!PathObjectTools.hierarchyContainsObject(imageData.getHierarchy(), tumour)) {
                state.tumour = null
                state.geom = null
                return [status: tr('The annotation being used was deleted. Select the new one and press "Use selected annotation".')]
            }

            def terms = [:]
            for (String p : phenotypes) {
                def t = Pheno.parseExpression(p)
                if (t != null)
                    terms[p] = t
            }
            if (terms.isEmpty())
                return [status: tr('Enter at least one phenotype, e.g. CD8+')]

            // Rebuild the heavy geometry only when its inputs changed; otherwise reuse it
            // so a phenotype change just re-tallies. ROIs are immutable, so editing or
            // moving the annotation swaps in a new ROI object — keying on its identity
            // makes the cache notice the edit and rebuild.
            def sig = [System.identityHashCode(imageData), System.identityHashCode(tumour),
                       System.identityHashCode(tumour.getROI()),
                       bandWidthUm, nInner, nOuter, binWidthUm, profileRangeUm, tissueName]
            if (state.geom == null || state.geom.sig != sig) {
                state.geom = buildGeom(imageData, tumour, bandWidthUm, nInner, nOuter,
                        binWidthUm, profileRangeUm, tissueName, sig)
                state.distances = state.geom.distances
            }
            if (state.markers == null || !imageData.is(state.markersImage)) {
                state.markers = markersByClass(state.geom.detections)
                state.markersImage = imageData
            }
            state.tumourName = tumour.getName() ?: (tumour.getPathClass()?.toString() ?: 'tumour')

            return tally(state.geom, terms, state.markers)
        }

        // ---------------------------------------------------------------------------
        // Outputs
        // ---------------------------------------------------------------------------

        def createBandAnnotations = { def result, double bandWidthUm ->
            def v = getCurrentViewer()
            def hierarchy = v.getImageData().getHierarchy()
            // Replace any bands from a previous run rather than stacking new ones
            def stale = hierarchy.getAnnotationObjects().findAll { it.getName()?.startsWith(BAND_PREFIX) }
            if (!stale.isEmpty())
                hierarchy.removeObjects(stale, true)

            def created = []
            def geoms = result.bandGeoms
            def labels = result.bandLabels
            for (int i = 0; i < geoms.size(); i++) {
                def g = geoms[i]
                if (g == null || g.isEmpty())
                    continue
                def ann = PathObjects.createAnnotationObject(GeometryTools.geometryToROI(g, result.plane))
                ann.setName(BAND_PREFIX + labels[i])
                // Inner bands cool, outer bands warm; no classification is set, since
                // that would interfere with training cell classifiers later.
                boolean inner = labels[i].startsWith('Inner')
                int shade = (int) (90 + 140.0 * i / Math.max(geoms.size() - 1, 1))
                ann.setColor(inner ? qupath.lib.common.ColorTools.packRGB(40, 90, shade)
                        : qupath.lib.common.ColorTools.packRGB(shade, 110, 40))
                ann.setLocked(true)
                created.add(ann)
            }
            if (!created.isEmpty()) {
                hierarchy.addObjects(created)
                hierarchy.fireHierarchyChangedEvent(hierarchy)
            }
            return created.size()
        }

        def writeMeasurements = {
            def hierarchy = getCurrentViewer()?.getImageData()?.getHierarchy()
            if (hierarchy == null || state.distances.isEmpty())
                return 0
            def name = "Infiltration: signed distance to ${state.tumourName} (µm)".toString()
            def detections = hierarchy.getDetectionObjects()
            for (PathObject det : detections)
                det.getMeasurementList().removeMeasurements(name)
            int n = 0
            for (def e : state.distances.entrySet()) {
                e.key.getMeasurementList().put(name, (double) e.value)
                n++
            }
            // Measurements changed but the object tree did not
            hierarchy.fireObjectMeasurementsChangedEvent(hierarchy, detections)
            return n
        }

        def esc = { String s -> '"' + (s ?: '').replace('"', '""') + '"' }

        def writeRegionCsv = { File file, String imageName ->
            def sb = new StringBuilder('image,band,phenotype,count,area_mm2,density_per_mm2\n')
            for (def r : state.regionRows) {
                sb.append(esc(imageName)).append(',').append(esc((String) r[0])).append(',')
                        .append(esc((String) r[1])).append(',').append(r[2]).append(',')
                        .append(String.format('%.6f', r[3])).append(',')
                        .append(String.format('%.3f', r[4])).append('\n')
            }
            file.setText(sb.toString(), 'UTF-8')
        }

        def writeProfileCsv = { File file, String imageName ->
            def sb = new StringBuilder('image,bin_start_um,bin_end_um,area_mm2,phenotype,count,density_per_mm2\n')
            for (def r : state.profileRows) {
                sb.append(esc(imageName)).append(',')
                        .append(String.format('%.1f', r[0])).append(',')
                        .append(String.format('%.1f', r[1])).append(',')
                        .append(String.format('%.6f', r[2])).append(',')
                        .append(esc((String) r[3])).append(',').append(r[4]).append(',')
                        .append(String.format('%.3f', r[5])).append('\n')
            }
            file.setText(sb.toString(), 'UTF-8')
        }

        // ---------------------------------------------------------------------------
        // UI
        // ---------------------------------------------------------------------------

        Platform.runLater {

            for (Window w : new ArrayList<Window>(Window.getWindows())) {
                if (w instanceof Stage && (PANEL_TITLE == ((Stage) w).getTitle() || Zh.M[PANEL_TITLE] == ((Stage) w).getTitle()))
                    ((Stage) w).close()
            }

            def activeViewer = getCurrentViewer()
            def markers = Pheno.collectMarkers(activeViewer.getHierarchy().getDetectionObjects())

            def labelTumour = new Label(tr('(none selected)'))
            labelTumour.setWrapText(true)
            def btnUseSelected = new Button(tr('Use selected annotation'))

            def selector = new PhenotypeSelector(markers, true, [])
            // Start with a couple of single-marker phenotypes so the panel is useful immediately
            if (markers.isEmpty())
                selector.addRow(null)
            else {
                selector.addRow(markers.find { it.equalsIgnoreCase('CD8') } ?: markers[0])
                if (markers.size() > 1)
                    selector.addRow(markers.find { it.equalsIgnoreCase('CK') } ?: markers[1])
            }

            def spinBand = new Spinner<Double>()
            spinBand.setValueFactory(new SpinnerValueFactory.DoubleSpinnerValueFactory(10, 2000, 150, 25))
            spinBand.setEditable(true)
            spinBand.setPrefWidth(100)

            def spinInner = new Spinner<Integer>()
            spinInner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 10, 1))
            spinInner.setPrefWidth(70)

            def spinOuter = new Spinner<Integer>()
            spinOuter.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 10, 1))
            spinOuter.setPrefWidth(70)

            def spinBin = new Spinner<Double>()
            spinBin.setValueFactory(new SpinnerValueFactory.DoubleSpinnerValueFactory(5, 500, 25, 5))
            spinBin.setEditable(true)
            spinBin.setPrefWidth(100)

            def spinRange = new Spinner<Double>()
            spinRange.setValueFactory(new SpinnerValueFactory.DoubleSpinnerValueFactory(50, 5000, 300, 50))
            spinRange.setEditable(true)
            spinRange.setPrefWidth(100)

            def fieldTissue = new TextField('')
            fieldTissue.setPromptText(tr('optional: name of a tissue annotation to clip to'))

            def labelStatus = new Label('')
            labelStatus.setWrapText(true)

            // Charts
            def xAxis = new NumberAxis()
            xAxis.setLabel(tr('Signed distance to tumour boundary (µm)   ← inside | outside →'))
            def yAxis = new NumberAxis()
            yAxis.setLabel(tr('Density (cells/mm²)'))
            def lineChart = new LineChart<Number, Number>(xAxis, yAxis)
            lineChart.setTitle(tr('Infiltration profile'))
            lineChart.setCreateSymbols(false)
            lineChart.setAnimated(false)
            lineChart.setPrefHeight(280)

            def bx = new CategoryAxis()
            def by = new NumberAxis()
            by.setLabel(tr('Density (cells/mm²)'))
            def barChart = new BarChart<String, Number>(bx, by)
            barChart.setTitle(tr('Density per band'))
            barChart.setAnimated(false)
            barChart.setPrefHeight(260)

            def lastResult = [value: null]

            // Band labels stay English in annotation names and CSVs; translate only the chart's categories
            def bandText = { String s ->
                if (s.startsWith('Inner '))
                    return tr('Inner %s', s.substring(6))
                if (s.startsWith('Outer '))
                    return tr('Outer %s', s.substring(6))
                return s
            }

            def refresh = {
                def phenotypes = selector.expressions()
                def result = recompute(phenotypes,
                        (double) spinBand.getValue(), (int) spinInner.getValue(), (int) spinOuter.getValue(),
                        (double) spinBin.getValue(), (double) spinRange.getValue(),
                        fieldTissue.getText())
                lastResult.value = result
                labelStatus.setText((String) result.status)

                lineChart.getData().clear()
                barChart.getData().clear()
                if (result.profileSeries == null)
                    return

                result.profileSeries.each { name, pts ->
                    def s = new XYChart.Series<Number, Number>()
                    s.setName((String) name)
                    pts.each { p -> s.getData().add(new XYChart.Data<Number, Number>((Number) p[0], (Number) p[1])) }
                    lineChart.getData().add(s)
                }
                result.bandSeries.each { name, rows ->
                    def s = new XYChart.Series<String, Number>()
                    s.setName((String) name)
                    rows.each { r -> s.getData().add(new XYChart.Data<String, Number>(bandText((String) r[0]), (Number) r[1])) }
                    barChart.getData().add(s)
                }
            }

            // Coalesce bursts — dragging a spinner, or editing/moving the annotation which
            // fires a stream of hierarchy events — into one refresh a beat later, so the
            // heavy rebuild runs once when things settle rather than on every increment.
            def pause = new javafx.animation.PauseTransition(javafx.util.Duration.millis(250))
            pause.setOnFinished({ e -> refresh() })
            def scheduleRefresh = { pause.playFromStart() }

            /** True if this object can serve as the tumour region. */
            def usableAsTumour = { PathObject o ->
                o != null && o.isAnnotation() && o.getROI() != null && !o.getROI().isEmpty() &&
                        !(o.getName()?.startsWith(BAND_PREFIX))
            }

            def adopt = { PathObject sel ->
                state.tumour = sel
                labelTumour.setText((sel.getName() ?: sel.getPathClass()?.toString() ?: tr('unnamed annotation')) +
                        String.format('   (%.3f mm²)', sel.getROI().getArea() *
                                Math.pow(pixelSizeOf(getCurrentViewer().getImageData()), 2) / 1_000_000d))
                refresh()
            }

            btnUseSelected.setOnAction({ e ->
                def sel = getCurrentViewer()?.getHierarchy()?.getSelectionModel()?.getSelectedObject()
                if (sel == null || !sel.isAnnotation() || sel.getROI() == null || sel.getROI().isEmpty()) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Select an annotation in the viewer first.'))
                    return
                }
                if (sel.getName()?.startsWith(BAND_PREFIX)) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('That is a band generated by this tool. Select the original tumour annotation.'))
                    return
                }
                adopt(sel)
            })

            // Follow the viewer selection, so redrawing a region and clicking it is
            // enough -- no need to remember to press the button again. Bands generated
            // by this tool are ignored, as is deselecting.
            def cbFollow = new CheckBox(tr('Follow selection'))
            cbFollow.setSelected(true)
            def selectionListener = { PathObject nowSelected, PathObject previous, Collection all ->
                Platform.runLater {
                    if (!cbFollow.isSelected())
                        return
                    if (usableAsTumour(nowSelected) && !nowSelected.is(state.tumour))
                        adopt(nowSelected)
                }
            } as qupath.lib.objects.hierarchy.events.PathObjectSelectionListener
            activeViewer.getHierarchy().getSelectionModel().addPathObjectSelectionListener(selectionListener)

            // Editing or moving the annotation does not change the selection, so also react
            // to hierarchy changes. The signature keys on the ROI identity, so a genuine
            // edit rebuilds; our own band annotations only trigger a cheap re-tally.
            def hierarchyListener = { event ->
                Platform.runLater {
                    if (state.tumour != null)
                        scheduleRefresh()
                }
            } as qupath.lib.objects.hierarchy.events.PathObjectHierarchyListener
            activeViewer.getHierarchy().addListener(hierarchyListener)

            [spinBand, spinInner, spinOuter, spinBin, spinRange].each { sp ->
                sp.valueProperty().addListener({ o, ov, nv -> scheduleRefresh() })
            }
            selector.onChange = { scheduleRefresh() }
            fieldTissue.setOnAction({ e -> scheduleRefresh() })

            def btnBands = new Button(tr('Create band annotations'))
            btnBands.setOnAction({ e ->
                if (lastResult.value?.bandGeoms == null) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Nothing computed yet.'))
                    return
                }
                int n = createBandAnnotations(lastResult.value, (double) spinBand.getValue())
                Dialogs.showInfoNotification(tr(PANEL_TITLE), tr('Created %s band annotations.', n))
            })

            def btnMeasure = new Button(tr('Write distances as measurements'))
            btnMeasure.setOnAction({ e ->
                int n = writeMeasurements()
                Dialogs.showInfoNotification(tr(PANEL_TITLE),
                        tr('Wrote %s signed distances. See Measure → Show measurement maps.', n))
            })

            def btnExport = new Button(tr('Export CSV'))
            btnExport.setOnAction({ e ->
                if (state.regionRows.isEmpty()) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), tr('Nothing computed yet.'))
                    return
                }
                def chooser = new DirectoryChooser()
                chooser.setTitle(tr('Choose an output folder'))
                def dir = chooser.showDialog(qupath.getStage())
                if (dir == null)
                    return
                try {
                    def imageName = getCurrentViewer()?.getImageData()?.getServer()?.getMetadata()?.getName() ?: ''
                    def base = imageName.replaceAll(/[^A-Za-z0-9_.\-]+/, '_')
                    writeRegionCsv(new File(dir, base + '_infiltration_regions.csv'), imageName)
                    writeProfileCsv(new File(dir, base + '_infiltration_profile.csv'), imageName)
                    Dialogs.showInfoNotification(tr(PANEL_TITLE), tr('Saved 2 CSV files to %s', dir.getName()))
                } catch (Exception ex) {
                    Dialogs.showErrorMessage(tr(PANEL_TITLE), ex)
                }
            })

            // ---- layout ---------------------------------------------------------

            def row = { String text, javafx.scene.Node... nodes ->
                def label = new Label(text)
                label.setMinWidth(150)
                def box = new HBox(6)
                box.setAlignment(Pos.CENTER_LEFT)
                box.getChildren().add(label)
                box.getChildren().addAll(nodes)
                return box
            }

            def tumourBox = new HBox(8, btnUseSelected, cbFollow, labelTumour)
            tumourBox.setAlignment(Pos.CENTER_LEFT)

            def bandBox = new HBox(6, new Label(tr('width µm')), spinBand,
                    new Label(tr('inner')), spinInner, new Label(tr('outer')), spinOuter)
            bandBox.setAlignment(Pos.CENTER_LEFT)

            def binBox = new HBox(6, new Label(tr('bin µm')), spinBin, new Label(tr('range ±µm')), spinRange)
            binBox.setAlignment(Pos.CENTER_LEFT)

            def buttons = new HBox(8, btnBands, btnMeasure, btnExport)
            buttons.setAlignment(Pos.CENTER_LEFT)

            def controls = new VBox(8)
            controls.setPadding(new Insets(12))
            controls.getChildren().addAll(
                    new Label(tr('Available markers: %s', markers.isEmpty() ? tr('(none)') : markers.join(', '))),
                    row(tr('Tumour region:'), tumourBox),
                    new Separator(),
                    new Label(tr('Phenotypes')),
                    selector.node,
                    new Separator(),
                    row(tr('Bands:'), bandBox),
                    row(tr('Clip to annotation:'), fieldTissue),
                    new Separator(),
                    row(tr('Profile:'), binBox),
                    new Separator(),
                    buttons,
                    labelStatus
            )

            def root = new VBox(4, controls, lineChart, barChart)
            def scroll = new ScrollPane(root)
            scroll.setFitToWidth(true)

            def btnSaveLayer = new Button(qupath.ext.spatialtoolkit.Lang.t('Save result layer'))
            btnSaveLayer.setOnAction({ e ->
                qupath.ext.spatialtoolkit.SavedSpatialLayers.saveInfiltration(gui, activeViewer,
                        lastResult.value, (String) (state.tumourName ?: 'tumour'))
            })
            def btnLayers = new Button(qupath.ext.spatialtoolkit.Lang.t('Saved result layers…'))
            btnLayers.setOnAction({ e -> qupath.ext.spatialtoolkit.SavedSpatialLayers.showManager(gui) })
            controls.getChildren().add(new HBox(8, btnSaveLayer, btnLayers))

            def stage = new Stage()
            stage.setTitle(tr(PANEL_TITLE))
            stage.initOwner(qupath.getStage())
            stage.setScene(new Scene(scroll, 860, 900))
            stage.setOnHidden({ e ->
                activeViewer.getHierarchy().getSelectionModel()
                        .removePathObjectSelectionListener(selectionListener)
                activeViewer.getHierarchy().removeListener(hierarchyListener)
            })
            if (present != null) present(stage, { false })
            else stage.show()

            // Pick up an annotation that is already selected
            def sel = activeViewer.getHierarchy().getSelectionModel().getSelectedObject()
            if (sel != null && sel.isAnnotation() && sel.getROI() != null && !sel.getName()?.startsWith(BAND_PREFIX))
                btnUseSelected.fire()
            else
                labelStatus.setText(tr('Select a tumour annotation in the viewer, then press "Use selected annotation".'))
        }
    }
}
