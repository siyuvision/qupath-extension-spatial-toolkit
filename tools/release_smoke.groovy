// Headless regression tests. Run with QuPath app/* and the new JAR on classpath.
import qupath.lib.objects.PathObjects
import qupath.lib.roi.ROIs
import qupath.lib.regions.ImagePlane
import qupath.ext.spatialtoolkit.SpatialToolkitExtension

def root = new File(args[0])
def source = new File(root, 'src/main/groovy/qupath/ext/spatialtoolkit/panels/figures/SpatialFiguresPanel.groovy').getText('UTF-8')
def imports = '''
import qupath.lib.objects.PathObject
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.prep.PreparedGeometryFactory
'''
def binding = new Binding()
def shell = new GroovyShell(this.class.classLoader, binding)
// Extract the actual closure code, not a rewritten approximation of the algorithm.
def extract = { String name ->
    def match = source =~ /(?ms)^        def ${name} = \{.*?^        \}/
    assert match.find(): "Closure not found: $name"
    shell.evaluate(imports + match.group().replaceFirst('def ' + name + ' =', name + ' ='))
    binding.getVariable(name)
}
def plane = ImagePlane.getDefaultPlane()
def cells = [1d, 5d, 9d].collect { x ->
    def cell = PathObjects.createDetectionObject(ROIs.createRectangleROI(x - 0.1, 0.9, 0.2, 0.2, plane))
    cell.getMeasurementList().put('Cell: CD8: Mean', x)
    cell
}
def ann = { x, width -> PathObjects.createAnnotationObject(ROIs.createRectangleROI(x, 0, width, 2, plane)) }
def a = ann(0, 6), b = ann(4, 6), empty = ann(20, 2)
def state = [scopeAnns: [], annCells: [:]]
binding.setVariable('state', state)
binding.setVariable('detections', cells)
extract('cellsInAnnotation')
def scope = extract('cellsInScope')
assert scope().size() == 3
println 'PASS whole image: 3/3 cells'
state.scopeAnns = [a]
assert scope() == cells[0..1]
println 'PASS annotation A: 2/3 cells'
state.scopeAnns = [a, b]
assert scope().size() == 3 && scope().toSet().size() == 3
println 'PASS overlapping annotations: 3 unique cells (not 4)'
state.scopeAnns = [empty]
assert scope().isEmpty()
println 'PASS empty annotation: 0 cells'
a.setROI(ROIs.createRectangleROI(0, 0, 2, 2, plane))
state.scopeAnns = [a]
assert scope() == [cells[0]]
println 'PASS edited ROI: 1 cell, not cached 2'
binding.setVariable('imageName', 'synthetic')
binding.setVariable('pxUm', 0.5d)
binding.setVariable('intensityMeasurements', ['Cell: CD8: Mean'])
binding.setVariable('classificationText', { obj -> obj.getPathClass()?.toString() ?: '' })
binding.setVariable('resolveMeas', { markers, compartments -> [measByMarker: [CD8: 'Cell: CD8: Mean'], missing: []] })
def table = extract('buildCellTable')(['CD8'], [CD8: 'Cell'], scope())
assert table.rows.size() == 1
assert table.rows[0][2] == '0.5000' && table.rows[0][5] == '1.000000'
println 'PASS scoped table: 1 row; x=0.5000 um; CD8=1.000000'
assert source.contains('buildCellTable(markers, compartmentMap(), exportCells)')
assert source.contains("if (exportCells.isEmpty())")
println 'PASS export callback uses scoped cells and checks empty scope (source assertion)'
def version = (new File(root, 'build.gradle.kts').getText('UTF-8') =~ /version\s*=\s*"([^"]+)"/)[0][1]
assert SpatialToolkitExtension.getPackage().getImplementationVersion() == version
['instanseg.InstanSegPanel', 'cellpose.CellposeBridgePanel', 'phenotype.PhenotypeCallerPanel',
 'nn.NearestNeighbourPanel', 'infiltration.InfiltrationPanel', 'figures.SpatialFiguresPanel'].each {
    Class.forName('qupath.ext.spatialtoolkit.panels.' + it)
}
println "PASS version ${version} and six panel classes load (no UI opened)"
