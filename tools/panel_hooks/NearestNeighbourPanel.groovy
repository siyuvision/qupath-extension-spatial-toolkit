    // A saved result is a single independently managed layer, not N annotations.
    def cbLivePreview = new CheckBox(qupath.ext.spatialtoolkit.Lang.t('Show live preview'))
    cbLivePreview.setSelected(true)
    cbLivePreview.selectedProperty().addListener({ o, a, b ->
        overlay.setOpacity(b ? 1d : 0d)
        activeViewer.repaintEntireImage()
    })
    def btnSaveLayer = new Button(qupath.ext.spatialtoolkit.Lang.t('Save result layer'))
    btnSaveLayer.disableProperty().bind(btnCompute.disableProperty())
    btnSaveLayer.setOnAction({ e ->
        if (state.snap == null || !state.snap.imageData.is(activeViewer.getImageData())) {
            Dialogs.showErrorMessage(qupath.ext.spatialtoolkit.Lang.t(PANEL_TITLE), qupath.ext.spatialtoolkit.Lang.t('Compute a result for this image first.'))
            return
        }
        qupath.ext.spatialtoolkit.SavedSpatialLayers.saveNearest(gui, activeViewer, overlay,
                (String) state.exprSource, (String) state.exprTarget)
        if (!overlay.pointsA.isEmpty() || !overlay.pointsB.isEmpty()) cbLivePreview.setSelected(false)
    })
    def btnLayers = new Button(qupath.ext.spatialtoolkit.Lang.t('Saved result layers…'))
    btnLayers.setOnAction({ e -> qupath.ext.spatialtoolkit.SavedSpatialLayers.showManager(gui) })
    root.getChildren().add(new HBox(8, btnSaveLayer, cbLivePreview, btnLayers))
