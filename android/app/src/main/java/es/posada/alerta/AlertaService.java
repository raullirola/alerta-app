package es.posada.alerta;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.IBinder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/**
 * Servicio permanente que comprueba el registro del grupo en GitHub cada 5 minutos
 * y avisa de los cambios de alertas, de nivel o de situación de las personas.
 * No depende de ningún servicio de avisos externo: solo del propio registro.
 */
public class AlertaService extends Service {
    static final String CANAL_FIJO = "vigilancia";
    static final String CANAL_AVISO = "avisos";
    static final String CANAL_URGENTE = "urgente";
    static final String ACCION_REINICIAR = "es.posada.alerta.REINICIAR";
    static final String ACCION_REFRESCAR = "es.posada.alerta.REFRESCAR";
    static final long INTERVALO = 5 * 60 * 1000L;

    private static final String[] NOMBRES = {"VERDE", "AMARILLO", "ÁMBAR", "ROJO"};
    private static final int[] COLORES = {0xFF4F8A6B, 0xFFE8C547, 0xFFF07A2E, 0xFFE5484D};

    private volatile boolean activo;
    private Thread hilo;

    static void arrancar(Context c) {
        lanzar(c, null);
    }

    /** Comprueba el registro ahora mismo. */
    static void reiniciar(Context c) {
        lanzar(c, ACCION_REINICIAR);
    }

    static void refrescar(Context c) {
        lanzar(c, ACCION_REFRESCAR);
    }

    private static void lanzar(Context c, String accion) {
        SharedPreferences p = c.getSharedPreferences("alerta", MODE_PRIVATE);
        if (p.getString("gh_token", "").isEmpty()) return;
        Intent i = new Intent(c, AlertaService.class);
        if (accion != null) i.setAction(accion);
        try {
            c.startForegroundService(i);
        } catch (Exception ignored) {
        }
    }

    private SharedPreferences prefs() {
        return getSharedPreferences("alerta", MODE_PRIVATE);
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        crearCanales();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification n = fija();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
        if (hilo == null || !hilo.isAlive()) {
            activo = true;
            hilo = new Thread(this::bucle, "registro");
            hilo.start();
        } else if (intent != null && ACCION_REINICIAR.equals(intent.getAction())) {
            hilo.interrupt(); // despierta el bucle y comprueba en el acto
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        activo = false;
        if (hilo != null) hilo.interrupt();
        super.onDestroy();
    }

    private void bucle() {
        while (activo) {
            try {
                comprobar();
            } catch (Exception e) {
                prefs().edit().putString("error", "Sin conexión con el registro").apply();
                actualizarFija();
            }
            try {
                Thread.sleep(INTERVALO);
            } catch (InterruptedException e) {
                if (!activo) break;
            }
        }
    }

    private static String leer(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return b.toString("UTF-8");
    }

    private HttpURLConnection pedir(String url, String accept) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setRequestProperty("Authorization", "Bearer " + prefs().getString("gh_token", ""));
        c.setRequestProperty("Accept", accept);
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        c.setRequestProperty("User-Agent", "AlertaPosada");
        return c;
    }

    private void comprobar() throws Exception {
        SharedPreferences p = prefs();
        String base = "https://api.github.com/repos/" + p.getString("gh_owner", "") + "/" + p.getString("gh_repo", "");
        String rama = p.getString("gh_branch", "main"), ruta = p.getString("gh_path", "registro.json");

        HttpURLConnection c = pedir(base + "/contents/" + ruta + "?ref=" + rama, "application/vnd.github.raw+json");
        String etag = p.getString("etag", "");
        if (!etag.isEmpty()) c.setRequestProperty("If-None-Match", etag);
        int codigo = c.getResponseCode();
        p.edit().putLong("comprobado", System.currentTimeMillis()).apply();
        if (codigo == 304) {
            p.edit().remove("error").apply();
            actualizarFija();
            return;
        }
        if (codigo != 200) {
            p.edit().putString("error", codigo == 401 ? "Token de GitHub caducado o no válido" : "GitHub respondió " + codigo).apply();
            actualizarFija();
            return;
        }
        String cuerpo = leer(c.getInputStream());
        String nuevoEtag = c.getHeaderField("ETag");
        JSONObject reg = new JSONObject(cuerpo);
        JSONArray al = reg.optJSONArray("alertas");
        JSONObject pe = reg.optJSONObject("personas");
        String alertas = al == null ? "[]" : al.toString();
        String personas = pe == null ? "{}" : pe.toString();
        Nivel nv = Nivel.evaluar(reg);

        boolean primera = !p.contains("ult_alertas");
        String a0 = p.getString("ult_alertas", ""), p0 = p.getString("ult_personas", ""), n0 = p.getString("ult_nivel", "");
        p.edit().putString("etag", nuevoEtag == null ? "" : nuevoEtag).remove("error")
                .putString("ult_alertas", alertas).putString("ult_personas", personas)
                .putString("ult_nivel", nv.nivel).apply();
        Icono.poner(this, nv.nivel);
        actualizarFija();
        if (primera) return; // primera lectura: solo se toma como referencia

        boolean cambiaAlertas = !alertas.equals(a0), cambiaPersonas = !personas.equals(p0), cambiaNivel = !nv.nivel.equals(n0);
        String mensaje = ultimoMensaje(base, rama, ruta);
        boolean semanal = mensaje.toLowerCase(Locale.ROOT).contains("resumen semanal")
                && !mensaje.equals(p.getString("ult_mensaje", ""));
        if (!(cambiaAlertas || cambiaPersonas || cambiaNivel || semanal)) return;
        p.edit().putString("ult_mensaje", mensaje).apply();

        // no avisar a quien hizo el cambio desde su propio móvil
        String yo = nombreUsuario(p.getString("usuario", ""));
        if (!cambiaNivel && !yo.isEmpty() && mensaje.startsWith("[" + yo + "]")) return;

        String titulo;
        if (cambiaNivel && !n0.isEmpty()) {
            titulo = "CAMBIO DE NIVEL: " + NOMBRES[indice(n0)] + " → " + nv.resumen();
        } else {
            titulo = "Nivel " + nv.resumen();
        }
        boolean urgente = ("ambar".equals(nv.nivel) || "rojo".equals(nv.nivel)) && (cambiaNivel || cambiaAlertas);
        mostrar(titulo, mensaje.isEmpty() ? "Registro actualizado" : mensaje, urgente, nv.nivel);
    }

