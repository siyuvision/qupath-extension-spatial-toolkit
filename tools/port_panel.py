# -*- coding: utf-8 -*-
"""
Turn one of the standalone Groovy scripts into a panel class the extension can
call, without rewriting its logic.

A script's top level is not a class body, so three things have to move:

  * bare assignments (PANEL_TITLE = '...') are script bindings, which simply do
    not exist once the file is compiled as a class -- they become static fields
  * the script body becomes `static void show(QuPathGUI gui)`
  * getQuPath() is replaced by the gui that was handed in, since an extension
    already knows which window it belongs to

Class definitions are copied across untouched. The point of this script is that
the port is mechanical and repeatable: run it again after fixing a bug in the
script version and the panel picks the fix up.

Usage: python port_panel.py <source.groovy> <PanelClassName> <output.groovy>
"""
import io, os, re, sys

SOURCE_ROOT = os.path.join('src', 'main', 'groovy')


def package_for(out_path):
    """Derive the package from where the file is being written.

    Each panel gets its own package. The scripts were standalone, so several
    carry their own copy of Pheno, PhenotypeSelector and SpatialGrid, and this
    copies each one into its own panel's package rather than sharing them.

    The copies were compared class by class and turned out to have had the same
    behaviour all along -- they differed in comments, wrapping, and two cosmetic
    JavaFX calls Spatial Figures had dropped -- and the source scripts now carry
    identical text. So a shared package is possible today, but it is a change to
    this script rather than a consequence of the copies having converged.
    """
    full = os.path.abspath(out_path).replace('\\', '/')
    root = SOURCE_ROOT.replace('\\', '/')
    idx = full.rfind(root + '/')
    if idx < 0:
        raise SystemExit('output must live under %s' % SOURCE_ROOT)
    rel = full[idx + len(root) + 1:]
    return os.path.dirname(rel).replace('/', '.')


def strip_literals(line):
    """Blank out string contents so braces inside them are not counted."""
    out, i, n = [], 0, len(line)
    quote = None
    while i < n:
        c = line[i]
        if quote:
            if c == '\\':
                i += 2
                continue
            if c == quote:
                quote = None
            i += 1
            continue
        if c in '\'"':
            quote = c
            i += 1
            continue
        if c == '/' and i + 1 < n and line[i + 1] == '/':
            break
        out.append(c)
        i += 1
    return ''.join(out)


def triple_quoted_lines(lines):
    """Line numbers (0-based) that sit inside a ''' or \"\"\" block.

    These scripts embed Python probes in triple-quoted strings. That text can
    contain anything -- a line starting with `import`, an unmatched brace -- and
    treating it as Groovy would quietly corrupt both the string and whatever it
    was mistaken for. Nothing in here is currently harmful, but the port runs
    again every time a script changes, so it should not depend on that.
    """
    inside = set()
    open_tok = None
    for i, line in enumerate(lines):
        if open_tok:
            inside.add(i)
            if open_tok in line:
                open_tok = None
            continue
        for tok in ("'''", '"""'):
            first = line.find(tok)
            if first >= 0 and line.count(tok) % 2 == 1:
                open_tok = tok
                break
    return inside


