package es.posada.alerta;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Vuelve a arrancar la escucha de avisos al encender el móvil o al actualizar la app. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        AlertaService.arrancar(c);
    }
}
