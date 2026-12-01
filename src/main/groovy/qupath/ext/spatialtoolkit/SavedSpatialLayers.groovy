package qupath.ext.spatialtoolkit

import qupath.lib.io.GsonTools
import javafx.application.Platform
import javafx.collections.ListChangeListener
import javafx.geometry.Insets
import javafx.scene.Scene
import javafx.scene.control.*
import javafx.scene.layout.*
import javafx.stage.Stage
import org.locationtech.jts.io.WKTReader
import org.locationtech.jts.io.WKTWriter
import qupath.ext.spatialtoolkit.panels.nn.NearestNeighbourOverlay
import qupath.lib.gui.QuPathGUI
import qupath.lib.gui.viewer.OverlayOptions
import qupath.lib.gui.viewer.QuPathViewer
import qupath.lib.gui.viewer.overlays.AbstractOverlay
import qupath.lib.images.ImageData
import qupath.lib.regions.ImageRegion
import qupath.lib.roi.GeometryTools
import qupath.fx.dialogs.Dialogs
import java.awt.BasicStroke
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage

/** Portable JSON in ImageData properties; persists through QuPath's normal save.
 * No PathObjects are generated and no analysis inputs enter the hierarchy. */
class SavedSpatialLayers {
    static final String KEY = 'SpatialToolkit.ResultLayers.v1'
    private static final def LOG = org.slf4j.LoggerFactory.getLogger(SavedSpatialLayers)
    private static final Set<QuPathGUI> INSTALLED = Collections.newSetFromMap(new WeakHashMap<QuPathGUI, Boolean>())

    static List<Map> read(ImageData data) {
        def raw = data?.getProperty(KEY)
        if (raw == null) return []
        def parsed = GsonTools.getInstance().fromJson(raw.toString(), List)
        if (!(parsed instanceof List)) throw new IOException('Invalid Spatial Toolkit result layers')
        return (List<Map>) parsed
    }

    static void install(QuPathGUI gui) {
        if (!INSTALLED.add(gui)) return
        def watch = { viewer ->
            viewer.imageDataProperty().addListener({ o, before, after -> restore(viewer) } as javafx.beans.value.ChangeListener)
            restore(viewer)
        }
        gui.allViewers.each { watch(it) }
        gui.allViewers.addListener({ change ->
            while (change.next()) if (change.wasAdded()) change.addedSubList.each { watch(it) }
        } as ListChangeListener)
    }

    static void restore(def viewer) {
        viewer.customOverlayLayers.removeIf { it instanceof SavedResultOverlay }
        try {
            def data = viewer.imageData
            read(data).each { layer ->
                if (layer.visible != false)
                    viewer.customOverlayLayers.add(new SavedResultOverlay(viewer.overlayOptions, data, layer))
            }
        } catch (Exception ex) {
            LOG.warn('Unable to restore saved Spatial Toolkit layers', ex)
            Dialogs.showErrorNotification('Spatial Toolkit', Lang.t('Could not restore result layers: %s', ex.message))
        }
        viewer.repaintEntireImage()
    }

    static void write(QuPathGUI gui, ImageData data, List<Map> layers, boolean rebuild = true) {
        // Write only JSON strings, never extension-specific serialized objects.
        if (layers.isEmpty()) data.removeProperty(KEY)
        else data.setProperty(KEY, GsonTools.getInstance().toJson(layers))
        data.setChanged(true)
        if (rebuild) gui?.allViewers?.findAll { it.imageData.is(data) }?.each { restore(it) }
    }

    private static void add(QuPathGUI gui, ImageData data, Map layer) {
        def layers = read(data)
        layer.id = UUID.randomUUID().toString()
        layer.visible = true
        layer.opacity = 1d
        layer.created = java.time.Instant.now().toString()
        layers.add(layer)
        write(gui, data, layers)
        Dialogs.showInfoNotification('Spatial Toolkit',
            Lang.t('Saved result layer. Use File → Save (Ctrl+S) to persist image data. Manage visibility in Saved result layers.'))
    }

