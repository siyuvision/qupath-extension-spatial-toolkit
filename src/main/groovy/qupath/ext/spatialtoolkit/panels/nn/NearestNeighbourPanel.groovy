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
import static qupath.lib.gui.scripting.QPEx.getCurrentViewer
import static qupath.lib.gui.scripting.QPEx.getQuPath
import qupath.lib.gui.QuPathGUI



// ---------------------------------------------------------------------------
// Overlay: draws the dots and links. Coordinates are full-resolution image
// pixels; stroke widths and dot radii are scaled by the downsample so they keep
// a constant on-screen size at any zoom level.
// ---------------------------------------------------------------------------

class NearestNeighbourOverlay extends AbstractOverlay {

    List<double[]> links = new ArrayList<>()      // [x1, y1, x2, y2]
    List<double[]> pointsA = new ArrayList<>()    // [x, y]
    List<double[]> pointsB = new ArrayList<>()

    java.awt.Color colorA = java.awt.Color.RED
    java.awt.Color colorB = new java.awt.Color(30, 120, 255)
    java.awt.Color colorLink = java.awt.Color.WHITE

    double dotSize = 3.0        // on-screen radius, pixels
    double lineWidth = 1.0      // on-screen stroke width, pixels
    boolean showLinks = true

    NearestNeighbourOverlay(OverlayOptions options) {
        super(options)
        setOpacity(1.0)
    }

    @Override
    void paintOverlay(Graphics2D g, ImageRegion region, double downsample,
                      ImageData<BufferedImage> imageData, boolean paintCompletely) {

        if (links.isEmpty() && pointsA.isEmpty() && pointsB.isEmpty())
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
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2d.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
            setAlphaComposite(g2d)

            // Links first, so the dots sit on top of the line ends
            if (showLinks && !links.isEmpty()) {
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

            paintDots(g2d, pointsB, colorB, radius, x0, y0, x1, y1)
            paintDots(g2d, pointsA, colorA, radius, x0, y0, x1, y1)

        } finally {
            g2d.dispose()
        }
    }

    private static void paintDots(Graphics2D g2d, List<double[]> pts, java.awt.Color color,
                                  double radius, double x0, double y0, double x1, double y1) {
        if (pts.isEmpty())
            return
        g2d.setColor(color)
        def ellipse = new Ellipse2D.Double()
        for (double[] p : pts) {
            if (p[0] < x0 || p[0] > x1 || p[1] < y0 || p[1] > y1) continue
            ellipse.setFrame(p[0] - radius, p[1] - radius, radius * 2, radius * 2)
            g2d.fill(ellipse)
        }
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
            // hit closer than that is already optimal.
            if (best >= 0) {
                double reach = ring * cellSize
                if (reach * reach >= bestD2) break
            }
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
                'Click a marker to cycle:  ✓ positive  →  – negative  →  blank (any)')
        legend.setStyle('-fx-font-size: 10px; -fx-text-fill: #666;')
        warning.setStyle('-fx-font-size: 11px; -fx-text-fill: #c0392b;')
        warning.setWrapText(true)

        node.getChildren().add(legend)
        node.getChildren().add(rowsBox)

