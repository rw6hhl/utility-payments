package com.rw6hhl.kommunalka;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Locale;

/** Формирование PDF-квитанции на Android (PdfDocument доступен с API 19). */
public final class PdfReceipt {
    private PdfReceipt() {
    }

    public static File generate(Context context, Account account, CalcEngine.Summary summary) throws Exception {
        File dir = new File(context.getFilesDir(), "receipts");
        if (!dir.exists()) dir.mkdirs();
        File file = new File(dir, "receipt-" + account.id + "-" + summary.period + ".pdf");

        PdfDocument document = new PdfDocument();
        PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(595, 842, 1).create();
        PdfDocument.Page page = document.startPage(info);
        Canvas canvas = page.getCanvas();
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.BLACK);

        Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
        Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);

        paint.setTypeface(bold);
        paint.setTextSize(17);
        canvas.drawText("РАСЧЁТНАЯ КВИТАНЦИЯ", 28, 42, paint);
        paint.setTypeface(regular);
        paint.setTextSize(12);
        canvas.drawText("за " + CalcEngine.periodTitle(summary.period), 28, 62, paint);

        float y = 86;
        paint.setTextSize(10.5f);
        if (account.city.length() > 0) {
            canvas.drawText("Город: " + account.city, 28, y, paint);
            y += 15;
        }
        if (account.title.length() > 0) {
            canvas.drawText("Лицевой счёт: " + account.title, 28, y, paint);
            y += 15;
        }
        if (account.fullName.length() > 0) {
            canvas.drawText("Плательщик: " + account.fullName, 28, y, paint);
            y += 15;
        }
        if (account.address.length() > 0) {
            canvas.drawText("Адрес: " + account.address, 28, y, paint);
            y += 15;
        }
        y += 6;

        int[] cols = {28, 150, 258, 310, 362, 420, 485};
        String[] headers = {"Услуга", "Лицевой счёт", "Пред.", "Текущ.", "Расход", "Тариф", "Сумма"};
        paint.setTypeface(bold);
        paint.setTextSize(9.5f);
        for (int i = 0; i < headers.length; i++) canvas.drawText(headers[i], cols[i], y, paint);
        y += 5;
        canvas.drawLine(28, y, 567, y, paint);
        y += 17;

        paint.setTypeface(regular);
        paint.setTextSize(9.5f);
        for (CalcEngine.Row row : summary.rows) {
            canvas.drawText(row.label, cols[0], y, paint);
            canvas.drawText(trim(row.service.accountNumber, 17), cols[1], y, paint);
            if (row.isCharge) {
                String qty = CalcEngine.formatNumber(row.chargeQuantity) + " " + row.service.unit;
                canvas.drawText("—", cols[2], y, paint);
                canvas.drawText("—", cols[3], y, paint);
                canvas.drawText(trim(qty, 9), cols[4], y, paint);
            } else {
                canvas.drawText(row.previous == null ? "—" : CalcEngine.formatNumber(row.previous), cols[2], y, paint);
                canvas.drawText(row.current == null ? "—" : CalcEngine.formatNumber(row.current), cols[3], y, paint);
                canvas.drawText(row.consumption == null ? "—" : CalcEngine.formatNumber(row.consumption), cols[4], y, paint);
            }
            canvas.drawText(CalcEngine.formatMoney(row.service.tariff), cols[5], y, paint);
            canvas.drawText(row.cost == null ? "—" : CalcEngine.formatMoney(row.cost), cols[6], y, paint);
            y += 22;
        }
        canvas.drawLine(28, y - 8, 567, y - 8, paint);
        y += 12;
        paint.setTypeface(bold);
        paint.setTextSize(14);
        canvas.drawText("ИТОГО К ОПЛАТЕ: " + CalcEngine.formatMoney(summary.periodTotal) + " руб.", 28, y, paint);
        y += 22;
        paint.setTypeface(regular);
        paint.setTextSize(11);
        canvas.drawText("Начислено за " + CalcEngine.formatMoney(summary.periodTotal) + " руб.", 28, y, paint);
        y += 17;
        canvas.drawText("Итого за " + summary.year + " год: " + CalcEngine.formatMoney(summary.yearTotal) + " руб.", 28, y, paint);
        y += 26;
        paint.setTextSize(9);
        paint.setColor(Color.DKGRAY);
        canvas.drawText("Документ носит расчётный характер. Официальную квитанцию поставщика смотрите на сайте компании.", 28, y, paint);
        y += 14;
        canvas.drawText("Коммуналка " + GitHubUpdater.currentVersion(context) + " · Автор: Брыков Владимир RW6HHL", 28, y, paint);

        document.finishPage(page);
        FileOutputStream out = new FileOutputStream(file);
        try {
            document.writeTo(out);
        } finally {
            out.close();
            document.close();
        }
        return file;
    }

    private static String trim(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }
}
