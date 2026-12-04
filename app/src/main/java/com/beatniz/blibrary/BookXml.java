package com.beatniz.blibrary;

import java.io.*;
import java.util.*;
import javax.xml.parsers.*;
import org.w3c.dom.*;

final class BookXml {
  static byte[] bytes(InputStream in, int maximum) throws IOException {
    try (InputStream source = in;
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      InputLimits.copy(source, out, maximum);
      return out.toByteArray();
    }
  }

  static Document parse(byte[] bytes) throws IOException {
    try {
      if (bytes.length > 8 * 1024 * 1024) throw new IOException("XML too large");
      org.xmlpull.v1.XmlPullParserFactory factory =
          org.xmlpull.v1.XmlPullParserFactory.newInstance();
      factory.setNamespaceAware(true);
      org.xmlpull.v1.XmlPullParser parser = factory.newPullParser();
      parser.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
      parser.setInput(new ByteArrayInputStream(bytes), null);
      Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
      Node current = doc;
      int depth = 0, tokens = 0;
      for (int event = parser.nextToken();
          event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT;
          event = parser.nextToken()) {
        if (++tokens > 200000) throw new IOException("XML complexity limit");
        if (event == org.xmlpull.v1.XmlPullParser.DOCDECL) {
          if (parser.getText().contains("[")) throw new IOException("Entity declarations disabled");
          continue;
        }
        if (event == org.xmlpull.v1.XmlPullParser.START_TAG) {
          if (++depth > 80) throw new IOException("XML nesting limit");
          Element e = doc.createElementNS(parser.getNamespace(), parser.getName());
          for (int n = 0; n < parser.getAttributeCount(); n++) {
            String ns = parser.getAttributeNamespace(n), prefix = parser.getAttributePrefix(n);
            String name = parser.getAttributeName(n);
            e.setAttributeNS(
                ns == null || ns.isEmpty() ? null : ns,
                prefix == null || prefix.isEmpty() ? name : prefix + ":" + name,
                parser.getAttributeValue(n));
          }
          current.appendChild(e);
          current = e;
        } else if (event == org.xmlpull.v1.XmlPullParser.END_TAG) {
          current = current.getParentNode();
          depth--;
        } else if (event == org.xmlpull.v1.XmlPullParser.TEXT
            || event == org.xmlpull.v1.XmlPullParser.CDSECT
            || event == org.xmlpull.v1.XmlPullParser.ENTITY_REF) {
          String text = parser.getText();
          if (text == null) {
            if ("nbsp".equals(parser.getName())) text = "\u00a0";
            else throw new IOException("Unknown XML entity");
          }
          if (current != doc) current.appendChild(doc.createTextNode(text));
        }
      }
      if (doc.getDocumentElement() == null) throw new IOException("Empty XML");
      return doc;
    } catch (Exception error) {
      throw new IOException("Invalid or unsupported book XML", error);
    }
  }

  static String tag(Node n) {
    return n.getLocalName() == null ? n.getNodeName() : n.getLocalName();
  }

  static List<Element> elements(Node node, String name) {
    List<Element> result = new ArrayList<>();
    collect(node, name, result, 0);
    return result;
  }

  static void collect(Node node, String name, List<Element> result, int depth) {
    if (node == null) return;
    if (depth > 80 || result.size() > 20000)
      throw new IllegalArgumentException("XML nesting limit");
    if (node instanceof Element && tag(node).equals(name)) result.add((Element) node);
    for (Node c = node.getFirstChild(); c != null; c = c.getNextSibling())
      collect(c, name, result, depth + 1);
  }

  static Element first(Node node, String name) {
    List<Element> values = elements(node, name);
    return values.isEmpty() ? null : values.get(0);
  }

  static String value(Node node, String name) {
    if (node == null) return "";
    Set<String> values = new LinkedHashSet<>();
    for (Element e : elements(node, name)) {
      String s = e.getTextContent().replaceAll("\\s+", " ").trim();
      if (!s.isEmpty()) values.add(s);
    }
    return android.text.TextUtils.join("; ", values);
  }

  static String member(String base, String href) {
    try {
      java.net.URI uri = new java.net.URI(href.replace(" ", "%20"));
      if (uri.isAbsolute() || uri.getAuthority() != null || uri.getPath() == null) return "";
      String relative = uri.getPath();
      if (relative.startsWith("/") || relative.indexOf('\\') >= 0) return "";
      String parent = base.substring(0, Math.max(0, base.lastIndexOf('/') + 1));
      Deque<String> segments = new ArrayDeque<>();
      for (String part : (parent + relative).split("/")) {
        if (part.isEmpty() || part.equals(".")) continue;
        if (part.equals("..")) {
          if (segments.isEmpty()) return "";
          segments.removeLast();
        } else segments.addLast(part);
      }
      return android.text.TextUtils.join("/", segments);
    } catch (Exception ignored) {
      return "";
    }
  }
}
