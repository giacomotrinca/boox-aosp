package org.booxaosp.home;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.util.Log;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Talks to booxsud, the service that runs commands as root for the apps the user allowed. */
final class Root {
    /** 1 allowed, 0 denied, -1 never asked. */
    static int choice(String pkg) {
        for (String line : send("L").split("\n")) {
            String[] w = line.split(" ");
            if (w.length == 3 && w[2].equals(pkg)) return w[1].equals("1") ? 1 : 0;
        }
        return -1;
    }

    static void forget(String pkg) {
        send("F" + pkg);
    }

    static void answer(int request, boolean allow) {
        send("A" + request + (allow ? " 1" : " 0"));
    }

    private static String send(String message) {
        try (LocalSocket s = new LocalSocket(LocalSocket.SOCKET_SEQPACKET)) {
            s.connect(new LocalSocketAddress("boox.su"));
            s.setSoTimeout(1000);
            s.getOutputStream().write(message.getBytes(StandardCharsets.UTF_8));
            byte[] reply = new byte[16384];
            int n = s.getInputStream().read(reply);
            return n <= 0 ? "" : new String(reply, 0, n, StandardCharsets.UTF_8);
        } catch (IOException e) {
            Log.w("BooxHome", "Root service: " + e.getMessage()); // absent on "user" builds
            return "";
        }
    }

    private Root() {}
}
