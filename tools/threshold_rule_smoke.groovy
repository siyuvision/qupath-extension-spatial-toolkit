// Run with the QuPath 0.7 app/* and the candidate shadow JAR on the classpath:
//   java -cp "<QuPath>/app/*;build/libs/qupath-extension-spatial-toolkit-<version>-all.jar" \
//        groovy.ui.GroovyMain tools/threshold_rule_smoke.groovy
// Run from the repository root: the last check reads the panel sources.
//
// Checks the rule "positive = at or above the threshold" behind the Phenotype
// caller and viewer: both agree with each other and with QuPath's own single
// measurement classifier, and a cell without a value is never positive.
import qupath.ext.spatialtoolkit.panels.phenotype.Gate
import qupath.ext.spatialtoolkit.panels.viewer.AxisMath
import qupath.lib.classifiers.object.ObjectClassifiers
import qupath.lib.objects.PathObjectFilter
import qupath.lib.objects.PathObjects
import qupath.lib.objects.classes.PathClass
import qupath.lib.regions.ImagePlane
import qupath.lib.roi.ROIs

def check = { boolean ok, String what ->
    if (!ok) throw new AssertionError(what)
    println "ok  ${what}"
}

def M = 'Cell: 520-CD8: Mean'
def make = { Double v ->
    def d = PathObjects.createDetectionObject(ROIs.createRectangleROI(0, 0, 5, 5, ImagePlane.getDefaultPlane()))
    if (v != null) d.getMeasurementList().put(M, v)
    return d
}
// 3 above, 2 on the threshold, 4 below, 5 without a value, 1 with NaN stored
def cells = [19d, 20d, 30d, 18.5d, 18.5d, 1d, 2d, 18.4d, 18d, null, null, null, null, null, Double.NaN].collect(make)
def value = { it.getMeasurementList().getOrDefault(M, Double.NaN) }

def quPathCount = { double t ->
    def pos = PathClass.fromString('CD8 T'), neg = PathClass.fromString('Ignore*')
    cells.each { it.resetPathClass() }
    new ObjectClassifiers.ClassifyByMeasurementBuilder(M).threshold(t).filter(PathObjectFilter.DETECTIONS_ALL)
            .above(pos).aboveEquals(pos).below(neg).build().classifyObjects(null, cells, true)
    return cells.count { it.getPathClass() == pos }
}
check(quPathCount(18.5d) == 5, 'QuPath at 18.5: 5 positive (3 above, 2 equal)')
[18.5d, 18.499d, 18.4d, 1d, 0d, 30d, 31d].each { double t ->
    int expected = quPathCount(t)
    int caller = cells.count { Gate.isPositive(value(it), t) }
    int viewer = cells.count { AxisMath.isPositive(value(it), t) }
    check(caller == expected && viewer == expected, "threshold ${t}: caller ${caller}, viewer ${viewer}, QuPath ${expected}")
}
check(!Gate.isPositive(Double.NaN, 18.5d) && !AxisMath.isPositive(Double.NaN, 18.5d), 'no value: not positive')
check(!Gate.isPositive(20d, Double.NaN) && !AxisMath.isPositive(20d, Double.NaN), 'no threshold: not positive')

// Otsu: when most cells share the minimum, that background stays negative
[true, false].each { boolean log ->
    def sparse = [0d] * 900 + (1..100).collect { 40d + it / 10d }
    double t = Gate.otsu(sparse, log, 512)
    check(t > 0 && sparse.count { Gate.isPositive(it, t) } == 100, "Otsu on 90% zeros, log=${log}: 100 of 1000 positive (t=${t})")
}

// No panel may compare a value with a threshold on its own again
['phenotype/PhenotypeCallerPanel', 'viewer/PhenotypeViewerPanel'].each { String p ->
    def text = new File("src/main/groovy/qupath/ext/spatialtoolkit/panels/${p}.groovy").getText('UTF-8')
    def loose = text.readLines().findAll { it =~ /[\w\]] > (t\b|tX\b|tY\b|thr\b|\(?\w+(\[i\]\[2\]|\.threshold)|row\.getThreshold)/ }
    check(loose.isEmpty(), "${p}: all counts use isPositive ${loose ?: ''}")
}
println 'Threshold rule checks passed'
