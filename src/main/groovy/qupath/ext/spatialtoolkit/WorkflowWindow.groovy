package qupath.ext.spatialtoolkit

import javafx.animation.KeyFrame
import javafx.animation.Timeline
import javafx.application.Platform
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Scene
import javafx.scene.control.*
import javafx.scene.layout.*
import javafx.stage.Stage
import javafx.stage.WindowEvent
import javafx.util.Duration
import qupath.fx.dialogs.Dialogs
import qupath.lib.gui.QuPathGUI
import qupath.ext.spatialtoolkit.panels.instanseg.InstanSegPanel
import qupath.ext.spatialtoolkit.panels.cellpose.CellposeBridgePanel
import qupath.ext.spatialtoolkit.panels.phenotype.PhenotypeCallerPanel
import qupath.ext.spatialtoolkit.panels.viewer.PhenotypeViewerPanel
import qupath.ext.spatialtoolkit.panels.nn.NearestNeighbourPanel
import qupath.ext.spatialtoolkit.panels.infiltration.InfiltrationPanel
import qupath.ext.spatialtoolkit.panels.figures.SpatialFiguresPanel

/** A single image-bound workspace. Rebuild panels on entry so snapshots never
 * retain cells or classes from an earlier segmentation/classification. */
class WorkflowWindow {
    private static final Map<QuPathGUI, WorkflowWindow> WINDOWS = new WeakHashMap<>()
    private static final Map<String, String> TITLES = [
        instanseg: 'InstanSeg', cellpose: 'Self-hosted / Cellpose',
        phenotype: 'Phenotype caller', viewer: 'Phenotype viewer', nn: 'Nearest neighbour explorer',
        infiltration: 'Infiltration analyzer', figures: 'Spatial figures']
    private final QuPathGUI gui
    private final Stage stage = new Stage()
    private final BorderPane root = new BorderPane()
    private final VBox navigation = new VBox(8)
    private final HBox footer = new HBox(8)
    private final Label status = new Label()
    private final Map<String, Button> links = [:]
    private final Timeline refresh
    private Stage panelStage
    private Closure busy = { false }
    private String current
    private Object imageData
    private final javafx.beans.value.ChangeListener imageListener
    private int generation = 0
    private boolean cellsReady = false
    private boolean classesReady = false

