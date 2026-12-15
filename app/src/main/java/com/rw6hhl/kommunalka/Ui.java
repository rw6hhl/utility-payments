package com.rw6hhl.kommunalka;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Общие элементы крупного интерфейса для пожилых пользователей. */
public final class Ui {
    private Ui() {
    }

    public static int dp(Context c, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, c.getResources().getDisplayMetrics()));
    }

    public static GradientDrawable rounded(Context c, int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    public static GradientDrawable roundedStroke(Context c, int color, float radiusDp, float strokeDp, int strokeColor) {
        GradientDrawable d = rounded(c, color, radiusDp);
        d.setStroke(dp(c, strokeDp), strokeColor);
        return d;
    }

    public static StateListDrawable buttonBg(Context c, int normal, int pressed) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, rounded(c, pressed, 14));
        states.addState(new int[]{}, rounded(c, normal, 14));
        return states;
    }

    public static TextView text(Context c, String value, float sp, boolean bold, int color) {
        TextView tv = new TextView(c);
        tv.setText(value);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        tv.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        tv.setLineSpacing(0f, 1.12f);
        return tv;
    }

    public static Button button(Context c, String text, int normal, int pressed) {
        Button b = new Button(c);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 23);
        b.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        b.setTextColor(Color.WHITE);
        b.setBackground(buttonBg(c, normal, pressed));
        b.setMinHeight(dp(c, 62));
        b.setMinimumHeight(dp(c, 62));
        b.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        return b;
    }

    public static EditText edit(Context c, String value, float sp, int inputType) {
        EditText e = new EditText(c);
        e.setText(value == null ? "" : value);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        e.setTextColor(Color.parseColor("#17202A"));
        e.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setSelectAllOnFocus(true);
        e.setBackground(roundedStroke(c, Color.WHITE, 10, 2, Color.parseColor("#1F5A96")));
        e.setPadding(dp(c, 10), dp(c, 8), dp(c, 10), dp(c, 8));
        e.setMinHeight(dp(c, 56));
        e.setMinimumHeight(dp(c, 56));
        return e;
    }

    public static LinearLayout.LayoutParams lp(int width, int height) {
        return new LinearLayout.LayoutParams(width, height);
    }

    public static LinearLayout.LayoutParams lpMatchWrap() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams lpWeight(float weight) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight);
    }

    public static int numberInput() {
        return InputType.TYPE_CLASS_NUMBER;
    }

    public static int decimalInput() {
        return InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
    }

    public static int textInput() {
        return InputType.TYPE_CLASS_TEXT;
    }

    public static int phoneInput() {
        return InputType.TYPE_CLASS_PHONE;
    }

    public static int passwordInput() {
        return InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
    }

    public static View spacer(Context c, int heightDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(c, heightDp)));
        return v;
    }

    public static ArrayAdapter<String> spinnerAdapter(final Context c, final List<String> items) {
        return new ArrayAdapter<String>(c, android.R.layout.simple_spinner_item, items) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = convertView instanceof TextView ? (TextView) convertView : new TextView(c);
                tv.setText(getItem(position));
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
                tv.setTextColor(Color.parseColor("#17202A"));
                tv.setPadding(dp(c, 8), dp(c, 8), dp(c, 8), dp(c, 8));
                tv.setSingleLine(false);
                return tv;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView tv = new TextView(c);
                tv.setText(getItem(position));
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
                tv.setTextColor(Color.parseColor("#17202A"));
                tv.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));
                return tv;
            }
        };
    }
}
