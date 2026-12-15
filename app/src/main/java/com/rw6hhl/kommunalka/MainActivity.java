package com.rw6hhl.kommunalka;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Главный экран: крупная таблица показаний, итоги, квитанция и печать. */
public class MainActivity extends Activity {
    private static final int REQ_SETTINGS = 100;

    private DatabaseHelper db;
    private SharedPreferences prefs;
    private Spinner accountSpinner;
    private LinearLayout rowsContainer;
    private TextView periodTitleView;
    private TextView summaryView;
    private Button saveButton;
    private Button receiptButton;
    private Button settingsButton;

    private final List<Account> accounts = new ArrayList<Account>();
    private final Map<String, EditText> currentInputs = new LinkedHashMap<String, EditText>();
    private final Map<String, CalcEngine.Row> rowMap = new LinkedHashMap<String, CalcEngine.Row>();
    private long currentAccountId = -1;
    private boolean ignoreSpinner = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new DatabaseHelper(this);
        db.seedIfEmpty();
        prefs = getSharedPreferences("kommunalka", MODE_PRIVATE);
        buildUi();
        loadAccounts(true);
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.parseColor("#F4F7FA"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 20));
        scroll.addView(root);

        root.addView(Ui.text(this, "Коммуналка", 31, true, Color.parseColor("#17365D")));
        root.addView(Ui.text(this, "Показания счётчиков, расчёт и квитанция", 18, false, Color.parseColor("#4D5D6C")));
        root.addView(Ui.spacer(this, 10));

        root.addView(Ui.text(this, "Лицевой счёт (квартира):", 21, true, Color.parseColor("#17202A")));
        accountSpinner = new Spinner(this);
        accountSpinner.setBackground(Ui.roundedStroke(this, Color.WHITE, 10, 2, Color.parseColor("#1F5A96")));
        accountSpinner.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        accountSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (ignoreSpinner) return;
                if (position >= 0 && position < accounts.size()) {
                    Account selected = accounts.get(position);
                    if (selected.id != currentAccountId) {
                        currentAccountId = selected.id;
                        prefs.edit().putLong("last_account", currentAccountId).apply();
                        refreshTable();
                    }
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        root.addView(accountSpinner);
        root.addView(Ui.spacer(this, 10));

        periodTitleView = Ui.text(this, "Показания за месяц", 24, true, Color.parseColor("#17365D"));
        root.addView(periodTitleView);
        root.addView(Ui.spacer(this, 8));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setBackground(Ui.rounded(this, Color.parseColor("#17365D"), 10));
        header.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        TextView headLeft = Ui.text(this, "Компания, лицевой счёт,\nпредыдущее показание", 18, true, Color.WHITE);
        headLeft.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(headLeft);
        TextView headRight = Ui.text(this, "Текущее\nпоказание", 18, true, Color.WHITE);
        headRight.setGravity(Gravity.CENTER);
        header.addView(headRight, new LinearLayout.LayoutParams(Ui.dp(this, 136), LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(header);
        root.addView(Ui.spacer(this, 8));

        rowsContainer = new LinearLayout(this);
        rowsContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(rowsContainer, Ui.lpMatchWrap());

        root.addView(Ui.spacer(this, 4));
        summaryView = Ui.text(this, "", 21, false, Color.parseColor("#17202A"));
        summaryView.setBackground(Ui.roundedStroke(this, Color.WHITE, 12, 1, Color.parseColor("#9DB3C8")));
        summaryView.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        root.addView(summaryView, Ui.lpMatchWrap());
        root.addView(Ui.spacer(this, 12));

        saveButton = Ui.button(this, "Сохранить и рассчитать", Color.parseColor("#1C7C3C"), Color.parseColor("#145B2B"));
        saveButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (persistInputs(true)) {
                    refreshTable();
                    Toast.makeText(MainActivity.this, "Показания сохранены. Итоги пересчитаны.", Toast.LENGTH_LONG).show();
                }
            }
        });
        root.addView(saveButton, withBottom(Ui.lpMatchWrap(), 10));

        receiptButton = Ui.button(this, "Квитанция и печать", Color.parseColor("#1F5A96"), Color.parseColor("#163F6A"));
        receiptButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                createAndShowReceipt();
            }
        });
        root.addView(receiptButton, withBottom(Ui.lpMatchWrap(), 10));

        settingsButton = Ui.button(this, "Счета и пароли", Color.parseColor("#4D5D6C"), Color.parseColor("#343F4A"));
        settingsButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (persistInputs(true)) {
                    startActivityForResult(new Intent(MainActivity.this, SettingsActivity.class), REQ_SETTINGS);
                }
            }
        });
        root.addView(settingsButton, Ui.lpMatchWrap());

        setContentView(scroll);
    }

    private LinearLayout.LayoutParams withBottom(LinearLayout.LayoutParams lp, int bottomDp) {
        lp.setMargins(0, 0, 0, Ui.dp(this, bottomDp));
        return lp;
    }

    private void loadAccounts(boolean restoreSelection) {
        long keepId = restoreSelection ? prefs.getLong("last_account", currentAccountId) : currentAccountId;
        accounts.clear();
        accounts.addAll(db.getAccounts());
        if (accounts.isEmpty()) {
            db.seedIfEmpty();
            accounts.addAll(db.getAccounts());
        }
        List<String> labels = new ArrayList<String>();
        for (Account a : accounts) labels.add(a.title + " — " + a.fullName);
        accountSpinner.setAdapter(Ui.spinnerAdapter(this, labels));
        int pos = 0;
        for (int i = 0; i < accounts.size(); i++) {
            if (accounts.get(i).id == keepId) {
                pos = i;
                break;
            }
        }
        ignoreSpinner = true;
        accountSpinner.setSelection(pos, false);
        currentAccountId = accounts.get(pos).id;
        prefs.edit().putLong("last_account", currentAccountId).apply();
        ignoreSpinner = false;
        refreshTable();
    }

    private void refreshTable() {
        Account account = db.getAccount(currentAccountId);
        if (account == null) return;
        final String period = CalcEngine.periodNow();
        periodTitleView.setText("Показания за " + CalcEngine.periodTitle(period));
        CalcEngine.Summary summary = CalcEngine.calculate(db, currentAccountId, period);

        rowsContainer.removeAllViews();
        currentInputs.clear();
        rowMap.clear();

        for (final CalcEngine.Row row : summary.rows) {
            rowMap.put(row.service.key, row);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Ui.roundedStroke(this, Color.WHITE, 12, 1, Color.parseColor("#9DB3C8")));
            card.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));

            card.addView(Ui.text(this, row.service.company, 23, true, Color.parseColor("#17365D")));
            String accLine = "Лицевой счёт: " + row.service.accountNumber
                    + "   •   Тариф: " + CalcEngine.formatMoney(row.service.tariff) + " ₽/" + row.service.unit;
            card.addView(Ui.text(this, accLine, 19, false, Color.parseColor("#4D5D6C")));
            card.addView(Ui.spacer(this, 6));

            if (!row.isCharge) {
                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                line.setGravity(Gravity.CENTER_VERTICAL);

                LinearLayout left = new LinearLayout(this);
                left.setOrientation(LinearLayout.VERTICAL);
                left.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                String prevText = row.previous == null ? "—" : CalcEngine.formatNumber(row.previous);
                left.addView(Ui.text(this, "Предыдущее: " + prevText + " " + row.service.unit, 23, true, Color.parseColor("#17202A")));
                String curText = row.current == null ? "Текущее: введите показание" : "Сохранено: " + CalcEngine.formatNumber(row.current);
                left.addView(Ui.text(this, curText, 19, false,
                        row.current == null ? Color.parseColor("#A15C00") : Color.parseColor("#1C7C3C")));
                line.addView(left);

                EditText input = Ui.edit(this, row.current == null ? "" : CalcEngine.formatNumber(row.current), 29, Ui.numberInput());
                input.setGravity(Gravity.CENTER);
                input.setHint("—");
                input.setContentDescription("Текущее показание " + row.label);
                LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(Ui.dp(this, 136), Ui.dp(this, 66));
                inputLp.leftMargin = Ui.dp(this, 8);
                line.addView(input, inputLp);
                currentInputs.put(row.service.key, input);
                card.addView(line);

                if (row.consumption != null && row.cost != null) {
                    String calc = "Расход: " + CalcEngine.formatNumber(row.consumption) + " " + row.service.unit
                            + " × " + CalcEngine.formatMoney(row.service.tariff) + " ₽ = "
                            + CalcEngine.formatMoney(row.cost) + " ₽";
                    card.addView(Ui.spacer(this, 4));
                    card.addView(Ui.text(this, calc, 19, false, Color.parseColor("#17202A")));
                }
                if (row.service.tariff <= 0) {
                    card.addView(Ui.spacer(this, 4));
                    card.addView(Ui.text(this, "Укажите тариф в разделе «Счета и пароли»", 18, false, Color.parseColor("#A15C00")));
                }
            } else {
                String qty = CalcEngine.formatNumber(row.chargeQuantity) + " " + row.service.unit;
                String amount = CalcEngine.formatMoney(row.cost == null ? 0 : row.cost);
                card.addView(Ui.text(this, "Без счётчика: " + qty + " × "
                        + CalcEngine.formatMoney(row.service.tariff) + " ₽ = " + amount + " ₽", 21, true, Color.parseColor("#17202A")));
                card.addView(Ui.spacer(this, 4));
                card.addView(Ui.text(this, "Начисление ТКО за месяц", 18, false, Color.parseColor("#4D5D6C")));
            }

            LinearLayout.LayoutParams cardLp = Ui.lpMatchWrap();
            cardLp.setMargins(0, 0, 0, Ui.dp(this, 10));
            rowsContainer.addView(card, cardLp);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("ИТОГО за ").append(CalcEngine.periodTitle(period)).append(": ")
                .append(CalcEngine.formatMoney(summary.periodTotal)).append(" ₽\n");
        for (CalcEngine.Row row : summary.rows) {
            if (row.cost != null) {
                sb.append("• ").append(row.label).append(": ").append(CalcEngine.formatMoney(row.cost)).append(" ₽\n");
            } else if (!row.isCharge) {
                sb.append("• ").append(row.label).append(": нет текущего показания\n");
            }
        }
        sb.append("\nЗа ").append(summary.year).append(" год: ").append(CalcEngine.formatMoney(summary.yearTotal)).append(" ₽");
        summaryView.setText(sb.toString());
    }

    private void saveChargeRows(String period) {
        String today = CalcEngine.today();
        for (CalcEngine.Row row : rowMap.values()) {
            if (row.isCharge) {
                double amount = row.cost == null ? 0.0 : row.cost;
                db.saveReading(currentAccountId, row.service.key, period, today, amount, "charge");
            }
        }
    }

    private boolean persistInputs(boolean showErrors) {
        if (currentAccountId < 0) return true;
        String period = CalcEngine.periodNow();
        String today = CalcEngine.today();
        List<String> errors = new ArrayList<String>();
        Map<String, Double> pending = new LinkedHashMap<String, Double>();

        for (Map.Entry<String, EditText> entry : currentInputs.entrySet()) {
            String key = entry.getKey();
            CalcEngine.Row row = rowMap.get(key);
            if (row == null) continue;
            String raw = entry.getValue().getText().toString().trim().replace(" ", "");
            if (raw.length() == 0) {
                if (row.current != null) pending.put(key, row.current);
                continue;
            }
            try {
                double value = Double.parseDouble(raw.replace(",", "."));
                if (value < 0) throw new NumberFormatException();
                if (row.previous != null && value <= row.previous) {
                    errors.add(row.label + ": текущее показание " + CalcEngine.formatNumber(value)
                            + " должно быть больше предыдущего " + CalcEngine.formatNumber(row.previous));
                } else {
                    pending.put(key, value);
                }
            } catch (NumberFormatException e) {
                errors.add(row.label + ": введите целое число без букв");
            }
        }

        if (!errors.isEmpty()) {
            if (showErrors) {
                StringBuilder message = new StringBuilder();
                for (String error : errors) message.append("• ").append(error).append("\n");
                showBigDialog("Проверьте показания", message.toString().trim());
            }
            return false;
        }

        for (Map.Entry<String, Double> entry : pending.entrySet()) {
            db.saveReading(currentAccountId, entry.getKey(), period, today, entry.getValue(), "meter");
        }
        saveChargeRows(period);
        return true;
    }

    private void createAndShowReceipt() {
        if (!persistInputs(true)) return;
        Account account = db.getAccount(currentAccountId);
        if (account == null) return;
        String period = CalcEngine.periodNow();
        CalcEngine.Summary summary = CalcEngine.calculate(db, currentAccountId, period);
        try {
            File pdf = PdfReceipt.generate(this, account, summary);
            showReceiptDialog(pdf, period);
        } catch (Exception e) {
            showBigDialog("Ошибка квитанции", "Не удалось сформировать PDF: " + e.getMessage());
        }
    }

    private Uri receiptUri(File pdf) {
        return Uri.parse("content://" + getPackageName() + ".files/receipt/" + pdf.getName());
    }

    private void showReceiptDialog(final File pdf, String period) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Квитанция за " + CalcEngine.periodTitle(period));
        builder.setMessage("PDF-квитанция сформирована.\n\nНажмите «Печать» и выберите сетевой принтер в системе Android.\n\nФайл: " + pdf.getName());
        builder.setPositiveButton("Печать", new android.content.DialogInterface.OnClickListener() {
            @Override
            public void onClick(android.content.DialogInterface dialog, int which) {
                printPdf(pdf);
            }
        });
        builder.setNeutralButton("Открыть PDF", new android.content.DialogInterface.OnClickListener() {
            @Override
            public void onClick(android.content.DialogInterface dialog, int which) {
                openPdf(pdf);
            }
        });
        builder.setNegativeButton("Отправить", new android.content.DialogInterface.OnClickListener() {
            @Override
            public void onClick(android.content.DialogInterface dialog, int which) {
                sharePdf(pdf);
            }
        });
        final AlertDialog dialog = builder.create();
        dialog.show();
        makeDialogBig(dialog);
    }

    private void showBigDialog(String title, String message) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(title);
        builder.setMessage(message);
        builder.setPositiveButton("Понятно", null);
        final AlertDialog dialog = builder.create();
        dialog.show();
        makeDialogBig(dialog);
    }

    private void makeDialogBig(AlertDialog dialog) {
        try {
            TextView message = (TextView) dialog.findViewById(android.R.id.message);
            if (message != null) message.setTextSize(20);
            TextView title = (TextView) dialog.findViewById(getResources().getIdentifier("alertTitle", "id", "android"));
            if (title != null) title.setTextSize(22);
            if (dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null) dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextSize(20);
            if (dialog.getButton(AlertDialog.BUTTON_NEUTRAL) != null) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setTextSize(20);
            if (dialog.getButton(AlertDialog.BUTTON_NEGATIVE) != null) dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextSize(20);
        } catch (Exception ignored) {
        }
    }

    private void printPdf(File pdf) {
        PrintManager printManager = (PrintManager) getSystemService(Context.PRINT_SERVICE);
        if (printManager == null) {
            showBigDialog("Печать", "Системная печать недоступна на этом устройстве. Откройте PDF и отправьте на принтер через другое приложение.");
            return;
        }
        try {
            PrintDocumentAdapter adapter = new FilePrintAdapter(pdf);
            String jobName = "Квитанция " + CalcEngine.periodTitle(CalcEngine.periodNow());
            printManager.print(jobName, adapter, new PrintAttributes.Builder()
                    .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                    .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                    .build());
        } catch (Exception e) {
            showBigDialog("Печать", "Не удалось открыть окно печати: " + e.getMessage());
        }
    }

    private void openPdf(File pdf) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(receiptUri(pdf), "application/pdf");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NO_HISTORY);
        try {
            startActivity(intent);
        } catch (Exception e) {
            showBigDialog("Просмотр PDF", "На устройстве нет приложения для просмотра PDF. Нажмите «Отправить» и выберите приложение.");
        }
    }

    private void sharePdf(File pdf) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("application/pdf");
        intent.putExtra(Intent.EXTRA_STREAM, receiptUri(pdf));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(intent, "Отправить квитанцию"));
        } catch (Exception e) {
            showBigDialog("Отправка", "Не удалось открыть список приложений: " + e.getMessage());
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SETTINGS) {
            loadAccounts(true);
        }
    }

    private static class FilePrintAdapter extends PrintDocumentAdapter {
        private final File file;

        FilePrintAdapter(File file) {
            this.file = file;
        }

        @Override
        public void onLayout(PrintAttributes oldAttributes, PrintAttributes newAttributes,
                             android.os.CancellationSignal cancellationSignal,
                             LayoutResultCallback callback, Bundle extras) {
            if (cancellationSignal != null && cancellationSignal.isCanceled()) {
                callback.onLayoutCancelled();
                return;
            }
            PrintDocumentInfo info = new PrintDocumentInfo.Builder(file.getName())
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build();
            callback.onLayoutFinished(info, true);
        }

        @Override
        public void onWrite(PageRange[] pages, ParcelFileDescriptor destination,
                            android.os.CancellationSignal cancellationSignal,
                            WriteResultCallback callback) {
            FileInputStream in = null;
            FileOutputStream out = null;
            try {
                in = new FileInputStream(file);
                out = new FileOutputStream(destination.getFileDescriptor());
                byte[] buffer = new byte[8192];
                int len;
                while ((len = in.read(buffer)) > 0) {
                    out.write(buffer, 0, len);
                }
                out.flush();
                callback.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
            } catch (Exception e) {
                callback.onWriteFailed(e.getMessage() == null ? "Ошибка записи PDF" : e.getMessage());
            } finally {
                try { if (in != null) in.close(); } catch (Exception ignored) { }
                try { if (out != null) out.close(); } catch (Exception ignored) { }
            }
        }
    }
}
