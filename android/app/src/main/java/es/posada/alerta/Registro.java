package es.posada.alerta;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.SystemClock;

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
 * Comprueba el registro del grupo en GitHub y avisa de los cambios.
 * La frecuencia depende del nivel: verde 60 min, amarillo 30 min, ámbar y rojo 5 min.
 * Usa alarmas de Android que funcionan en reposo; no mantiene nada encendido entre comprobaciones.
 */
final class Registro {
    static final String CANAL_FIJO = "vigilancia";
    static final String CANAL_AVISO = "avisos";
    static final String CANAL_URGENTE = "urgente";
    private static final String[] NOMBRES = {"VERDE", "AMARILLO", "ÁMBAR", "ROJO"};
    private static final int[] COLORES = {0xFF4F8A6B, 0xFFE8C547, 0xFFF07A2E, 0xFFE5484D};

    private Registro() {
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("alerta", Context.MODE_PRIVATE);
    }

    static boolean configurado(Context c) {
        return !prefs(c).getString("gh_token", "").isEmpty();
    }

    /** Minutos entre comprobaciones según el nivel actual. */
    static int minutos(String nivel) {
        switch (nivel) {
            case "rojo":
            case "ambar": return 5;
            case "amarillo": return 30;
            default: return 60;
        }
    }