        if (allowAdd) {
            def btnAdd = new javafx.scene.control.Button('+  Add phenotype')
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
            r.name.setText(allowAdd ? "Phenotype ${i + 1}" :
                    (i < fixedLabels.size() ? fixedLabels[i] : "Phenotype ${i + 1}"))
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
            r.expr.setText(e.isEmpty() ? '(nothing selected)' : e)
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
            msgs.add("Phenotype ${dupes.join(', ')} duplicates an earlier row and was skipped.")
        if (!empties.isEmpty() && empties.size() < rows.size())
            msgs.add("Phenotype ${empties.join(', ')} has nothing selected.")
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

    static void show(QuPathGUI gui) {
        // ---------------------------------------------------------------------------
        // Entry point checks
        // ---------------------------------------------------------------------------

        def qupath = gui
        def viewer = getCurrentViewer()
        if (viewer == null || viewer.getImageData() == null) {
            Dialogs.showErrorMessage(PANEL_TITLE, 'Open an image before running this script.')
            return
        }
        if (viewer.getHierarchy().getDetectionObjects().isEmpty()) {
            Dialogs.showErrorMessage(PANEL_TITLE, 'No detections found. Run cell detection and classification first.')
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
        ]

        def pixelSize = { ImageData imageData ->
            def cal = imageData.getServer().getPixelCalibration()
            if (!cal.hasPixelSizeMicrons())
                return [1.0d, 1.0d, false]
            return [cal.getPixelWidthMicrons(), cal.getPixelHeightMicrons(), true]
        }

        /**
         * Recompute the nearest-neighbour pairs for the current image and push them
         * into the overlay. Returns a short status string.
         */
        def recompute = { String exprTextA, String exprTextB, String direction, double maxDistMicrons ->

            def v = getCurrentViewer()
            def imageData = v?.getImageData()
            if (imageData == null)
                return 'No image open.'

            def termsA = Pheno.parseExpression(exprTextA)
            def termsB = Pheno.parseExpression(exprTextB)
            if (termsA == null || termsB == null)
                return 'Enter a phenotype for both boxes, e.g. CD8+ and CD68+'

            def (double pw, double ph, boolean calibrated) = pixelSize(imageData)

            def detections = imageData.getHierarchy().getDetectionObjects()
            def listA = new ArrayList<PathObject>()
            def listB = new ArrayList<PathObject>()
            for (PathObject det : detections) {
                if (det.getROI() == null) continue
                def markers = Pheno.markersOf(det)
                if (Pheno.matches(markers, termsA)) listA.add(det)
                if (Pheno.matches(markers, termsB)) listB.add(det)
            }

            state.countA = listA.size()
            state.countB = listB.size()
            state.exprA = exprTextA
            state.exprB = exprTextB

            if (listA.isEmpty() || listB.isEmpty()) {
                state.pairs = []
                return "No cells matched (${exprTextA}: ${listA.size()}, ${exprTextB}: ${listB.size()})"
            }

            // Micron coordinates drive the distances; pixel coordinates drive the drawing
            def toArrays = { List<PathObject> list ->
                int n = list.size()
                double[] xu = new double[n], yu = new double[n]
                double[] xp = new double[n], yp = new double[n]
                PathObject[] objs = new PathObject[n]
                for (int i = 0; i < n; i++) {
                    def roi = list.get(i).getROI()
                    xp[i] = roi.getCentroidX()
                    yp[i] = roi.getCentroidY()
                    xu[i] = xp[i] * pw
                    yu[i] = yp[i] * ph
                    objs[i] = list.get(i)
                }
                return [xu, yu, xp, yp, objs]
            }

            def (double[] axu, double[] ayu, double[] axp, double[] ayp, PathObject[] aObjs) = toArrays(listA)
            def (double[] bxu, double[] byu, double[] bxp, double[] byp, PathObject[] bObjs) = toArrays(listB)

            def gridA = new SpatialGrid(axu, ayu, aObjs)
            def gridB = new SpatialGrid(bxu, byu, bObjs)

            // Nearest B for each A
            int[] nnOfA = new int[listA.size()]
            double[] distOfA = new double[listA.size()]
            for (int i = 0; i < listA.size(); i++) {
                int j = gridB.nearest(axu[i], ayu[i], maxDistMicrons, aObjs[i])
                nnOfA[i] = j
                distOfA[i] = j < 0 ? Double.NaN : Math.hypot(bxu[j] - axu[i], byu[j] - ayu[i])
            }

            // Each pair is [source, target, distance, xSource, ySource, xTarget, yTarget].
            // Orientation matters: distances are stored on the source cell, and each cell
            // is the source of at most one link, so measurements never collide.
            def pairs = []
            if (direction == DIR_A_TO_B) {
                state.exprSource = exprTextA
                state.exprTarget = exprTextB
                for (int i = 0; i < listA.size(); i++) {
                    int j = nnOfA[i]
                    if (j < 0) continue
                    pairs.add([aObjs[i], bObjs[j], distOfA[i], axp[i], ayp[i], bxp[j], byp[j]])
                }
            } else {
                // Both remaining modes need nearest A for each B
                int[] nnOfB = new int[listB.size()]
                double[] distOfB = new double[listB.size()]
                for (int j = 0; j < listB.size(); j++) {
                    int i = gridA.nearest(bxu[j], byu[j], maxDistMicrons, bObjs[j])
                    nnOfB[j] = i
                    distOfB[j] = i < 0 ? Double.NaN : Math.hypot(axu[i] - bxu[j], ayu[i] - byu[j])
                }
                if (direction == DIR_B_TO_A) {
                    state.exprSource = exprTextB
                    state.exprTarget = exprTextA
                    for (int j = 0; j < listB.size(); j++) {
                        int i = nnOfB[j]
                        if (i < 0) continue
                        pairs.add([bObjs[j], aObjs[i], distOfB[j], bxp[j], byp[j], axp[i], ayp[i]])
                    }
                } else {
                    // Mutual: keep a link only when A and B pick each other. This is 1:1,
                    // so orienting it A -> B is safe.
                    state.exprSource = exprTextA
                    state.exprTarget = exprTextB
                    for (int i = 0; i < listA.size(); i++) {
                        int j = nnOfA[i]
                        if (j < 0) continue
                        if (nnOfB[j] == i)
                            pairs.add([aObjs[i], bObjs[j], distOfA[i], axp[i], ayp[i], bxp[j], byp[j]])
                    }
                }
            }
            state.pairs = pairs

            // Push geometry to the overlay
            def overlay = state.overlay
            if (overlay != null) {
                def links = new ArrayList<double[]>(pairs.size())
                for (def p : pairs)
                    links.add([p[3], p[4], p[5], p[6]] as double[])
                def ptsA = new ArrayList<double[]>(listA.size())
                for (int i = 0; i < listA.size(); i++)
                    ptsA.add([axp[i], ayp[i]] as double[])
                def ptsB = new ArrayList<double[]>(listB.size())
                for (int j = 0; j < listB.size(); j++)
                    ptsB.add([bxp[j], byp[j]] as double[])
                overlay.links = links
                overlay.pointsA = ptsA
                overlay.pointsB = ptsB
            }

            // Status line
            def dists = pairs.collect { (double) it[2] }.findAll { !Double.isNaN(it) }.sort()
            def unit = calibrated ? 'µm' : 'px (uncalibrated!)'
            if (dists.isEmpty())
                return "${listA.size()} × ${listB.size()} cells, no links within the distance limit"
            def median = dists.size() % 2 == 1 ? dists[(int) (dists.size() / 2)]
                    : (dists[(int) (dists.size() / 2) - 1] + dists[(int) (dists.size() / 2)]) / 2.0
            return String.format('%s: %d   %s: %d   links: %d   median %.1f %s',
                    exprTextA, listA.size(), exprTextB, listB.size(), pairs.size(), median, unit)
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

        def writeRendered = { File file ->
            def v = getCurrentViewer()
            def server = new RenderedImageServer.Builder(v)
                    .downsamples(1.0)
                    .layers(v.getOverlayLayers())
                    .build()
            try {
                ImageWriterTools.writeImage(server, file.getAbsolutePath())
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
                if (w instanceof Stage && PANEL_TITLE == ((Stage) w).getTitle())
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
            def selector = new PhenotypeSelector(markers, false, ['First phenotype:', 'Second phenotype:'])
            // Sensible defaults for a typical immune/tumour panel
            selector.addRow(markers.find { it.equalsIgnoreCase('CD8') } ?: (markers ? markers[0] : null))
            selector.addRow(markers.find { it.equalsIgnoreCase('CD68') } ?: (markers.size() > 1 ? markers[1] : null))

            def colorA = new ColorPicker(FxColor.rgb(255, 0, 0))
            def colorB = new ColorPicker(FxColor.rgb(30, 120, 255))
            def colorLink = new ColorPicker(FxColor.WHITE)

            def comboDirection = new ComboBox<String>()
            comboDirection.getItems().setAll(DIR_A_TO_B, DIR_B_TO_A, DIR_MUTUAL)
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

            def cbLinks = new CheckBox('Show links')
            cbLinks.setSelected(true)

            def cbSaveData = new CheckBox('Save data with image')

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

            def btnPrev = new Button('Previous')
            def btnNext = new Button('Next')
            btnPrev.setDisable(entries.size() < 2)
            btnNext.setDisable(entries.size() < 2)
            comboField.setDisable(entries.isEmpty())

            // ---- refresh wiring -------------------------------------------------

            def suppress = [value: false]

            def refresh = {
                if (suppress.value)
                    return
                def v = getCurrentViewer()
                if (v == null)
                    return
                // Re-attach after an image switch, which resets the custom layers
                if (!v.getCustomOverlayLayers().contains(overlay))
                    v.getCustomOverlayLayers().add(overlay)

                def fx2awt = { FxColor c ->
                    new java.awt.Color((int) Math.round(c.getRed() * 255), (int) Math.round(c.getGreen() * 255),
                            (int) Math.round(c.getBlue() * 255))
                }
                overlay.colorA = fx2awt(colorA.getValue())
                overlay.colorB = fx2awt(colorB.getValue())
                overlay.colorLink = fx2awt(colorLink.getValue())
                overlay.dotSize = sliderDot.getValue()
                overlay.lineWidth = sliderLine.getValue()
                overlay.showLinks = cbLinks.isSelected()

                def exprs = selector.expressions()
                if (exprs.size() < 2) {
                    labelStatus.setText('Select markers for both phenotypes. They must not be identical.')
                    overlay.links = []; overlay.pointsA = []; overlay.pointsB = []
                    v.repaintEntireImage()
                    return
                }
                def status = recompute(exprs[0], exprs[1],
                        comboDirection.getValue(),
                        (double) (spinnerMax.getValue() ?: 0d))
                labelStatus.setText(status)
                v.repaintEntireImage()
            }

            comboDirection.valueProperty().addListener({ o, ov, nv -> refresh() })
            selector.onChange = { refresh() }
            [colorA, colorB, colorLink].each { c ->
                c.valueProperty().addListener({ o, ov, nv -> refresh() })
            }
            [sliderDot, sliderLine].each { s ->
                s.valueProperty().addListener({ o, ov, nv -> refresh() })
            }
            spinnerMax.valueProperty().addListener({ o, ov, nv -> refresh() })
            cbLinks.selectedProperty().addListener({ o, ov, nv -> refresh() })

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
                refresh()
            }

            btnPrev.setOnAction({ e -> switchTo(comboField.getSelectionModel().getSelectedIndex() - 1) })
            btnNext.setOnAction({ e -> switchTo(comboField.getSelectionModel().getSelectedIndex() + 1) })
            comboField.valueProperty().addListener({ o, ov, nv ->
                if (suppress.value || nv == null)
                    return
                switchTo(comboField.getItems().indexOf(nv))
            })

            // ---- buttons --------------------------------------------------------

            def btnMeasure = new Button('Write distances as measurements')
            btnMeasure.setMaxWidth(Double.MAX_VALUE)
            btnMeasure.setOnAction({ e ->
                int n = writeMeasurements()
                Dialogs.showInfoNotification(PANEL_TITLE,
                        "Wrote ${n} distance measurements. See Measure → Show measurement maps.")
            })

            def chooseDir = { String title ->
                def chooser = new DirectoryChooser()
                chooser.setTitle(title)
                return chooser.showDialog(qupath.getStage())
            }

            def btnSaveImage = new Button('Save image')
            btnSaveImage.setOnAction({ e ->
                def dir = chooseDir('Choose an output folder')
                if (dir == null)
                    return
                try {
                    def base = sanitize(getCurrentViewer()?.getImageData()?.getServer()?.getMetadata()?.getName()) +
                            '_' + sanitize(state.exprSource) + '_to_' + sanitize(state.exprTarget)
                    writeRendered(new File(dir, base + '.png'))
                    if (cbSaveData.isSelected())
                        writeCsv(new File(dir, base + '.csv'))
                    Dialogs.showInfoNotification(PANEL_TITLE, "Saved to ${dir.getName()}")
                } catch (Exception ex) {
                    Dialogs.showErrorMessage(PANEL_TITLE, ex)
                }
            })

            def btnSaveAll = new Button('Save all')
            btnSaveAll.setDisable(entries.isEmpty())
            btnSaveAll.setOnAction({ e ->
                def dir = chooseDir('Choose an output folder for all fields')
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
                                    refresh()
                                    def base = sanitize(entry.getImageName()) + '_' +
                                            sanitize(state.exprSource) + '_to_' + sanitize(state.exprTarget)
                                    writeRendered(new File(dir, base + '.png'))
                                    if (cbSaveData.isSelected())
                                        writeCsv(new File(dir, base + '.csv'))
                                } finally {
                                    latch2.countDown()
                                }
                            }
                            latch2.await()
                        }
                        Platform.runLater {
                            Dialogs.showInfoNotification(PANEL_TITLE, "Saved ${entries.size()} fields to ${dir.getName()}")
                        }
                    } catch (Exception ex) {
                        Platform.runLater { Dialogs.showErrorMessage(PANEL_TITLE, ex) }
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
            gridPhenotype.addRow(0, new Label('Colour 1:'), colorA, new Label('Colour 2:'), colorB)
            gridPhenotype.addRow(1, new Label('Link colour:'), colorLink, cbLinks)

            def fieldBox = new HBox(6, btnPrev, comboField, btnNext)
            fieldBox.setAlignment(Pos.CENTER_LEFT)
            HBox.setHgrow(comboField, Priority.ALWAYS)

            def saveBox = new HBox(8, btnSaveImage, btnSaveAll, cbSaveData)
            saveBox.setAlignment(Pos.CENTER_LEFT)

            def root = new VBox(10)
            root.setPadding(new Insets(12))
            root.getChildren().addAll(
                    new Label('Available markers: ' + (markers.isEmpty() ? '(none)' : markers.join(', '))),
                    selector.node,
                    gridPhenotype,
                    new Separator(),
                    labelled('Field:', fieldBox),
                    new Separator(),
                    labelled('Show nearest as:', comboDirection),
                    labelled('Max distance (µm):', spinnerMax),
                    new Separator(),
                    labelled('Dot size:', sliderDot),
                    labelled('Line width:', sliderLine),
                    new Separator(),
                    btnMeasure,
                    saveBox,
                    new Separator(),
                    labelStatus
            )

            def stage = new Stage()
            stage.setTitle(PANEL_TITLE)
            stage.initOwner(qupath.getStage())
            stage.setScene(new Scene(root, 520, 640))
            stage.setOnHidden({ e ->
                for (def v : qupath.getViewerManager().getAllViewers()) {
                    v.getCustomOverlayLayers().remove(overlay)
                    v.repaintEntireImage()
                }
                state.overlay = null
            })
            stage.show()

            refresh()
        }
    }
}
