package qupath.ext.spatialtoolkit.panels.existing

/**
 * Use cells segmented somewhere else: CellViT, StarDist, a script, another
 * QuPath project. The panels after segmentation only read detections, so this
 * step's job is to get whatever outlines there are into that form and measure
 * them. Three sources: a GeoJSON file, annotations already on the image, and
 * detections already on the image.
 *
 * Outlines are taken as whole cells by default. A tool fine-tuned on difficult
 * tissue usually draws the cell itself, and growing such an outline again would
 * be wrong; growing is there for outlines that really are nuclei.
 */

import javafx.application.Platform
import javafx.beans.value.ChangeListener
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Scene
import javafx.scene.control.Button
import javafx.scene.control.CheckBox
import javafx.scene.control.Label
import javafx.scene.control.RadioButton
import javafx.scene.control.ScrollPane
import javafx.scene.control.Separator
import javafx.scene.control.Spinner
import javafx.scene.control.SpinnerValueFactory
import javafx.scene.control.TextArea
import javafx.scene.control.TextField
import javafx.scene.control.ToggleGroup
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.Stage
import javafx.stage.Window

import java.util.concurrent.CountDownLatch

import qupath.ext.spatialtoolkit.Lang
import qupath.ext.spatialtoolkit.panels.cellpose.CellposeRunner
import qupath.fx.dialogs.Dialogs
import qupath.fx.dialogs.FileChoosers
import qupath.lib.gui.QuPathGUI
import qupath.lib.objects.PathObject

class ExistingSegmentationPanel {

    private static final String PANEL_TITLE = 'Use existing segmentation'

    /** Tile edge for reading the image while measuring, as in the Cellpose bridge. */
    private static final int MEASURE_TILE = 1024