    static void show(QuPathGUI gui, String step = 'instanseg') {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater { show(gui, step) }; return
        }
        def workspace = WINDOWS[gui]
        if (workspace == null) {
            workspace = new WorkflowWindow(gui)
            WINDOWS[gui] = workspace
        }
        workspace.stage.show()
        workspace.stage.toFront()
        workspace.open(step)
    }

    private WorkflowWindow(QuPathGUI gui) {
        this.gui = gui
        imageData = gui.getImageData()
        stage.initOwner(gui.getStage())
        stage.title = 'Spatial Toolkit — Workflow'
        navigation.padding = new Insets(14)
        navigation.prefWidth = 235
        ['1. Segmentation': ['instanseg', 'cellpose'],
         '2. Phenotyping': ['phenotype', 'viewer'],
         '3. Spatial analysis': ['nn', 'infiltration'],
         '4. Figures': ['figures']].each { heading, keys ->
            navigation.children.add(new Label(heading))
            keys.each { key ->
                def button = new Button(TITLES[key])
                button.maxWidth = Double.MAX_VALUE
                button.onAction = { open(key) }
                links[key] = button
                navigation.children.add(button)
            }
        }
        def layerButton = new Button('Saved result layers…')
        layerButton.onAction = { SavedSpatialLayers.showManager(gui) }
        navigation.children.addAll(new Separator(), layerButton)
        status.wrapText = true
        navigation.children.add(status)
        footer.padding = new Insets(10)
        footer.alignment = Pos.CENTER_RIGHT
        root.left = navigation
        root.bottom = footer
        stage.scene = new Scene(root, 1220, 860)
        stage.width = 1240
        stage.height = 900
        stage.minWidth = 900
        stage.minHeight = 620
        refresh = new Timeline(new KeyFrame(Duration.millis(400), { e -> updateAvailability() } as javafx.event.EventHandler))
        refresh.cycleCount = Timeline.INDEFINITE
        refresh.play()
        stage.onCloseRequest = { e ->
            if (busy()) {
                e.consume()
                Dialogs.showInfoNotification('Spatial Toolkit', 'Wait for the current task to finish or stop it before closing.')
            }
        }
        stage.onHidden = { e ->
            ++generation
            disposePanel()
            refresh.stop()
            gui.imageDataProperty().removeListener(imageListener)
            WINDOWS.remove(gui)
        }
        imageListener = { o, before, after ->
            if (root.center != null) root.center.disable = true
            updateAvailability()
        } as javafx.beans.value.ChangeListener
        gui.imageDataProperty().addListener(imageListener)
        updateAvailability()
    }

    private void disposePanel() {
        if (panelStage != null) {
            def handler = panelStage.onHidden
            panelStage.onHidden = null
            handler?.handle(new WindowEvent(panelStage, WindowEvent.WINDOW_HIDDEN))
            panelStage = null
        }
        busy = { false }
        root.center = null
    }

    private boolean allowed(String key) {
        def data = gui.getImageData()
        if (data == null) return false
        if (key in ['instanseg', 'cellpose']) return true
        if (!cellsReady) return false
        if (key in ['nn', 'infiltration'])
            return classesReady
        return true
    }

    private void updateAvailability() {
        // One hierarchy read per refresh, shared by every navigation button.
        def cells = gui.getImageData()?.hierarchy?.detectionObjects
        cellsReady = cells != null && !cells.isEmpty()
        classesReady = cellsReady && cells.any { it.pathClass != null }
        boolean running = busy()
        if (!imageData.is(gui.getImageData()) && !running) {
            ++generation
            disposePanel()
            imageData = gui.getImageData()
            current = null
            root.center = new Label('Image changed. Select a workflow step for this image.')
        }
        if (root.center != null) root.center.disable = !imageData.is(gui.getImageData())
        links.each { key, button ->
            button.disable = running || !allowed(key)
            button.style = key == current ? '-fx-font-weight: bold; -fx-base: #bed9ec;' : ''
        }
        footer.children.each { node ->
            if (node instanceof Button) node.disable = running || !allowed((String) node.userData)
        }
        status.text = running ? 'Task running…' :
            'Segment cells → apply classifications → choose either spatial analysis.\nSave result layers before switching tools. Panels reload current image data on entry.'
    }

    private void addNext(String key, String label) {
        def button = new Button(label)
        button.userData = key
        button.onAction = { open(key) }
        footer.children.add(button)
    }

    private void open(String key) {
        updateAvailability()
        if (busy() || !allowed(key)) { updateAvailability(); return }
        if (current == key && panelStage != null) return
        ++generation
        int request = generation
        disposePanel()
        imageData = gui.getImageData()
        current = key
        footer.children.clear()
        if (key in ['instanseg', 'cellpose']) addNext('phenotype', 'Next: Phenotype caller →')
        if (key == 'phenotype') {
            addNext('instanseg', '← Segmentation')
            addNext('viewer', 'Next: Phenotype viewer →')
            addNext('nn', 'Next: Nearest neighbour →')
            addNext('infiltration', 'Next: Infiltration →')
        }
        if (key == 'viewer') {
            addNext('phenotype', '← Phenotype caller')
            addNext('nn', 'Next: Nearest neighbour →')
            addNext('infiltration', 'Next: Infiltration →')
        }
        if (key in ['nn', 'infiltration']) {
            addNext('phenotype', '← Phenotype caller')
            addNext(key == 'nn' ? 'infiltration' : 'nn', key == 'nn' ? 'Infiltration ↔' : 'Nearest neighbour ↔')
            addNext('figures', 'Next: Spatial figures →')
        }
        if (key == 'figures') {
            addNext('nn', '← Nearest neighbour')
            addNext('infiltration', '← Infiltration')
        }
        root.center = new Label('Opening ' + TITLES[key] + '…')
        def present = { Stage source, Closure running ->
            if (request != generation || !stage.showing) {
                source.onHidden?.handle(new WindowEvent(source, WindowEvent.WINDOW_HIDDEN))
                return
            }
            panelStage = source
            busy = running
            def content = source.scene.root
            source.scene.root = new Pane()
            if (content instanceof ScrollPane || content instanceof SplitPane) root.center = content
            else {
                def scroll = new ScrollPane(content)
                scroll.fitToWidth = true
                scroll.fitToHeight = true
                root.center = scroll
            }
            updateAvailability()
        }
        try {
            switch (key) {
                case 'instanseg': InstanSegPanel.show(gui, present); break
                case 'cellpose': CellposeBridgePanel.show(gui, present); break
                case 'phenotype': PhenotypeCallerPanel.show(gui, present); break
                case 'viewer': PhenotypeViewerPanel.show(gui, present); break
                case 'nn': NearestNeighbourPanel.show(gui, present); break
                case 'infiltration': InfiltrationPanel.show(gui, present); break
                case 'figures': SpatialFiguresPanel.show(gui, present); break
            }
        } catch (Exception ex) {
            root.center = new Label('Could not open ' + TITLES[key] + ': ' + ex.message)
            Dialogs.showErrorMessage('Spatial Toolkit', ex)
        }
        Platform.runLater {
            if (request == generation && panelStage == null)
                root.center = new Label('This tool could not open. Check its message and select another workflow step.')
        }
        updateAvailability()
    }
}
