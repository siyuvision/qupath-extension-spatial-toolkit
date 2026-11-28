// Execute inside QuPath (qupath is its GUI) with the candidate JAR loaded by a
// URLClassLoader whose parent is QuPathGUI.class.classLoader, not the old extension.
// Synthetic data only; the current project and the current analysis stay intact.
import qupath.lib.gui.viewer.QuPathViewerPlus
import qupath.lib.gui.viewer.OverlayOptions
import qupath.lib.gui.viewer.ViewerPlusDisplayOptions
import qupath.lib.images.ImageData
import qupath.lib.images.servers.WrappedBufferedImageServer
import qupath.lib.objects.PathObjects
import qupath.lib.regions.ImagePlane
import qupath.lib.roi.ROIs
import qupath.lib.io.GsonTools
import java.awt.image.BufferedImage

def runViewerLayerChecks = { gui, loader, File output ->
    output.mkdirs()
    def store = loader.loadClass('qupath.ext.spatialtoolkit.SavedSpatialLayers')
    def overlayClass = loader.loadClass('qupath.ext.spatialtoolkit.panels.nn.NearestNeighbourOverlay')
    def originalData = gui.imageData
    int originalDetections = originalData.hierarchy.detectionObjects.size()
    int originalAnnotations = originalData.hierarchy.annotationObjects.size()
    int originalOverlays = gui.viewer.customOverlayLayers.size()
    def data = new ImageData(new WrappedBufferedImageServer('synthetic-viewer-save-test',
        new BufferedImage(128, 128, BufferedImage.TYPE_INT_RGB)))
    def plane = ImagePlane.getDefaultPlane()
    data.hierarchy.addObject(PathObjects.createAnnotationObject(ROIs.createRectangleROI(5, 5, 110, 110, plane)))
    def viewer = new QuPathViewerPlus(gui.viewer.imageRegionStore, new OverlayOptions(), new ViewerPlusDisplayOptions())
    try {
        viewer.setImageData(data)
        // A nonzero position catches accidentally defaulting Z/T to zero. These
        // position properties are intentionally assigned directly for this API check.
        viewer.zPositionProperty().set(2)
        viewer.tPositionProperty().set(3)
        def overlay = overlayClass.newInstance(viewer.overlayOptions)
        overlay.links = [[20d, 20d, 100d, 100d] as double[]]
        overlay.pointsA = [[20d, 20d] as double[]]
        overlay.pointsB = [[100d, 100d] as double[]]
        overlay.heatPoints = [[20d, 20d, 113.137d] as double[]]
        boolean reproduced = false
        try { viewer.zPosition } catch (groovy.lang.MissingPropertyException ex) { reproduced = true }
        assert reproduced
        println 'PASS reproduced 0.1.2 lower-case property error on actual QuPathViewerPlus'
        def snapshot = store.snapshotNearest(viewer, overlay, 'CD8+', 'CK+')
        assert snapshot.z == 2 && snapshot.t == 3
        println 'PASS actual QuPathViewerPlus snapshot: Z=2, T=3'
        store.saveNearest(gui, viewer, overlay, 'CD8+', 'CK+')
        def saved = store.read(data)
        assert saved.size() == 1 && saved[0].z == 2 && saved[0].t == 3
        assert saved[0].links.size() == 1 && saved[0].pointsA.size() == 1 && saved[0].pointsB.size() == 1
        store.restore(viewer)
        assert viewer.customOverlayLayers.size() == 1
        println 'PASS full saveNearest + restore on real viewer: 1 layer, 1 link, 2 dots, Z=2, T=3'
        viewer.zPositionProperty().set(0)
        viewer.tPositionProperty().set(0)
        snapshot = store.snapshotNearest(viewer, overlay, 'CD8+', 'CK+')
        new File(output, 'nearest-snapshot.json').setText(GsonTools.getInstance().toJson(snapshot), 'UTF-8')
        // The file feeds the existing PathIO and rendering regression checks.
        def inner = ROIs.createRectangleROI(40, 40, 40, 40, plane).geometry
        store.saveInfiltration(gui, viewer, [bandGeoms: [inner], bandLabels: ['Inner 1'], plane: plane], 'Synthetic tumour')
        store.restore(viewer)
        assert store.read(data).size() == 2 && viewer.customOverlayLayers.size() == 2
        println 'PASS nearest + infiltration full save paths: 2 layers restored, 0 added annotations'
        assert data.hierarchy.annotationObjects.size() == 1
    } finally { viewer.closeViewer() }
    assert gui.imageData.is(originalData)
    assert originalData.hierarchy.detectionObjects.size() == originalDetections
    assert originalData.hierarchy.annotationObjects.size() == originalAnnotations
    assert gui.viewer.customOverlayLayers.size() == originalOverlays
    println "PASS current user image unchanged: detections=${originalDetections}, annotations=${originalAnnotations}, custom overlays=${originalOverlays}"
}
binding.setVariable('runViewerLayerChecks', runViewerLayerChecks)
