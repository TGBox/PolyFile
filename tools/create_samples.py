"""Creates the documents for the instrumented tests in app/src/androidTest/assets/samples.

Usage: pip install -r tools/requirements.txt && python tools/create_samples.py
LibreOffice (soffice) is optional and adds the ODT, ODS, ODP and RTF samples.
"""

import datetime
import json
import shutil
import subprocess
from pathlib import Path

import docx
import openpyxl
import pptx
from ebooklib import epub
from openpyxl.styles import Font
from PIL import Image, ImageDraw
from pypdf import PdfReader, PdfWriter
from reportlab.lib.pagesizes import A4
from reportlab.pdfgen import canvas

TARGET = Path(__file__).resolve().parent.parent / "app/src/androidTest/assets/samples"


def create_image(path: Path) -> None:
    image = Image.new("RGB", (640, 360), "#1f5fbf")
    ImageDraw.Draw(image).ellipse((220, 80, 420, 280), fill="#ffd54a")
    image.save(path)


def create_docx(path: Path, image: Path) -> None:
    document = docx.Document()
    document.add_heading("Projektbericht", 0)
    document.add_heading("Zusammenfassung", 1)
    paragraph = document.add_paragraph("Normaler Text mit Umlauten äöüß, dann ")
    paragraph.add_run("Fettes Wort").bold = True
    paragraph.add_run(" und ")
    colored = paragraph.add_run("farbig kursiv")
    colored.italic = True
    colored.font.color.rgb = docx.shared.RGBColor(0xC0, 0x00, 0x00)
    for text in ("Planen", "Bauen", "Testen"):
        document.add_paragraph(text, style="List Number")
    for text in ("Brot", "Milch"):
        document.add_paragraph(text, style="List Bullet")
    table = document.add_table(rows=1, cols=3, style="Table Grid")
    for cell, text in zip(table.rows[0].cells, ("Aufgabe", "Person", "Stunden")):
        cell.text = text
    for values in (("Entwurf", "Kim", "4"), ("Umsetzung", "Alex", "12")):
        for cell, text in zip(table.add_row().cells, values):
            cell.text = text
    table.add_row().cells[0].merge(table.rows[-1].cells[2]).text = "Über alle Spalten"
    document.add_picture(str(image), width=docx.shared.Cm(8))
    document.save(path)


def create_xlsx(path: Path) -> None:
    workbook = openpyxl.Workbook()
    sheet = workbook.active
    sheet.title = "Haushalt"
    sheet.append(["Posten", "Datum", "Betrag", "Anteil", "Bezahlt"])
    for cell in sheet[1]:
        cell.font = Font(bold=True)
    for name, amount, share in (("Miete", 950, 0.55), ("Strom", 84.5, 0.05), ("Lebensmittel", 1412.37, 0.4)):
        sheet.append([name, datetime.date(2026, 12, 24), amount, share, True])
    for row in sheet.iter_rows(min_row=2):
        row[1].number_format = "dd.mm.yyyy"
        row[2].number_format = '#,##0.00 "€"'
        row[3].number_format = "0%"
    workbook.create_sheet("Notizen").append(["Zweites Blatt"])
    workbook.save(path)


def create_pptx(path: Path, image: Path) -> None:
    presentation = pptx.Presentation()
    slide = presentation.slides.add_slide(presentation.slide_layouts[0])
    slide.shapes.title.text = "Quartalsbericht"
    slide.placeholders[1].text = "Untertitel der Präsentation"
    slide = presentation.slides.add_slide(presentation.slide_layouts[1])
    slide.shapes.title.text = "Ergebnisse"
    slide.placeholders[1].text = "Erster Punkt\nZweiter Punkt"
    slide.shapes.add_picture(str(image), pptx.util.Cm(2), pptx.util.Cm(10), width=pptx.util.Cm(8))
    presentation.save(path)


def create_pdfs(path: Path, protected: Path) -> None:
    pdf = canvas.Canvas(str(path), pagesize=A4)
    for page in range(1, 4):
        pdf.setFont("Helvetica-Bold", 28)
        pdf.drawString(70, 750, f"Seite {page}")
        pdf.setFont("Helvetica", 12)
        for line in range(30):
            pdf.drawString(70, 700 - line * 20, f"Beispieltext in Zeile {line + 1} auf Seite {page}")
        pdf.showPage()
    pdf.save()
    writer = PdfWriter()
    writer.append(PdfReader(path))
    writer.encrypt("geheim", algorithm="RC4-128")
    writer.write(protected)


def create_epub(path: Path) -> None:
    book = epub.EpubBook()
    book.set_identifier("sample")
    book.set_title("Beispielbuch")
    book.set_language("de")
    chapters = []
    for index, text in enumerate(("Es war einmal ein Dokument.", "Und wenn es nicht gelöscht wurde, liest man es noch heute."), 1):
        chapter = epub.EpubHtml(title=f"Kapitel {index}", file_name=f"chapter{index}.xhtml", lang="de")
        chapter.content = f"<h1>Kapitel {index}</h1><p>{text}</p>"
        book.add_item(chapter)
        chapters.append(chapter)
    book.toc = chapters
    book.add_item(epub.EpubNcx())
    book.add_item(epub.EpubNav())
    book.spine = ["nav", *chapters]
    epub.write_epub(str(path), book)


def create_text_files() -> None:
    files = {
        "sample.txt": "".join(f"Zeile {number} mit etwas Text\n" for number in range(1, 5001)),
        "sample.csv": "Name;Preis;Lager\n"
        + "".join(f"Produkt {number};{number % 100},99;{number * 3}\n" for number in range(1, 5001)),
        "sample.md": "# Einkaufsliste\n\n- [x] Brot\n- [ ] Milch\n\n| Laden | Preis |\n|---|---:|\n| Markt | 3,49 |\n\n"
        "> Ein Zitat\n\n```python\nprint('Hallo')\n```\n\n[Link](https://example.org) und **fett**.\n",
        "sample.json": json.dumps(
            {"kunde": {"name": "Müller", "aktiv": True, "betrag": 12.5}, "tags": ["a", "b"], "notiz": None},
            ensure_ascii=False,
        ),
        "sample.html": "<html><body><h1>Eigene Seite</h1><p style='color:green'>Mit Farbe</p></body></html>",
    }
    for name, text in files.items():
        (TARGET / name).write_text(text, encoding="utf-8")


def convert(source: str, extension: str) -> None:
    subprocess.run(
        ["soffice", "--headless", "--convert-to", extension, "--outdir", str(TARGET), str(TARGET / source)],
        check=True,
    )


def main() -> None:
    TARGET.mkdir(parents=True, exist_ok=True)
    image = TARGET / "sample.png"
    create_image(image)
    create_docx(TARGET / "sample.docx", image)
    create_xlsx(TARGET / "sample.xlsx")
    create_pptx(TARGET / "sample.pptx", image)
    create_pdfs(TARGET / "sample.pdf", TARGET / "protected.pdf")
    create_epub(TARGET / "sample.epub")
    create_text_files()
    (TARGET / "damaged.docx").write_bytes((TARGET / "sample.docx").read_bytes()[:2000])
    if shutil.which("soffice"):
        for source, extension in (("sample.docx", "odt"), ("sample.xlsx", "ods"), ("sample.pptx", "odp"), ("sample.docx", "rtf")):
            convert(source, extension)


if __name__ == "__main__":
    main()
