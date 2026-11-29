"""Render the desktop edition's original SVG assets for Android, without redrawing them."""
from pathlib import Path
from PySide6.QtCore import Qt, QRectF
from PySide6.QtGui import QImage, QPainter
from PySide6.QtSvg import QSvgRenderer

ROOT = Path(__file__).resolve().parents[1]
for source, target, width, height in [
    ('crest.svg', 'puebla_crest.png', 256, 256),
    ('hero.svg', 'puebla_hero.png', 1300, 320),
]:
    renderer = QSvgRenderer(str(ROOT / 'tools/assets/puebla' / source))
    assert renderer.isValid(), source
    image = QImage(width, height, QImage.Format_ARGB32_Premultiplied)
    image.fill(Qt.transparent)
    painter = QPainter(image)
    renderer.render(painter, QRectF(0, 0, width, height))
    painter.end()
    assert image.save(str(ROOT / 'app/src/main/res/drawable-nodpi' / target))
