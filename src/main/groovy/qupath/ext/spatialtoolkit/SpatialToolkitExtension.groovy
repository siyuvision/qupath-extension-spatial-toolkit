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
import qupath.fx.dialogs.Dialogs
import qupath.lib.gui.extensions.QuPathExtension

/**
 * Entry point. All analysis commands select a step in the workflow window.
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
        SavedSpatialLayers.install(gui)

        gui.installCommand("$MENU>Open workflow",
                { -> WorkflowWindow.show(gui) } as Runnable)

        // Ordered as the analysis runs, so the menu itself shows the pipeline:
        // segment, then phenotype, then look at where the cells are.
        gui.installCommand("$MENU>1. Segment cells (InstanSeg, no Python)",
                { -> WorkflowWindow.show(gui, 'instanseg') } as Runnable)
        gui.installCommand("$MENU>1b. Segment cells (Cellpose, needs Python)",
                { -> WorkflowWindow.show(gui, 'cellpose') } as Runnable)
        gui.installCommand("$MENU>1c. Use existing segmentation (GeoJSON, annotations or detections)",
                { -> WorkflowWindow.show(gui, 'existing') } as Runnable)
        gui.installCommand("$MENU>2. Phenotype caller",
                { -> WorkflowWindow.show(gui, 'phenotype') } as Runnable)
        gui.installCommand("$MENU>2b. Phenotype viewer",
                { -> WorkflowWindow.show(gui, 'viewer') } as Runnable)
        gui.installCommand("$MENU>3. Nearest neighbour explorer",
                { -> WorkflowWindow.show(gui, 'nn') } as Runnable)
        gui.installCommand("$MENU>3b. Infiltration analyzer",
                { -> WorkflowWindow.show(gui, 'infiltration') } as Runnable)
        gui.installCommand("$MENU>4. Spatial figures",
                { -> WorkflowWindow.show(gui, 'figures') } as Runnable)
        gui.installCommand("$MENU>Saved result layers",
                { -> SavedSpatialLayers.showManager(gui) } as Runnable)

        gui.installCommand("$MENU>About Spatial Toolkit",
                { -> Dialogs.showInfoNotification('Spatial Toolkit',
                        Lang.t('Version: %s\nRequires QuPath 0.7.0. See the release package for build details.',
                                SpatialToolkitExtension.getPackage().getImplementationVersion() ?: Lang.t('development'))) } as Runnable)
        gui.installCommand("$MENU>Contact",
                { -> Contact.show(gui.getStage()) } as Runnable)
        // Bilingual on purpose: whoever cannot read the current language can still find it
        gui.installCommand("$MENU>Language \u2014 \u8bed\u8a00>English", { ->
            Lang.setLang('en')
            WorkflowWindow.languageChanged(gui)
            Dialogs.showInfoNotification('Spatial Toolkit', Lang.t('Language set to English.'))
        } as Runnable)
        gui.installCommand("$MENU>Language \u2014 \u8bed\u8a00>\u4e2d\u6587", { ->
            Lang.setLang('zh')
            WorkflowWindow.languageChanged(gui)
            Dialogs.showInfoNotification('Spatial Toolkit', Lang.t('Language set to Chinese.'))
        } as Runnable)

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