    static void saveNearest(QuPathGUI gui, def viewer, NearestNeighbourOverlay overlay, String source, String target) {
        if (overlay.links.isEmpty() && overlay.pointsA.isEmpty() && overlay.pointsB.isEmpty()) {
            Dialogs.showErrorMessage('Spatial Toolkit', Lang.t('Compute a non-empty nearest-neighbour result first.')); return
        }
        add(gui, viewer.imageData, snapshotNearest(viewer, overlay, source, target))
    }

    static Map snapshotNearest(QuPathViewer viewer, NearestNeighbourOverlay overlay, String source, String target) {
        def data = viewer.imageData
        def selected = data.hierarchy.selectionModel.selectedObjects.findAll { it.isAnnotation() && it.ROI != null }
        def annotations = selected ?: data.hierarchy.annotationObjects.findAll { it.ROI != null }
        def clip = annotations.isEmpty() ? null : GeometryTools.union(annotations.collect { it.ROI.geometry })
        return [kind: 'nn', name: "Nearest neighbour: ${source} → ${target}".toString(),
            // Groovy exposes getZPosition/getTPosition as ZPosition/TPosition,
            // not zPosition/tPosition. Use the QuPath API explicitly.
            z: viewer.getZPosition(), t: viewer.getTPosition(),
            links: overlay.links, pointsA: overlay.pointsA, pointsB: overlay.pointsB,
            heatPoints: overlay.heatPoints, heatMin: overlay.heatMin, heatMax: overlay.heatMax,
            colorA: overlay.colorA.RGB, colorB: overlay.colorB.RGB, colorLink: overlay.colorLink.RGB,
            dotSize: overlay.dotSize, lineWidth: overlay.lineWidth, showLinks: overlay.showLinks,
            clip: clip == null ? null : new WKTWriter().write(clip)]
    }

    static void saveInfiltration(QuPathGUI gui, def viewer, def result, String tumourName) {
        if (result?.bandGeoms == null || !result.bandGeoms.any { it != null && !it.isEmpty() }) {
            Dialogs.showErrorMessage('Spatial Toolkit', Lang.t('Compute infiltration bands first.')); return
        }
        add(gui, viewer.imageData, snapshotInfiltration(result, tumourName))
    }

    static Map snapshotInfiltration(def result, String tumourName) {
        def bands = []
        result.bandGeoms.eachWithIndex { geometry, i ->
            if (geometry == null || geometry.isEmpty()) return
            boolean inner = result.bandLabels[i].startsWith('Inner')
            int shade = (int) (90 + 140d * i / Math.max(result.bandGeoms.size() - 1, 1))
            bands.add([wkt: new WKTWriter().write(geometry), label: result.bandLabels[i],
                color: (inner ? new java.awt.Color(40, 90, shade) : new java.awt.Color(shade, 110, 40)).RGB])
        }
        return [kind: 'infiltration', name: 'Infiltration: ' + tumourName,
            z: result.plane.z, t: result.plane.t, bands: bands]
    }

