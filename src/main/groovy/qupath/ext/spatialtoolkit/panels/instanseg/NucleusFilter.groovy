package qupath.ext.spatialtoolkit.panels.instanseg

import qupath.lib.objects.PathObject
import qupath.lib.objects.PathObjectTools

/**
 * Finds and drops the cells InstanSeg outlined without a nucleus.
 *
 * The fluorescence model predicts nuclei and cells side by side and then pairs
 * them; its own post-processing keeps the cells that found no nucleus
 * (allow_unnucleated_cells). Some are real cells cut above or below the nucleus,
 * others are debris. No GUI in here, so it can be tested on its own.
 */
class NucleusFilter {

    /** The cells below these parents, leaving out the ones that were there before the run. */
    static List<PathObject> newCells(Collection<? extends PathObject> parents, Set<PathObject> before) {
        def out = new LinkedHashSet<PathObject>()
        for (PathObject parent : parents)
            for (PathObject child : parent.getDescendantObjects(null))
                if (child.isCell() && !before.contains(child))
                    out.add(child)
        return new ArrayList<PathObject>(out)
    }

    static List<PathObject> withoutNucleus(Collection<? extends PathObject> cells) {
        return cells.findAll { PathObjectTools.getNucleusROI(it) == null } as List<PathObject>
    }

    /**
     * Remove these cells from their parents. Rebuilds each parent's child list
     * once instead of removing one by one, as there can be tens of thousands.
     * Does not notify the hierarchy; the caller fires one event at the end.
     */
    static void drop(Collection<? extends PathObject> cells) {
        def gone = Collections.newSetFromMap(new IdentityHashMap<PathObject, Boolean>())
        gone.addAll(cells)
        def parents = Collections.newSetFromMap(new IdentityHashMap<PathObject, Boolean>())
        for (PathObject cell : cells)
            if (cell.getParent() != null)
                parents.add(cell.getParent())
        for (PathObject parent : parents) {
            def kept = new ArrayList<PathObject>()
            for (PathObject child : parent.getChildObjects())
                if (!gone.contains(child))
                    kept.add(child)
            parent.clearChildObjects()
            parent.addChildObjects(kept)
        }
    }
}
