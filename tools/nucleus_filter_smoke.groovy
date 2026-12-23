// Run with the QuPath 0.7 app/* and the candidate shadow JAR on the classpath:
//   java -cp "<QuPath>/app/*;build/libs/qupath-extension-spatial-toolkit-<version>-all.jar" \
//        groovy.ui.GroovyMain tools/nucleus_filter_smoke.groovy
//
// Checks "Keep only cells with a nucleus" without a GUI or a model: only new
// cells are looked at, only the ones without a nucleus go, and a whole slide's
// worth of cells is handled quickly.
import qupath.ext.spatialtoolkit.panels.instanseg.NucleusFilter
import qupath.lib.objects.PathObjects
import qupath.lib.regions.ImagePlane
import qupath.lib.roi.ROIs

def check = { boolean ok, String what ->
    if (!ok) throw new AssertionError(what)
    println "ok  ${what}"
}
def plane = ImagePlane.getDefaultPlane()
def cell = { double x, double y, boolean nucleus ->
    PathObjects.createCellObject(ROIs.createRectangleROI(x, y, 14, 14, plane),
            nucleus ? ROIs.createRectangleROI(x + 3, y + 3, 7, 7, plane) : null, null, null)
}
def region = { double x -> PathObjects.createAnnotationObject(ROIs.createRectangleROI(x, 0, 1000, 1000, plane)) }

def a = region(0), b = region(2000), other = region(4000)
def oldBare = cell(500, 500, false)
def note = PathObjects.createAnnotationObject(ROIs.createRectangleROI(10, 10, 5, 5, plane))
def plain = PathObjects.createDetectionObject(ROIs.createRectangleROI(20, 20, 5, 5, plane))
a.addChildObjects([oldBare, note, plain])
def before = new HashSet([oldBare, plain])
a.addChildObjects((0..<90).collect { cell(it * 10, 0, it % 9 != 0) })
b.addChildObjects((0..<10).collect { cell(2000 + it * 10, 0, it != 3) })
other.addChildObjects([cell(4000, 0, false)])

def fresh = NucleusFilter.newCells([a, b], before)
check(fresh.size() == 100, 'only the new cells of the segmented regions: 100')
def bare = NucleusFilter.withoutNucleus(fresh)
check(bare.size() == 11, '11 of them have no nucleus')
NucleusFilter.drop(bare)
check(NucleusFilter.newCells([a, b], before).size() == 89, '89 left')
check(NucleusFilter.withoutNucleus(NucleusFilter.newCells([a, b], before)).isEmpty(), 'all of them have a nucleus')
check(a.getChildObjects().containsAll([oldBare, note, plain]), 'earlier cell, annotation and detection kept')
check(a.getChildObjects().every { it.getParent().is(a) }, 'kept objects still belong to their region')
check(other.nChildObjects() == 1, 'a region that was not segmented is untouched')
NucleusFilter.drop([])
check(a.nChildObjects() == 83, 'nothing to drop: no change')

// As many cells as a whole slide
def slide = region(0)
slide.addChildObjects((0..<700000).collect { cell((it % 1000) * 15, it.intdiv(1000) * 15, it % 9 != 0) })
long t0 = System.currentTimeMillis()
def many = NucleusFilter.withoutNucleus(NucleusFilter.newCells([slide], new HashSet()))
NucleusFilter.drop(many)
long ms = System.currentTimeMillis() - t0
check(slide.nChildObjects() == 700000 - many.size() && many.size() == 77778, "700,000 cells, ${many.size()} removed in ${ms} ms")
check(ms < 30000, 'fast enough for a whole slide')
println 'Nucleus filter checks passed'
