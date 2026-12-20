package es.posada.alerta;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Al encender el móvil o actualizar la app, vuelve a comprobar el registro y a programar las alarmas. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Registro.ahora(c);
    }
}
