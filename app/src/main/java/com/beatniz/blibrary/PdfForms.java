package com.beatniz.blibrary;

import android.app.*;
import android.widget.*;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.interactive.form.*;
import java.util.*;

final class PdfForms {
  final PdfTools p;
  final MainActivity a;

  PdfForms(PdfTools pdf) {
    p = pdf;
    a = p.a;
  }

  void open() {
    p.a.job(
        () -> {
          List<String[]> fields = new ArrayList<>();
          try (PDDocument doc = PdfDocuments.open(p.source(p.r.id))) {
            PDAcroForm form = doc.getDocumentCatalog().getAcroForm();
            if (form != null)
              for (PDField f : form.getFieldTree()) {
                if (f.isReadOnly()
                    || f instanceof PDNonTerminalField
                    || f instanceof PDSignatureField
                    || f instanceof PDPushButton) continue;
                String kind =
                    f instanceof PDCheckBox
                        ? "check"
                        : f instanceof PDChoice
                            ? (((PDChoice) f).isMultiSelect() ? "multi" : "choice")
                            : f instanceof PDRadioButton ? "radio" : "text";
                List<String> row =
                    new ArrayList<>(
                        Arrays.asList(
                            f.getFullyQualifiedName(),
                            f.getAlternateFieldName() == null
                                ? f.getFullyQualifiedName()
                                : f.getAlternateFieldName(),
                            kind,
                            f.getValueAsString()));
                if (f instanceof PDChoice) {
                  if (((PDChoice) f).isMultiSelect())
                    row.set(3, new org.json.JSONArray(((PDChoice) f).getValue()).toString());
                  row.addAll(((PDChoice) f).getOptionsExportValues());
                }
                if (f instanceof PDRadioButton) row.addAll(((PDRadioButton) f).getOnValues());
                fields.add(row.toArray(new String[0]));
              }
          }
          return fields;
        },
        fields -> {
          if (fields.isEmpty()) {
            a.notice(a.t("No hay campos de formulario editables."));
            return;
          }
          String[] names = new String[fields.size()];
          for (int n = 0; n < names.length; n++)
            names[n] = fields.get(n)[1] + " · " + fields.get(n)[3];
          a.menu(a.t("Rellenar formulario"), names, n -> edit(fields.get(n)));
        });
  }

  void edit(String[] field) {
    String name = field[0];
    if (field[2].equals("check")) {
      a.menu(
          field[1],
          a.ts(new String[] {"Marcar", "Desmarcar"}),
          n ->
              p.edit(
                  doc -> {
                    PDCheckBox box =
                        (PDCheckBox) doc.getDocumentCatalog().getAcroForm().getField(name);
                    if (n == 0) box.check();
                    else box.unCheck();
                  },
                  p.r.index));
      return;
    }
    if (field[2].equals("multi")) {
      String[] choices = Arrays.copyOfRange(field, 4, field.length);
      boolean[] checked = new boolean[choices.length];
      try {
        org.json.JSONArray selected = new org.json.JSONArray(field[3]);
        for (int i = 0; i < selected.length(); i++)
          for (int n = 0; n < choices.length; n++)
            if (choices[n].equals(selected.getString(i))) checked[n] = true;
      } catch (Exception ignored) {
      }
      new AppDialogs(a)
          .setTitle(field[1])
          .setMultiChoiceItems(choices, checked, (d, n, b) -> checked[n] = b)
          .setPositiveButton(
              a.t("Guardar"),
              (d, n) -> {
                List<String> selected = new ArrayList<>();
                for (int i = 0; i < choices.length; i++) if (checked[i]) selected.add(choices[i]);
                p.edit(
                    doc -> {
                      PDChoice choice =
                          (PDChoice) doc.getDocumentCatalog().getAcroForm().getField(name);
                      choice.setValue(selected);
                      doc.getDocumentCatalog().getAcroForm().setNeedAppearances(false);
                    },
                    p.r.index);
              })
          .setNegativeButton(a.t("Cancelar"), null)
          .show();
      return;
    }
    if (field.length > 4) {
      a.menu(field[1], Arrays.copyOfRange(field, 4, field.length), n -> set(name, field[n + 4]));
      return;
    }
    a.ask(field[1], field[3], value -> set(name, value));
  }

  void set(String name, String value) {
    p.edit(
        doc -> {
          PDAcroForm form = doc.getDocumentCatalog().getAcroForm();
          PDField field = form.getField(name);
          if (field == null || field.isReadOnly())
            throw new java.io.IOException("Form field unavailable");
          field.setValue(value);
          form.setNeedAppearances(false);
        },
        p.r.index);
  }
}
