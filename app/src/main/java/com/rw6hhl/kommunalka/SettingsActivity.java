package com.rw6hhl.kommunalka;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Раздел «Настройки»: до 10 лицевых счетов, услуги, тарифы, пароли и телефоны служб. */
public class SettingsActivity extends Activity {
    private static final int MAX_ACCOUNTS = 10;
    private static final int REQ_STORAGE_BACKUP = 301;
    private static final int REQ_PICK_LEGACY_DB = 302;

    private DatabaseHelper db;
    private final List<Account> accounts = new ArrayList<Account>();
    private final Map<String, ServiceForm> serviceForms = new LinkedHashMap<String, ServiceForm>();

    private Spinner accountSpinner;
    private TextView countView;
    private LinearLayout servicesContainer;
    private LinearLayout waterMetersContainer;
    private EditText titleEdit, fullNameEdit, addressEdit, cityEdit, emailEdit;
    private CheckBox activeCheck, showPasswordsCheck;
    private long currentAccountId = -1;
    private boolean ignoreSpinner = false;
    private int pendingStorageAction = 0;

    private static class ServiceForm {
        String key;
        long serviceId;
        boolean waterMeter;
        CheckBox enabled;
        EditText name;
        EditText company;
        EditText accountNumber;
        EditText login;
        EditText tariff;
        EditText unit;
        EditText previous;
        EditText password;
        EditText aggregatorPhone;
        EditText dispatcherPhone;
        boolean isCharge;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new DatabaseHelper(this);
        db.ensureDefaultAccount();
        db.ensureServicesForAllAccounts();
        buildUi();
        loadAccounts(-1);
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.parseColor("#F4F7FA"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 24));
        scroll.addView(root);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(this, "Настройки", 28, true, Color.parseColor("#17365D"));
        title.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(title);
        Button back = Ui.button(this, "Назад", Color.parseColor("#4D5D6C"), Color.parseColor("#343F4A"));
        back.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 20);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 110), LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(top);
        root.addView(Ui.spacer(this, 8));

        countView = Ui.text(this, "", 20, true, Color.parseColor("#17202A"));
        root.addView(countView);
        root.addView(Ui.spacer(this, 6));

        accountSpinner = new Spinner(this);
        accountSpinner.setBackground(Ui.roundedStroke(this, Color.WHITE, 10, 2, Color.parseColor("#1F5A96")));
        accountSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (ignoreSpinner) return;
                if (position >= 0 && position < accounts.size()) {
                    Account selected = accounts.get(position);
                    if (selected.id != currentAccountId) {
                        saveCurrentAccount(false);
                        currentAccountId = selected.id;
                        loadAccountForm();
                    }
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        root.addView(accountSpinner);
        root.addView(Ui.spacer(this, 8));

        LinearLayout accButtons = new LinearLayout(this);
        accButtons.setOrientation(LinearLayout.HORIZONTAL);
        Button addBtn = Ui.button(this, "Добавить счёт", Color.parseColor("#1C7C3C"), Color.parseColor("#145B2B"));
        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                addAccount();
            }
        });
        Button deleteBtn = Ui.button(this, "Удалить счёт", Color.parseColor("#A61B1B"), Color.parseColor("#791212"));
        deleteBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                deleteAccount();
            }
        });
        LinearLayout.LayoutParams blp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        blp1.rightMargin = Ui.dp(this, 5);
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        blp2.leftMargin = Ui.dp(this, 5);
        accButtons.addView(addBtn, blp1);
        accButtons.addView(deleteBtn, blp2);
        root.addView(accButtons);
        root.addView(Ui.spacer(this, 12));

        LinearLayout accCard = new LinearLayout(this);
        accCard.setOrientation(LinearLayout.VERTICAL);
        accCard.setBackground(Ui.roundedStroke(this, Color.WHITE, 12, 1, Color.parseColor("#9DB3C8")));
        accCard.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        addField(accCard, "Название счёта (например, «Квартира мамы»)", titleEdit = Ui.edit(this, "", 21, Ui.textInput()));
        addField(accCard, "ФИО плательщика", fullNameEdit = Ui.edit(this, "", 21, Ui.textInput()));
        addField(accCard, "Адрес", addressEdit = Ui.edit(this, "", 21, Ui.textInput()));
        addField(accCard, "Город", cityEdit = Ui.edit(this, "", 21, Ui.textInput()));
        addField(accCard, "E-mail для квитанции", emailEdit = Ui.edit(this, "", 21, Ui.textInput()));
        activeCheck = new CheckBox(this);
        activeCheck.setText("Участвует в расчётах и квитанции");
        activeCheck.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 20);
        accCard.addView(activeCheck);
        root.addView(accCard);
        root.addView(Ui.spacer(this, 10));

        showPasswordsCheck = new CheckBox(this);
        showPasswordsCheck.setText("Показывать пароли на экране");
        showPasswordsCheck.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 20);
        showPasswordsCheck.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                for (ServiceForm form : serviceForms.values()) {
                    form.password.setInputType(isChecked ? Ui.textInput() : Ui.passwordInput());
                }
            }
        });
        root.addView(showPasswordsCheck);
        root.addView(Ui.spacer(this, 10));

        root.addView(Ui.text(this, "Счётчики воды", 25, true, Color.parseColor("#17365D")));
        root.addView(Ui.spacer(this, 4));
        root.addView(Ui.text(this, "Можно добавить несколько счётчиков холодной и горячей воды (например, два холодных и два горячих). У каждого счётчика укажите название и отметьте «Показывать в расчётах».", 18, false, Color.parseColor("#4D5D6C")));
        root.addView(Ui.spacer(this, 8));

        Button addColdBtn = Ui.button(this, "Добавить счётчик холодной воды", Color.parseColor("#1C7C3C"), Color.parseColor("#145B2B"));
        addColdBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                addWaterMeter("water");
            }
        });
        root.addView(addColdBtn, withBottom(Ui.lpMatchWrap(), 8));

        Button addHotBtn = Ui.button(this, "Добавить счётчик горячей воды", Color.parseColor("#1C7C3C"), Color.parseColor("#145B2B"));
        addHotBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                addWaterMeter("hot_water");
            }
        });
        root.addView(addHotBtn, withBottom(Ui.lpMatchWrap(), 10));

        waterMetersContainer = new LinearLayout(this);
        waterMetersContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(waterMetersContainer);
        root.addView(Ui.spacer(this, 12));

        root.addView(Ui.text(this, "Остальные услуги", 25, true, Color.parseColor("#17365D")));
        root.addView(Ui.spacer(this, 8));

        servicesContainer = new LinearLayout(this);
        servicesContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(servicesContainer);
        root.addView(Ui.spacer(this, 12));

        Button exportBtn = Ui.button(this, "Сохранить копию данных", Color.parseColor("#4D5D6C"), Color.parseColor("#343F4A"));
        exportBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestBackupAction(1);
            }
        });
        root.addView(exportBtn, withBottom(Ui.lpMatchWrap(), 10));

        Button importBtn = Ui.button(this, "Восстановить из копии", Color.parseColor("#4D5D6C"), Color.parseColor("#343F4A"));
        importBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestBackupAction(2);
            }
        });
        root.addView(importBtn, withBottom(Ui.lpMatchWrap(), 10));

        Button legacyBtn = Ui.button(this, "Импортировать старую базу (.db)", Color.parseColor("#4D5D6C"), Color.parseColor("#343F4A"));
        legacyBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                try {
                    startActivityForResult(intent, REQ_PICK_LEGACY_DB);
                } catch (Exception e) {
                    showBigDialog("Импорт старой базы", "На устройстве нет файлового менеджера для выбора файла.");
                }
            }
        });
        root.addView(legacyBtn, withBottom(Ui.lpMatchWrap(), 12));

        Button saveBtn = Ui.button(this, "Сохранить установки", Color.parseColor("#1C7C3C"), Color.parseColor("#145B2B"));
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (saveCurrentAccount(true)) {
                    getSharedPreferences("kommunalka", MODE_PRIVATE).edit().putBoolean("first_run_done", true).apply();
                    BackupHelper.exportBackupQuietly(SettingsActivity.this, db);
                    setResult(RESULT_OK);
                    Toast.makeText(SettingsActivity.this, "Установки сохранены", Toast.LENGTH_LONG).show();
                }
            }
        });
        root.addView(saveBtn, withBottom(Ui.lpMatchWrap(), 10));

        Button applyBtn = Ui.button(this, "Применить установки", Color.parseColor("#1F5A96"), Color.parseColor("#163F6A"));
        applyBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (saveCurrentAccount(true)) {
                    getSharedPreferences("kommunalka", MODE_PRIVATE).edit().putBoolean("first_run_done", true).apply();
                    BackupHelper.exportBackupQuietly(SettingsActivity.this, db);
                    setResult(RESULT_OK);
                    Toast.makeText(SettingsActivity.this, "Установки применены", Toast.LENGTH_LONG).show();
                    finish();
                }
            }
        });
        root.addView(applyBtn, withBottom(Ui.lpMatchWrap(), 12));

        root.addView(Ui.text(this, "Коммуналка " + GitHubUpdater.currentVersion(this)
                + " · Автор: Брыков Владимир RW6HHL", 18, false, Color.parseColor("#4D5D6C")));

        setContentView(scroll);
    }

    private void addField(LinearLayout parent, String label, View field) {
        parent.addView(Ui.spacer(this, 4));
        parent.addView(Ui.text(this, label, 18, true, Color.parseColor("#4D5D6C")));
        parent.addView(field, Ui.lpMatchWrap());
    }

    private LinearLayout.LayoutParams withBottom(LinearLayout.LayoutParams lp, int bottomDp) {
        lp.setMargins(0, 0, 0, Ui.dp(this, bottomDp));
        return lp;
    }

    private void loadAccounts(long selectId) {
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
        if (selectId >= 0) {
            for (int i = 0; i < accounts.size(); i++) {
                if (accounts.get(i).id == selectId) {
                    pos = i;
                    break;
                }
            }
        } else if (currentAccountId >= 0) {
            for (int i = 0; i < accounts.size(); i++) {
                if (accounts.get(i).id == currentAccountId) {
                    pos = i;
                    break;
                }
            }
        }
        accountSpinner.setSelection(pos, false);
        currentAccountId = accounts.get(pos).id;
        ignoreSpinner = false;
        countView.setText("Лицевых счетов: " + accounts.size() + " из " + MAX_ACCOUNTS);
        loadAccountForm();
    }

    private void loadAccountForm() {
        Account a = db.getAccount(currentAccountId);
        if (a == null) return;
        titleEdit.setText(a.title);
        fullNameEdit.setText(a.fullName);
        addressEdit.setText(a.address);
        cityEdit.setText(a.city);
        emailEdit.setText(a.email);
        activeCheck.setChecked(a.active);

        servicesContainer.removeAllViews();
        waterMetersContainer.removeAllViews();
        serviceForms.clear();
        List<Service> services = db.getServices(currentAccountId);
        for (Service s : services) {
            if (DatabaseHelper.isWaterKey(s.key)) {
                addServiceCard(s, waterMetersContainer, true);
            } else {
                addServiceCard(s, servicesContainer, false);
            }
        }
    }

    private void addServiceCard(Service s, LinearLayout parent, boolean waterMeter) {
        ServiceForm form = new ServiceForm();
        form.key = s.key;
        form.serviceId = s.id;
        form.waterMeter = waterMeter;
        form.isCharge = "charge".equals(s.serviceType);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.roundedStroke(this, Color.WHITE, 12, 1, Color.parseColor("#9DB3C8")));
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        card.addView(Ui.text(this, CalcEngine.serviceLabel(s.key), 23, true, Color.parseColor("#17365D")));

        form.enabled = new CheckBox(this);
        form.enabled.setText(waterMeter ? "Показывать в расчётах" : "Услуга включена");
        form.enabled.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 21);
        form.enabled.setChecked(s.enabled);
        card.addView(form.enabled);

        if (waterMeter) {
            form.name = Ui.edit(this, s.name, 21, Ui.textInput());
            form.name.setHint("например, «Кухня» или «Ванная»");
            addField(card, "Название счётчика", form.name);
        }

        form.company = Ui.edit(this, s.company, 21, Ui.textInput());
        addField(card, "Название компании", form.company);
        form.accountNumber = Ui.edit(this, s.accountNumber, 21, Ui.textInput());
        addField(card, "Номер лицевого счёта", form.accountNumber);
        form.login = Ui.edit(this, s.login, 21, Ui.textInput());
        form.login.setHint("если пусто — используется номер лицевого счёта");
        addField(card, "Логин личного кабинета", form.login);
        form.aggregatorPhone = Ui.edit(this, s.aggregatorPhone, 21, Ui.phoneInput());
        form.aggregatorPhone.setHint("например, 112 или телефон агрегатора");
        addField(card, "Номер агрегатора", form.aggregatorPhone);
        form.dispatcherPhone = Ui.edit(this, s.dispatcherPhone, 21, Ui.phoneInput());
        form.dispatcherPhone.setHint("телефон диспетчерской службы");
        addField(card, "Номер диспетчера службы", form.dispatcherPhone);
        form.unit = Ui.edit(this, s.unit, 21, Ui.textInput());
        addField(card, "Единица измерения (кВт·ч, м³, чел.)", form.unit);
        form.tariff = Ui.edit(this, CalcEngine.formatMoney(s.tariff), 21, Ui.decimalInput());
        addField(card, form.isCharge ? "Тариф за человека, ₽" : "Стоимость единицы, ₽", form.tariff);

        String prevLabel = form.isCharge ? "Количество проживающих (чел.)" : "Предыдущее показание";
        double prevValue = form.isCharge ? s.quantity : s.lastReading;
        form.previous = Ui.edit(this, CalcEngine.formatNumber(prevValue), 21, Ui.numberInput());
        addField(card, prevLabel, form.previous);

        form.password = Ui.edit(this, CryptoHelper.decrypt(this, s.passwordEnc), 21, Ui.passwordInput());
        form.password.setHint("Пароль личного кабинета");
        addField(card, "Пароль личного кабинета (для отправки показаний, хранится зашифрованно)", form.password);

        if (waterMeter && !"water".equals(s.key) && !"hot_water".equals(s.key)) {
            Button removeBtn = Ui.button(this, "Удалить счётчик", Color.parseColor("#A61B1B"), Color.parseColor("#791212"));
            removeBtn.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 20);
            removeBtn.setMinHeight(Ui.dp(this, 52));
            removeBtn.setMinimumHeight(Ui.dp(this, 52));
            final Service target = s;
            removeBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    confirmDeleteWaterMeter(target);
                }
            });
            card.addView(Ui.spacer(this, 6));
            card.addView(removeBtn, Ui.lpMatchWrap());
        }

        serviceForms.put(s.key, form);
        LinearLayout.LayoutParams lp = Ui.lpMatchWrap();
        lp.setMargins(0, 0, 0, Ui.dp(this, 10));
        parent.addView(card, lp);
    }

    private void addWaterMeter(String baseKey) {
        if (currentAccountId < 0) return;
        if (!saveCurrentAccount(false)) return;
        int count = 0;
        for (Service s : db.getServices(currentAccountId)) {
            if ("water".equals(baseKey) && DatabaseHelper.isColdWaterKey(s.key)) count++;
            if ("hot_water".equals(baseKey) && DatabaseHelper.isHotWaterKey(s.key)) count++;
        }
        Service s = new Service();
        s.accountId = currentAccountId;
        s.key = db.nextWaterMeterKey(currentAccountId, baseKey);
        s.name = CalcEngine.serviceLabel(baseKey) + " " + (count + 1);
        s.company = "";
        s.accountNumber = "";
        s.unit = "м³";
        s.serviceType = "meter";
        s.enabled = true;
        s.tariff = 0.0;
        s.quantity = 0.0;
        s.lastReading = 0.0;
        s.login = "";
        s.passwordEnc = "";
        db.insertService(s);
        loadAccountForm();
        Toast.makeText(this, "Счётчик добавлен. Назовите его и нажмите «Сохранить установки».", Toast.LENGTH_LONG).show();
    }

    private void confirmDeleteWaterMeter(final Service service) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Удалить счётчик?");
        builder.setMessage("Удалить счётчик «" + CalcEngine.serviceTitle(service) + "» и его показания?");
        builder.setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                if (!saveCurrentAccount(false)) return;
                Service fresh = db.getService(currentAccountId, service.key);
                if (fresh != null) db.deleteWaterMeter(fresh);
                loadAccountForm();
                Toast.makeText(SettingsActivity.this, "Счётчик удалён", Toast.LENGTH_LONG).show();
            }
        });
        builder.setNegativeButton("Отмена", null);
        AlertDialog dialog = builder.create();
        dialog.show();
        try {
            TextView message = (TextView) dialog.findViewById(android.R.id.message);
            if (message != null) message.setTextSize(20);
        } catch (Exception ignored) {
        }
    }

    private double parseDouble(String value) {
        if (value == null) return 0.0;
        String cleaned = value.trim().replace(" ", "").replace("\u00a0", "").replace(",", ".");
        if (cleaned.length() == 0) return 0.0;
        return Double.parseDouble(cleaned);
    }

    private boolean saveCurrentAccount(boolean strict) {
        if (currentAccountId < 0) return true;
        Account a = db.getAccount(currentAccountId);
        if (a == null) return true;
        String title = titleEdit.getText().toString().trim();
        String fullName = fullNameEdit.getText().toString().trim();
        if (strict) {
            if (title.length() == 0) {
                showBigDialog("Проверьте настройки", "Укажите название счёта (например, «Основной счёт»).");
                return false;
            }
        }
        a.title = title.length() == 0 ? "Без названия" : title;
        a.fullName = fullName;
        a.address = addressEdit.getText().toString().trim();
        a.city = cityEdit.getText().toString().trim();
        a.email = emailEdit.getText().toString().trim();
        a.active = activeCheck.isChecked();
        db.updateAccount(a);

        for (Map.Entry<String, ServiceForm> entry : serviceForms.entrySet()) {
            ServiceForm form = entry.getValue();
            Service s = db.getService(currentAccountId, entry.getKey());
            if (s == null) continue;
            try {
                double tariff = parseDouble(form.tariff.getText().toString());
                double prev = parseDouble(form.previous.getText().toString());
                s.enabled = form.enabled.isChecked();
                if (form.name != null) s.name = form.name.getText().toString().trim();
                s.company = form.company.getText().toString().trim();
                s.accountNumber = form.accountNumber.getText().toString().trim();
                s.login = form.login.getText().toString().trim();
                s.aggregatorPhone = form.aggregatorPhone.getText().toString().trim();
                s.dispatcherPhone = form.dispatcherPhone.getText().toString().trim();
                s.unit = form.unit.getText().toString().trim();
                s.tariff = tariff;
                if (form.isCharge) {
                    s.quantity = prev;
                } else {
                    s.lastReading = prev;
                }
                s.passwordEnc = CryptoHelper.encrypt(this, form.password.getText().toString());
                s.serviceType = form.isCharge ? "charge" : "meter";
                db.updateService(s);
            } catch (NumberFormatException e) {
                if (strict) {
                    showBigDialog("Проверьте настройки", CalcEngine.serviceTitle(s)
                            + ": тариф и предыдущее показание должны быть числами.");
                    return false;
                }
            }
        }
        return true;
    }

    private void addAccount() {
        if (!saveCurrentAccount(false)) return;
        if (accounts.size() >= MAX_ACCOUNTS) {
            showBigDialog("Лицевые счета", "Достигнут предел: не более " + MAX_ACCOUNTS + " лицевых счетов.");
            return;
        }
        Account a = new Account();
        a.title = "Новый счёт";
        a.fullName = "";
        a.address = "";
        a.city = "";
        a.email = "";
        a.active = true;
        long id = db.insertAccount(a);
        loadAccounts(id);
        Toast.makeText(this, "Счёт добавлен. Заполните данные и нажмите «Сохранить установки».", Toast.LENGTH_LONG).show();
    }

    private void deleteAccount() {
        if (accounts.size() <= 1) {
            showBigDialog("Лицевые счета", "Нельзя удалить единственный лицевой счёт.");
            return;
        }
        final Account a = db.getAccount(currentAccountId);
        if (a == null) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Удалить счёт?");
        builder.setMessage("Удалить лицевой счёт «" + a.title + "» и его показания с этого устройства?");
        builder.setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                db.deleteAccount(a.id);
                currentAccountId = -1;
                loadAccounts(-1);
            }
        });
        builder.setNegativeButton("Отмена", null);
        AlertDialog dialog = builder.create();
        dialog.show();
        try {
            TextView message = (TextView) dialog.findViewById(android.R.id.message);
            if (message != null) message.setTextSize(20);
            if (dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null) dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextSize(20);
            if (dialog.getButton(AlertDialog.BUTTON_NEGATIVE) != null) dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextSize(20);
        } catch (Exception ignored) {
        }
    }

    private void requestBackupAction(int action) {
        pendingStorageAction = action;
        if (BackupHelper.needsStoragePermission(this) && android.os.Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    android.Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_STORAGE_BACKUP);
            return;
        }
        performBackupAction(action);
    }

    private void performBackupAction(int action) {
        if (action == 1) {
            if (!saveCurrentAccount(true)) return;
            try {
                String path = BackupHelper.exportBackup(this, db);
                showBigDialog("Копия сохранена", "Данные сохранены в файл:\n" + path);
            } catch (Exception e) {
                showBigDialog("Копия данных", "Не удалось сохранить копию: " + e.getMessage());
            }
        } else if (action == 2) {
            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder.setTitle("Восстановить из копии?");
            builder.setMessage("Текущие счета, услуги и показания будут заменены данными из файла «Загрузки/Kommunalka/" + BackupHelper.BACKUP_FILE + "».");
            builder.setPositiveButton("Восстановить", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    doImportBackup();
                }
            });
            builder.setNegativeButton("Отмена", null);
            AlertDialog dialog = builder.create();
            dialog.show();
            try {
                TextView message = (TextView) dialog.findViewById(android.R.id.message);
                if (message != null) message.setTextSize(20);
            } catch (Exception ignored) {
            }
        }
    }

    private void doImportBackup() {
        try {
            String json = BackupHelper.readBackup(this);
            if (json == null || json.trim().length() == 0) {
                showBigDialog("Восстановление", "Резервная копия не найдена в папке «Загрузки/Kommunalka».");
                return;
            }
            db.importDataJson(json);
            db.ensureServicesForAllAccounts();
            currentAccountId = -1;
            loadAccounts(-1);
            getSharedPreferences("kommunalka", MODE_PRIVATE).edit().putBoolean("first_run_done", true).apply();
            Toast.makeText(this, "Данные восстановлены из копии", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            showBigDialog("Восстановление", "Не удалось восстановить данные: " + e.getMessage());
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_LEGACY_DB && resultCode == RESULT_OK && data != null && data.getData() != null) {
            boolean ok = BackupHelper.importLegacyFromUri(this, db, data.getData());
            if (ok) {
                db.ensureServicesForAllAccounts();
                currentAccountId = -1;
                loadAccounts(-1);
                getSharedPreferences("kommunalka", MODE_PRIVATE).edit().putBoolean("first_run_done", true).apply();
                Toast.makeText(this, "Данные из старой базы импортированы", Toast.LENGTH_LONG).show();
            } else {
                showBigDialog("Импорт старой базы", "Не удалось прочитать файл. Выберите файл kommunalka-old.db (база данных SQLite) из папки «Загрузки/Kommunalka».");
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_STORAGE_BACKUP) {
            int action = pendingStorageAction;
            pendingStorageAction = 0;
            if (BackupHelper.needsStoragePermission(this)) {
                showBigDialog("Разрешение", "Без разрешения на доступ к файлам резервная копия недоступна. Разрешите доступ в настройках Android.");
            } else if (action != 0) {
                performBackupAction(action);
            }
        }
    }

    private void showBigDialog(String title, String message) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(title);
        builder.setMessage(message);
        builder.setPositiveButton("Понятно", null);
        AlertDialog dialog = builder.create();
        dialog.show();
        try {
            TextView msg = (TextView) dialog.findViewById(android.R.id.message);
            if (msg != null) msg.setTextSize(20);
            if (dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null) dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextSize(20);
        } catch (Exception ignored) {
        }
    }
}
