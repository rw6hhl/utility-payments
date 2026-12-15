package com.rw6hhl.kommunalka;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;
import org.json.JSONTokener;

/** Отправка показаний воды или газа через личный кабинет поставщика в WebView. */
public class WebSubmitActivity extends Activity {
    public static final String EXTRA_KEY = "key";
    public static final String EXTRA_LOGIN = "login";
    public static final String EXTRA_PASSWORD = "password";
    public static final String EXTRA_VALUE = "value";
    public static final String EXTRA_COMPANY = "company";

    private static final String URL_WATER_LOGIN = "https://lk.skvk.ru/";
    private static final String URL_WATER_INFO = "https://lk.skvk.ru/info/";
    private static final String URL_GAS_LOGIN = "https://lk.regiongaz.ru/";

    private WebView webView;
    private TextView statusView;
    private final Handler handler = new Handler();

    private String key = "";
    private String login = "";
    private String password = "";
    private String value = "";
    private String company = "";
    private int step = 0;
    private boolean evaluating = false;
    private boolean finished = false;
    private boolean infoNavigated = false;
    private String lastDialog = "";
    private long deadline = 0;

    private final Runnable pollRunnable = new Runnable() {
        @Override
        public void run() {
            if (finished) return;
            if (System.currentTimeMillis() > deadline) {
                finishWithResult(false, "не удалось подтвердить отправку на сайте за отведённое время. Проверьте статус на сайте поставщика.");
                return;
            }
            runAutomation();
            handler.postDelayed(this, 1300);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = getIntent();
        key = intent.getStringExtra(EXTRA_KEY);
        login = intent.getStringExtra(EXTRA_LOGIN);
        password = intent.getStringExtra(EXTRA_PASSWORD);
        value = intent.getStringExtra(EXTRA_VALUE);
        company = intent.getStringExtra(EXTRA_COMPANY);
        if (key == null) key = "";
        if (login == null) login = "";
        if (password == null) password = "";
        if (value == null) value = "";
        if (company == null || company.length() == 0) company = "water".equals(key) ? "Вода" : "Газ";
        if (!"water".equals(key) && !"gas".equals(key)) {
            finishWithResult(false, "отправка через сайт для этой услуги не поддерживается");
            return;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#F4F7FA"));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        statusView = Ui.text(this, "Открываю сайт поставщика…", 19, true, Color.parseColor("#17365D"));
        statusView.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(statusView);
        Button doneBtn = Ui.button(this, "Готово", Color.parseColor("#4D5D6C"), Color.parseColor("#343F4A"));
        doneBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        doneBtn.setMinHeight(Ui.dp(this, 46));
        doneBtn.setMinimumHeight(Ui.dp(this, 46));
        doneBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishWithResult(true, "отправка завершена вручную, проверьте статус на сайте " + company);
            }
        });
        top.addView(doneBtn, new LinearLayout.LayoutParams(Ui.dp(this, 118), LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(top);

        webView = new WebView(this);
        root.addView(webView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setAllowFileAccess(false);
        settings.setUserAgentString(settings.getUserAgentString() + " Kommunalka-Android");
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (!finished) statusView.setText("Сайт загружен, выполняю шаги…");
            }

            @SuppressWarnings("deprecation")
            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                if (!finished) statusView.setText("Ошибка загрузки сайта: " + description);
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
                lastDialog = message == null ? "" : message;
                result.confirm();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
                lastDialog = message == null ? "" : message;
                result.confirm();
                return true;
            }
        });

        deadline = System.currentTimeMillis() + 5 * 60 * 1000L;
        String startUrl = "water".equals(key) ? URL_WATER_LOGIN : URL_GAS_LOGIN;
        statusView.setText("Открываю " + startUrl);
        webView.loadUrl(startUrl);
        handler.postDelayed(pollRunnable, 1500);
    }

    private void runAutomation() {
        if (finished || evaluating) return;
        checkDialog();
        if (finished) return;
        String script = buildScript(step);
        evaluating = true;
        webView.evaluateJavascript(script, new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String raw) {
                evaluating = false;
                handleScriptResult(decode(raw));
            }
        });
    }

    private String decode(String raw) {
        if (raw == null) return "";
        try {
            Object parsed = new JSONTokener(raw).nextValue();
            if (parsed == null || parsed == JSONObject.NULL) return "";
            return String.valueOf(parsed);
        } catch (Exception e) {
            return raw.replace("\"", "");
        }
    }

    private void checkDialog() {
        if (lastDialog == null || lastDialog.length() == 0) return;
        String low = lastDialog.toLowerCase();
        String[] success = {"показания переданы", "показания приняты", "показания успешно", "показание добавлено",
                "показания добавлены", "данные успешно", "заявка принята", "операция выполнена", "показания сохранены",
                "спасибо, ваши показания"};
        for (String word : success) {
            if (low.contains(word)) {
                finishWithResult(true, lastDialog);
                return;
            }
        }
        String[] errors = {"неверный", "неверно", "ошибка", "некоррект", "уже существует", "уже переданы",
                "не может быть", "превышает", "не заполнено", "обязательно для заполнения", "недоступен", "не удалось"};
        for (String word : errors) {
            if (low.contains(word)) {
                finishWithResult(false, lastDialog);
                return;
            }
        }
    }

    private void handleScriptResult(String result) {
        if (finished || result == null) return;
        if (result.startsWith("OK:")) {
            finishWithResult(true, result.substring(3).trim());
            return;
        }
        if (result.startsWith("FAIL:")) {
            finishWithResult(false, result.substring(5).trim());
            return;
        }
        if ("LOGIN_SUBMITTED".equals(result)) {
            step = 1;
            statusView.setText("Вход выполнен, открываю личный кабинет…");
        } else if ("LOGGED".equals(result)) {
            step = 1;
        } else if ("NAV_INFO".equals(result)) {
            if (!infoNavigated) {
                infoNavigated = true;
                statusView.setText("Открываю раздел «Приборы учёта»…");
                webView.loadUrl(URL_WATER_INFO);
            }
        } else if ("HAVE_INPUT".equals(result)) {
            step = 2;
            statusView.setText("Заполняю текущее показание…");
        } else if ("OPENED_FORM".equals(result)) {
            step = 2;
            statusView.setText("Открываю форму передачи показаний…");
        } else if ("SUBMIT_CLICKED".equals(result)) {
            step = 3;
            statusView.setText("Показание отправлено, ждём подтверждения сайта…");
        } else if ("SMS".equals(result)) {
            statusView.setText("Введите код подтверждения из СМС на странице сайта");
        }
    }

    private void finishWithResult(boolean ok, String message) {
        if (finished) return;
        finished = true;
        handler.removeCallbacks(pollRunnable);
        Intent data = new Intent();
        data.putExtra("ok", ok);
        data.putExtra("message", message == null ? "" : message);
        setResult(ok ? RESULT_OK : RESULT_CANCELED, data);
        finish();
    }

    @Override
    protected void onDestroy() {
        finished = true;
        handler.removeCallbacks(pollRunnable);
        try {
            if (webView != null) {
                webView.stopLoading();
                webView.destroy();
            }
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    private String buildScript(int currentStep) {
        String jsKey = JSONObject.quote(key);
        String jsLogin = JSONObject.quote(login);
        String jsPassword = JSONObject.quote(password);
        String jsValue = JSONObject.quote(value);
        String helpers = "var KEY=" + jsKey + ";var LOGIN=" + jsLogin + ";var PWD=" + jsPassword + ";var VAL=" + jsValue + ";"
                + "function visible(el){if(!el)return false;var r=el.getBoundingClientRect();return r.width>0&&r.height>0;}"
                + "function setVal(el,v){try{var d=Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype,'value');if(d&&d.set){d.set.call(el,v);}else{el.value=v;}}catch(e){el.value=v;}"
                + "try{el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));}catch(e){}}"
                + "function bodyText(){return (((document.body?document.body.innerText:'')||'')+'').toLowerCase();}"
                + "function firstVisible(sel){for(var i=0;i<sel.length;i++){var arr=document.querySelectorAll(sel[i]);for(var j=0;j<arr.length&&j<5;j++){if(visible(arr[j]))return arr[j];}}return null;}"
                + "function inputCtx(el){var label='';try{if(el.id){var l=document.querySelector('label[for=\"'+el.id+'\"]');if(l)label=l.innerText||'';}if(!label){var p=el.closest?el.closest('label,.form-group,.field,.control,td,tr,div'):null;if(p)label=((p.innerText||'')+'').slice(0,180);}}catch(e){}"
                + "return ((el.name||'')+' '+(el.id||'')+' '+(el.placeholder||'')+' '+(el.getAttribute('aria-label')||'')+' '+label).toLowerCase();}"
                + "function chooseInput(){var arr=document.querySelectorAll('input,textarea');var excludeTypes={password:1,email:1,tel:1,date:1,'datetime-local':1,month:1,search:1,url:1,hidden:1,submit:1,button:1,checkbox:1,radio:1,file:1};"
                + "var excludeWords=['телефон','phone','мобильн','почт','email','e-mail','парол','password','капч','captcha','поиск','search','фамил','логин','login','лицевой','адрес','фио','комментар','дата','date','код','code'];"
                + "var best=null,bestScore=-1,fallback=null;for(var i=0;i<arr.length;i++){var el=arr[i];if(!visible(el)||el.readOnly||el.disabled)continue;var t=(el.type||'text').toLowerCase();if(excludeTypes[t])continue;var ctx=inputCtx(el);var bad=false;for(var j=0;j<excludeWords.length;j++){if(ctx.indexOf(excludeWords[j])>=0){bad=true;break;}}if(bad)continue;if(!fallback)fallback=el;var sc=0;if(ctx.indexOf('показан')>=0)sc+=20;var rw=['indication','reading','statement','pokaz','meter','statements'];for(var k=0;k<rw.length;k++){if(ctx.indexOf(rw[k])>=0){sc+=15;break;}}if(ctx.indexOf('значен')>=0)sc+=5;if(t==='number')sc+=3;if(ctx.indexOf('текущ')>=0||ctx.indexOf('нов')>=0)sc+=3;if(sc>bestScore){bestScore=sc;best=el;}}return (best&&bestScore>0)?best:fallback;}"
                + "function findSubmit(scope){var arr=scope.querySelectorAll('button,input[type=submit],input[type=button]');var keys=['передать','отправить','сохранить','подтвердить','продолжить'];var bad=['отмена','отменить','закрыть','назад','выйти','удалить','оплатить','рассчитать'];var best=null,bestScore=-10;for(var i=0;i<arr.length&&i<60;i++){var el=arr[i];if(!visible(el)||el.disabled)continue;var txt=((el.innerText||'')+' '+(el.value||'')+' '+(el.title||'')).toLowerCase();if(!txt.replace(/\\s/g,''))continue;var skip=false;for(var b=0;b<bad.length;b++){if(txt.indexOf(bad[b])>=0){skip=true;break;}}if(skip)continue;var sc=0;for(var k=0;k<keys.length;k++){if(txt.indexOf(keys[k])>=0)sc+=10-k;}try{if((el.getAttribute('type')||'').toLowerCase()==='submit')sc+=2;}catch(e){}if(sc>bestScore){bestScore=sc;best=el;}}if(!best&&scope.querySelector){var sb=scope.querySelector('button[type=submit],input[type=submit]');if(visible(sb))best=sb;}return best;}"
                + "function snippet(words){var lines=bodyText().split('\\n');for(var i=0;i<lines.length;i++){for(var j=0;j<words.length;j++){if(lines[i].indexOf(words[j])>=0)return (lines[i]||'').trim().slice(0,200);}}return '';}";

        if (currentStep == 0) {
            return "(function(){" + helpers
                    + "var body=bodyText();var ls=firstVisible(['#userls','input[name=USER_LS]']);var pin=firstVisible(['input[name=USER_PIN]']);"
                    + "if(KEY==='water'){var sel=document.querySelector('select[name=USER_BRANCHE]');if(sel){try{if(sel.value!=='mineralovodskiy'){setVal(sel,'mineralovodskiy');return 'WAIT';}}catch(e){}}}"
                    + "if(!ls||!pin){if(body.indexOf('приборы учета')>=0||body.indexOf('передать показания')>=0||body.indexOf('история показаний')>=0||body.indexOf('состояние расчетов')>=0)return 'LOGGED';return 'WAIT';}"
                    + "setVal(ls,LOGIN);setVal(pin,PWD);"
                    + "var btn=null;var all=document.querySelectorAll('button,input[type=submit],input[type=button]');for(var i=0;i<all.length;i++){var el=all[i];if(!visible(el))continue;var txt=(((el.innerText||'')+' '+(el.value||'')+' '+(el.title||''))+'').toLowerCase();if(txt.indexOf('войти')>=0||txt.indexOf('вход')>=0){btn=el;break;}}"
                    + "if(!btn)btn=firstVisible(['button[type=submit]','input[type=submit]']);"
                    + "if(!btn)return 'FAIL:не найдена кнопка «Войти» на сайте';"
                    + "btn.click();return 'LOGIN_SUBMITTED';})()";
        }
        if (currentStep == 1) {
            return "(function(){" + helpers
                    + "var body=bodyText();var ls=firstVisible(['#userls','input[name=USER_LS]']);var pin=firstVisible(['input[name=USER_PIN]']);"
                    + "if(ls&&pin)return 'WAIT';"
                    + "var errs=['неверный пароль','неверный логин','неправильный пароль','ошибка авторизации','не найден лицевой','неверно','неверный'];var sn=snippet(errs);if(sn)return 'FAIL:вход не выполнен: '+sn;"
                    + "if(KEY==='water'&&window.location.href.indexOf('/info')<0)return 'NAV_INFO';"
                    + "var inp=chooseInput();if(inp)return 'HAVE_INPUT';"
                    + "var all=document.querySelectorAll('button,a,input[type=button]');for(var i=0;i<all.length&&i<150;i++){var el=all[i];if(!visible(el))continue;var txt=((el.innerText||'')+' '+(el.value||'')+' '+(el.title||'')).toLowerCase();if(KEY==='gas'&&(txt.indexOf('без регистрации')>=0||txt.indexOf('без авторизации')>=0))continue;if(txt.indexOf('передать показания')>=0||(txt.indexOf('передать')>=0&&txt.indexOf('показан')>=0)||txt.indexOf('передать')>=0){el.click();return 'OPENED_FORM';}}"
                    + "return 'WAIT';})()";
        }
        if (currentStep == 2) {
            return "(function(){" + helpers
                    + "var inp=chooseInput();if(!inp)return 'WAIT';setVal(inp,VAL);"
                    + "var scope=inp.form||document;var btn=findSubmit(scope);if(!btn)return 'FAIL:не найдена кнопка отправки показаний';btn.click();return 'SUBMIT_CLICKED';})()";
        }
        return "(function(){" + helpers
                + "var body=bodyText();var success=['показания переданы','показания приняты','показания успешно','показание добавлено','показания добавлены','данные успешно','заявка принята','операция выполнена','показания сохранены','спасибо, ваши показания'];"
                + "for(var i=0;i<success.length;i++){if(body.indexOf(success[i])>=0)return 'OK:'+success[i];}"
                + "var errs=['неверный','неверно','ошибка','некоррект','уже существует','уже переданы','не может быть','превышает','не заполнено','обязательно для заполнения','недоступен','не удалось'];var sn=snippet(errs);if(sn)return 'FAIL:'+sn;"
                + "var sms=['код подтверждения','введите код','смс','sms'];for(var j=0;j<sms.length;j++){if(body.indexOf(sms[j])>=0)return 'SMS';}"
                + "return 'WAIT';})()";
    }
}
