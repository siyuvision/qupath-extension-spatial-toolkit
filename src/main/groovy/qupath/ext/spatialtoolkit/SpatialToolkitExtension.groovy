package qupath.ext.spatialtoolkit

import org.slf4j.Logger
import org.slf4j.LoggerFactory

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

        gui.installCommand("$MENU>Nearest neighbour explorer",
                { -> qupath.ext.spatialtoolkit.panels.NearestNeighbourPanel.show(gui) } as Runnable)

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
