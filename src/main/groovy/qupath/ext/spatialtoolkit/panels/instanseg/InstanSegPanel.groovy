package qupath.ext.spatialtoolkit.panels.instanseg

/**
 * Segmentation without Python.
 *
 * QuPath 0.7 already carries the DJL PyTorch engine, and InstanSeg's models are
 * TorchScript with their post-processing inside the traced graph, so the whole
 * thing runs in Java. Nothing to install, no interpreter to find.
 *
 * The fluorescence model returns nuclei and cells together, which the Cellpose
 * route cannot do -- there a single mask has to be grown outwards to invent a
 * cytoplasm. That difference matters downstream: the Phenotype Caller can gate
 * each marker on the compartment it actually lives in only when the cells carry
 * a real nucleus boundary.
 */

import javafx.application.Platform
import javafx.geometry.Insets
import javafx.scene.Scene
import javafx.scene.control.Button
import javafx.scene.control.CheckBox
import javafx.scene.control.ComboBox
import javafx.scene.control.Label
import javafx.scene.control.ListView
import javafx.scene.control.SelectionMode
import javafx.scene.control.Separator
import javafx.scene.control.Spinner
import javafx.scene.control.SpinnerValueFactory
import javafx.scene.control.TextArea
import javafx.scene.control.Tooltip
import javafx.scene.layout.GridPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.Stage
import javafx.stage.Window

import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path

// The original package, not the shaded one: relocation happens when the jar is
// assembled, and it rewrites these references too. Importing the shaded name
// here would simply not compile.
import qupath.ext.instanseg.core.InstanSeg
import qupath.ext.instanseg.core.InstanSegModel
import qupath.ext.spatialtoolkit.DjlSupport
import qupath.ext.spatialtoolkit.DjlSupport.InferenceDevice
import qupath.ext.spatialtoolkit.Lang
import qupath.fx.dialogs.Dialogs
import qupath.lib.gui.QuPathGUI
import qupath.lib.gui.TaskRunnerFX
import qupath.lib.objects.PathObject
import qupath.lib.objects.PathObjects
import qupath.lib.roi.ROIs

class InstanSegPanel {

    private static final String PANEL_TITLE = 'Segment cells (InstanSeg)'

    /**
     * Models published alongside InstanSeg, all Apache-2.0. Downloaded on first
     * use into the same folder the official InstanSeg extension uses, so anyone
     * who already has them does not fetch them twice.
     */
    private static final List<Map> MODELS = [
            [name   : 'fluorescence_nuclei_and_cells', version: '0.1.1',
             label  : 'Fluorescence — nuclei and cells (best for multiplex)',
             url    : 'https://github.com/instanseg/instanseg/releases/download/instanseg_models_v0.1.1/fluorescence_nuclei_and_cells.zip'],
            [name   : 'brightfield_nuclei', version: '0.1.1',
             label  : 'Brightfield — nuclei (H&E / IHC)',
             url    : 'https://github.com/instanseg/instanseg/releases/download/instanseg_models_v0.1.1/brightfield_nuclei.zip'],
            [name   : 'single_channel_nuclei', version: '0.1.2',
             label  : 'Single channel — nuclei only',
             url    : 'https://github.com/instanseg/instanseg/releases/download/instanseg_models_v0.1.2/single_channel_nuclei.zip'],
    ]

    private static Path modelDir() {
        def dir = Path.of(System.getProperty('user.home'), 'QuPath', 'v0.7', 'instanseg', 'downloaded')
        Files.createDirectories(dir)
        return dir
    }

