package com.rw6hhl.kommunalka;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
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
    private static final int REQ_STORAGE_FIRST = 201;
    private static final int REQ_STORAGE_UPDATE = 202;
    private static final int REQ_WEB_SUBMIT = 203;
    private static final int REQ_STORAGE_INSTALL = 204;

    private DatabaseHelper db;
    private SharedPreferences prefs;
    private Spinner accountSpinner;
    private LinearLayout rowsContainer;
    private TextView periodTitleView;
    private Spinner periodMonthSpinner;
    private Spinner periodYearSpinner;
    private boolean ignorePeriodSpinner = false;
    private String currentPeriod = CalcEngine.periodNow();
    private static final int MIN_YEAR = 2000;
    private static final int MAX_YEAR = 3000;
    private static final String[] MONTH_NAMES = {
            "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
            "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
    };
    private TextView summaryView;
    private Button saveButton;
    private Button receiptButton;
    private Button sendReadingsButton;
    private Button settingsButton;
    private Button checkUpdateButton;
    private TextView updateStatusView;
    private boolean updateBusy = false;
    private File pendingInstallApk;
    private File pendingConflictApk;
    private File pendingPublicApk;
    private final List<PendingSubmit> submitQueue = new ArrayList<PendingSubmit>();
    private final List<String> submitResults = new ArrayList<String>();
    private boolean submitRunning = false;
    private String activeWebLabel = "";

    private final List<Account> accounts = new ArrayList<Account>();
    private final Map<String, EditText> currentInputs = new LinkedHashMap<String, EditText>();
    private final Map<String, CalcEngine.Row> rowMap = new LinkedHashMap<String, CalcEngine.Row>();
    private long currentAccountId = -1;
    private boolean ignoreSpinner = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new DatabaseHelper(this);
        prefs = getSharedPreferences("kommunalka", MODE_PRIVATE);
        boolean restored = BackupHelper.restoreLegacySqliteIfEmpty(this, db);
        if (!restored) restored = BackupHelper.restoreIfEmpty(this, db);
        if (!restored) db.ensureDefaultAccount();
        db.ensureServicesForAllAccounts();
        buildUi();
        loadAccounts(true);
        if (!prefs.getBoolean("first_run_done", false)) {
            prefs.edit().putBoolean("first_run_done", true).apply();
            if (!restored) {
                if (BackupHelper.needsStoragePermission(this) && Build.VERSION.SDK_INT >= 23) {
                    requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE,
                            android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE_FIRST);
                } else {
                    startActivityForResult(new Intent(MainActivity.this, SettingsActivity.class), REQ_SETTINGS);
                }
            }
        }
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
        root.addView(Ui.text(this, "Версия " + GitHubUpdater.currentVersion(this) + " · Автор: Брыков Владимир RW6HHL", 18, true, Color.parseColor("#17365D")));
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

        root.addView(Ui.text(this, "Месяц и год показаний (2000–3000):", 21, true, Color.parseColor("#17202A")));
        LinearLayout periodRow = new LinearLayout(this);
        periodRow.setOrientation(LinearLayout.HORIZONTAL);
        periodMonthSpinner = new Spinner(this);
        periodMonthSpinner.setBackground(Ui.roundedStroke(this, Color.WHITE, 10, 2, Color.parseColor("#1F5A96")));
        periodYearSpinner = new Spinner(this);
        periodYearSpinner.setBackground(Ui.roundedStroke(this, Color.WHITE, 10, 2, Color.parseColor("#1F5A96")));
        LinearLayout.LayoutParams monthLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f);
        monthLp.rightMargin = Ui.dp(this, 6);
        periodRow.addView(periodMonthSpinner, monthLp);
        periodRow.addView(periodYearSpinner, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(periodRow);
        root.addView(Ui.spacer(this, 10));
        initPeriodSpinners();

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

        sendReadingsButton = Ui.button(this, "Отправить показания поставщику", Color.parseColor("#1C7C3C"), Color.parseColor("#145B2B"));
        sendReadingsButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                submitReadingsToSuppliers();
            }
        });
        root.addView(sendReadingsButton, withBottom(Ui.lpMatchWrap(), 10));

        settingsButton = Ui.button(this, "Настройки", Color.parseColor("#4D5D6C"), Color.parseColor("#343F4A"));
        settingsButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (persistInputs(true)) {
                    startActivityForResult(new Intent(MainActivity.this, SettingsActivity.class), REQ_SETTINGS);
                }
            }
        });
        root.addView(settingsButton, withBottom(Ui.lpMatchWrap(), 12));

        LinearLayout updateCard = new LinearLayout(this);
        updateCard.setOrientation(LinearLayout.VERTICAL);
        updateCard.setBackground(Ui.roundedStroke(this, Color.WHITE, 12, 1, Color.parseColor("#9DB3C8")));
        updateCard.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        updateCard.addView(Ui.text(this, "Обновление программы", 23, true, Color.parseColor("#17365D")));
        updateStatusView = Ui.text(this, "Установлена версия " + GitHubUpdater.currentVersion(this), 19, false, Color.parseColor("#4D5D6C"));
        updateStatusView.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        updateCard.addView(updateStatusView);
        checkUpdateButton = Ui.button(this, "Проверить обновление", Color.parseColor("#1F5A96"), Color.parseColor("#163F6A"));
        checkUpdateButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkForUpdates();
            }
        });
        updateCard.addView(checkUpdateButton);
        updateCard.addView(Ui.spacer(this, 4));
        updateCard.addView(Ui.text(this, "Обновления скачиваются из папки apk репозитория GitHub: файлы вида " + GitHubUpdater.currentVersion(this) + ".apk.", 17, false, Color.parseColor("#4D5D6C")));
        root.addView(updateCard, Ui.lpMatchWrap());

        setContentView(scroll);
    }

    private LinearLayout.LayoutParams withBottom(LinearLayout.LayoutParams lp, int bottomDp) {
        lp.setMargins(0, 0, 0, Ui.dp(this, bottomDp));
        return lp;
    }

    private void initPeriodSpinners() {
        String now = CalcEngine.periodNow();
        int nowYear = 2026;
        int nowMonth = 12;
        try {
            String[] parts = now.split("-");
            nowYear = Integer.parseInt(parts[0]);
            nowMonth = Integer.parseInt(parts[1]);
        } catch (Exception ignored) {
        }
        currentPeriod = now;
        List<String> years = new ArrayList<String>();
        for (int y = MAX_YEAR; y >= MIN_YEAR; y--) years.add(String.valueOf(y));

        final AdapterView.OnItemSelectedListener listener = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (ignorePeriodSpinner) return;
                if (parent == periodYearSpinner) {
                    int year = selectedYear();
                    int month = Math.max(1, periodMonthSpinner.getSelectedItemPosition() + 1);
                    updateMonthOptions(year, month);
                }
                onPeriodChanged();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        };

        ignorePeriodSpinner = true;
        periodYearSpinner.setAdapter(Ui.spinnerAdapter(this, years));
        int yearPos = MAX_YEAR - nowYear;
        if (yearPos < 0) yearPos = 0;
        if (yearPos >= years.size()) yearPos = years.size() - 1;
        periodYearSpinner.setSelection(yearPos, false);
        periodMonthSpinner.setAdapter(Ui.spinnerAdapter(this, buildMonthList(nowYear, 12)));
        periodMonthSpinner.setSelection(nowMonth - 1, false);
        periodYearSpinner.setOnItemSelectedListener(listener);
        periodMonthSpinner.setOnItemSelectedListener(listener);
        ignorePeriodSpinner = false;
    }

    private List<String> buildMonthList(int year, int currentMonth) {
        List<String> months = new ArrayList<String>();
        for (int i = 0; i < 12; i++) months.add(MONTH_NAMES[i]);
        return months;
    }

    private void updateMonthOptions(int year, int desiredMonth) {
        List<String> months = buildMonthList(year, desiredMonth);
        boolean oldIgnore = ignorePeriodSpinner;
        ignorePeriodSpinner = true;
        periodMonthSpinner.setAdapter(Ui.spinnerAdapter(this, months));
        int pos = Math.min(Math.max(desiredMonth - 1, 0), months.size() - 1);
        periodMonthSpinner.setSelection(pos, false);
        ignorePeriodSpinner = oldIgnore;
    }

    private int selectedYear() {
        Object item = periodYearSpinner.getSelectedItem();
        try {
            return Integer.parseInt(String.valueOf(item));
        } catch (Exception e) {
            return 2026;
        }
    }

    private int selectedMonth() {
        int pos = periodMonthSpinner.getSelectedItemPosition();
        return pos >= 0 ? pos + 1 : 1;
    }

    private void setPeriodSelection(String period) {
        try {
            String[] parts = period.split("-");
            int year = Integer.parseInt(parts[0]);
            int month = Integer.parseInt(parts[1]);
            boolean oldIgnore = ignorePeriodSpinner;
            ignorePeriodSpinner = true;
            android.widget.ArrayAdapter<?> adapter = (android.widget.ArrayAdapter<?>) periodYearSpinner.getAdapter();
            int yearPos = 0;
            for (int i = 0; i < adapter.getCount(); i++) {
                if (String.valueOf(adapter.getItem(i)).equals(String.valueOf(year))) {
                    yearPos = i;
                    break;
                }
            }
            periodYearSpinner.setSelection(yearPos, false);
            updateMonthOptions(year, month);
            periodMonthSpinner.setSelection(Math.min(Math.max(month - 1, 0), periodMonthSpinner.getCount() - 1), false);
            ignorePeriodSpinner = oldIgnore;
        } catch (Exception ignored) {
        }
    }

    private void onPeriodChanged() {
        String newPeriod = String.format(Locale.US, "%04d-%02d", selectedYear(), selectedMonth());
        if (newPeriod.equals(currentPeriod)) return;
        if (!persistInputs(true)) {
            setPeriodSelection(currentPeriod);
            return;
        }
        currentPeriod = newPeriod;
        prefs.edit().putString("selected_period", currentPeriod).apply();
        refreshTable();
    }

    private void loadAccounts(boolean restoreSelection) {
        long keepId = restoreSelection ? prefs.getLong("last_account", currentAccountId) : currentAccountId;
        accounts.clear();
        accounts.addAll(db.getAccounts());
        if (accounts.isEmpty()) {
            db.ensureDefaultAccount();
            accounts.addAll(db.getAccounts());
        }
        List<String> labels = new ArrayList<String>();
        for (Account a : accounts) {
            labels.add(a.fullName.length() > 0 ? a.title + " — " + a.fullName : a.title);
        }
        ignoreSpinner = true;
        accountSpinner.setAdapter(Ui.spinnerAdapter(this, labels));
        int pos = 0;
        for (int i = 0; i < accounts.size(); i++) {
            if (accounts.get(i).id == keepId) {
                pos = i;
                break;
            }
        }
        accountSpinner.setSelection(pos, false);
        currentAccountId = accounts.get(pos).id;
        prefs.edit().putLong("last_account", currentAccountId).apply();
        ignoreSpinner = false;
        refreshTable();
    }

    private void refreshTable() {
        Account account = db.getAccount(currentAccountId);
        if (account == null) return;
        final String period = currentPeriod;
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

            String companyName = row.service.company.length() > 0 ? row.service.company : row.label;
            if (DatabaseHelper.isWaterKey(row.service.key)) {
                companyName = row.label;
            }
            card.addView(Ui.text(this, companyName, 23, true, Color.parseColor("#17365D")));
            if (DatabaseHelper.isWaterKey(row.service.key)
                    && !row.label.equals(CalcEngine.serviceLabel(row.service.key))) {
                card.addView(Ui.text(this, CalcEngine.serviceLabel(row.service.key), 18, false, Color.parseColor("#4D5D6C")));
            }
            String accNumber = row.service.accountNumber.length() > 0 ? row.service.accountNumber : "не указан";
            String accLine = "Лицевой счёт: " + accNumber
                    + "   •   Тариф: " + CalcEngine.formatMoney(row.service.tariff) + CalcEngine.NBSP + "₽/" + row.service.unit;
            card.addView(Ui.text(this, accLine, 19, false, Color.parseColor("#4D5D6C")));
            if (row.service.dispatcherPhone.length() > 0) {
                card.addView(Ui.text(this, "Диспетчер службы: " + row.service.dispatcherPhone, 19, true, Color.parseColor("#17365D")));
            }
            if (row.service.aggregatorPhone.length() > 0) {
                card.addView(Ui.text(this, "Агрегатор: " + row.service.aggregatorPhone, 19, true, Color.parseColor("#17365D")));
            }
            card.addView(Ui.spacer(this, 6));

            if (!row.isCharge) {
                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                line.setGravity(Gravity.CENTER_VERTICAL);

                LinearLayout left = new LinearLayout(this);
                left.setOrientation(LinearLayout.VERTICAL);
                left.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                String prevText = row.previous == null ? "—" : CalcEngine.formatNumber(row.previous);
                left.addView(Ui.text(this, "Предыдущее: " + prevText + " " + row.service.unit, 18, true, Color.parseColor("#17202A")));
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
                            + " × " + CalcEngine.formatMoney(row.service.tariff) + CalcEngine.NBSP + "₽ = "
                            + CalcEngine.formatMoney(row.cost) + CalcEngine.NBSP + "₽";
                    card.addView(Ui.spacer(this, 4));
                    card.addView(Ui.text(this, calc, 19, false, Color.parseColor("#17202A")));
                }
                if (row.service.tariff <= 0) {
                    card.addView(Ui.spacer(this, 4));
                    card.addView(Ui.text(this, "Укажите тариф в разделе «Настройки»", 18, false, Color.parseColor("#A15C00")));
                }
            } else {
                String qty = CalcEngine.formatNumber(row.chargeQuantity) + " " + row.service.unit;
                String amount = CalcEngine.formatMoney(row.cost == null ? 0 : row.cost);
                card.addView(Ui.text(this, "Без счётчика: " + qty + " × "
                        + CalcEngine.formatMoney(row.service.tariff) + CalcEngine.NBSP + "₽ = "
                        + amount + CalcEngine.NBSP + "₽", 21, true, Color.parseColor("#17202A")));
                card.addView(Ui.spacer(this, 4));
                card.addView(Ui.text(this, "Начисление ТКО за месяц", 18, false, Color.parseColor("#4D5D6C")));
            }

            LinearLayout.LayoutParams cardLp = Ui.lpMatchWrap();
            cardLp.setMargins(0, 0, 0, Ui.dp(this, 10));
            rowsContainer.addView(card, cardLp);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("ИТОГО за ").append(CalcEngine.periodTitle(period)).append(": ")
                .append(CalcEngine.formatMoney(summary.periodTotal)).append(CalcEngine.NBSP).append("₽\n");
        for (CalcEngine.Row row : summary.rows) {
            if (row.cost != null) {
                String money = CalcEngine.formatMoney(row.cost) + CalcEngine.NBSP + "₽";
                sb.append("• ").append(row.label).append(": ").append(money).append("\n");
            } else if (!row.isCharge) {
                sb.append("• ").append(row.label).append(": нет текущего показания\n");
            }
        }
        sb.append("\nЗа ").append(summary.year).append(" год: ").append(CalcEngine.formatMoney(summary.yearTotal)).append(CalcEngine.NBSP).append("₽");
        summaryView.setText(sb.toString());
    }

    private void saveChargeRows(String period, String readingDate) {
        for (CalcEngine.Row row : rowMap.values()) {
            if (row.isCharge) {
                double amount = row.cost == null ? 0.0 : row.cost;
                db.saveReading(currentAccountId, row.service.key, period, readingDate, amount, "charge");
            }
        }
    }

    private boolean persistInputs(boolean showErrors) {
        if (currentAccountId < 0) return true;
        String period = currentPeriod;
        String today = period.equals(CalcEngine.periodNow()) ? CalcEngine.today() : period + "-01";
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
        saveChargeRows(period, today);
        return true;
    }

    private void createAndShowReceipt() {
        if (!persistInputs(true)) return;
        Account account = db.getAccount(currentAccountId);
        if (account == null) return;
        String period = currentPeriod;
        CalcEngine.Summary summary = CalcEngine.calculate(db, currentAccountId, period);
        try {
            File pdf = PdfReceipt.generate(this, account, summary);
            showReceiptDialog(pdf, period);
        } catch (Exception e) {
            showBigDialog("Ошибка квитанции", "Не удалось сформировать PDF: " + e.getMessage());
        }
    }

    private static class PendingSubmit {
        Service service;
        double current;
        String label;
    }

    private void submitReadingsToSuppliers() {
        if (submitRunning) return;
        if (!currentPeriod.equals(CalcEngine.periodNow())) {
            showBigDialog("Отправка показаний", "Отправка на сайты поставщиков доступна только за текущий месяц ("
                    + CalcEngine.periodTitle(CalcEngine.periodNow()) + "). Выберите текущий месяц вверху экрана.");
            return;
        }
        if (!persistInputs(true)) return;
        Account account = db.getAccount(currentAccountId);
        if (account == null) return;
        String period = currentPeriod;
        CalcEngine.Summary summary = CalcEngine.calculate(db, currentAccountId, period);

        submitQueue.clear();
        submitResults.clear();
        for (CalcEngine.Row row : summary.rows) {
            if (row.isCharge || row.current == null) continue;
            PendingSubmit task = new PendingSubmit();
            task.service = row.service;
            task.current = row.current;
            task.label = row.service.company.length() > 0 ? row.service.company : row.label;
            submitQueue.add(task);
        }
        if (submitQueue.isEmpty()) {
            showBigDialog("Отправка показаний", "Сначала введите текущие показания счётчиков, затем нажмите «Отправить показания поставщику» ещё раз.");
            return;
        }
        submitRunning = true;
        sendReadingsButton.setEnabled(false);
        sendReadingsButton.setText("Отправка показаний…");
        processNextSubmit();
    }

    private void processNextSubmit() {
        if (submitQueue.isEmpty()) {
            submitRunning = false;
            sendReadingsButton.setEnabled(true);
            sendReadingsButton.setText("Отправить показания поставщику");
            showSubmitResults();
            return;
        }
        final PendingSubmit task = submitQueue.remove(0);
        String key = task.service.key;
        if ("tko".equals(key)) {
            submitResults.add(task.label + ": передача показаний не требуется");
            processNextSubmit();
            return;
        }
        if (!"electricity".equals(key) && !"water".equals(key) && !"gas".equals(key)) {
            submitResults.add(task.label + ": отправка на сайт не настроена");
            processNextSubmit();
            return;
        }
        final String login = task.service.login.trim().length() > 0 ? task.service.login.trim() : task.service.accountNumber.trim();
        final String password = CryptoHelper.decrypt(this, task.service.passwordEnc);
        if (login.length() == 0) {
            submitResults.add(task.label + ": не указан лицевой счёт или логин в «Настройках»");
            processNextSubmit();
            return;
        }
        if (password.length() == 0) {
            submitResults.add(task.label + ": не указан пароль в «Настройках»");
            processNextSubmit();
            return;
        }
        if ("electricity".equals(key)) {
            final Service service = task.service;
            final double value = task.current;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final SupplierSubmitter.Result result = SupplierSubmitter.submitElectricity(service, login, password, value);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            submitResults.add(task.label + ": " + result.message);
                            processNextSubmit();
                        }
                    });
                }
            }).start();
            return;
        }
        activeWebLabel = task.label;
        Intent intent = new Intent(this, WebSubmitActivity.class);
        intent.putExtra(WebSubmitActivity.EXTRA_KEY, key);
        intent.putExtra(WebSubmitActivity.EXTRA_LOGIN, login);
        intent.putExtra(WebSubmitActivity.EXTRA_PASSWORD, password);
        intent.putExtra(WebSubmitActivity.EXTRA_VALUE, String.valueOf(Math.round(task.current)));
        intent.putExtra(WebSubmitActivity.EXTRA_COMPANY, task.label);
        startActivityForResult(intent, REQ_WEB_SUBMIT);
    }

    private void showSubmitResults() {
        StringBuilder sb = new StringBuilder();
        for (String line : submitResults) sb.append("• ").append(line).append("\n");
        showBigDialog("Отправка показаний поставщику", sb.toString().trim());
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
            String jobName = "Квитанция " + CalcEngine.periodTitle(currentPeriod);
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

    private void checkForUpdates() {
        if (updateBusy) return;
        updateBusy = true;
        if (checkUpdateButton != null) {
            checkUpdateButton.setEnabled(false);
            checkUpdateButton.setText("Проверяю обновление…");
        }
        updateStatusView.setText("Связь с GitHub…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final GitHubUpdater.Result result = GitHubUpdater.findLatest();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        updateBusy = false;
                        checkUpdateButton.setEnabled(true);
                        checkUpdateButton.setText("Проверить обновление");
                        if (!result.ok) {
                            updateStatusView.setText("Ошибка проверки обновления");
                            showBigDialog("Обновление", result.message);
                            return;
                        }
                        String current = GitHubUpdater.currentVersion(MainActivity.this);
                        if (GitHubUpdater.compareVersions(result.version, current) <= 0) {
                            updateStatusView.setText("Установлена последняя версия " + current);
                            showBigDialog("Обновление", "У вас уже установлена последняя версия " + current + ".");
                            return;
                        }
                        updateStatusView.setText("Доступна версия " + result.version);
                        AlertDialog.Builder builder = new AlertDialog.Builder(MainActivity.this);
                        builder.setTitle("Доступно обновление " + result.version);
                        builder.setMessage("Текущая версия: " + current + "\nНовая версия: " + result.version
                                + "\n\nСкачать и установить обновление?");
                        builder.setPositiveButton("Скачать", new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface dialog, int which) {
                                startUpdateDownload(result);
                            }
                        });
                        builder.setNegativeButton("Позже", null);
                        AlertDialog dialog = builder.create();
                        dialog.show();
                        makeDialogBig(dialog);
                    }
                });
            }
        }).start();
    }

    private void startUpdateDownload(final GitHubUpdater.Result result) {
        if (updateBusy) return;
        updateBusy = true;
        checkUpdateButton.setEnabled(false);
        checkUpdateButton.setText("Скачивание…");
        updateStatusView.setText("Скачивание " + result.fileName + "…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final File file = GitHubUpdater.download(MainActivity.this, result.url, result.fileName);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            updateBusy = false;
                            checkUpdateButton.setEnabled(true);
                            checkUpdateButton.setText("Проверить обновление");
                            if (BackupHelper.needsStoragePermission(MainActivity.this) && Build.VERSION.SDK_INT >= 23) {
                                pendingPublicApk = file;
                                updateStatusView.setText("Скачано. Разрешите доступ к папке «Загрузки» для сохранения файла…");
                                requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
                                        android.Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_STORAGE_INSTALL);
                                return;
                            }
                            publishApkAndInstall(file);
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            updateBusy = false;
                            checkUpdateButton.setEnabled(true);
                            checkUpdateButton.setText("Проверить обновление");
                            updateStatusView.setText("Не удалось скачать обновление");
                            showBigDialog("Обновление", "Не удалось скачать APK: " + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    private void publishApkAndInstall(File file) {
        try {
            String path = BackupHelper.exportApk(this, file);
            updateStatusView.setText("Файл сохранён: " + path + ". Запускаю установку…");
            installApk(file);
        } catch (Exception e) {
            updateStatusView.setText("Не удалось сохранить APK в «Загрузки/Kommunalka»");
            showBigDialog("Обновление", "Не удалось сохранить APK в папку «Загрузки/Kommunalka»: " + e.getMessage());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pendingInstallApk != null && pendingInstallApk.exists()) {
            boolean allowed = Build.VERSION.SDK_INT < 26;
            if (!allowed) {
                try {
                    allowed = getPackageManager().canRequestPackageInstalls();
                } catch (Exception ignored) {
                    allowed = false;
                }
            }
            if (allowed) {
                File file = pendingInstallApk;
                pendingInstallApk = null;
                installApk(file);
            }
        }
    }

    private void handleSignatureMismatch(final File apk) {
        if (BackupHelper.needsStoragePermission(this) && Build.VERSION.SDK_INT >= 23) {
            pendingConflictApk = apk;
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    android.Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_STORAGE_UPDATE);
            return;
        }
        performSignatureMismatchMigration(apk);
    }

    private void performSignatureMismatchMigration(final File apk) {
        try {
            String backupPath = BackupHelper.exportBackup(this, db);
            String apkPath = BackupHelper.exportApk(this, apk);
            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder.setTitle("Нужно удалить старую версию");
            builder.setMessage("Новая версия подписана постоянным ключом, а старая — другим ключом, поэтому Android не может установить её поверх старой.\n\n"
                    + "Данные сохранены: " + backupPath + "\n"
                    + "APK сохранён: " + apkPath + "\n\n"
                    + "1. Нажмите «Удалить старую версию».\n"
                    + "2. Откройте «Загрузки» → Kommunalka → " + apk.getName() + " и установите приложение.\n"
                    + "3. При первом запуске данные восстановятся автоматически.");
            builder.setPositiveButton("Удалить старую версию", new android.content.DialogInterface.OnClickListener() {
                @Override
                public void onClick(android.content.DialogInterface dialog, int which) {
                    try {
                        Intent uninstall = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + getPackageName()));
                        startActivity(uninstall);
                    } catch (Exception e) {
                        showBigDialog("Удаление", "Откройте настройки Android → Приложения → Коммуналка → Удалить, затем установите APK из папки «Загрузки/Kommunalka».");
                    }
                }
            });
            builder.setNegativeButton("Позже", null);
            AlertDialog dialog = builder.create();
            dialog.show();
            makeDialogBig(dialog);
        } catch (Exception e) {
            showBigDialog("Обновление", "Не удалось сохранить данные перед удалением старой версии: " + e.getMessage());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_STORAGE_UPDATE) {
            File apk = pendingConflictApk;
            pendingConflictApk = null;
            if (apk != null) {
                if (BackupHelper.needsStoragePermission(this)) {
                    showBigDialog("Разрешение", "Без разрешения на доступ к файлам нельзя сохранить данные перед удалением старой версии. Разрешите доступ в настройках Android и повторите проверку обновления.");
                } else {
                    performSignatureMismatchMigration(apk);
                }
            }
        } else if (requestCode == REQ_STORAGE_INSTALL) {
            File apk = pendingPublicApk;
            pendingPublicApk = null;
            if (apk != null) {
                if (BackupHelper.needsStoragePermission(this)) {
                    updateStatusView.setText("Скачанный файл не сохранён: нет доступа к «Загрузкам»");
                    showBigDialog("Обновление", "Без разрешения на доступ к файлам нельзя сохранить APK в папку «Загрузки/Kommunalka». Разрешите доступ в настройках Android и повторите проверку обновления.");
                } else {
                    publishApkAndInstall(apk);
                }
            }
        } else if (requestCode == REQ_STORAGE_FIRST) {
            boolean restored = BackupHelper.restoreLegacySqliteIfEmpty(this, db);
            if (!restored) restored = BackupHelper.restoreIfEmpty(this, db);
            if (restored) {
                loadAccounts(true);
            } else {
                startActivityForResult(new Intent(MainActivity.this, SettingsActivity.class), REQ_SETTINGS);
            }
        }
    }

    private void installApk(final File apk) {
        if (!GitHubUpdater.isSameSignature(this, apk)) {
            handleSignatureMismatch(apk);
            return;
        }
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                if (!getPackageManager().canRequestPackageInstalls()) {
                    pendingInstallApk = apk;
                    AlertDialog.Builder builder = new AlertDialog.Builder(this);
                    builder.setTitle("Разрешите установку");
                    builder.setMessage("Для установки обновления разрешите приложению «Коммуналка» установку приложений из неизвестных источников, затем повторите установку.");
                    builder.setPositiveButton("Разрешить", new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface dialog, int which) {
                            try {
                                Intent settingsIntent = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:" + getPackageName()));
                                startActivity(settingsIntent);
                            } catch (Exception e) {
                                showBigDialog("Установка", "Откройте настройки Android → Приложения → Коммуналка → Установка неизвестных приложений.");
                            }
                        }
                    });
                    builder.setNegativeButton("Отмена", null);
                    AlertDialog dialog = builder.create();
                    dialog.show();
                    makeDialogBig(dialog);
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        pendingInstallApk = null;
        Uri uri = Uri.parse("content://" + getPackageName() + ".files/apk/" + apk.getName());
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (Exception e) {
            showBigDialog("Установка", "Не удалось открыть установщик APK: " + e.getMessage());
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SETTINGS) {
            loadAccounts(true);
        } else if (requestCode == REQ_WEB_SUBMIT) {
            boolean ok = resultCode == RESULT_OK;
            String message = data != null ? data.getStringExtra("message") : null;
            if (message == null || message.length() == 0) {
                message = ok ? "отправка завершена" : "отправка отменена или не подтверждена";
            }
            String label = activeWebLabel.length() > 0 ? activeWebLabel : "Услуга";
            activeWebLabel = "";
            submitResults.add(label + ": " + message);
            processNextSubmit();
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
                    .setPageCount(1)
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
