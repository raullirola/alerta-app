package es.posada.alerta;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

/** Cambia el icono del iniciador según el nivel de alerta (un alias de actividad por color). */
final class Icono {
    static final String[] NIVELES = {"verde", "amarillo", "ambar", "rojo"};

    private Icono() {
    }

    static boolean valido(String nivel) {
        for (String n : NIVELES) if (n.equals(nivel)) return true;
        return false;
    }

    /** Nivel a partir del título de un aviso: «Nivel ÁMBAR…» o «CAMBIO DE NIVEL: X → ROJO…». */
    static String deTitulo(String titulo) {
        if (titulo == null) return null;
        String t = titulo.contains("→") ? titulo.substring(titulo.lastIndexOf('→') + 1) : titulo;
        t = t.toUpperCase();
        if (t.contains("ROJO")) return "rojo";
        if (t.contains("ÁMBAR") || t.contains("AMBAR")) return "ambar";
        if (t.contains("AMARILLO")) return "amarillo";
        if (t.contains("VERDE")) return "verde";
        return null;
    }

    static String actual(Context c) {
        return c.getSharedPreferences("alerta", Context.MODE_PRIVATE).getString("icono", "verde");
    }

    /** Devuelve true si el nivel ha cambiado. */
    static synchronized boolean poner(Context c, String nivel) {
        if (!valido(nivel)) return false;
        SharedPreferences p = c.getSharedPreferences("alerta", Context.MODE_PRIVATE);
        if (nivel.equals(p.getString("icono", "verde"))) return false;
        PackageManager pm = c.getPackageManager();
        // primero se activa el nuevo y luego se desactivan los demás, para que nunca falte el icono
        pm.setComponentEnabledSetting(componente(c, nivel),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
        for (String n : NIVELES) {
            if (n.equals(nivel)) continue;
            pm.setComponentEnabledSetting(componente(c, n),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        }
        p.edit().putString("icono", nivel).apply();
        return true;
    }

    private static ComponentName componente(Context c, String nivel) {
        return new ComponentName(c.getPackageName(),
                "es.posada.alerta.Icono" + Character.toUpperCase(nivel.charAt(0)) + nivel.substring(1));
    }
}