    private String ultimoMensaje(String base, String rama, String ruta) {
        try {
            HttpURLConnection c = pedir(base + "/commits?path=" + ruta + "&sha=" + rama + "&per_page=1", "application/vnd.github+json");
            if (c.getResponseCode() != 200) return "";
            JSONArray a = new JSONArray(leer(c.getInputStream()));
            return a.getJSONObject(0).getJSONObject("commit").optString("message", "").trim();
        } catch (Exception e) {
            return "";
        }
    }

    private static String nombreUsuario(String clave) {
        switch (clave) {
            case "raul": return "Raúl";
            case "jorge": return "Jorge";
            case "cesar": return "César";
            default: return "";
        }
    }

    private static int indice(String nivel) {
        return Math.max(0, Arrays.asList(Icono.NIVELES).indexOf(nivel));
    }

    private Notification fija() {
        SharedPreferences p = prefs();
        int i = indice(Icono.actual(this));
        String error = p.getString("error", "");
        long t = p.getLong("comprobado", 0);
        String hora = t == 0 ? "" : new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(t));
        String texto = !error.isEmpty() ? error + (hora.isEmpty() ? "" : " · último intento " + hora)
                : hora.isEmpty() ? "Comprobando el registro…" : "Registro comprobado a las " + hora;
        return new Notification.Builder(this, CANAL_FIJO)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Nivel " + NOMBRES[i])
                .setContentText(texto)
                .setColor(COLORES[i])
                .setOngoing(true)
                .setShowWhen(false)
                .setContentIntent(abrirApp())
                .build();
    }

    private void actualizarFija() {
        getSystemService(NotificationManager.class).notify(1, fija());
    }

    private void mostrar(String titulo, String texto, boolean urgente, String nivel) {
        Notification.Builder b = new Notification.Builder(this, urgente ? CANAL_URGENTE : CANAL_AVISO)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(titulo)
                .setContentText(texto)
                .setStyle(new Notification.BigTextStyle().bigText(texto))
                .setColor(COLORES[indice(nivel)])
                .setAutoCancel(true)
                .setContentIntent(abrirApp());
        if (urgente) b.setCategory(Notification.CATEGORY_ALARM);
        getSystemService(NotificationManager.class).notify((int) (System.currentTimeMillis() % 1000000) + 10, b.build());
    }

    private PendingIntent abrirApp() {
        Intent i = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(this, 0, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void crearCanales() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel fijo = new NotificationChannel(CANAL_FIJO, "Vigilancia activa",
                NotificationManager.IMPORTANCE_MIN);
        fijo.setShowBadge(false);
        NotificationChannel aviso = new NotificationChannel(CANAL_AVISO, "Avisos (amarillo y situación)",
                NotificationManager.IMPORTANCE_HIGH);
        NotificationChannel urgente = new NotificationChannel(CANAL_URGENTE, "Ámbar y rojo",
                NotificationManager.IMPORTANCE_HIGH);
        urgente.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build());
        urgente.enableVibration(true);
        urgente.setVibrationPattern(new long[]{0, 800, 400, 800, 400, 800});
        urgente.setBypassDnd(true);
        nm.createNotificationChannels(Arrays.asList(fijo, aviso, urgente));
    }
}