def split_script(src):
    """Return (header_comment, imports, constants, classes, body)."""
    lines = src.split('\n')
    in_string = triple_quoted_lines(lines)
    imports, constants, classes, body = [], [], [], []
    header = []

    in_block_comment = False
    i = 0
    seen_code = False
    # Comments sitting at top level belong to whatever comes next, so hold them
    # back rather than letting a class's banner comment fall into the method.
    pending = []

    while i < len(lines):
        line = lines[i]
        stripped = line.strip()

        # inside an embedded string: never Groovy, so pass it through untouched
        if i in in_string:
            seen_code = True
            body.extend(pending)
            pending = []
            body.append(line)
            i += 1
            continue

        # leading file comment, before anything else
        if not seen_code and (in_block_comment or stripped.startswith('/*')):
            header.append(line)
            if '*/' in line:
                in_block_comment = False
            elif stripped.startswith('/*'):
                in_block_comment = True
            i += 1
            continue

        if stripped.startswith('import '):
            seen_code = True
            pending = []
            imports.append(line)
            i += 1
            continue

        # hold comments and blank lines until we know what they introduce
        if not stripped or stripped.startswith('//'):
            pending.append(line)
            i += 1
            continue

        # a top-level class: copy the whole block verbatim, banner included
        if re.match(r'^(class|@\w+\s*class)\s+\w+', line):
            seen_code = True
            block, d = list(pending), 0
            pending = []
            opened = False
            while i < len(lines):
                block.append(lines[i])
                if i not in in_string:
                    clean = strip_literals(lines[i])
                    if '{' in clean:
                        opened = True
                    d += clean.count('{') - clean.count('}')
                i += 1
                if opened and d <= 0:
                    break
            classes.append('\n'.join(block))
            continue

        # a bare script binding, e.g. PANEL_TITLE = 'x'
        if re.match(r'^[A-Z][A-Z0-9_]*\s*=', line):
            seen_code = True
            pending = []
            constants.append(line)
            i += 1
            continue

        seen_code = True
        body.extend(pending)
        pending = []
        body.append(line)
        i += 1

    body.extend(pending)
    return header, imports, constants, classes, body


