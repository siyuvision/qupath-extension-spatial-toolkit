// Run viewer_layer_smoke.groovy in QuPath first, then run this script with
// QuPath app/* and the candidate JAR on the classpath; arg 0 is its output folder.
// Uses synthetic image data only; never opens or modifies a user's project.
import qupath.ext.spatialtoolkit.SavedSpatialLayers
import qupath.ext.spatialtoolkit.SavedResultOverlay
import qupath.lib.gui.viewer.OverlayOptions
import qupath.lib.images.ImageData
import qupath.lib.images.servers.WrappedBufferedImageServer
import qupath.lib.io.PathIO
import qupath.lib.objects.PathObjects
import qupath.lib.regions.ImagePlane
import qupath.lib.regions.ImageRegion
import qupath.lib.roi.ROIs
import java.awt.image.BufferedImage

def image = new BufferedImage(128, 128, BufferedImage.TYPE_INT_RGB)
def server = new WrappedBufferedImageServer('synthetic-workflow-test', image)
def data = new ImageData(server)
def plane = ImagePlane.getDefaultPlane()
def annotation = PathObjects.createAnnotationObject(ROIs.createRectangleROI(5, 5, 110, 110, plane))
data.hierarchy.addObject(annotation)
def options = new OverlayOptions()

def capture = new File(args[0], 'nearest-snapshot.json')
assert capture.isFile(): 'Run viewer_layer_smoke.groovy first and pass its output directory'
def nearest = qupath.lib.io.GsonTools.getInstance().fromJson(capture.getText('UTF-8'), Map)
nearest.putAll([id: 'nearest', visible: true, opacity: 1d])
def tumour = ROIs.createRectangleROI(40, 40, 40, 40, plane).geometry
def inner = tumour.boundary.buffer(5).intersection(tumour)
def outer = tumour.buffer(10).difference(tumour)
def infiltration = SavedSpatialLayers.snapshotInfiltration(
    [bandGeoms: [inner, outer], bandLabels: ['Inner 1', 'Outer 1'], plane: plane], 'Synthetic tumour')
infiltration.putAll([id: 'infiltration', visible: true, opacity: 0.5d])
SavedSpatialLayers.write(null, data, [nearest, infiltration])
assert data.getProperty(SavedSpatialLayers.KEY) instanceof String
assert data.hierarchy.annotationObjects.size() == 1
assert data.hierarchy.detectionObjects.isEmpty()
println 'PASS grouped storage: 2 result layers, 1 original annotation, 0 new annotations, 0 detections'

// Mutating the input snapshot must not mutate its already saved representation.
nearest.links[0][0] = 77d
assert SavedSpatialLayers.read(data)[0].links[0][0] == 20d
println 'PASS saved representation is independent of the input snapshot'

def bytes = new ByteArrayOutputStream()
PathIO.writeImageData(bytes, data)
def restored = PathIO.readImageData(new ByteArrayInputStream(bytes.toByteArray()), null, server, BufferedImage)
def layers = SavedSpatialLayers.read(restored)
assert layers.size() == 2
assert layers[0].links.size() == 1 && layers[0].pointsA.size() == 1 && layers[0].pointsB.size() == 1
assert layers[1].bands.size() == 2 && layers[1].opacity == 0.5d
assert layers[0].name == 'Nearest neighbour: CD8+ → CK+'
assert restored.hierarchy.annotationObjects.size() == 1
println "PASS actual QuPath PathIO round trip: 2/2 layers; 1 link, 2 dots, 2 bands; ${bytes.size()} serialized bytes"

def paint = { layer, int z = 0, double downsample = 1d ->
    def canvas = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB)
    def g = canvas.createGraphics()
    try {
        new SavedResultOverlay(options, restored, layer).paintOverlay(g,
            ImageRegion.createInstance(0, 0, 128, 128, z, 0), downsample, restored, true)
    } finally { g.dispose() }
    canvas
}
def alpha = { canvas, x, y -> (canvas.getRGB(x, y) >>> 24) & 255 }
def full = paint(layers[0])
assert alpha(full, 20, 20) == 255
assert alpha(full, 100, 100) == 255
assert alpha(full, 60, 60) > 0
println 'PASS restored nearest-neighbour render: 2/2 dot centres and 1/1 link midpoint visible'

def transparent = new LinkedHashMap(layers[0]); transparent.opacity = 0d
assert alpha(paint(transparent), 20, 20) == 0
assert alpha(paint(layers[0], 1), 20, 20) == 0
println 'PASS opacity 0: alpha 0/255; wrong Z plane: alpha 0/255'

def half = new LinkedHashMap(layers[0]); half.opacity = 0.5d
// Sample inside the dot away from its overlapping link (alpha composites there).
assert alpha(paint(half), 18, 20) in 127..128
def bands = paint(layers[1])
assert alpha(bands, 42, 60) > 0
assert alpha(bands, 85, 60) > 0
assert alpha(bands, 60, 60) == 0
println "PASS opacity 0.5: dot alpha ${alpha(paint(half), 18, 20)}/255; 2/2 band interiors visible, tumour centre transparent"

// Saved heatmap clipping must remain fixed even if tissue annotations change.
restored.hierarchy.removeObject(restored.hierarchy.annotationObjects.first(), true)
assert alpha(paint(layers[0], 0, 20d), 7, 7) > 0
assert alpha(paint(layers[0], 0, 20d), 2, 2) == 0
println 'PASS heatmap retains saved tissue clip after original annotation deletion'

def fakeViewer = new Expando(imageData: restored, customOverlayLayers: [], overlayOptions: options)
fakeViewer.repaintEntireImage = { -> }
SavedSpatialLayers.restore(fakeViewer)
assert fakeViewer.customOverlayLayers.size() == 2
layers[0].visible = false
SavedSpatialLayers.write(null, restored, layers)
SavedSpatialLayers.restore(fakeViewer)
assert fakeViewer.customOverlayLayers.size() == 1
layers.remove(0)
SavedSpatialLayers.write(null, restored, layers)
SavedSpatialLayers.restore(fakeViewer)
assert fakeViewer.customOverlayLayers.size() == 1
SavedSpatialLayers.write(null, restored, [])
SavedSpatialLayers.restore(fakeViewer)
assert fakeViewer.customOverlayLayers.isEmpty()
assert restored.getProperty(SavedSpatialLayers.KEY) == null
println 'PASS restore/show/hide/delete: overlay counts 2 → 1 → 1 → 0; empty store removed'
println 'PASS workflow layer checks completed using synthetic data only'
