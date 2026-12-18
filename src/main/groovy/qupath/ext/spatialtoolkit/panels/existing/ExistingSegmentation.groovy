package qupath.ext.spatialtoolkit.panels.existing

import qupath.lib.io.PathIO
import qupath.lib.objects.PathCellObject
import qupath.lib.objects.PathObject
import qupath.lib.objects.PathObjects
import qupath.lib.roi.GeometryTools
import qupath.lib.roi.interfaces.ROI

/**
 * Turns outlines made elsewhere into the cell detections the rest of the
 * toolkit reads. No GUI here, so it can be checked without QuPath running
 * (tools/existing_segmentation_smoke.groovy).
 *
 * Every downstream panel reads hierarchy.getDetectionObjects(). Outlines that
 * arrive as annotations are invisible to them, and tools often write them that
 * way: CellViT++ puts every cell of one type into a single annotation whose ROI
 * is a MultiPolygon, so a whole slide imports as a handful of annotations.
 * Each polygon in such a ROI is one cell, and becomes one detection here.
 */
class ExistingSegmentation {

    /** One polygon per cell; points and lines have no outline and give nothing. */
    static List<ROI> outlines(ROI roi) {
        if (roi == null || !roi.isArea())
            return []
        def geometry = roi.getGeometry()
        int n = geometry.getNumGeometries()
        if (n <= 1)
            return roi.getArea() > 0 ? [roi] : []
        def plane = roi.getImagePlane()
        def parts = []
        for (int i = 0; i < n; i++) {
            def part = geometry.getGeometryN(i)
            // Polygons keep their holes; anything that is not an area (a stray
            // line in a GeometryCollection) is dropped rather than turned into a cell.
            if (part.getArea() <= 0)
                continue
            parts.add(GeometryTools.geometryToROI(part, plane))
        }
        return parts
    }

    /** How many cells an object would become. Cheap: no ROIs are built. */
    static int countOutlines(PathObject object) {
        def roi = object?.getROI()
        if (roi == null || !roi.isArea())
            return 0
        def geometry = roi.getGeometry()
        int n = geometry.getNumGeometries()
        if (n <= 1)
            return roi.getArea() > 0 ? 1 : 0
        int count = 0
        for (int i = 0; i < n; i++)
            if (geometry.getGeometryN(i).getArea() > 0)
                count++
        return count
    }

    /**
     * One detection per outline, keeping the source's classification.
     *
     * A detection or cell that is already a single outline is passed through
     * unchanged, so a QuPath export keeps its nucleus and measurements. Anything
     * else -- annotations, and multi-part detections -- is split.
     */
    static List<PathObject> toDetections(Collection<PathObject> sources) {
        def out = new ArrayList<PathObject>()
        for (PathObject source : sources) {
            if (source == null || source.getROI() == null)
                continue
            if (source.isDetection() && countOutlines(source) == 1) {
                out.add(source)
                continue
            }
            def pathClass = source.getPathClass()
            for (ROI part : outlines(source.getROI()))
                out.add(PathObjects.createDetectionObject(part, pathClass))
        }
        return out
    }

    /** What a list of objects holds, for the log and the confirmation. */
    static Map summarize(Collection<PathObject> objects) {
        def result = [annotations: 0, annotationOutlines: 0, detections: 0, detectionOutlines: 0,
                      cells: 0, points: 0, other: 0, classes: new TreeMap<String, Integer>()]
        for (PathObject o : objects) {
            def roi = o.getROI()
            if (roi == null) {
                result.other++
                continue
            }
            if (roi.isPoint()) {
                result.points++
                continue
            }
            int n = countOutlines(o)
            if (n == 0) {
                result.other++
                continue
            }
            if (o.isAnnotation()) {
                result.annotations++
                result.annotationOutlines += n
            } else if (o.isDetection()) {
                result.detections++
                result.detectionOutlines += n
                if (o instanceof PathCellObject && ((PathCellObject) o).getNucleusROI() != null)
                    result.cells++
            } else {
                result.other++
                continue
            }
            String name = o.getPathClass()?.toString() ?: 'Unclassified'
            result.classes.merge(name, n, Integer::sum)
        }
        return result
    }

    /** Annotations and detections with an outline: what can become cells. */
    static List<PathObject> usable(Collection<PathObject> objects) {
        return objects.findAll { (it.isAnnotation() || it.isDetection()) && countOutlines(it) > 0 }
    }

    /**
     * Read a GeoJSON file into objects.
     *
     * QuPath reads a FeatureCollection, but CellViT++ writes a bare array of
     * features, which is valid GeoJSON in spirit and not in QuPath's reader.
     * A leading '[' is wrapped into a FeatureCollection on the fly, without
     * loading the file into memory first -- a whole slide can be hundreds of MB.
     */
    static List<PathObject> readGeoJson(File file) {
        def raw = new PushbackInputStream(new BufferedInputStream(new FileInputStream(file)), 4)
        try {
            int c = raw.read()
            // UTF-8 byte order mark
            if (c == 0xEF) {
                raw.read(); raw.read()
                c = raw.read()
            }
            while (c >= 0 && Character.isWhitespace((char) c))
                c = raw.read()
            if (c < 0)
                return []
            raw.unread(c)
            InputStream input = raw
            if (c == ('[' as char)) {
                input = new SequenceInputStream(Collections.enumeration([
                        new ByteArrayInputStream('{"type":"FeatureCollection","features":'.getBytes('UTF-8')),
                        raw,
                        new ByteArrayInputStream('}'.getBytes('UTF-8'))]))
            }
            return PathIO.readObjectsFromGeoJSON(input)
        } finally {
            raw.close()
        }
    }

    /** Detections whose cells have a nucleus can be measured per compartment. */
    static boolean hasNucleus(PathObject o) {
        return o instanceof PathCellObject && ((PathCellObject) o).getNucleusROI() != null
    }
}