def main():
    src_path, class_name, out_path = sys.argv[1], sys.argv[2], sys.argv[3]
    package = package_for(out_path)
    src = io.open(src_path, encoding='utf-8').read()
    header, imports, constants, classes, body = split_script(src)

    # getQuPath() is the script's way of finding the window; an extension is
    # handed one, so use that instead.
    body_text = '\n'.join(body)
    body_text = re.sub(r'\bdef\s+qupath\s*=\s*getQuPath\(\)', 'def qupath = gui', body_text)
    body_text = re.sub(r'(?<![\w.])getQuPath\(\)', 'gui', body_text)

    # Extension-only presentation hooks. Standalone script sources stay usable
    # without the extension; regeneration must preserve workflow integration.
    busy = {
        'CellposeBridgePanel': 'bridgeBusy.value || btnMeasureExisting.isDisabled()',
        'PhenotypeCallerPanel': 'false',
        # Save all is disabled while it runs, and also whenever there is no
        # project to run it over; only the first one means the panel is busy.
        'NearestNeighbourPanel': '!btnStop.isDisabled() || (btnSaveAll.isDisabled() && !entries.isEmpty())',
        'InfiltrationPanel': 'false',
        'SpatialFiguresPanel': '!btnStopCluster.isDisabled()',
        'PhenotypeViewerPanel': 'false',
    }[class_name]
    assert body_text.count('stage.show()') == 1
    body_text = body_text.replace('stage.show()',
        'if (present != null) present(stage, { %s })\n    else stage.show()' % busy)
    hook = os.path.join(os.path.dirname(__file__), 'panel_hooks', class_name + '.groovy')
    if os.path.isfile(hook):
        assert body_text.count('    def stage = new Stage()') == 1
        body_text = body_text.replace('    def stage = new Stage()',
            io.open(hook, encoding='utf-8').read().rstrip() + '\n\n    def stage = new Stage()')
    if class_name == 'NearestNeighbourPanel':
        body_text = body_text.replace('stage.setOnHidden({ e ->',
            'stage.setOnHidden({ e ->\n        stopCompute()')
        classes = [c.replace('    boolean showLinks = true',
            '    java.awt.geom.Area fixedClip = null\n    boolean fixedClipEnabled = false\n    boolean showLinks = true')
            .replace('        def hierarchy = imageData?.getHierarchy()',
            '        if (fixedClipEnabled) return fixedClip\n        def hierarchy = imageData?.getHierarchy()') for c in classes]
    if class_name == 'PhenotypeCallerPanel':
        body_text = body_text.replace('def sc = stage.getScene()', 'def sc = chart.getScene()')
    if class_name == 'CellposeBridgePanel':
        body_text = body_text.replace('    def runSegmentation = { boolean previewOnly ->',
            '    def bridgeBusy = [value: false]\n    def runSegmentation = { boolean previewOnly ->\n        if (bridgeBusy.value) return')
        body_text = body_text.replace("        Thread.start {\n            def dir = java.nio.file.Files.createTempDirectory('qupath-cellpose').toFile()",
            "        bridgeBusy.value = true\n        Thread.start {\n            def dir = null\n            try {\n                dir = java.nio.file.Files.createTempDirectory('qupath-cellpose').toFile()")
        # The original try/finally still handles per-run temporary files; the
        # outer finally covers failures creating the directory as well.
        needle = '                dir.delete()\n            }\n        }\n    }'
        assert needle in body_text
        body_text = body_text.replace(needle,
            '                dir.delete()\n            }\n            } finally {\n                Platform.runLater { bridgeBusy.value = false }\n            }\n        }\n    }', 1)

    # Lowercase bare assignments (state = [...]) are script bindings too, and
    # need a def once they live in a method. Only the first mention gets one,
    # and only when the name is never def'd elsewhere -- otherwise adding def to
    # a reassignment would silently create a second variable.
    body_lines_raw = body_text.split('\n')
    in_str = triple_quoted_lines(body_lines_raw)
    declared = set()
    for j, l in enumerate(body_lines_raw):
        if j not in in_str:
            declared.update(re.findall(r'\bdef\s+([a-z]\w*)\s*=', l))
    bound = set()
    for j, l in enumerate(body_lines_raw):
        if j in in_str:
            continue
        m = re.match(r'^([a-z]\w*)\s*=(?!=)', l)
        if m and m.group(1) not in declared and m.group(1) not in bound:
            bound.add(m.group(1))
            body_lines_raw[j] = 'def ' + l
    body_text = '\n'.join(body_lines_raw)

    if bound:
        print('  script bindings given a def: %s' % ', '.join(sorted(bound)))

    # trim blank lines at both ends, then indent into the method
    body_lines = body_text.split('\n')
    while body_lines and not body_lines[0].strip():
        body_lines.pop(0)
    while body_lines and not body_lines[-1].strip():
        body_lines.pop()

    # Indent into the method body -- but not the contents of a triple-quoted
    # string. Those hold Python, where a shifted line is an IndentationError,
    # and the failure would only appear when a user clicks the button that runs
    # the probe.
    protect = triple_quoted_lines(body_lines)
    out_lines = []
    for j, l in enumerate(body_lines):
        if j in protect:
            out_lines.append(l)
        elif l.strip():
            out_lines.append('        ' + l)
        else:
            out_lines.append('')
    indented = '\n'.join(out_lines)

    const_fields = []
    for c in constants:
        m = re.match(r'^([A-Z][A-Z0-9_]*)\s*=\s*(.*)$', c.strip())
        if m:
            const_fields.append('    private static final %s = %s' % (m.group(1), m.group(2)))

    imports = [l for l in imports if l.strip()]
    if not any('qupath.lib.gui.QuPathGUI' in l for l in imports):
        imports.append('import qupath.lib.gui.QuPathGUI')

    parts = []
    parts.append('package %s' % package)
    parts.append('')
    if header:
        parts.append('\n'.join(header))
        parts.append('')
    parts.append('\n'.join(imports))
    parts.append('')
    for c in classes:
        parts.append(c)
        parts.append('')
    parts.append('class %s {' % class_name)
    parts.append('')
    if const_fields:
        parts.append('\n'.join(const_fields))
        parts.append('')
    parts.append('    static void show(QuPathGUI gui, Closure present = null) {')
    parts.append(indented)
    parts.append('    }')
    parts.append('}')

    os.makedirs(os.path.dirname(os.path.abspath(out_path)), exist_ok=True)
    io.open(out_path, 'w', encoding='utf-8', newline='\n').write('\n'.join(parts) + '\n')

    print('ported %-34s -> %-28s [%s]'
          % (src_path.split('/')[-1], out_path.split('/')[-1], package))
    print('  imports %d | constants %d | classes %d | body %d lines'
          % (len(imports), len(const_fields), len(classes), len(body_lines)))


if __name__ == '__main__':
    main()
