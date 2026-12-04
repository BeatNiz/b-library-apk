package com.beatniz.blibrary;

import android.graphics.*;
import android.graphics.drawable.*;
import android.graphics.pdf.PdfDocument;
import android.text.*;
import android.util.Base64;
import java.io.*;
import java.nio.charset.*;
import java.util.*;
import java.util.zip.*;
import org.w3c.dom.*;

/** Local, fixed pagination: no WebView, scripting, remote resources or DRM bypass. */
final class Ebooks implements Closeable {
  final PdfDocument pdf = new PdfDocument();
  final List<Bitmap> images = new ArrayList<>();
  final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
  int pages;
  long budget, pixels;

  Ebooks() {
    paint.setColor(Color.BLACK);
    paint.setTextSize(20);
    paint.setTypeface(Typeface.create("serif", Typeface.NORMAL));
  }

  interface Image {
    byte[] read(String name) throws IOException;
  }

  static void convert(File input, String name, File output) throws IOException {
    try (Ebooks book = new Ebooks()) {
      String lower = name.toLowerCase(Locale.ROOT);
      if (lower.endsWith(".epub")) book.epub(input);
      else {
        byte[] bytes = BookXml.bytes(new FileInputStream(input), 8 << 20);
        if (lower.endsWith(".fb2")) book.fb2(bytes);
        else book.add(text(bytes));
      }
      if (book.pages == 0) throw new UiException("El documento no contiene páginas compatibles.");
      try (OutputStream out = new FileOutputStream(output)) {
        book.pdf.writeTo(out);
      }
    }
  }

  static String text(byte[] bytes) {
    if (bytes.length >= 2
        && ((bytes[0] == -1 && bytes[1] == -2) || (bytes[0] == -2 && bytes[1] == -1)))
      return new String(bytes, StandardCharsets.UTF_16);
    try {
      return StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .decode(java.nio.ByteBuffer.wrap(bytes))
          .toString()
          .replace("\ufeff", "");
    } catch (CharacterCodingException error) {
      return new String(bytes, Charset.forName("windows-1252"));
    }
  }

  byte[] entry(ZipFile zip, String name, int maximum) throws IOException {
    ZipEntry e = zip.getEntry(name);
    if (e == null || e.isDirectory()) throw new IOException("Missing ebook entry: " + name);
    byte[] bytes = BookXml.bytes(zip.getInputStream(e), maximum);
    budget += bytes.length;
    if (budget > 64L << 20) throw new UiException("El archivo supera el límite de seguridad.");
    return bytes;
  }

  void epub(File input) throws IOException {
    try (ZipFile zip = new ZipFile(input)) {
      if (zip.size() > InputLimits.ENTRIES) throw new IOException("Unsupported encrypted EPUB");
      Element rootfile =
          BookXml.first(BookXml.parse(entry(zip, "META-INF/container.xml", 1 << 20)), "rootfile");
      if (rootfile == null) throw new IOException("Missing EPUB spine");
      String opf = BookXml.member("", rootfile.getAttribute("full-path"));
      Document packageXml = BookXml.parse(entry(zip, opf, 4 << 20));
      Map<String, String> manifest = new HashMap<>();
      for (Element item : BookXml.elements(packageXml, "item"))
        manifest.put(item.getAttribute("id"), BookXml.member(opf, item.getAttribute("href")));
      for (Element item : BookXml.elements(packageXml, "itemref")) {
        Operation.check();
        if (item.getAttribute("linear").equals("no")) continue;
        String chapter = manifest.get(item.getAttribute("idref"));
        if (chapter == null) throw new IOException("Missing EPUB chapter");
        markup(
            BookXml.parse(entry(zip, chapter, 8 << 20)).getDocumentElement(),
            href -> {
              String image = BookXml.member(chapter, href);
              return image.isEmpty() || zip.getEntry(image) == null
                  ? null
                  : entry(zip, image, 16 << 20);
            });
      }
    }
  }

  void fb2(byte[] bytes) throws IOException {
    Document doc = BookXml.parse(bytes);
    Map<String, String> binaries = new HashMap<>();
    for (Element binary : BookXml.elements(doc, "binary"))
      binaries.put("#" + binary.getAttribute("id"), binary.getTextContent());
    for (Element body : BookXml.elements(doc, "body"))
      markup(
          body,
          href -> {
            String encoded = binaries.get(href);
            if (encoded == null) return null;
            try {
              return Base64.decode(encoded, Base64.DEFAULT);
            } catch (IllegalArgumentException e) {
              throw new IOException("Invalid FB2 image", e);
            }
          });
  }