    static void show(QuPathGUI gui, Closure present = null) {
        def viewer = gui.getViewer()
        def imageData = viewer?.getImageData()
        if (imageData == null) {
            Dialogs.showErrorMessage(Lang.t(PANEL_TITLE), Lang.t('Open an image first.'))
            return
        }

        // Replace a panel left open from a previous run, in either language
        for (Window w : Window.getWindows().toList()) {
            if (w instanceof Stage && (PANEL_TITLE == ((Stage) w).getTitle() || Lang.ZH[PANEL_TITLE] == ((Stage) w).getTitle()))
                ((Stage) w).close()
        }

        def server = imageData.getServer()
        def channels = (0..<server.nChannels()).collect { server.getChannel(it).getName() }

        // Pick the model that matches the image rather than always defaulting to
        // fluorescence. The fluorescence model on an H&E or DAB slide does not
        // fail -- it finds almost nothing, which reads as the tool being broken
        // rather than as the wrong model having been left selected.
        boolean brightfield = imageData.isBrightfield()

        def comboModel = new ComboBox<String>()
        comboModel.getItems().setAll(MODELS.collect { Lang.t(it.label as String) })
        comboModel.getSelectionModel().select(brightfield ? 1 : 0)
        comboModel.setMaxWidth(Double.MAX_VALUE)

        def listChannels = new ListView<String>()
        listChannels.getItems().setAll(channels)
        listChannels.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE)
        listChannels.setPrefHeight(130)
        // DAPI alone is enough for nuclei; adding a cytoplasmic marker helps the
        // model find cell boundaries, so preselect DAPI plus one if present.
        if (brightfield) {
            // Nothing here is a nuclear channel; the model wants all of RGB.
            listChannels.getSelectionModel().selectAll()
        } else {
            int dapi = channels.findIndexOf { it ==~ /(?i).*dapi.*/ }
            if (dapi >= 0)
                listChannels.getSelectionModel().select(dapi)
            int ck = channels.findIndexOf { it ==~ /(?i)^(ck|pan.?ck|cytokeratin).*/ }
            if (ck >= 0)
                listChannels.getSelectionModel().select(ck)
        }

