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
import javafx.concurrent.Task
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
import javafx.scene.layout.GridPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.Stage
import javafx.stage.Window

import ai.djl.engine.Engine

import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path

// The original package, not the shaded one: relocation happens when the jar is
// assembled, and it rewrites these references too. Importing the shaded name
// here would simply not compile.
import qupath.ext.instanseg.core.InstanSeg
import qupath.ext.instanseg.core.InstanSegModel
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
             label  : 'Fluorescence — nuclei and cells (多重荧光首选)',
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

    /** GPU when DJL reports one, otherwise CPU. Reported, never assumed. */
    private static String describeDevice() {
        try {
            def engine = Engine.getEngine('PyTorch')
            int n = engine.getGpuCount()
            return n > 0 ? "GPU (${n} 个可用)" : 'CPU'
        } catch (Throwable t) {
            return "引擎不可用: ${t.getMessage()}"
        }
    }

    private static boolean hasGpu() {
        try {
            return Engine.getEngine('PyTorch').getGpuCount() > 0
        } catch (Throwable ignored) {
            return false
        }
    }

    static void show(QuPathGUI gui) {
        def viewer = gui.getViewer()
        def imageData = viewer?.getImageData()
        if (imageData == null) {
            Dialogs.showErrorMessage(PANEL_TITLE, 'Open an image first.')
            return
        }

        // Replace a panel left open from a previous run
        for (Window w : Window.getWindows().toList()) {
            if (w instanceof Stage && PANEL_TITLE == ((Stage) w).getTitle())
                ((Stage) w).close()
        }

        def server = imageData.getServer()
        def channels = (0..<server.nChannels()).collect { server.getChannel(it).getName() }

        def comboModel = new ComboBox<String>()
        comboModel.getItems().setAll(MODELS.collect { it.label as String })
        comboModel.getSelectionModel().select(0)
        comboModel.setMaxWidth(Double.MAX_VALUE)

        def listChannels = new ListView<String>()
        listChannels.getItems().setAll(channels)
        listChannels.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE)
        listChannels.setPrefHeight(130)
        // DAPI alone is enough for nuclei; adding a cytoplasmic marker helps the
        // model find cell boundaries, so preselect DAPI plus one if present.
        int dapi = channels.findIndexOf { it ==~ /(?i).*dapi.*/ }
        if (dapi >= 0)
            listChannels.getSelectionModel().select(dapi)
        int ck = channels.findIndexOf { it ==~ /(?i)^(ck|pan.?ck|cytokeratin).*/ }
        if (ck >= 0)
            listChannels.getSelectionModel().select(ck)

        def spinTile = new Spinner<Integer>(new SpinnerValueFactory.IntegerSpinnerValueFactory(128, 2048, 512, 128))
        spinTile.setPrefWidth(90)
        def spinThreads = new Spinner<Integer>(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                1, Runtime.getRuntime().availableProcessors(),
                Math.min(4, Runtime.getRuntime().availableProcessors()), 1))
        spinThreads.setPrefWidth(90)

        def cbGpu = new CheckBox('Use GPU')
        cbGpu.setSelected(hasGpu())
        cbGpu.setDisable(!hasGpu())
        def cbMeasure = new CheckBox('Measure intensities after segmenting')
        cbMeasure.setSelected(true)
        def cbNucleusOnly = new CheckBox('Nuclei only (不生成细胞边界)')

        def labelDevice = new Label("推理设备: ${describeDevice()}")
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

        def btnRun = new Button('Segment selected region')
        btnRun.setMaxWidth(Double.MAX_VALUE)

        btnRun.setOnAction({ e ->
            def picked = listChannels.getSelectionModel().getSelectedIndices().toList()
            if (picked.isEmpty()) {
                Dialogs.showErrorMessage(PANEL_TITLE, '至少选择一个通道。')
                return
            }
            def spec = MODELS[comboModel.getSelectionModel().getSelectedIndex()]

            def current = gui.getViewer()?.getImageData()
            if (current == null) {
                Dialogs.showErrorMessage(PANEL_TITLE, 'Open an image first.')
                return
            }
            def hierarchy = current.getHierarchy()

            // Whatever is selected, or the whole image if nothing is
            def selected = hierarchy.getSelectionModel().getSelectedObjects()
                    .findAll { it.isAnnotation() && it.hasROI() }
            boolean wholeImage = selected.isEmpty()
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
            log.clear()

            def task = new Task<String>() {
                @Override
                protected String call() throws Exception {
                    say("Step 1/3 — 准备模型 ${spec.name}")
                    setStatus('检查模型…')
                    def model = InstanSegModel.fromURL(
                            spec.name as String, spec.version as String, new URL(spec.url as String))
                    long t0 = System.currentTimeMillis()
                    // First run fetches roughly 15 MB; afterwards this only verifies.
                    model.checkIfDownloaded(modelDir(), true)
                    say("  模型就绪 (${(System.currentTimeMillis() - t0) / 1000.0} s): ${model.getPath().orElse(null)}")
                    if (!model.isValid())
                        throw new IllegalStateException('模型下载后仍然无效，请检查网络或磁盘空间。')

                    boolean gpu = cbGpu.isSelected() && hasGpu()
                    say("Step 2/3 — 分割 (${gpu ? 'GPU' : 'CPU'}, ${targets.size()} 个区域)")
                    setStatus('分割中，进度见 QuPath 的进度窗口…')

                    def builder = InstanSeg.builder()
                            .model(model)
                            .device(gpu ? 'gpu' : 'cpu')
                            .inputChannelIndices(picked.collect { it as Integer })
                            .tileDims(spinTile.getValue())
                            .nThreads(spinThreads.getValue())
                            .makeMeasurements(cbMeasure.isSelected())
                            .taskRunner(new TaskRunnerFX(gui, spinThreads.getValue()))
                    builder = cbNucleusOnly.isSelected() ? builder.outputDetections() : builder.outputCells()

                    long t1 = System.currentTimeMillis()
                    def results = builder.build().detectObjects(current, targets)
                    double secs = (System.currentTimeMillis() - t1) / 1000.0

                    say("Step 3/3 — 完成")
                    say("  分块 ${results.nTilesProcessed()} 个，失败 ${results.nTilesFailed()} 个")
                    if (results.nTilesFailed() > 0)
                        say('  有分块失败，通常是显存不足；调小 tile size 或改用 CPU 再试。')
                    return "检出 ${results.nObjectsDetected()} 个对象，用时 ${secs} s"
                }
            }
            task.setOnSucceeded({ ev ->
                if (wholeImage)
                    hierarchy.removeObject(targets[0], true)
                setStatus(task.getValue() as String)
                say(task.getValue() as String)
                if (cbMeasure.isSelected())
                    say('已带强度测量，可以直接打开 Phenotype caller。')
                else
                    say('未测强度。Phenotype caller 需要强度，可用 Cellpose bridge 的 Measure existing cells 补上。')
                btnRun.setDisable(false)
            })
            task.setOnFailed({ ev ->
                if (wholeImage)
                    hierarchy.removeObject(targets[0], true)
                def ex = task.getException()
                setStatus('失败')
                say("错误: ${ex}")
                if (ex?.toString()?.contains('native library') || ex?.toString()?.contains('UnsatisfiedLink'))
                    say('PyTorch 原生库加载失败。QuPath 的 Extensions > Deep Java Library 里可以下载对应引擎。')
                btnRun.setDisable(false)
            })
            new Thread(task, 'instanseg-run').start()
        })

        def grid = new GridPane()
        grid.setHgap(8); grid.setVgap(6)
        int r = 0
        grid.add(new Label('Model'), 0, r); grid.add(comboModel, 1, r++)
        grid.add(new Label('Channels'), 0, r); grid.add(listChannels, 1, r++)
        grid.add(new Label('Tile size'), 0, r); grid.add(spinTile, 1, r++)
        grid.add(new Label('Threads'), 0, r); grid.add(spinThreads, 1, r++)
        GridPane.setHgrow(comboModel, Priority.ALWAYS)
        GridPane.setHgrow(listChannels, Priority.ALWAYS)

        def root = new VBox(8,
                new Label('选中标注后分割；未选中则处理整张图。'),
                grid,
                cbGpu, cbNucleusOnly, cbMeasure,
                labelDevice,
                new Separator(),
                btnRun,
                new HBox(8, new Label('Log'), labelStatus),
                log)
        VBox.setVgrow(log, Priority.ALWAYS)
        root.setPadding(new Insets(10))

        def stage = new Stage()
        stage.setTitle(PANEL_TITLE)
        stage.initOwner(gui.getStage())
        stage.setScene(new Scene(root, 560, 640))
        stage.show()
    }
}
