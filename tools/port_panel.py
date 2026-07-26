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
import io, re, sys

PACKAGE = 'qupath.ext.spatialtoolkit.panels'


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


def split_script(src):
    """Return (header_comment, imports, constants, classes, body)."""
    lines = src.split('\n')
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
            while i < len(lines):
                block.append(lines[i])
                clean = strip_literals(lines[i])
                d += clean.count('{') - clean.count('}')
                i += 1
                if d <= 0 and '{' in ''.join(strip_literals(x) for x in block):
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
    src = io.open(src_path, encoding='utf-8').read()
    header, imports, constants, classes, body = split_script(src)

    # getQuPath() is the script's way of finding the window; an extension is
    # handed one, so use that instead.
    body_text = '\n'.join(body)
    body_text = re.sub(r'\bdef\s+qupath\s*=\s*getQuPath\(\)', 'def qupath = gui', body_text)
    body_text = re.sub(r'(?<![\w.])getQuPath\(\)', 'gui', body_text)

    # `state = [...]` is another script binding; make it a local
    body_text = re.sub(r'^(\s*)state\s*=\s*\[', r'\1def state = [', body_text, count=1, flags=re.M)

    # trim blank lines at both ends, then indent into the method
    body_lines = body_text.split('\n')
    while body_lines and not body_lines[0].strip():
        body_lines.pop(0)
    while body_lines and not body_lines[-1].strip():
        body_lines.pop()
    indented = '\n'.join(('        ' + l if l.strip() else '') for l in body_lines)

    const_fields = []
    for c in constants:
        m = re.match(r'^([A-Z][A-Z0-9_]*)\s*=\s*(.*)$', c.strip())
        if m:
            const_fields.append('    private static final %s = %s' % (m.group(1), m.group(2)))

    imports = [l for l in imports if l.strip()]
    if not any('qupath.lib.gui.QuPathGUI' in l for l in imports):
        imports.append('import qupath.lib.gui.QuPathGUI')

    parts = []
    parts.append('package %s' % PACKAGE)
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
    parts.append('    static void show(QuPathGUI gui) {')
    parts.append(indented)
    parts.append('    }')
    parts.append('}')

    io.open(out_path, 'w', encoding='utf-8', newline='\n').write('\n'.join(parts) + '\n')

    print('ported %s -> %s' % (src_path, out_path))
    print('  imports %d | constants %d | classes %d | body %d lines'
          % (len(imports), len(const_fields), len(classes), len(body_lines)))


if __name__ == '__main__':
    main()