    static void showManager(QuPathGUI gui, ImageData data = null) {
        if (!Platform.isFxApplicationThread()) { Platform.runLater { showManager(gui, data) }; return }
        if (data == null) data = gui.imageData
        if (data == null) { Dialogs.showErrorMessage('Spatial Toolkit', Lang.t('Open an image first.')); return }
        def box = new VBox(10)
        box.padding = new Insets(14)
        box.children.add(new Label(Lang.t('Saved layers for this image. Ctrl+S saves visibility and opacity with image data.')))
        Closure reload
        reload = {
            while (box.children.size() > 1) box.children.remove(1)
            def layers = read(data)
            if (layers.isEmpty()) box.children.add(new Label(Lang.t('No saved result layers. Save a result from either spatial analysis tool.')))
            layers.each { layer ->
                def visible = new CheckBox((String) layer.name)
                visible.selected = layer.visible != false
                def opacity = new Slider(0, 1, ((Number) layer.opacity).doubleValue())
                opacity.prefWidth = 140
                def remove = new Button(Lang.t('Delete'))
                def change = { Closure edit, boolean rebuild = true ->
                    // Read the current store to avoid overwriting a newer saved layer.
                    def current = read(data)
                    def item = current.find { it.id == layer.id }
                    if (item != null) { edit(item, current); write(gui, data, current, rebuild) }
                }
                visible.onAction = { change { item, all -> item.visible = visible.selected } }
                def persistOpacity = { -> change({ item, all -> item.opacity = opacity.value }, false) }
                opacity.valueProperty().addListener({ o, a, b ->
                    gui.allViewers.findAll { it.imageData.is(data) }.each { viewer ->
                        viewer.customOverlayLayers.findAll { it instanceof SavedResultOverlay && it.layerId == layer.id }
                            .each { it.updateOpacity(b.doubleValue()) }
                        viewer.repaintEntireImage()
                    }
                    // Dragging never reparses geometry or rewrites the full JSON store.
                    if (!opacity.valueChanging) persistOpacity()
                } as javafx.beans.value.ChangeListener)
                opacity.valueChangingProperty().addListener({ o, a, b -> if (!b) persistOpacity() } as javafx.beans.value.ChangeListener)
                remove.onAction = { change { item, all -> all.remove(item) }; reload() }
                box.children.add(new HBox(10, visible, new Label(Lang.t('Opacity')), opacity, remove))
            }
        }
        reload()
        def stage = new Stage()
        stage.initOwner(gui.stage)
        stage.title = Lang.t('Saved result layers')
        stage.scene = new Scene(new ScrollPane(box), 800, 360)
        stage.show()
    }
}

class SavedResultOverlay extends AbstractOverlay {
    private final ImageData owner
    private final Map layer
    private final NearestNeighbourOverlay nearest
    private final List<Map> bands = []

    String getLayerId() { (String) layer.id }

    void updateOpacity(double value) {
        setOpacity(value)
        nearest?.setOpacity(value)
    }

    SavedResultOverlay(OverlayOptions options, ImageData owner, Map layer) {
        super(options)
        this.owner = owner
        this.layer = layer
        setOpacity(((Number) (layer.opacity == null ? 1d : layer.opacity)).doubleValue())
        if (layer.kind == 'nn') {
            nearest = new NearestNeighbourOverlay(options)
            ['links', 'pointsA', 'pointsB', 'heatPoints'].each { key ->
                nearest.setProperty(key, layer[key].collect { row -> row.collect { ((Number) it).doubleValue() } as double[] })
            }
            ['heatMin', 'heatMax', 'dotSize', 'lineWidth'].each { key -> nearest.setProperty(key, ((Number) layer[key]).doubleValue()) }
            ['colorA', 'colorB', 'colorLink'].each { key -> nearest.setProperty(key, new java.awt.Color(((Number) layer[key]).intValue(), true)) }
            nearest.showLinks = layer.showLinks
            nearest.fixedClipEnabled = true
            if (layer.clip) nearest.fixedClip = new java.awt.geom.Area(GeometryTools.geometryToShape(new WKTReader().read((String) layer.clip)))
            nearest.setOpacity(getOpacity())
        } else if (layer.kind == 'infiltration') {
            nearest = null
            layer.bands.each { band -> bands.add([shape: GeometryTools.geometryToShape(new WKTReader().read((String) band.wkt)),
                color: new java.awt.Color(((Number) band.color).intValue(), true)]) }
        } else throw new IllegalArgumentException('Unknown result layer kind: ' + layer.kind)
    }

    @Override
    void paintOverlay(Graphics2D g, ImageRegion region, double downsample, ImageData<BufferedImage> data, boolean complete) {
        if (!owner.is(data) || getOpacity() <= 0) return
        if (region != null && (region.z != ((Number) layer.z).intValue() || region.t != ((Number) layer.t).intValue())) return
        if (nearest != null) { nearest.paintOverlay(g, region, downsample, data, complete); return }
        Graphics2D copy = (Graphics2D) g.create()
        try {
            setAlphaComposite(copy)
            copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            copy.setStroke(new BasicStroke((float) downsample))
            bands.each { band ->
                def color = (java.awt.Color) band.color
                copy.color = new java.awt.Color(color.red, color.green, color.blue, 65)
                copy.fill((java.awt.Shape) band.shape)
                copy.color = color
                copy.draw((java.awt.Shape) band.shape)
            }
        } finally { copy.dispose() }
    }
}
