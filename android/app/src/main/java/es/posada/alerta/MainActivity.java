package es.posada.alerta;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** Muestra la app web publicada y hace de puente con el servicio de avisos. */
public class MainActivity extends Activity {
    static final String APP_URL = "https://raullirola.github.io/alerta-app/";
    static final String HOST = "raullirola.github.io";

    private WebView web;

    @Override
    protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        getWindow().setStatusBarColor(Color.parseColor("#0F1C27"));
        getWindow().setNavigationBarColor(Color.parseColor("#0F1C27"));
        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(s.getUserAgentString() + " AlertaPosadaApp/1");

        web.addJavascriptInterface(new Puente(), "AlertaNative");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("https".equals(u.getScheme()) && HOST.equals(u.getHost())) return false;
                abrirFuera(u);
                return true;
            }
        });

        if (estado != null) web.restoreState(estado);
        else web.loadUrl(APP_URL);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        AlertaService.arrancar(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        AlertaService.reiniciar(this); // al abrir la app, comprobar el registro en el acto
    }

    private void abrirFuera(Uri u) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, u));
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle salida) {
        super.onSaveInstanceState(salida);
        web.saveState(salida);
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    /** Funciones llamadas desde la página (window.AlertaNative). */
    class Puente {
        /** Compatibilidad con la página anterior: solo guarda el usuario. */
        @JavascriptInterface
        public void configurar(String servidor, String tema, String usuario) {
            getSharedPreferences("alerta", MODE_PRIVATE).edit().putString("usuario", usuario).apply();
        }

        /** Datos del registro de GitHub para que el servicio compruebe los cambios. */
        @JavascriptInterface
        public void configurarRegistro(String owner, String repo, String rama, String ruta, String token, String usuario) {
            SharedPreferences p = getSharedPreferences("alerta", MODE_PRIVATE);
            boolean cambia = !token.equals(p.getString("gh_token", "")) || !repo.equals(p.getString("gh_repo", ""));
            SharedPreferences.Editor e = p.edit().putString("gh_owner", owner).putString("gh_repo", repo)
                    .putString("gh_branch", rama).putString("gh_path", ruta).putString("gh_token", token)
                    .putString("usuario", usuario);
            if (cambia) e.remove("etag");
            e.apply();
            AlertaService.reiniciar(MainActivity.this);
        }

        @JavascriptInterface
        public void nivel(String nivel) {
            if (Icono.poner(MainActivity.this, nivel)) AlertaService.refrescar(MainActivity.this);
        }

        @JavascriptInterface
        public void compartir(String texto) {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, texto);
            startActivity(Intent.createChooser(i, "Enviar mensaje"));
        }

        @JavascriptInterface
        public void bateria() {
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            }
        }

        @JavascriptInterface
        public boolean bateriaOk() {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            return pm.isIgnoringBatteryOptimizations(getPackageName());
        }

        @JavascriptInterface
        public boolean avisosOk() {
            return Build.VERSION.SDK_INT < 33
                    || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface
        public void ajustesAvisos() {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(i);
        }

        @JavascriptInterface
        public String version() {
            try {
                return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (Exception e) {
                return "?";
            }
        }
    }
}
