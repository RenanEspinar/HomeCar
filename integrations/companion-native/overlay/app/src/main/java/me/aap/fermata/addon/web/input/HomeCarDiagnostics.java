package me.aap.fermata.addon.web.input;

import android.os.Build;
import android.os.SystemClock;
import android.view.KeyEvent;
import java.util.ArrayDeque;

/** Opt-in, bounded memory trace: no URL, account, token, text or location. */
public final class HomeCarDiagnostics {
    private static final ArrayDeque<String> rows = new ArrayDeque<>();
    private static long start = SystemClock.elapsedRealtime();
    private HomeCarDiagnostics() {}
    static synchronized void key(KeyEvent e, InputPolicy.Command c, boolean handled) {
        if (rows.size() == 256) rows.removeFirst();
        rows.addLast((SystemClock.elapsedRealtime()-start)+","+e.getKeyCode()+","+e.getScanCode()+","+
                e.getSource()+","+e.getAction()+","+e.getRepeatCount()+","+c+","+handled);
    }
    public static synchronized void clear() {
        rows.clear();
        start = SystemClock.elapsedRealtime();
    }
    public static synchronized String export() {
        return "HomeCar Companion projection experimental; Android API "+Build.VERSION.SDK_INT+
                "\nms,key,scan,source,action,repeat,command,handled\n"+String.join("\n",rows)+"\n";
    }
}