    static void show(QuPathGUI gui, Closure present = null) {
        def imageData = gui.getViewer()?.getImageData()
        if (imageData == null) {
            Dialogs.showErrorMessage(Lang.t(PANEL_TITLE), Lang.t('Open an image first.'))
            return
        }
        for (Window w : Window.getWindows().toList()) {
            if (w instanceof Stage && (PANEL_TITLE == ((Stage) w).getTitle() || Lang.ZH[PANEL_TITLE] == ((Stage) w).getTitle()))
                ((Stage) w).close()
        }
        def hierarchy = imageData.getHierarchy()
        def server = imageData.getServer()
        def stage = new Stage()

        def sources = new ToggleGroup()
        def rbFile = new RadioButton(Lang.t('GeoJSON file'))
        def rbAnnotations = new RadioButton(Lang.t('Annotations on the image'))
        def rbDetections = new RadioButton(Lang.t('Detections already on the image'))
        [rbFile, rbAnnotations, rbDetections].each { it.setToggleGroup(sources); it.setStyle('-fx-font-weight: bold;') }

        def note = { String text ->
            def l = new Label(text)
            l.setWrapText(true)
            l.setStyle('-fx-text-fill: #555;')
            return l
        }

        // ---- GeoJSON file -------------------------------------------------
        def fieldFile = new TextField()
        fieldFile.setPromptText(Lang.t('Path to a .geojson file'))
        HBox.setHgrow(fieldFile, Priority.ALWAYS)
        def btnChoose = new Button(Lang.t('Choose…'))
        btnChoose.setOnAction({ e ->
            def f = FileChoosers.promptForFile(stage, Lang.t('Choose a GeoJSON file'),
                    FileChoosers.createExtensionFilter('GeoJSON', '*.geojson', '*.json'))
            if (f != null)
                fieldFile.setText(f.getAbsolutePath())
        })
        def fileBox = new VBox(4, new HBox(6, fieldFile, btnChoose),
                note(Lang.t('Outlines exported by CellViT, StarDist, QuPath or a script. Annotations in the file are split into one cell per outline after you confirm. For CellViT, use the *_cells.geojson file written with --geojson.')))

        // ---- annotations on the image -------------------------------------
        def annotationList = new VBox(3)
        def annotationChecks = []   // [CheckBox, PathObject]
        def refreshAnnotations = {
            annotationList.getChildren().clear()
            annotationChecks.clear()
            def annotations = hierarchy.getAnnotationObjects().findAll { ExistingSegmentation.countOutlines(it) > 0 }
            if (annotations.isEmpty())
                annotationList.getChildren().add(note(Lang.t('No annotations with an outline on this image.')))
            for (PathObject a : annotations) {
                int n = ExistingSegmentation.countOutlines(a)
                String what = a.getPathClass()?.toString() ?: Lang.t('Unclassified')
                if (a.getName())
                    what = a.getName() + ' · ' + what
                def cb = new CheckBox(Lang.t('%s — %s outlines', what, n))
                // Many polygons in one annotation is what an import of cells looks
                // like; a single polygon is a region someone drew, such as a tumour.
                cb.setSelected(n >= 2)
                annotationChecks.add([cb, a])
                annotationList.getChildren().add(cb)
            }
        }
        def btnRefresh = new Button(Lang.t('Refresh list'))
        btnRefresh.setOnAction({ e -> refreshAnnotations() })
        def annotationScroll = new ScrollPane(annotationList)
        annotationScroll.setFitToWidth(true)
        annotationScroll.setPrefViewportHeight(110)
        def annotationBox = new VBox(4, annotationScroll, new HBox(8, btnRefresh,
                note(Lang.t('Ticked by default: annotations made of many outlines, such as an imported CellViT result. A single region, such as a tumour outline, is left unticked.'))))

        // ---- detections on the image --------------------------------------
        def labelDetections = new Label()
        labelDetections.setWrapText(true)
        def refreshDetections = {
            def detections = hierarchy.getDetectionObjects()
            int withNucleus = detections.count { ExistingSegmentation.hasNucleus(it) }
            int measured = detections.count { !it.getMeasurementList().isEmpty() }
            labelDetections.setText(detections.isEmpty()
                    ? Lang.t('No detections on this image.')
                    : Lang.t('%s detections on this image: %s with a nucleus, %s already carry measurements.',
                            detections.size(), withNucleus, measured))
        }
        def detectionBox = new VBox(4, labelDetections,
                note(Lang.t('For cells that are already detections, for example from a script. They are kept as they are and only measured (or grown into cells).')))

        // ---- options ---------------------------------------------------------
        def cbReplace = new CheckBox(Lang.t('Remove the detections already on the image'))
        cbReplace.setSelected(true)
        def cbRemoveSource = new CheckBox(Lang.t('Remove the annotations once converted'))
        cbRemoveSource.setSelected(true)
        def cbExpand = new CheckBox(Lang.t('The outlines are nuclei: grow them into cells by'))
        def spinExpand = new Spinner<Double>(new SpinnerValueFactory.DoubleSpinnerValueFactory(0.5, 50, 5, 0.5))
        spinExpand.setEditable(true)
        spinExpand.setPrefWidth(80)
        spinExpand.setDisable(true)
        cbExpand.selectedProperty().addListener({ o, before, after -> spinExpand.setDisable(!after) } as ChangeListener)
        double pixelUm = server.getPixelCalibration().getAveragedPixelSizeMicrons()
        def labelExpandUnit = new Label(Double.isFinite(pixelUm) && pixelUm > 0
                ? Lang.t('px (1 px = %s µm)', String.format(Locale.ROOT, '%.3f', pixelUm)) : Lang.t('px'))
        def expandBox = new HBox(6, cbExpand, spinExpand, labelExpandUnit)
        expandBox.setAlignment(Pos.CENTER_LEFT)
        def cbMeasure = new CheckBox(Lang.t('Measure intensities'))
        cbMeasure.setSelected(true)

        def btnRun = new Button(Lang.t('Use as cells'))
        btnRun.setMaxWidth(Double.MAX_VALUE)
        def labelStatus = new Label('')
        labelStatus.setStyle('-fx-font-weight: bold;')
        def log = new TextArea()
        log.setEditable(false)
        log.setWrapText(true)
        log.setPrefRowCount(10)
        def say = { String msg -> Platform.runLater { log.appendText(msg + '\n') } }
        def setStatus = { String msg -> Platform.runLater { labelStatus.setText(msg) } }
        def running = [value: false]

        def updateSource = {
            boolean file = rbFile.isSelected(), annotations = rbAnnotations.isSelected()
            fileBox.setDisable(!file)
            annotationBox.setDisable(!annotations)
            detectionBox.setDisable(file || annotations)
            cbReplace.setDisable(!(file || annotations))
            cbRemoveSource.setDisable(!annotations)
        }
        sources.selectedToggleProperty().addListener({ o, before, after -> updateSource() } as ChangeListener)

        refreshAnnotations()
        refreshDetections()
        // Start where the image suggests: imported outlines waiting as annotations,
        // then cells that are already detections, otherwise a file.
        if (annotationChecks.any { it[0].isSelected() })
            rbAnnotations.setSelected(true)
        else if (!hierarchy.getDetectionObjects().isEmpty())
            rbDetections.setSelected(true)
        else
            rbFile.setSelected(true)
        updateSource()

        // Runs on the worker thread; the dialog helper moves itself to the FX thread.
        def confirmConvert = { Map summary ->
            def classes = summary.classes.entrySet().sort { -it.value }.take(6)
                    .collect { "${it.key} ${it.value}" }.join(', ')
            if (summary.classes.size() > 6)
                classes += ', …'
            return Dialogs.showConfirmDialog(Lang.t(PANEL_TITLE),
                    Lang.t('%s annotation(s) hold %s outlines (%s).\n\nThe next steps only read detections, so each outline will become one cell detection and keep its class. Convert them?',
                            summary.annotations, summary.annotationOutlines, classes))
        }

        def onFx = { Closure action ->
            def latch = new CountDownLatch(1)
            Throwable failure = null
            Platform.runLater {
                try {
                    action()
                } catch (Throwable t) {
                    failure = t
                } finally {
                    latch.countDown()
                }
            }
            latch.await()
            if (failure != null)
                throw failure
        }

        btnRun.setOnAction({ e ->
            String mode = rbFile.isSelected() ? 'file' : rbAnnotations.isSelected() ? 'annotations' : 'detections'
            File file = null
            if (mode == 'file') {
                String path = fieldFile.getText()?.trim()
                file = path ? new File(path) : null
                if (file == null || !file.isFile()) {
                    Dialogs.showErrorMessage(Lang.t(PANEL_TITLE), Lang.t('Choose a GeoJSON file first.'))
                    return
                }
            }
            List<PathObject> pickedAnnotations = annotationChecks.findAll { it[0].isSelected() }.collect { it[1] as PathObject }
            if (mode == 'annotations' && pickedAnnotations.isEmpty()) {
                Dialogs.showErrorMessage(Lang.t(PANEL_TITLE), Lang.t('Tick at least one annotation.'))
                return
            }
            if (mode == 'detections' && hierarchy.getDetectionObjects().isEmpty()) {
                Dialogs.showErrorMessage(Lang.t(PANEL_TITLE), Lang.t('There are no detections on this image.'))
                return
            }
            boolean replace = cbReplace.isSelected()
            boolean removeSource = cbRemoveSource.isSelected()
            boolean expand = cbExpand.isSelected()
            double expandPx = spinExpand.getValue()
            boolean measure = cbMeasure.isSelected()

            running.value = true
            btnRun.setDisable(true)
            log.clear()
            setStatus('')

            def work = {
                try {
                    List<PathObject> input
                    Map summary
                    if (mode == 'file') {
                        say(Lang.t('Reading %s…', file.getName()))
                        setStatus(Lang.t('Reading the file…'))
                        def objects = ExistingSegmentation.readGeoJson(file)
                        summary = ExistingSegmentation.summarize(objects)
                        say(Lang.t('  %s objects: %s annotation(s) with %s outlines, %s detection(s) with %s outlines',
                                objects.size(), summary.annotations, summary.annotationOutlines,
                                summary.detections, summary.detectionOutlines))
                        if (summary.points > 0)
                            say(Lang.t('  %s point object(s) skipped: a point has no outline. CellViT writes outlines to *_cells.geojson and points to *_cell_detection.geojson.', summary.points))
                        input = ExistingSegmentation.usable(objects)
                        if (input.isEmpty())
                            throw new IllegalStateException(Lang.t('The file holds no outlines that can become cells.'))
                    } else if (mode == 'annotations') {
                        input = pickedAnnotations
                        summary = ExistingSegmentation.summarize(input)
                    } else {
                        input = new ArrayList<PathObject>(hierarchy.getDetectionObjects())
                        summary = ExistingSegmentation.summarize(input)
                    }

                    if (summary.annotations > 0 && !confirmConvert(summary))
                        throw new IllegalStateException(Lang.t('Cancelled; nothing was changed.'))

                    List<PathObject> cells = mode == 'detections' ? input : ExistingSegmentation.toDetections(input)
                    if (mode != 'detections')
                        say(Lang.t('  %s cell outlines', cells.size()))

                    // Outlines from another image, or exported at a different
                    // resolution, land partly or wholly off this one.
                    int outside = cells.count {
                        def r = it.getROI()
                        r.getCentroidX() < 0 || r.getCentroidY() < 0 ||
                                r.getCentroidX() >= server.getWidth() || r.getCentroidY() >= server.getHeight()
                    }
                    if (outside == cells.size())
                        throw new IllegalStateException(Lang.t('None of the outlines falls on this image (%s x %s px). Was the file made for another image, or at another resolution?',
                                server.getWidth(), server.getHeight()))
                    if (outside > 0)
                        say(Lang.t('  ! %s outlines lie outside the image; check that the file belongs to this image.', outside))

                    if (expand) {
                        setStatus(Lang.t('Growing nuclei into cells…'))
                        cells = CellposeRunner.expandToCells(cells, expandPx, 1.0)
                        say(Lang.t('  Grew %s nuclei into cells by %s px', cells.size(), expandPx))
                    }

                    if (measure) {
                        setStatus(Lang.t('Measuring intensities…'))
                        long t0 = System.currentTimeMillis()
                        def problems = []
                        def withNucleus = cells.findAll { ExistingSegmentation.hasNucleus(it) }
                        def plain = cells.findAll { !ExistingSegmentation.hasNucleus(it) }
                        def progress = { i, total, done ->
                            if (i % 20 == 0 || i == total)
                                say(Lang.t('  tile %s/%s, %s cells', i, total, done))
                        }
                        // Compartments only exist where there is a nucleus; asking
                        // for them on a plain outline returns nothing at all.
                        if (!withNucleus.isEmpty())
                            CellposeRunner.measureExisting(server, withNucleus, MEASURE_TILE, problems,
                                    CellposeRunner.MEASURE_COMPARTMENTS_CELL, progress)
                        if (!plain.isEmpty())
                            CellposeRunner.measureExisting(server, plain, MEASURE_TILE, problems,
                                    CellposeRunner.MEASURE_COMPARTMENTS, progress)
                        int measured = cells.count { !it.getMeasurementList().isEmpty() }
                        say(withNucleus.isEmpty()
                                ? Lang.t('  Measured whole-cell intensities in %s s; %s of %s cells carry measurements',
                                        String.format(Locale.ROOT, '%.1f', (System.currentTimeMillis() - t0) / 1000.0), measured, cells.size())
                                : Lang.t('  Measured nucleus, cytoplasm, membrane and cell intensities in %s s; %s of %s cells carry measurements',
                                        String.format(Locale.ROOT, '%.1f', (System.currentTimeMillis() - t0) / 1000.0), measured, cells.size()))
                        problems.unique().take(3).each { say('  ! ' + it) }
                    }

                    setStatus(Lang.t('Adding the cells to the image…'))
                    List<PathObject> finalCells = cells
                    onFx {
                        if (mode == 'detections') {
                            if (expand) {
                                hierarchy.removeObjects(input, true)
                                hierarchy.insertPathObjects(finalCells)
                            } else {
                                hierarchy.fireObjectMeasurementsChangedEvent(hierarchy, finalCells)
                            }
                        } else {
                            def remove = new ArrayList<PathObject>()
                            if (replace)
                                remove.addAll(hierarchy.getDetectionObjects())
                            if (mode == 'annotations' && removeSource)
                                remove.addAll(input)
                            if (!remove.isEmpty())
                                hierarchy.removeObjects(remove, true)
                            hierarchy.insertPathObjects(finalCells)
                        }
                        hierarchy.fireHierarchyChangedEvent(ExistingSegmentationPanel)
                        gui.getViewer()?.repaintEntireImage()
                        refreshAnnotations()
                        refreshDetections()
                    }

                    def classes = new TreeMap<String, Integer>()
                    finalCells.each { classes.merge(it.getPathClass()?.toString() ?: Lang.t('Unclassified'), 1, Integer::sum) }
                    setStatus(Lang.t('%s cells ready', finalCells.size()))
                    say(Lang.t('Done: %s cells on the image.', finalCells.size()))
                    say(Lang.t('  Classes: %s', classes.collect { "${it.key} ${it.value}" }.join(', ')))
                    say(measure
                            ? Lang.t('Next: the Phenotype caller for marker thresholds, or straight to Nearest neighbour and Infiltration, which can use the classes above. Keep other classes in the Phenotype caller keeps them.')
                            : Lang.t('Intensities not measured. The Phenotype caller needs them; run this again on the detections with Measure intensities ticked.'))
                } catch (Throwable ex) {
                    setStatus(Lang.t('Failed'))
                    say(Lang.t('Error: %s', ex.getMessage() ?: ex.toString()))
                } finally {
                    Platform.runLater {
                        running.value = false
                        btnRun.setDisable(false)
                    }
                }
            }
            def thread = new Thread(work as Runnable, 'existing-segmentation')
            thread.setDaemon(true)
            thread.start()
        })

        def root = new VBox(8,
                note(Lang.t('Use cells segmented elsewhere as the cells for the rest of the workflow. The next steps read detections, so outlines that are annotations are converted.')),
                rbFile, fileBox,
                rbAnnotations, annotationBox,
                rbDetections, detectionBox,
                new Separator(),
                cbReplace, cbRemoveSource, expandBox, cbMeasure,
                new Separator(),
                btnRun,
                new HBox(8, new Label(Lang.t('Log')), labelStatus),
                log)
        [fileBox, annotationBox, detectionBox].each { VBox.setMargin(it, new Insets(0, 0, 4, 22)) }
        VBox.setVgrow(log, Priority.ALWAYS)
        root.setPadding(new Insets(10))

        stage.setTitle(Lang.t(PANEL_TITLE))
        stage.initOwner(gui.getStage())
        stage.setScene(new Scene(root, 600, 720))
        if (present != null) present(stage, { running.value })
        else stage.show()
    }
}
