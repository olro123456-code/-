#!/usr/bin/env python3
"""Builds the web (iPhone) version of Tudot into docs/ from the Android app's assets.

Run from the repository root:  python3 tools/make-web.py
GitHub Pages serves docs/ from the web-version branch.
"""
import os
import shutil

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, 'app', 'src', 'main', 'assets')
OUT = os.path.join(ROOT, 'docs')
TOOLS = os.path.join(ROOT, 'tools')


def read(p):
    with open(p, encoding='utf-8') as f:
        return f.read()


def one(s, old, new):
    assert s.count(old) == 1, old[:60]
    return s.replace(old, new)


html = read(os.path.join(SRC, 'index.html'))
# the web version is always the delivery-notes app
html = one(html,
           "document.documentElement.dataset.app=new URLSearchParams(location.search).get('app')==='teudot'?'teudot':'hours'",
           "document.documentElement.dataset.app='teudot'")
html = one(html, '<title>יומן עבודה</title>', '<title>תעודות</title>')
# home-screen icon and name on iPhone
html = one(html, '</head>\n<body>\n', '\n' + read(os.path.join(TOOLS, 'web-head.html')).rstrip('\n') + '\n</head>\n<body>\n'
           + read(os.path.join(TOOLS, 'web-panel.html')).rstrip('\n') + '\n')

# fresh docs/: copy every asset, then the built page and the manifest
for name in os.listdir(SRC):
    src = os.path.join(SRC, name)
    dst = os.path.join(OUT, name)
    if name == 'index.html':
        continue
    if os.path.isdir(src):
        shutil.copytree(src, dst, dirs_exist_ok=True)
    else:
        shutil.copy2(src, dst)
with open(os.path.join(OUT, 'index.html'), 'w', encoding='utf-8') as f:
    f.write(html)
print('docs/ updated')
