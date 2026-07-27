package qupath.ext.spatialtoolkit

import org.slf4j.Logger
import org.slf4j.LoggerFactory

import qupath.ext.spatialtoolkit.panels.cellpose.CellposeBridgePanel
import qupath.ext.spatialtoolkit.panels.figures.SpatialFiguresPanel
import qupath.ext.spatialtoolkit.panels.infiltration.InfiltrationPanel
import qupath.ext.spatialtoolkit.panels.instanseg.InstanSegPanel
import qupath.ext.spatialtoolkit.panels.nn.NearestNeighbourPanel
import qupath.ext.spatialtoolkit.panels.phenotype.PhenotypeCallerPanel
import qupath.lib.common.Version
import qupath.lib.gui.QuPathGUI
import qupath.lib.gui.extensions.QuPathExtension

/**
 * Entry point. Registers one menu command per panel.
 *
 * The panels themselves are Groovy, carried over from the script versions
 * with their logic intact; this class only decides what appears in the menu
 * and hands each panel the QuPathGUI it needs.
 */
class SpatialToolkitExtension implements QuPathExtension {

    private static final Logger logger = LoggerFactory.getLogger(SpatialToolkitExtension)

    private static final String MENU = 'Extensions>Spatial Toolkit'

    private boolean installed = false

    @Override
    void installExtension(QuPathGUI gui) {
        if (installed) {
            logger.debug('Spatial Toolkit already installed, skipping')
            return
        }
        installed = true

        // Ordered as the analysis runs, so the menu itself shows the pipeline:
        // segment, then phenotype, then look at where the cells are.
        gui.installCommand("$MENU>1. Segment cells (InstanSeg, no Python)",
                { -> InstanSegPanel.show(gui) } as Runnable)
        gui.installCommand("$MENU>1b. Segment cells (Cellpose, needs Python)",
                { -> CellposeBridgePanel.show(gui) } as Runnable)
        gui.installCommand("$MENU>2. Phenotype caller",
                { -> PhenotypeCallerPanel.show(gui) } as Runnable)
        gui.installCommand("$MENU>3. Nearest neighbour explorer",
                { -> NearestNeighbourPanel.show(gui) } as Runnable)
        gui.installCommand("$MENU>4. Infiltration analyzer",
                { -> InfiltrationPanel.show(gui) } as Runnable)
        gui.installCommand("$MENU>5. Spatial figures",
                { -> SpatialFiguresPanel.show(gui) } as Runnable)

        logger.info('Spatial Toolkit installed')
    }

    @Override
    String getName() {
        return 'Spatial Toolkit'
    }

    @Override
    String getDescription() {
        return '多重荧光空间分析工具集：分割、表型判定、空间分析与作图'
    }

    @Override
    Version getQuPathVersion() {
        return Version.parse('0.7.0')
    }
}
