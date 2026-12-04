package com.beatniz.blibrary;

import android.app.*;
import android.graphics.*;
import android.os.CancellationSignal;
import android.widget.*;
import com.googlecode.tesseract.android.*;
import com.tom_roush.pdfbox.cos.*;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.common.*;
import com.tom_roush.pdfbox.pdmodel.font.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class PdfOcr {
  final PdfTools p;
  final MainActivity a;
  final Reader r;
  static final String[] LANG = {"spa", "eng", "por", "jpn", "chi_sim", "rus"};

  PdfOcr(PdfTools pdf) {
    p = pdf;
    r = p.r;
    a = p.a;
  }

  void dialog() {
    LinearLayout form = new LinearLayout(a);
    form.setOrientation(LinearLayout.VERTICAL);
    form.setPadding(a.dp(20), 0, a.dp(20), 0);
    form.addView(
        a.label(
            a.t("Reconoce páginas escaneadas sin conexión. Omite las que ya contienen texto."),
            16,
            MainActivity.PAPER));
    Spinner language = new Spinner(a);
    language.setAdapter(
        new ArrayAdapter<>(
            a,
            android.R.layout.simple_spinner_dropdown_item,
            new String[] {"Español", "English", "Português", "日本語", "简体中文", "Русский"}));
    form.addView(language);
    EditText range = new EditText(a);
    range.setHint(a.t("Páginas (ejemplo: 1,3-5)"));
    range.setText("1-" + r.count);
    form.addView(range);
    AlertDialog d =
        new AppDialogs(a)
            .setTitle(a.t("Reconocer texto (OCR)"))
            .setView(form)
            .setPositiveButton(a.t("Aplicar"), null)
            .setNegativeButton(a.t("Cancelar"), null)
            .show();
    d.getButton(-1)
        .setOnClickListener(
            v -> {
              try {
                int[] pages = PdfPages.range(range.getText().toString(), r.count);
                String lang = LANG[language.getSelectedItemPosition()];
                d.dismiss();
                p.edit(doc -> recognize(doc, pages, lang), r.index);
              } catch (Exception e) {
                a.fail(e);
              }
            });
  }

  void recognize(PDDocument doc, int[] pages, String language) throws Exception {
    if (!Arrays.asList(LANG).contains(language)) throw new IOException("Unsupported OCR language");
    File home = new File(a.getFilesDir(), "ocr"), data = new File(home, "tessdata");
    data.mkdirs();
    File model = new File(data, language + ".traineddata");
    if (!model.exists()) {
      File temp = new File(data, language + ".tmp");
      try (InputStream in = a.getAssets().open("tessdata/" + model.getName());
          OutputStream out = new FileOutputStream(temp)) {
        Transfers.copy(in, out);
      } catch (Exception e) {
        temp.delete();
        throw e;
      }
      if (!temp.renameTo(model)) throw new IOException("OCR model unavailable");
    }
    TessBaseAPI tess = new TessBaseAPI();
    CancellationSignal signal = Operation.current.get();
    try {
      if (!tess.init(home.getPath(), language)) throw new IOException("Cannot initialise OCR");
      if (signal != null) signal.setOnCancelListener(tess::stop);
      try (Pages renderer = new Pages(p.source(r.id), true)) {
        for (int index : pages) {
          Operation.check();
          if (!p.text(doc, index).trim().isEmpty()) continue;
          Bitmap bitmap = renderer.render(index, true);
          try {
            tess.setImage(bitmap);
            tess.getHOCRText(index);
            Operation.check();
            ResultIterator iterator = tess.getResultIterator();
            List<Word> words = new ArrayList<>();
            if (iterator != null) {
              try {
                iterator.begin();
                do {
                  String text = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD);
                  int[] b = iterator.getBoundingBox(TessBaseAPI.PageIteratorLevel.RIL_WORD);
                  if (text != null && !text.trim().isEmpty() && b[2] > b[0] && b[3] > b[1]) {
                    if (words.size() >= 20000) throw new IOException("OCR page word limit");
                    words.add(
                        new Word(
                            text.trim(),
                            new RectF(
                                b[0] / (float) bitmap.getWidth(),
                                b[1] / (float) bitmap.getHeight(),
                                b[2] / (float) bitmap.getWidth(),
                                b[3] / (float) bitmap.getHeight())));
                  }
                } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_WORD));
              } finally {
                iterator.delete();
              }
            }
            if (!words.isEmpty()) insert(doc, doc.getPage(index), words);
          } finally {
            bitmap.recycle();
            tess.clear();
          }
        }
      }
    } finally {
      if (signal != null) signal.setOnCancelListener(null);
      tess.recycle();
    }
  }

  static final class Word {
    final String text;
    final RectF rect;

    Word(String text, RectF rect) {
      this.text = text;
      this.rect = rect;
    }
  }

  void insert(PDDocument doc, PDPage page, List<Word> words) throws Exception {
    Map<Integer, Integer> codes = new LinkedHashMap<>();
    for (Word word : words)
      for (int n = 0; n < word.text.length(); ) {
        int cp = word.text.codePointAt(n);
        if (!codes.containsKey(cp)) codes.put(cp, codes.size() + 1);
        n += Character.charCount(cp);
      }
    if (codes.size() > 65000) throw new IOException("OCR character limit");
    StringBuilder cmap =
        new StringBuilder(
            "/CIDInit /ProcSet findresource begin 12 dict begin begincmap\n"
                + "/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n"
                + "/CMapName /BLibraryOCR def /CMapType 2 def\n"
                + "1 begincodespacerange <0000> <FFFF> endcodespacerange\n");
    List<String> entries = new ArrayList<>();
    for (Map.Entry<Integer, Integer> entry : codes.entrySet()) {
      StringBuilder hex = new StringBuilder();
      for (char c : Character.toChars(entry.getKey()))
        hex.append(String.format(Locale.ROOT, "%04X", (int) c));
      entries.add(String.format(Locale.ROOT, "<%04X> <%s>\n", entry.getValue(), hex));
    }
    for (int n = 0; n < entries.size(); n += 100) {
      int end = Math.min(entries.size(), n + 100);
      cmap.append(end - n).append(" beginbfchar\n");
      for (int k = n; k < end; k++) cmap.append(entries.get(k));
      cmap.append("endbfchar\n");
    }
    cmap.append("endcmap CMapName currentdict /CMap defineresource pop end end");
    COSDictionary font = new COSDictionary();
    font.setItem(COSName.TYPE, COSName.FONT);
    font.setItem(COSName.SUBTYPE, COSName.TYPE0);
    font.setName(COSName.BASE_FONT, "BLibraryOCR");
    font.setName(COSName.ENCODING, "Identity-H");
    font.setItem(
        COSName.TO_UNICODE, stream(doc, cmap.toString().getBytes(StandardCharsets.US_ASCII)));
    COSDictionary cid = new COSDictionary();
    cid.setItem(COSName.TYPE, COSName.FONT);
    cid.setName(COSName.SUBTYPE, "CIDFontType2");
    cid.setName(COSName.BASE_FONT, "BLibraryOCR");
    COSDictionary system = new COSDictionary();
    system.setString(COSName.REGISTRY, "Adobe");
    system.setString(COSName.ORDERING, "Identity");
    system.setInt(COSName.SUPPLEMENT, 0);
    cid.setItem(COSName.CIDSYSTEMINFO, system);
    cid.setInt(COSName.DW, 1000);
    COSDictionary descriptor = new COSDictionary();
    descriptor.setName(COSName.TYPE, "FontDescriptor");
    descriptor.setName(COSName.FONT_NAME, "BLibraryOCR");
    descriptor.setInt(COSName.FLAGS, 4);
    descriptor.setInt(COSName.ASCENT, 1000);
    descriptor.setInt(COSName.DESCENT, 0);
    descriptor.setInt(COSName.CAP_HEIGHT, 1000);
    descriptor.setInt(COSName.STEM_V, 80);
    descriptor.setItem(COSName.FONT_BBOX, new PDRectangle(1000, 1000));
    try (InputStream in = a.getAssets().open("fonts/comicneue/ComicNeue-Regular.ttf")) {
      byte[] bytes = BookXml.bytes(in, 4 << 20);
      PDStream embedded = stream(doc, bytes);
      embedded.getCOSObject().setInt(COSName.LENGTH1, bytes.length);
      descriptor.setItem(COSName.FONT_FILE2, embedded);
    }
    cid.setItem(COSName.FONT_DESC, descriptor);
    byte[] glyphs = new byte[(codes.size() + 1) * 2];
    for (int i = 3; i < glyphs.length; i += 2) glyphs[i] = 36;
    cid.setItem(COSName.CID_TO_GID_MAP, stream(doc, glyphs));
    COSArray descendants = new COSArray();
    descendants.add(cid);
    font.setItem(COSName.DESCENDANT_FONTS, descendants);
    PDResources resources = page.getResources();
    resources =
        resources == null
            ? new PDResources()
            : new PDResources(new COSDictionary(resources.getCOSObject()));
    COSDictionary fonts =
        (COSDictionary) resources.getCOSObject().getDictionaryObject(COSName.FONT);
    if (fonts != null) resources.getCOSObject().setItem(COSName.FONT, new COSDictionary(fonts));
    page.setResources(resources);
    COSName key = resources.add(new PDType0Font(font));
    StringBuilder commands =
        new StringBuilder("q\nBT\n/").append(key.getName()).append(" 1 Tf\n3 Tr\n");
    for (Word word : words) {
      float[] o = p.position(page, word.rect.left, word.rect.bottom),
          right = p.position(page, word.rect.right, word.rect.bottom),
          top = p.position(page, word.rect.left, word.rect.top);
      int count = word.text.codePointCount(0, word.text.length());
      commands.append(
          String.format(
              Locale.ROOT,
              "%.6f %.6f %.6f %.6f %.6f %.6f Tm\n<",
              (right[0] - o[0]) / count,
              (right[1] - o[1]) / count,
              top[0] - o[0],
              top[1] - o[1],
              o[0],
              o[1]));
      for (int n = 0; n < word.text.length(); ) {
        int cp = word.text.codePointAt(n);
        commands.append(String.format(Locale.ROOT, "%04X", codes.get(cp)));
        n += Character.charCount(cp);
      }
      commands.append("> Tj\n");
    }
    commands.append("ET\nQ\n");
    List<PDStream> content = new ArrayList<>();
    content.add(stream(doc, "q\n".getBytes(StandardCharsets.US_ASCII)));
    Iterator<PDStream> current = page.getContentStreams();
    while (current.hasNext()) content.add(current.next());
    content.add(stream(doc, ("Q\n" + commands).getBytes(StandardCharsets.US_ASCII)));
    page.setContents(content);
  }

  static PDStream stream(PDDocument doc, byte[] data) throws IOException {
    return new PDStream(doc, new ByteArrayInputStream(data), COSName.FLATE_DECODE);
  }
}
