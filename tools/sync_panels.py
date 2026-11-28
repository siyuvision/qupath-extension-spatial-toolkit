# -*- coding: utf-8 -*-
"""
一键把脚本仓库的 6 个工具同步成扩展面板。封装逐个 port_panel.py 调用。

脚本仓库是源头（见 BUILD.md）：改那边的 .groovy，然后跑这个。
不要直接改 src/main/groovy/ 下的面板，会被覆盖。

用法:
  python tools/sync_panels.py          # 生成全部面板
  python tools/sync_panels.py --check  # 只检测 drift，不写入；有偏差则退出码 1
"""
import os, subprocess, sys, tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
EXT_ROOT = os.path.dirname(HERE)
SCRIPTS = os.path.join(EXT_ROOT, '..', '空间距离可视化QuPath')
PANEL_BASE = os.path.join(EXT_ROOT, 'src', 'main', 'groovy', 'qupath', 'ext', 'spatialtoolkit', 'panels')

# 源脚本 -> 面板类名 -> 面板相对路径（相对 PANEL_BASE）
TOOLS = [
    ('nearest-neighbor-explorer/NearestNeighborExplorer.groovy', 'NearestNeighbourPanel', 'nn/NearestNeighbourPanel.groovy'),
    ('phenotype-caller/PhenotypeCaller.groovy',                  'PhenotypeCallerPanel',  'phenotype/PhenotypeCallerPanel.groovy'),
    ('infiltration-analyzer/InfiltrationAnalyzer.groovy',        'InfiltrationPanel',     'infiltration/InfiltrationPanel.groovy'),
    ('cellpose-bridge/CellposeBridge.groovy',                    'CellposeBridgePanel',   'cellpose/CellposeBridgePanel.groovy'),
    ('spatial-figures/SpatialFigures.groovy',                    'SpatialFiguresPanel',   'figures/SpatialFiguresPanel.groovy'),
    ('phenotype-viewer/PhenotypeViewer.groovy',                  'PhenotypeViewerPanel',  'viewer/PhenotypeViewerPanel.groovy'),
]


def port(src, cls, out):
    subprocess.run([sys.executable, os.path.join(HERE, 'port_panel.py'), src, cls, out],
                   check=True, stdout=subprocess.DEVNULL)


def main():
    check = '--check' in sys.argv
    drift = []
    for rel_src, cls, rel_out in TOOLS:
        src = os.path.join(SCRIPTS, rel_src)
        out = os.path.join(PANEL_BASE, rel_out)
        if check:
            tmp = out + '.chk'
            port(src, cls, tmp)
            same = open(out, encoding='utf-8').read() == open(tmp, encoding='utf-8').read()
            os.remove(tmp)
            print('%-24s %s' % (cls, 'ok' if same else 'DRIFT'))
            if not same:
                drift.append(cls)
        else:
            port(src, cls, out)
            print('synced %s' % cls)

    if check and drift:
        print('\n%d 个面板与脚本脱节，跑 `python tools/sync_panels.py` 重新生成' % len(drift))
        sys.exit(1)


if __name__ == '__main__':
    main()
