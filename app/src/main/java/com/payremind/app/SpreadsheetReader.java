package com.payremind.app;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Reads the first worksheet of an Excel .xlsx file, or a .csv file, into rows of text cells.
 * Uses only classes built into Android (zip + DOM XML), so no extra libraries are needed.
 */
public final class SpreadsheetReader {

    private SpreadsheetReader() {}

    public static final class UnsupportedFormatException extends Exception {
        public UnsupportedFormatException(String msg) { super(msg); }
    }

    public static List<List<String>> read(InputStream in) throws Exception {
        byte[] data = readAll(in);
        if (data.length >= 4 && data[0] == 'P' && data[1] == 'K') {
            return readXlsx(data);
        }
        if (data.length >= 4 && (data[0] & 0xFF) == 0xD0 && (data[1] & 0xFF) == 0xCF) {
            throw new UnsupportedFormatException(
                    "This is an old Excel 97-2003 (.xls) file. In Excel choose File > Save As > "
                            + "Excel Workbook (.xlsx) and import that instead.");
        }
        return readCsv(new String(data, StandardCharsets.UTF_8));
    }

    // ---------------------------------------------------------------- xlsx

    private static List<List<String>> readXlsx(byte[] data) throws Exception {
        Map<String, byte[]> files = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                String name = e.getName();
                if (name.startsWith("/")) name = name.substring(1);
                if (name.endsWith(".xml") || name.endsWith(".rels")) {
                    files.put(name, readAll(zip));
                }
            }
        }

        List<String> shared = new ArrayList<>();
        byte[] ss = files.get("xl/sharedStrings.xml");
        if (ss != null) {
            Document doc = parse(ss);
            for (Element si : elements(doc.getDocumentElement(), "si")) {
                shared.add(textOf(si, "t"));
            }
        }

        byte[] sheet = files.get(firstSheetPath(files));
        if (sheet == null) sheet = files.get("xl/worksheets/sheet1.xml");
        if (sheet == null) {
            for (Map.Entry<String, byte[]> en : files.entrySet()) {
                if (en.getKey().startsWith("xl/worksheets/") && en.getKey().endsWith(".xml")) {
                    sheet = en.getValue();
                    break;
                }
            }
        }
        if (sheet == null) throw new UnsupportedFormatException("No worksheet found in this file.");

        Document doc = parse(sheet);
        List<List<String>> rows = new ArrayList<>();
        for (Element row : elements(doc.getDocumentElement(), "row")) {
            List<String> cells = new ArrayList<>();
            int nextCol = 0;
            for (Element c : children(row, "c")) {
                String ref = c.getAttribute("r");
                int col = ref.isEmpty() ? nextCol : columnIndex(ref);
                if (col < 0) col = nextCol;
                while (cells.size() < col) cells.add("");
                cells.add(cellValue(c, shared));
                nextCol = col + 1;
            }
            int rIdx = parseIntOr(row.getAttribute("r"), rows.size() + 1) - 1;
            while (rows.size() < rIdx) rows.add(new ArrayList<>());
            rows.add(cells);
        }
        return rows;
    }

    private static String firstSheetPath(Map<String, byte[]> files) {
        try {
            byte[] wb = files.get("xl/workbook.xml");
            byte[] rels = files.get("xl/_rels/workbook.xml.rels");
            if (wb == null || rels == null) return null;
            List<Element> sheets = elements(parse(wb).getDocumentElement(), "sheet");
            if (sheets.isEmpty()) return null;
            String rid = sheets.get(0).getAttribute("r:id");
            if (rid.isEmpty()) {
                // namespace prefix might differ
                Element s = sheets.get(0);
                for (int i = 0; i < s.getAttributes().getLength(); i++) {
                    Node a = s.getAttributes().item(i);
                    if (a.getNodeName().endsWith(":id")) rid = a.getNodeValue();
                }
            }
            for (Element r : elements(parse(rels).getDocumentElement(), "Relationship")) {
                if (rid.equals(r.getAttribute("Id"))) {
                    String target = r.getAttribute("Target");
                    if (target.startsWith("/")) return target.substring(1);
                    return "xl/" + target;
                }
            }
        } catch (Exception ignored) {
            // fall back to sheet1
        }
        return null;
    }

    private static String cellValue(Element c, List<String> shared) {
        String type = c.getAttribute("t");
        if ("inlineStr".equals(type)) return textOf(c, "t");
        Element v = firstChild(c, "v");
        String raw = v == null ? "" : v.getTextContent();
        if ("s".equals(type)) {
            int i = parseIntOr(raw.trim(), -1);
            return (i >= 0 && i < shared.size()) ? shared.get(i) : "";
        }
        if ("b".equals(type)) return "1".equals(raw.trim()) ? "TRUE" : "FALSE";
        return raw;
    }

    private static int columnIndex(String ref) {
        int col = 0;
        int i = 0;
        while (i < ref.length() && Character.isLetter(ref.charAt(i))) {
            col = col * 26 + (Character.toUpperCase(ref.charAt(i)) - 'A' + 1);
            i++;
        }
        return col - 1;
    }

    // ---------------------------------------------------------------- csv

    static List<List<String>> readCsv(String text) {
        if (text.startsWith("﻿")) text = text.substring(1);
        String firstLine = text.split("\r?\n", 2)[0];
        char sep = ',';
        if (count(firstLine, ';') > count(firstLine, ',')) sep = ';';
        if (count(firstLine, '\t') > count(firstLine, sep)) sep = '\t';

        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    cell.append(ch);
                }
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == sep) {
                row.add(cell.toString());
                cell.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cell.toString());
                cell.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else {
                cell.append(ch);
            }
        }
        if (cell.length() > 0 || !row.isEmpty()) {
            row.add(cell.toString());
            rows.add(row);
        }
        return rows;
    }

    // ---------------------------------------------------------------- helpers

    private static int count(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++;
        return n;
    }

    private static int parseIntOr(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    private static Document parse(byte[] xml) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(false);
        DocumentBuilder b = f.newDocumentBuilder();
        return b.parse(new ByteArrayInputStream(xml));
    }

    private static String local(Node n) {
        String name = n.getNodeName();
        int i = name.indexOf(':');
        return i >= 0 ? name.substring(i + 1) : name;
    }

    /** All descendant elements with the given local name, in document order. */
    private static List<Element> elements(Element root, String localName) {
        List<Element> out = new ArrayList<>();
        collect(root, localName, out);
        return out;
    }

    private static void collect(Node n, String localName, List<Element> out) {
        NodeList kids = n.getChildNodes();
        for (int i = 0; i < kids.getLength(); i++) {
            Node k = kids.item(i);
            if (k.getNodeType() == Node.ELEMENT_NODE) {
                if (local(k).equals(localName)) out.add((Element) k);
                collect(k, localName, out);
            }
        }
    }

    private static List<Element> children(Element parent, String localName) {
        List<Element> out = new ArrayList<>();
        NodeList kids = parent.getChildNodes();
        for (int i = 0; i < kids.getLength(); i++) {
            Node k = kids.item(i);
            if (k.getNodeType() == Node.ELEMENT_NODE && local(k).equals(localName)) out.add((Element) k);
        }
        return out;
    }

    private static Element firstChild(Element parent, String localName) {
        List<Element> l = children(parent, localName);
        return l.isEmpty() ? null : l.get(0);
    }

    /** Concatenated text of all descendant elements named localName (handles rich text runs). */
    private static String textOf(Element e, String localName) {
        StringBuilder sb = new StringBuilder();
        for (Element t : elements(e, localName)) {
            // skip phonetic runs (<rPh>) which repeat text in some Asian-locale files
            Node p = t.getParentNode();
            if (p != null && local(p).equals("rPh")) continue;
            sb.append(t.getTextContent());
        }
        return sb.toString();
    }
}
