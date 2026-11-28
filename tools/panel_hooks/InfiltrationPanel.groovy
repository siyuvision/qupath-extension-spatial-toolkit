    def btnSaveLayer = new Button('Save result layer')
    btnSaveLayer.setOnAction({ e ->
        qupath.ext.spatialtoolkit.SavedSpatialLayers.saveInfiltration(gui, activeViewer,
                lastResult.value, (String) (state.tumourName ?: 'tumour'))
    })
    def btnLayers = new Button('Saved result layers…')
    btnLayers.setOnAction({ e -> qupath.ext.spatialtoolkit.SavedSpatialLayers.showManager(gui) })
    controls.getChildren().add(new HBox(8, btnSaveLayer, btnLayers))
