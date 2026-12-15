package com.rw6hhl.kommunalka;

/** Запись показания или начисления за месяц. */
public class Reading {
    public long id;
    public long accountId;
    public String serviceKey = "";
    public String period = ""; // YYYY-MM
    public String readingDate = ""; // YYYY-MM-DD
    public double value = 0.0;
    public String kind = "meter"; // "meter" или "charge"
}