  String markup(Node node, Map<String, byte[]> resources, Image source, int depth)
      throws IOException {
    Operation.check();
    if (depth > 80) throw new IOException("Ebook nesting limit");
    if (node.getNodeType() == Node.TEXT_NODE || node.getNodeType() == Node.CDATA_SECTION_NODE)
      return TextUtils.htmlEncode(node.getNodeValue());
    if (!(node instanceof Element)) return "";
    Element e = (Element) node;
    String tag = BookXml.tag(e).toLowerCase(Locale.ROOT);
    if (Arrays.asList("script", "head", "style", "object", "iframe", "binary").contains(tag))
      return "";
    if (tag.equals("img") || tag.equals("image")) {
      String href = e.getAttribute("src");
      if (href.isEmpty()) href = e.getAttribute("href");
      if (href.isEmpty()) href = e.getAttributeNS("http://www.w3.org/1999/xlink", "href");
      byte[] raw = source.read(href);
      if (raw == null) return TextUtils.htmlEncode(e.getAttribute("alt"));
      String key = "image-" + resources.size();
      resources.put(key, raw);
      return "<p><img src=\"" + key + "\"></p>";
    }
    if (tag.equals("title")) tag = "h2";
    if (tag.equals("subtitle")) tag = "h3";
    if (tag.equals("emphasis")) tag = "i";
    if (tag.equals("strong")) tag = "b";
    if (tag.equals("v")) tag = "p";
    if (tag.equals("empty-line")) return "<br>";
    if (tag.equals("br") || tag.equals("hr")) return "<br>";
    StringBuilder inner = new StringBuilder();
    for (Node child = e.getFirstChild(); child != null; child = child.getNextSibling())
      inner.append(markup(child, resources, source, depth + 1));
    return Arrays.asList(
                "p",
                "div",
                "h1",
                "h2",
                "h3",
                "b",
                "i",
                "u",
                "blockquote",
                "ul",
                "ol",
                "li",
                "sup",
                "sub")
            .contains(tag)
        ? "<" + tag + ">" + inner + "</" + tag + ">"
        : inner.toString();
  }

  void markup(Element node, Image source) throws IOException {
    Map<String, byte[]> resources = new HashMap<>();
    String html = markup(node, resources, source, 0);
    Spanned text =
        Html.fromHtml(
            html,
            key -> {
              byte[] raw = resources.get(key);
              if (raw == null) return null;
              BitmapFactory.Options options = new BitmapFactory.Options();
              options.inJustDecodeBounds = true;
              BitmapFactory.decodeByteArray(raw, 0, raw.length, options);
              if (options.outWidth < 1
                  || options.outHeight < 1
                  || (long) options.outWidth * options.outHeight > 80000000) return null;
              options.inSampleSize = 1;
              while (options.outWidth / options.inSampleSize > 1200
                  || options.outHeight / options.inSampleSize > 1700) options.inSampleSize *= 2;
              options.inJustDecodeBounds = false;
              Bitmap bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.length, options);
              if (bitmap == null) return null;
              pixels += (long) bitmap.getWidth() * bitmap.getHeight();
              if (pixels > 16000000) {
                bitmap.recycle();
                throw new IllegalArgumentException("Ebook image budget exceeded");
              }
              images.add(bitmap);
              BitmapDrawable drawable = new BitmapDrawable(null, bitmap);
              float scale =
                  Math.min(1f, Math.min(572f / bitmap.getWidth(), 800f / bitmap.getHeight()));
              drawable.setBounds(
                  0,
                  0,
                  Math.max(1, (int) (bitmap.getWidth() * scale)),
                  Math.max(1, (int) (bitmap.getHeight() * scale)));
              return drawable;
            },
            null);
    add(text);
    for (Bitmap bitmap : images) bitmap.recycle();
    images.clear();
  }

  void add(CharSequence text) throws IOException {
    if (text.toString().trim().isEmpty()) return;
    if (text.length() > 2000000) throw new UiException("El archivo supera el límite de seguridad.");
    StaticLayout layout =
        new StaticLayout(text, paint, 572, Layout.Alignment.ALIGN_NORMAL, 1.15f, 2, false);
    int first = 0;
    while (first < layout.getLineCount()) {
      Operation.check();
      if (++pages > 3000) throw new UiException("El archivo supera el límite de seguridad.");
      int top = layout.getLineTop(first), end = first + 1;
      while (end < layout.getLineCount() && layout.getLineBottom(end) - top <= 832) end++;
      PdfDocument.Page page =
          pdf.startPage(new PdfDocument.PageInfo.Builder(640, 900, pages).create());
      Canvas canvas = page.getCanvas();
      canvas.drawColor(Color.WHITE);
      canvas.save();
      canvas.translate(34, 34 - top);
      canvas.clipRect(0, top, 572, top + 832);
      layout.draw(canvas);
      canvas.restore();
      pdf.finishPage(page);
      first = end;
    }
  }

  public void close() {
    pdf.close();
    for (Bitmap bitmap : images) bitmap.recycle();
  }
}
