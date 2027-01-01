package com.rw6hhl.kommunalka;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Расчёт расхода и стоимости за месяц и год. */
public final class CalcEngine {
    private static final String[] MONTHS = {
            "январь", "февраль", "март", "апрель", "май", "июнь",
            "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь"
    };

    private CalcEngine() {
    }

    public static class Row {
        public Service service;
        public String label;
        public Double previous;
        public Double current;
        public Double consumption;
        public Double cost;
        public double chargeQuantity;
        public boolean isCharge;
    }

    public static class Summary {
        public String period;
        public String year;
        public List<Row> rows = new ArrayList<Row>();
        public double periodTotal;
        public double yearTotal;
    }

    public static String periodNow() {
        return new SimpleDateFormat("yyyy-MM", Locale.US).format(new Date());
    }

    public static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    public static String periodTitle(String period) {
        try {
            String[] parts = period.split("-");
            int year = Integer.parseInt(parts[0]);
            int month = Integer.parseInt(parts[1]);
            return MONTHS[month - 1] + " " + year;
        } catch (Exception e) {
            return period;
        }
    }

    public static final String NBSP = "\u00A0";

    public static String formatMoney(double value) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.US);
        DecimalFormat format = new DecimalFormat("#,##0.00", symbols);
        return format.format(value).replace(",", NBSP).replace(".", ",");
    }

    public static String formatNumber(double value) {
        if (Math.abs(value - Math.rint(value)) < 0.000001) {
            return String.valueOf((long) Math.rint(value));
        }
        return formatMoney(value);
    }

    public static String serviceLabel(String key) {
        if ("electricity".equals(key)) return "Электроэнергия";
        if (DatabaseHelper.isColdWaterKey(key)) return "Вода холодная";
        if (DatabaseHelper.isHotWaterKey(key)) return "Вода горячая";
        if ("gas".equals(key)) return "Природный газ";
        if ("tko".equals(key)) return "ТКО";
        return key;
    }

    public static String serviceTitle(Service service) {
        if (service == null) return "";
        String custom = service.name == null ? "" : service.name.trim();
        return custom.length() > 0 ? custom : serviceLabel(service.key);
    }

    public static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    public static Summary calculate(DatabaseHelper db, long accountId, String period) {
        Summary summary = new Summary();
        summary.period = period;
        summary.year = period.length() >= 4 ? period.substring(0, 4) : "";
        List<Service> services = db.getServices(accountId);
        Map<String, Service> byKey = new HashMap<String, Service>();
        for (Service s : services) byKey.put(s.key, s);

        for (Service s : services) {
            if (!s.enabled) continue;
            Row r = new Row();
            r.service = s;
            r.label = serviceTitle(s);
            r.isCharge = "charge".equals(s.serviceType);
            if (r.isCharge) {
                Reading charge = db.getReading(accountId, s.key, period);
                double calculated = round2(s.quantity * s.tariff);
                double amount = calculated;
                if (charge != null && "charge".equals(charge.kind)) {
                    // Сохранённое нулевое начисление могло остаться от периода, когда тариф или
                    // количество проживающих ещё не были заполнены. В этом случае считаем заново.
                    if (charge.value > 0 || calculated <= 0) {
                        amount = charge.value;
                    }
                }
                r.chargeQuantity = s.quantity;
                r.consumption = s.quantity;
                r.cost = amount;
                summary.periodTotal += amount;
            } else {
                Reading currentReading = db.getReading(accountId, s.key, period);
                double prev = db.getPreviousReading(accountId, s.key, period);
                r.previous = Double.isNaN(prev) ? null : prev;
                r.current = currentReading != null ? currentReading.value : null;
                if (r.current != null && r.previous != null && r.current >= r.previous) {
                    r.consumption = r.current - r.previous;
                    r.cost = round2(r.consumption * s.tariff);
                    summary.periodTotal += r.cost;
                }
            }
            summary.rows.add(r);
        }

        double yearTotal = 0.0;
        Map<String, Boolean> savedCharge = new HashMap<String, Boolean>();
        List<Reading> yearReadings = db.getReadingsForYear(accountId, summary.year);
        for (Reading reading : yearReadings) {
            Service s = byKey.get(reading.serviceKey);
            if (s == null) continue;
            if ("charge".equals(reading.kind)) {
                yearTotal += reading.value;
                savedCharge.put(reading.serviceKey + "|" + reading.period, Boolean.TRUE);
            } else {
                double prev = db.getPreviousReading(accountId, reading.serviceKey, reading.period);
                if (!Double.isNaN(prev) && reading.value >= prev) {
                    double consumption = reading.value - prev;
                    yearTotal += consumption * s.tariff;
                }
            }
        }
        for (Service s : services) {
            if (!s.enabled || !"charge".equals(s.serviceType)) continue;
            String marker = s.key + "|" + period;
            if (!savedCharge.containsKey(marker)) {
                yearTotal += round2(s.quantity * s.tariff);
            }
        }
        summary.yearTotal = round2(yearTotal);
        summary.periodTotal = round2(summary.periodTotal);
        return summary;
    }
}