        def spinTile = new Spinner<Integer>(new SpinnerValueFactory.IntegerSpinnerValueFactory(128, 2048, 512, 128))
        spinTile.setPrefWidth(90)
        def spinThreads = new Spinner<Integer>(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                1, Runtime.getRuntime().availableProcessors(),
                Math.min(4, Runtime.getRuntime().availableProcessors()), 1))
        spinThreads.setPrefWidth(90)

        def comboDevice = new ComboBox<InferenceDevice>()
        comboDevice.setDisable(true)
        def cbMeasure = new CheckBox(Lang.t('Measure intensities after segmenting'))
        cbMeasure.setSelected(true)
        def cbNucleusOnly = new CheckBox(Lang.t('Nuclei only (no cell boundaries)'))
        // The model pairs nuclei with cells afterwards and keeps cells left without
        // one. They cannot be judged for a nuclear marker, so drop them by default.
        def cbNeedNucleus = new CheckBox(Lang.t('Keep only cells with a nucleus'))
        cbNeedNucleus.setSelected(true)
        cbNeedNucleus.setTooltip(new Tooltip(Lang.t('InstanSeg outlines nuclei and cells separately, so some cells end up without a nucleus: cut above or below it, weak DAPI, or debris. Untick to keep them, and treat every sample the same way.')))
        cbNeedNucleus.disableProperty().bind(cbNucleusOnly.selectedProperty())

        // InstanSeg colours every cell differently by default. Colour in QuPath
        // normally means classification, so freshly segmented cells arriving in
        // fifty colours read as though they had already been phenotyped. It is
        // genuinely useful for telling touching cells apart, so it stays -- just
        // not as the default.
        def cbRandomColors = new CheckBox(Lang.t('Random colour per cell (only to tell neighbours apart, not a classification)'))
        cbRandomColors.setSelected(false)

        def labelDevice = new Label(Lang.t('Inference device: checking…'))
        def labelStatus = new Label('')
        labelStatus.setStyle('-fx-font-weight: bold;')

        def log = new TextArea()
        log.setEditable(false)
        log.setPrefRowCount(10)
        log.setWrapText(true)

        def say = { String msg ->
            Platform.runLater { log.appendText(msg + '\n') }
        }
        def setStatus = { String msg ->
            Platform.runLater { labelStatus.setText(msg) }
        }

        def btnRun = new Button(Lang.t('Segment selected region'))
        btnRun.setMaxWidth(Double.MAX_VALUE)
        btnRun.setDisable(true)

        // Settle the engine off the UI thread. Loading the native libraries
        // takes a few seconds the first time, and doing it inline would make the
        // panel look frozen on open.
        def probe = {
            def devices = DjlSupport.availableDevices()
            String text = DjlSupport.describe(devices)
            String reason = DjlSupport.failureReason()
            Platform.runLater {
                labelDevice.setText(text)
                comboDevice.getItems().setAll(devices)
                comboDevice.setValue(devices.contains(InferenceDevice.CUDA) ? InferenceDevice.CUDA : InferenceDevice.CPU)
                comboDevice.setDisable(false)
                btnRun.setDisable(false)
                if (reason != null) {
                    log.appendText(Lang.t('Engine unavailable: %s', reason) + '\n')
                    if (DjlSupport.isDownloaded())
                        log.appendText(Lang.t('If CPU does not work either, open the QuPath menu Extensions > Deep Java Library and click Check / Download.') + '\n')
                }
            }
        }
        def probeThread = new Thread(probe as Runnable, 'instanseg-probe')
        probeThread.setDaemon(true)
        probeThread.start()

        btnRun.setOnAction({ e ->
            def picked = listChannels.getSelectionModel().getSelectedIndices().toList()
            if (picked.isEmpty()) {
                Dialogs.showErrorMessage(Lang.t(PANEL_TITLE), Lang.t('Select at least one channel.'))
                return
            }
            def spec = MODELS[comboModel.getSelectionModel().getSelectedIndex()]

            def current = gui.getViewer()?.getImageData()
            if (current == null) {
                Dialogs.showErrorMessage(Lang.t(PANEL_TITLE), Lang.t('Open an image first.'))
                return
            }
            def hierarchy = current.getHierarchy()

            // Whatever is selected, or the whole image if nothing is
            def selected = hierarchy.getSelectionModel().getSelectedObjects()
                    .findAll { it.isAnnotation() && it.hasROI() }
            boolean wholeImage = selected.isEmpty()
            // Whole image: the temporary parent below only owns the new cells, so
            // the old ones (attached elsewhere) would stay and every cell would be
            // there twice. Remember them and remove them once new cells exist.
            List<PathObject> previous = wholeImage ? new ArrayList<PathObject>(hierarchy.getDetectionObjects()) : []
            List<PathObject> targets
            if (wholeImage) {
                def roi = ROIs.createRectangleROI(0, 0,
                        current.getServer().getWidth(), current.getServer().getHeight(),
                        qupath.lib.regions.ImagePlane.getDefaultPlane())
                def whole = PathObjects.createAnnotationObject(roi)
                hierarchy.addObject(whole)
                targets = [whole]
            } else {
                targets = selected.toList()
            }

            btnRun.setDisable(true)
            comboDevice.setDisable(true)
            log.clear()

            // A plain thread with closures, deliberately not an anonymous Task
            // subclass: Groovy compiles an anonymous inner class declared inside
            // a static method so that it expects an enclosing instance, and
            // there is none, so it throws ClassCastException at run time saying
            // a Class cannot be cast to this panel.
            InferenceDevice device = comboDevice.getValue()
            boolean measure = cbMeasure.isSelected()
            boolean nucleusOnly = cbNucleusOnly.isSelected()
            boolean needNucleus = cbNeedNucleus.isSelected()
            def before = new HashSet<PathObject>(hierarchy.getDetectionObjects())
            boolean randomColors = cbRandomColors.isSelected()
            int tileDims = spinTile.getValue()
            int nThreads = spinThreads.getValue()

            // The list was read when the panel opened. If PyTorch was missing then,
            // it only offers CPU; once a run gets the engine going (downloaded
            // here or through the DJL menu), CUDA or MPS may have appeared.
            boolean onlyCpuListed = comboDevice.getItems().size() <= 1
            def work = {
                // InstanSeg attaches the new cells straight to the parent's child
                // list; it never goes through the hierarchy, so nothing tells the
                // viewer anything changed and the cells exist without being drawn.
                // The official InstanSeg UI fires this event afterwards, and that
                // UI is excluded from this jar, so it has to be fired here.
                def settle = {
                    Platform.runLater {
                        if (wholeImage)
                            hierarchy.removeObject(targets[0], true)   // keeps the cells
                        hierarchy.fireHierarchyChangedEvent(InstanSegPanel)
                        gui.getViewer()?.repaintEntireImage()
                    }
                }
                try {
                    say(Lang.t('Step 1/4 — Checking the inference engine'))
                    setStatus(Lang.t('Checking the PyTorch engine…'))
                    if (!DjlSupport.ensureEngine()) {
                        // QuPath keeps DJL offline, so PyTorch is never fetched
                        // behind the user's back. Ask, since it is a large download.
                        if (DjlSupport.isDownloaded())
                            throw new IllegalStateException(DjlSupport.failureReason())
                        if (!Dialogs.showConfirmDialog(Lang.t(PANEL_TITLE),
                                Lang.t('InstanSeg needs the PyTorch engine, which has not been downloaded yet.\n\nDownload it now? About 200 MB on CPU, more with NVIDIA CUDA. This happens once.')))
                            throw new IllegalStateException(Lang.t('PyTorch was not downloaded. Click the button again to download it, or use the QuPath menu Extensions > Deep Java Library > Check / Download.'))
                        say(Lang.t('  Downloading PyTorch; this can take several minutes…'))
                        setStatus(Lang.t('Downloading PyTorch…'))
                        long tDownload = System.currentTimeMillis()
                        if (!DjlSupport.ensureEngine(true))
                            throw new IllegalStateException(Lang.t('Could not download PyTorch: %s', DjlSupport.failureReason()))
                        say(Lang.t('  PyTorch ready (%s s)', (System.currentTimeMillis() - tDownload) / 1000.0))
                    }
                    if (device == InferenceDevice.MPS)
                        DjlSupport.verifyMps()

                    say(Lang.t('Step 2/4 — Preparing model %s', spec.name))
                    setStatus(Lang.t('Checking the model…'))
                    def model = InstanSegModel.fromURL(
                            spec.name as String, spec.version as String, new URL(spec.url as String))
                    long t0 = System.currentTimeMillis()
                    // First run fetches roughly 15 MB; afterwards this only verifies.
                    model.checkIfDownloaded(modelDir(), true)
                    say(Lang.t('  Model ready (%s s)', (System.currentTimeMillis() - t0) / 1000.0))
                    if (!model.isValid())
                        throw new IllegalStateException(Lang.t('The model is still invalid after downloading. Check the network or disk space.'))

                    say(Lang.t('Step 3/4 — Segmenting (%s, %s region(s))', device.label, targets.size()))
                    setStatus(Lang.t('Segmenting; progress is shown in QuPath\'s progress window…'))

                    def builder = InstanSeg.builder()
                            .model(model)
                            .device(device.device)
                            .inputChannelIndices(picked.collect { it as Integer })
                            .tileDims(tileDims)
                            .nThreads(nThreads)
                            .makeMeasurements(measure)
                            .randomColors(randomColors)
                            .taskRunner(new TaskRunnerFX(gui, nThreads))
                    builder = nucleusOnly ? builder.outputDetections() : builder.outputCells()

                    long t1 = System.currentTimeMillis()
                    def results = builder.build().detectObjects(current, targets)
                    double secs = (System.currentTimeMillis() - t1) / 1000.0

                    int failed = results.nTilesFailed()
                    int found = results.nObjectsDetected()
                    if (!nucleusOnly && found > 0) {
                        def cells = NucleusFilter.newCells(targets, before)
                        def bare = NucleusFilter.withoutNucleus(cells)
                        String percent = String.format(Locale.ROOT, '%.1f%%', 100d * bare.size() / Math.max(cells.size(), 1))
                        if (!bare.isEmpty() && bare.size() == cells.size()) {
                            // Usually a nuclei-only model: one outline per object, no pairs to check
                            say(Lang.t('  No object has a separate nucleus outline, as with a nuclei-only model, so nothing was removed'))
                        } else if (!bare.isEmpty() && needNucleus) {
                            NucleusFilter.drop(bare)
                            found -= bare.size()
                            say(Lang.t('  Removed %s of %s cells that have no nucleus (%s)', bare.size(), cells.size(), percent))
                        } else if (!bare.isEmpty()) {
                            say(Lang.t('  %s of %s cells have no nucleus (%s) and were kept', bare.size(), cells.size(), percent))
                        }
                    }
                    // The bundled core can return zero tiles on a model-load exception.
                    if (device == InferenceDevice.MPS && results.nTilesProcessed() <= failed)
                        throw new IllegalStateException(Lang.t('InstanSeg did not complete any tiles on Apple MPS. See the QuPath log for details.'))
                    // Only replace once there is something to replace with: a run
                    // that found nothing leaves the old cells alone.
                    boolean replaced = wholeImage && found > 0 && !previous.isEmpty()
                    if (replaced)
                        Platform.runLater { hierarchy.removeObjects(previous, true) }
                    settle()

                    // InstanSeg logs a failed tile and carries on, so a run that
                    // ran out of GPU memory still returns normally -- just with
                    // fewer cells, or none. Reporting only the count would make
                    // that look like a segmentation that simply found nothing.
                    if (failed > 0 || found == 0) {
                        setStatus(found == 0 ? Lang.t('Nothing detected') : Lang.t('Detected %s, but some tiles failed', found))
                        say(Lang.t('Step 4/4 — Finished, with problems'))
                        say(Lang.t('  %s tiles, %s failed, %s objects detected', results.nTilesProcessed(), failed, found))
                        if (failed > 0) {
                            say(Lang.t('  See the QuPath log for the tile errors. Try reducing the tile size from %s.', tileDims))
                            if (device != InferenceDevice.CPU)
                                say(Lang.t('  To retry on the CPU, select CPU in the inference device menu.'))
                        }
                        if (found == 0 && failed == 0) {
                            say(Lang.t('  The model ran but found nothing; usually the channels or the model are wrong:'))
                            say(Lang.t('    · multiplex fluorescence needs the Fluorescence model, with the nuclear channel selected'))
                            say(Lang.t('    · brightfield H&E / IHC needs the Brightfield model'))
                        }
                    } else {
                        setStatus(Lang.t('Detected %s objects in %s s', found, secs))
                        say(Lang.t('Step 4/4 — Done'))
                        say(Lang.t('  %s tiles, all succeeded', results.nTilesProcessed()))
                        say(Lang.t('  Detected %s objects in %s s', found, secs))
                        if (replaced)
                            say(Lang.t('  Whole image: replaced the %s existing cells (their classifications and measurements are gone)', previous.size()))
                        say(measure
                                ? Lang.t('Intensities measured; the Phenotype caller can be opened next.')
                                : Lang.t('Intensities not measured. The Phenotype caller needs them; Use existing segmentation can add them.'))
                    }
                } catch (Throwable ex) {
                    settle()
                    setStatus(device == InferenceDevice.MPS ? Lang.t('Apple MPS run failed') : Lang.t('Failed'))
                    say(Lang.t('Error: %s', ex.getMessage() ?: ex))
                    String s = ex.toString()
                    if (s.contains('native library') || s.contains('UnsatisfiedLink'))
                        say(Lang.t('The PyTorch native library failed to load. Open the QuPath menu Extensions > Deep Java Library and click Check / Download.'))
                    if (device == InferenceDevice.MPS)
                        say(Lang.t('  To retry on the CPU, select CPU in the inference device menu.'))
                    else if (s.contains('CUDA out of memory') || s.contains('cuda'))
                        say(Lang.t('If GPU memory runs out, reduce the tile size or choose CPU as the inference device.'))
                } finally {
                    Platform.runLater {
                        comboDevice.setDisable(false)
                        btnRun.setDisable(false)
                    }
                    if (onlyCpuListed && DjlSupport.ensureEngine())
                        probe()
                }
            }
            def thread = new Thread(work as Runnable, 'instanseg-run')
            thread.setDaemon(true)
            thread.start()
        })

        def grid = new GridPane()
        grid.setHgap(8); grid.setVgap(6)
        int r = 0
        grid.add(new Label(Lang.t('Model')), 0, r); grid.add(comboModel, 1, r++)
        grid.add(new Label(Lang.t('Channels')), 0, r); grid.add(listChannels, 1, r++)
        grid.add(new Label(Lang.t('Tile size')), 0, r); grid.add(spinTile, 1, r++)
        grid.add(new Label(Lang.t('Threads')), 0, r); grid.add(spinThreads, 1, r++)
        grid.add(new Label(Lang.t('Inference device')), 0, r); grid.add(comboDevice, 1, r++)
        GridPane.setHgrow(comboModel, Priority.ALWAYS)
        GridPane.setHgrow(listChannels, Priority.ALWAYS)

        def root = new VBox(8,
                new Label(brightfield
                        ? Lang.t('Brightfield image: the Brightfield model was selected. Segments the selected annotations, or the whole image when none is selected.')
                        : Lang.t('Segments the selected annotations, or the whole image when none is selected.')),
                grid,
                cbNucleusOnly, cbNeedNucleus, cbMeasure, cbRandomColors,
                labelDevice,
                new Separator(),
                btnRun,
                new HBox(8, new Label(Lang.t('Log')), labelStatus),
                log)
        VBox.setVgrow(log, Priority.ALWAYS)
        root.setPadding(new Insets(10))

        def stage = new Stage()
        stage.setTitle(Lang.t(PANEL_TITLE))
        stage.initOwner(gui.getStage())
        stage.setScene(new Scene(root, 560, 640))
        if (present != null) present(stage, { btnRun.isDisabled() && comboDevice.getValue() != null })
        else stage.show()
    }
}
