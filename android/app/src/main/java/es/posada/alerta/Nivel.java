package es.posada.alerta;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Reglas del plan v2.2 para calcular el nivel efectivo (las mismas que la página). */
final class Nivel {
    final String nivel;      // verde | amarillo | ambar | rojo
    final int amarillos;     // amarillos vivos
    final int plazoH;        // 24 o 48 en ámbar; 0 si no aplica

    private Nivel(String nivel, int amarillos, int plazoH) {
        this.nivel = nivel;
        this.amarillos = amarillos;
        this.plazoH = plazoH;
    }

    private static long dias(String desde, LocalDate hoy) {
        try {
            return ChronoUnit.DAYS.between(LocalDate.parse(desde.substring(0, 10)), hoy);
        } catch (Exception e) {
            return 9999;
        }
    }

    static Nivel evaluar(JSONObject registro) {
        LocalDate hoy = LocalDate.now();
        JSONArray al = registro.optJSONArray("alertas");
        boolean rojo = false;
        int ambar = 0, amarillos = 0, plazo = 48;
        if (al != null) {
            for (int i = 0; i < al.length(); i++) {
                JSONObject a = al.optJSONObject(i);
                if (a == null || !"activo".equals(a.optString("estado"))) continue;
                String n = a.optString("nivel");
                if ("rojo".equals(n)) rojo = true;
                else if ("ambar".equals(n)) {
                    ambar++;
                    plazo = Math.min(plazo, a.optInt("plazo_h", 48));
                } else if ("amarillo".equals(n)
                        && dias(a.optString("ultimo_hecho"), hoy) <= 15
                        && dias(a.optString("ultima_escalada"), hoy) <= 30) {
                    amarillos++;
                }
            }
        }
        if (rojo) return new Nivel("rojo", amarillos, 0);
        if (ambar > 0 || amarillos >= 5) return new Nivel("ambar", amarillos, plazo);
        if (amarillos > 0) return new Nivel("amarillo", amarillos, 0);
        return new Nivel("verde", 0, 0);
    }

    String nombre() {
        switch (nivel) {
            case "rojo": return "ROJO";
            case "ambar": return "ÁMBAR";
            case "amarillo": return "AMARILLO";
            default: return "VERDE";
        }
    }

    /** Texto corto para títulos de aviso: «ÁMBAR · salida en < 24 h», «AMARILLO (3 de 5)». */
    String resumen() {
        switch (nivel) {
            case "rojo": return "ROJO · salida inmediata";
            case "ambar": return "ÁMBAR · salida en < " + plazoH + " h";
            case "amarillo": return "AMARILLO (" + amarillos + " de 5)";
            default: return "VERDE";
        }
    }
}
