package com.muostafa.bothost;
import android.content.*;
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (BotManager.get(c).anyEnabled()) BotService.ensure(c);
    }
}
