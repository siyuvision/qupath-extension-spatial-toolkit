// Run with the QuPath 0.7 app/* and the candidate shadow JAR on the classpath:
//   java -cp "<QuPath>/app/*;build/libs/qupath-extension-spatial-toolkit-<version>-all.jar" \
//        groovy.ui.GroovyMain tools/existing_segmentation_smoke.groovy
//
// Checks the conversion behind "Use existing segmentation" without a GUI:
// reading CellViT++'s GeoJSON (a bare array, one MultiPolygon annotation per
// cell type), splitting it into one detection per outline, and passing QuPath
// detections and cells through untouched.
import qupath.ext.spatialtoolkit.panels.existing.ExistingSegmentation
import qupath.lib.io.PathIO
import qupath.lib.objects.PathObjects
import qupath.lib.objects.classes.PathClass
import qupath.lib.regions.ImagePlane
import qupath.lib.roi.ROIs

def check = { boolean ok, String what ->
    if (!ok) throw new AssertionError(what)
    println "ok  ${what}"
}
def square = { double x, double y, double s -> "[[${x},${y}],[${x + s},${y}],[${x + s},${y + s}],[${x},${y + s}],[${x},${y}]]" }

def dir = File.createTempDir('existing-seg', '')

// What CellViT++ writes (cellvit/config/templates.py, inference_disk.py
// _convert_json_geojson): a JSON array, no FeatureCollection, objectType
// "annotation", one MultiPolygon per type. The third Neoplastic cell has a hole.
def cellvit = new File(dir, 'slide_cells.geojson')
cellvit.text = """
[
 {"type":"Feature","id":"a","geometry":{"type":"MultiPolygon","coordinates":[
   [${square(10, 10, 8)}], [${square(30, 10, 8)}],
   [${square(50, 10, 20)}, [[55,15],[60,15],[60,20],[55,20],[55,15]]]]},
  "properties":{"objectType":"annotation","classification":{"name":"Neoplastic","color":[255,0,0]}}},
 {"type":"Feature","id":"b","geometry":{"type":"MultiPolygon","coordinates":[[${square(10, 40, 6)}],[${square(30, 40, 6)}]]},
  "properties":{"objectType":"annotation","classification":{"name":"Inflammatory","color":[0,255,0]}}},
 {"type":"Feature","id":"c","geometry":{"type":"MultiPoint","coordinates":[[14,14],[34,14]]},
  "properties":{"objectType":"annotation","classification":{"name":"Neoplastic","color":[255,0,0]}}}
]
"""
def objects = ExistingSegmentation.readGeoJson(cellvit)
check(objects.size() == 3, 'CellViT bare array read: 3 features')
def summary = ExistingSegmentation.summarize(objects)
check(summary.annotations == 2 && summary.annotationOutlines == 5, 'two annotations with 5 outlines')
check(summary.points == 1, 'MultiPoint feature counted as points')
check(summary.classes == [Inflammatory: 2, Neoplastic: 3], "classes ${summary.classes}")

def usable = ExistingSegmentation.usable(objects)
check(usable.size() == 2, 'points are not usable as cells')
def cells = ExistingSegmentation.toDetections(usable)
check(cells.size() == 5, '5 cell detections')
check(cells.every { it.isDetection() && !it.isAnnotation() }, 'all are detections')
check(cells.count { it.getPathClass() == PathClass.fromString('Neoplastic') } == 3, 'Neoplastic kept on 3 cells')
def holed = cells.find { Math.abs(it.getROI().getBoundsWidth() - 20) < 1e-6 }
check(holed != null && Math.abs(holed.getROI().getArea() - (400 - 25)) < 1e-6, 'hole kept: area 375')

// A QuPath export (FeatureCollection): a cell with nucleus and measurements,
// a plain detection, and one multi-part detection.
def plane = ImagePlane.getDefaultPlane()
def cell = PathObjects.createCellObject(ROIs.createRectangleROI(0, 0, 20, 20, plane),
        ROIs.createRectangleROI(5, 5, 8, 8, plane), PathClass.fromString('Tumor'), null)
cell.getMeasurementList().put('Cell: CK: Mean', 3.5)
def plain = PathObjects.createDetectionObject(ROIs.createEllipseROI(40, 0, 10, 10, plane))
def multi = PathObjects.createDetectionObject(
        qupath.lib.roi.RoiTools.combineROIs(ROIs.createRectangleROI(60, 0, 5, 5, plane),
                ROIs.createRectangleROI(70, 0, 5, 5, plane), qupath.lib.roi.RoiTools.CombineOp.ADD),
        PathClass.fromString('Stroma'))
def qupathFile = new File(dir, 'qupath.geojson')
PathIO.exportObjectsAsGeoJSON(qupathFile, [cell, plain, multi])
def read = ExistingSegmentation.readGeoJson(qupathFile)
def s2 = ExistingSegmentation.summarize(read)
check(s2.detections == 3 && s2.annotations == 0 && s2.cells == 1, 'QuPath export: 3 detections, 1 cell')
def out = ExistingSegmentation.toDetections(read)
check(out.size() == 4, 'multi-part detection split, others passed through')
def keptCell = out.find { ExistingSegmentation.hasNucleus(it) }
check(keptCell != null && keptCell.getMeasurementList().get('Cell: CK: Mean') == 3.5, 'cell keeps nucleus and measurement')
check(out.count { it.getPathClass() == PathClass.fromString('Stroma') } == 2, 'split parts keep Stroma')

// Empty and whitespace-only files give nothing rather than an exception.
def empty = new File(dir, 'empty.geojson'); empty.text = '   \n'
check(ExistingSegmentation.readGeoJson(empty).isEmpty(), 'empty file gives no objects')

dir.deleteDir()
println 'Existing segmentation checks passed'
