package es.posada.alerta;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Lo despierta la alarma (o la app al abrirse): comprueba el registro y programa la siguiente. */
public class Comprobador extends BroadcastReceiver {
    static final String ACCION = "es.posada.alerta.COMPROBAR";

    @Override
    public void onReceive(Context c, Intent i) {
        final Context app = c.getApplicationContext();
        final PendingResult r = goAsync();
        new Thread(() -> {
            try {
                Registro.comprobar(app);
            } finally {
                Registro.programar(app);
                r.finish();
            }
        }, "comprobar").start();
    }
}