    /** Programa la siguiente comprobación (alarma que funciona en reposo, sin permisos especiales). */
    static void programar(Context c) {
        if (!configurado(c)) return;
        long ms = minutos(prefs(c).getString("ult_nivel", "verde")) * 60_000L;
        AlarmManager am = c.getSystemService(AlarmManager.class);
        am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + ms, alarma(c));
    }

    private static PendingIntent alarma(Context c) {
        Intent i = new Intent(c, Comprobador.class).setAction(Comprobador.ACCION);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Pide una comprobación inmediata. */
    static void ahora(Context c) {
        if (!configurado(c)) return;
        c.sendBroadcast(new Intent(c, Comprobador.class).setAction(Comprobador.ACCION));
    }

    private static String leer(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return b.toString("UTF-8");
    }

    private static HttpURLConnection pedir(Context ctx, String url, String accept) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("Authorization", "Bearer " + prefs(ctx).getString("gh_token", ""));
        c.setRequestProperty("Accept", accept);
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        c.setRequestProperty("User-Agent", "AlertaPosada");
        return c;
    }

    static synchronized void comprobar(Context ctx) {
        try {
            comprobarInterno(ctx);
        } catch (Exception e) {
            prefs(ctx).edit().putString("error", "Sin conexión con el registro").putLong("comprobado", System.currentTimeMillis()).apply();
        }
        actualizarFija(ctx);
    }

    private static void comprobarInterno(Context ctx) throws Exception {
        SharedPreferences p = prefs(ctx);
        String base = "https://api.github.com/repos/" + p.getString("gh_owner", "") + "/" + p.getString("gh_repo", "");
        String rama = p.getString("gh_branch", "main"), ruta = p.getString("gh_path", "registro.json");

        HttpURLConnection c = pedir(ctx, base + "/contents/" + ruta + "?ref=" + rama, "application/vnd.github.raw+json");
        String etag = p.getString("etag", "");
        if (!etag.isEmpty()) c.setRequestProperty("If-None-Match", etag);
        int codigo = c.getResponseCode();
        p.edit().putLong("comprobado", System.currentTimeMillis()).apply();
        if (codigo == 304) {
            p.edit().remove("error").apply();
            return;
        }
        if (codigo != 200) {
            p.edit().putString("error", codigo == 401 ? "Token de GitHub caducado o no válido" : "GitHub respondió " + codigo).apply();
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
        Icono.poner(ctx, nv.nivel);
        if (primera) return; // primera lectura: solo referencia

        boolean cambiaAlertas = !alertas.equals(a0), cambiaPersonas = !personas.equals(p0), cambiaNivel = !nv.nivel.equals(n0);
        String mensaje = ultimoMensaje(ctx, base, rama, ruta);
        boolean semanal = mensaje.toLowerCase(Locale.ROOT).contains("resumen semanal")
                && !mensaje.equals(p.getString("ult_mensaje", ""));
        if (!(cambiaAlertas || cambiaPersonas || cambiaNivel || semanal)) return;
        p.edit().putString("ult_mensaje", mensaje).apply();

        String yo = nombreUsuario(p.getString("usuario", ""));
        if (!cambiaNivel && !yo.isEmpty() && mensaje.startsWith("[" + yo + "]")) return;

        String titulo = (cambiaNivel && !n0.isEmpty())
                ? "CAMBIO DE NIVEL: " + NOMBRES[indice(n0)] + " → " + nv.resumen()
                : "Nivel " + nv.resumen();
        boolean urgente = ("ambar".equals(nv.nivel) || "rojo".equals(nv.nivel)) && (cambiaNivel || cambiaAlertas);
        mostrar(ctx, titulo, mensaje.isEmpty() ? "Registro actualizado" : mensaje, urgente, nv.nivel);
    }

    private static String ultimoMensaje(Context ctx, String base, String rama, String ruta) {
        try {
            HttpURLConnection c = pedir(ctx, base + "/commits?path=" + ruta + "&sha=" + rama + "&per_page=1", "application/vnd.github+json");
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

    /** Notificación fija con el nivel, la última comprobación y la frecuencia. */
    static void actualizarFija(Context ctx) {
        if (!configurado(ctx)) return;
        crearCanales(ctx);
        SharedPreferences p = prefs(ctx);
        String nivel = Icono.actual(ctx);
        int i = indice(nivel);
        String error = p.getString("error", "");
        long t = p.getLong("comprobado", 0);
        String hora = t == 0 ? "" : new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(t));
        String texto = !error.isEmpty() ? error + (hora.isEmpty() ? "" : " · último intento " + hora)
                : (hora.isEmpty() ? "Comprobando el registro…" : "Comprobado a las " + hora)
                + " · cada " + minutos(nivel) + " min";
        Notification n = new Notification.Builder(ctx, CANAL_FIJO)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Nivel " + NOMBRES[i])
                .setContentText(texto)
                .setColor(COLORES[i])
                .setOngoing(true)
                .setShowWhen(false)
                .setContentIntent(abrirApp(ctx))
                .build();
        ctx.getSystemService(NotificationManager.class).notify(1, n);
    }

    private static void mostrar(Context ctx, String titulo, String texto, boolean urgente, String nivel) {
        crearCanales(ctx);
        Notification.Builder b = new Notification.Builder(ctx, urgente ? CANAL_URGENTE : CANAL_AVISO)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(titulo)
                .setContentText(texto)
                .setStyle(new Notification.BigTextStyle().bigText(texto))
                .setColor(COLORES[indice(nivel)])
                .setAutoCancel(true)
                .setContentIntent(abrirApp(ctx));
        if (urgente) b.setCategory(Notification.CATEGORY_ALARM);
        ctx.getSystemService(NotificationManager.class).notify((int) (System.currentTimeMillis() % 1000000) + 10, b.build());
    }

    private static PendingIntent abrirApp(Context ctx) {
        Intent i = new Intent(ctx, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(ctx, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void crearCanales(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CANAL_URGENTE) != null) return;
        NotificationChannel fijo = new NotificationChannel(CANAL_FIJO, "Nivel actual", NotificationManager.IMPORTANCE_MIN);
        fijo.setShowBadge(false);
        NotificationChannel aviso = new NotificationChannel(CANAL_AVISO, "Avisos (amarillo y situación)", NotificationManager.IMPORTANCE_HIGH);
        NotificationChannel urgente = new NotificationChannel(CANAL_URGENTE, "Ámbar y rojo", NotificationManager.IMPORTANCE_HIGH);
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
