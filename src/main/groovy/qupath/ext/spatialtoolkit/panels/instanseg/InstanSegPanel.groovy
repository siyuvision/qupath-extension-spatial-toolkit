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

    static void show(QuPathGUI gui, Closure present = null) {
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

        // Pick the model that matches the image rather than always defaulting to
        // fluorescence. The fluorescence model on an H&E or DAB slide does not
        // fail -- it finds almost nothing, which reads as the tool being broken
        // rather than as the wrong model having been left selected.
        boolean brightfield = imageData.isBrightfield()

        def comboModel = new ComboBox<String>()
        comboModel.getItems().setAll(MODELS.collect { it.label as String })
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

        // Left enabled and unresolved for now: loading the engine can take a
        // moment and must not block the panel from opening. A background probe
        // settles it, and the run falls back to CPU if no GPU turns up.
        def cbGpu = new CheckBox('Use GPU')
        cbGpu.setSelected(true)
        cbGpu.setDisable(true)
        def cbMeasure = new CheckBox('Measure intensities after segmenting')
        cbMeasure.setSelected(true)
        def cbNucleusOnly = new CheckBox('Nuclei only (不生成细胞边界)')

        // InstanSeg colours every cell differently by default. Colour in QuPath
        // normally means classification, so freshly segmented cells arriving in
        // fifty colours read as though they had already been phenotyped. It is
        // genuinely useful for telling touching cells apart, so it stays -- just
        // not as the default.
        def cbRandomColors = new CheckBox('Random colour per cell (只为看清相邻细胞，不代表分类)')
        cbRandomColors.setSelected(false)

        def labelDevice = new Label('推理设备: 检测中…')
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

        // Settle the engine off the UI thread. Loading the native libraries
        // takes a few seconds the first time, and doing it inline would make the
        // panel look frozen on open.
        def probe = {
            String text = DjlSupport.describe()
            int gpus = DjlSupport.gpuCount()
            String reason = DjlSupport.failureReason()
            Platform.runLater {
                labelDevice.setText("推理设备: ${text}")
                cbGpu.setDisable(gpus == 0)
                cbGpu.setSelected(gpus > 0)
                if (reason != null) {
                    log.appendText("引擎不可用: ${reason}\n")
                    log.appendText('CPU 也无法使用时，去 QuPath 菜单 Extensions > Deep Java Library 点 Check / Download。\n')
                }
            }
        }
        def probeThread = new Thread(probe as Runnable, 'instanseg-probe')
        probeThread.setDaemon(true)
        probeThread.start()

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
            log.clear()

            // A plain thread with closures, deliberately not an anonymous Task
            // subclass: Groovy compiles an anonymous inner class declared inside
            // a static method so that it expects an enclosing instance, and
            // there is none, so it throws ClassCastException at run time saying
            // a Class cannot be cast to this panel.
            boolean useGpu = cbGpu.isSelected()
            boolean measure = cbMeasure.isSelected()
            boolean nucleusOnly = cbNucleusOnly.isSelected()
            boolean randomColors = cbRandomColors.isSelected()
            int tileDims = spinTile.getValue()
            int nThreads = spinThreads.getValue()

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
                    say("Step 1/4 — 检查推理引擎")
                    setStatus('检查 PyTorch 引擎…')
                    if (!DjlSupport.ensureEngine())
                        throw new IllegalStateException(DjlSupport.failureReason())
                    say("  ${DjlSupport.describe()}")

                    say("Step 2/4 — 准备模型 ${spec.name}")
                    setStatus('检查模型…')
                    def model = InstanSegModel.fromURL(
                            spec.name as String, spec.version as String, new URL(spec.url as String))
                    long t0 = System.currentTimeMillis()
                    // First run fetches roughly 15 MB; afterwards this only verifies.
                    model.checkIfDownloaded(modelDir(), true)
                    say("  模型就绪 (${(System.currentTimeMillis() - t0) / 1000.0} s)")
                    if (!model.isValid())
                        throw new IllegalStateException('模型下载后仍然无效，请检查网络或磁盘空间。')

                    boolean gpu = useGpu && DjlSupport.gpuCount() > 0
                    say("Step 3/4 — 分割 (${gpu ? 'GPU' : 'CPU'}, ${targets.size()} 个区域)")
                    setStatus('分割中，进度见 QuPath 的进度窗口…')

                    def builder = InstanSeg.builder()
                            .model(model)
                            .device(gpu ? 'gpu' : 'cpu')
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
                        setStatus(found == 0 ? '没有检出任何对象' : "检出 ${found} 个，但有分块失败")
                        say("Step 4/4 — 结束，但不正常")
                        say("  分块 ${results.nTilesProcessed()} 个，其中 ${failed} 个失败，检出 ${found} 个对象")
                        if (failed > 0) {
                            say('  分块失败最常见的原因是显存不足，尤其是 QuPath 已经占用了显存的时候。')
                            say("  可以：取消 Use GPU 改用 CPU（慢一些但稳），或把 tile size 从 ${tileDims} 调小。")
                        }
                        if (found == 0 && failed == 0) {
                            say('  模型跑完了但什么都没找到，通常是通道选错或模型不对：')
                            say('    · 多重荧光要选 Fluorescence 模型，并且必须选上细胞核那个通道')
                            say('    · 明场 H&E / IHC 要选 Brightfield 模型')
                        }
                    } else {
                        setStatus("检出 ${found} 个对象，用时 ${secs} s")
                        say('Step 4/4 — 完成')
                        say("  分块 ${results.nTilesProcessed()} 个，全部成功")
                        say("  检出 ${found} 个对象，用时 ${secs} s")
                        if (replaced)
                            say("  整图分割：已替换原有的 ${previous.size()} 个细胞（它们的分类和测量值随之删除）")
                        say(measure
                                ? '已带强度测量，可以直接打开 Phenotype caller。'
                                : '未测强度。Phenotype caller 需要强度，可用 Cellpose bridge 的 Measure existing cells 补上。')
                    }
                } catch (Throwable ex) {
                    settle()
                    setStatus('失败')
                    say("错误: ${ex.getMessage() ?: ex}")
                    String s = ex.toString()
                    if (s.contains('native library') || s.contains('UnsatisfiedLink'))
                        say('PyTorch 原生库加载失败。QuPath 菜单 Extensions > Deep Java Library 里点 Check / Download。')
                    if (s.contains('CUDA out of memory') || s.contains('cuda'))
                        say('显存不足时可以调小 tile size，或取消 Use GPU 改用 CPU。')
                } finally {
                    Platform.runLater { btnRun.setDisable(false) }
                }
            }
            def thread = new Thread(work as Runnable, 'instanseg-run')
            thread.setDaemon(true)
            thread.start()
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
                new Label(brightfield
                        ? '明场图像，已自动选择 Brightfield 模型。选中标注后分割；未选中则整张图。'
                        : '选中标注后分割；未选中则处理整张图。'),
                grid,
                cbGpu, cbNucleusOnly, cbMeasure, cbRandomColors,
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
        if (present != null) present(stage, { btnRun.isDisabled() })
        else stage.show()
    }
}
