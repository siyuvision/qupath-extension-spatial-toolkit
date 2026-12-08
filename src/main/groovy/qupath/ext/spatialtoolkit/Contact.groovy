package qupath.ext.spatialtoolkit

import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Scene
import javafx.scene.control.Button
import javafx.scene.control.Label
import javafx.scene.control.TextField
import javafx.scene.input.Clipboard
import javafx.scene.input.ClipboardContent
import javafx.scene.layout.GridPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Region
import javafx.scene.layout.VBox
import javafx.stage.Modality
import javafx.stage.Stage
import javafx.stage.Window

/** Who to contact. Values are in text fields so they can be selected; Copy puts one on the clipboard. */
class Contact {

    static final String WECHAT = 'image_analysis_4u'
    static final String EMAIL = 'service@siyuvisionbbs.com'

    static void show(Window owner) {
        def stage = new Stage()
        if (owner != null) stage.initOwner(owner)
        stage.initModality(Modality.NONE)
        stage.title = Lang.t('Contact')
        def intro = new Label(Lang.t('Questions, problems or custom analysis: get in touch.'))
        intro.wrapText = true
        def grid = new GridPane()
        grid.hgap = 8
        grid.vgap = 8
        [[Lang.t('WeChat'), WECHAT], [Lang.t('Email'), EMAIL]].eachWithIndex { row, i ->
            def field = new TextField(row[1])
            field.editable = false
            field.prefColumnCount = 20
            def copy = new Button(Lang.t('Copy'))
            copy.onAction = {
                def content = new ClipboardContent()
                content.putString(row[1])
                Clipboard.getSystemClipboard().setContent(content)
                copy.text = Lang.t('Copied')
            }
            def name = new Label(row[0])
            // Never shrink the label or the button to "…" ("Copied" is wider than "Copy")
            name.minWidth = Region.USE_PREF_SIZE
            copy.minWidth = 80
            grid.addRow(i, name, field, copy)
        }
        def close = new Button(Lang.t('Close'))
        close.cancelButton = true
        close.defaultButton = true
        close.onAction = { stage.close() }
        def buttons = new HBox(close)
        buttons.alignment = Pos.CENTER_RIGHT
        def root = new VBox(12, intro, grid, buttons)
        root.padding = new Insets(16)
        stage.scene = new Scene(root)
        stage.resizable = false
        stage.show()
    }
}
