package com.rw6hhl.kommunalka;

/** Модель услуги: электроэнергия, вода, газ или ТКО. */
public class Service {
    public long id;
    public long accountId;
    public String key = "";
    public String name = "";
    public String company = "";
    public String accountNumber = "";
    public String unit = "";
    public String serviceType = "meter"; // "meter" или "charge"
    public double tariff = 0.0;
    public double quantity = 0.0; // для ТКО — количество человек
    public boolean enabled = true;
    public double lastReading = 0.0; // базовое/предыдущее показание
    public String lastDate = "";
    public String passwordEnc = "";
    public String login = "";
    public String aggregatorPhone = "";
    public String dispatcherPhone = "";
}
