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

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Arrays;

/**
 * Servicio permanente que escucha el tema ntfy del grupo y muestra los avisos.
 * Sustituye a la app ntfy: mantiene una conexión abierta y se reconecta sola.
 */
public class AlertaService extends Service {
    static final String CANAL_FIJO = "vigilancia";
    static final String CANAL_AVISO = "avisos";
    static final String CANAL_URGENTE = "urgente";
    static final String ACCION_REINICIAR = "es.posada.alerta.REINICIAR";

    private volatile boolean activo;
    private volatile HttpURLConnection conexion;
    private Thread hilo;

    static void arrancar(Context c) {
        lanzar(c, null);
    }

    static void reiniciar(Context c) {
        lanzar(c, ACCION_REINICIAR);
    }

    static final String ACCION_REFRESCAR = "es.posada.alerta.REFRESCAR";

    static void refrescar(Context c) {
        lanzar(c, ACCION_REFRESCAR);
    }

    private static final String[] NOMBRES = {"VERDE", "AMARILLO", "ÁMBAR", "ROJO"};
    private static final int[] COLORES = {0xFF4F8A6B, 0xFFE8C547, 0xFFF07A2E, 0xFFE5484D};

    private Notification fija() {
        String nivel = Icono.actual(this);
        int i = Math.max(0, Arrays.asList(Icono.NIVELES).indexOf(nivel));
        return new Notification.Builder(this, CANAL_FIJO)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Nivel " + NOMBRES[i])
                .setContentText("Vigilancia de avisos activa")
                .setColor(COLORES[i])
                .setColorized(false)
                .setOngoing(true)
                .setContentIntent(abrirApp())
                .build();
    }

    private static void lanzar(Context c, String accion) {
        SharedPreferences p = c.getSharedPreferences("alerta", MODE_PRIVATE);
        if (p.getString("topic", "").isEmpty()) return;
        Intent i = new Intent(c, AlertaService.class);
        if (accion != null) i.setAction(accion);
        try {
            c.startForegroundService(i);
        } catch (Exception ignored) {
        }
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
            hilo = new Thread(this::bucle, "avisos");
            hilo.start();
        } else if (intent != null && ACCION_REINICIAR.equals(intent.getAction())) {
            HttpURLConnection c = conexion;
            if (c != null) c.disconnect(); // el bucle se reconecta con el tema nuevo
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        activo = false;
        HttpURLConnection c = conexion;
        if (c != null) c.disconnect();
        super.onDestroy();
    }

    private void bucle() {
        long espera = 5000;
        while (activo) {
            SharedPreferences p = getSharedPreferences("alerta", MODE_PRIVATE);
            String servidor = p.getString("server", "https://ntfy.sh").replaceAll("/+$", "");
            String tema = p.getString("topic", "");
            String desde = p.getString("since", "");
            try {
                String url = servidor + "/" + URLEncoder.encode(tema, "UTF-8") + "/json"
                        + (desde.isEmpty() ? "" : "?since=" + URLEncoder.encode(desde, "UTF-8"));
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                conexion = c;
                c.setConnectTimeout(20000);
                c.setReadTimeout(120000); // ntfy envía keepalive cada 45 s
                BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                espera = 5000;
                String linea;
                while (activo && (linea = r.readLine()) != null) {
                    JSONObject j = new JSONObject(linea);
                    if (!"message".equals(j.optString("event"))) continue;
                    p.edit().putString("since", j.optString("id")).apply();
                    mostrar(j);
                }
            } catch (Exception ignored) {
                // sin conexión o cortada: se reintenta
            }
            if (!activo) break;
            try {
                Thread.sleep(espera);
            } catch (InterruptedException e) {
                break;
            }
            espera = Math.min(espera * 2, 120000);
        }
    }

    private void mostrar(JSONObject j) {
        int prioridad = j.optInt("priority", 3);
        String titulo = j.optString("title", "Alerta Posada");
        String texto = j.optString("message", "");
        String nivel = Icono.deTitulo(titulo);
        if (nivel != null && Icono.poner(this, nivel)) {
            getSystemService(NotificationManager.class).notify(1, fija());
        }
        Notification.Builder b = new Notification.Builder(this, prioridad >= 5 ? CANAL_URGENTE : CANAL_AVISO)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(titulo)
                .setContentText(texto)
                .setStyle(new Notification.BigTextStyle().bigText(texto))
                .setAutoCancel(true)
                .setContentIntent(abrirApp());
        if (titulo.contains("ROJO")) b.setColor(0xFFC62828);
        else if (titulo.contains("ÁMBAR")) b.setColor(0xFFE36C09);
        else if (titulo.contains("AMARILLO")) b.setColor(0xFFE0B000);
        if (prioridad >= 5) b.setCategory(Notification.CATEGORY_ALARM);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.notify((int) (System.currentTimeMillis() % 1000000) + 10, b.build());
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
